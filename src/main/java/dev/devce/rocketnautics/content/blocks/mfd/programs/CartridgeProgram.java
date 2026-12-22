package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDInputManager;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.CartridgeManager;
import dev.devce.rocketnautics.lua.LuaSandbox;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class CartridgeProgram implements MFDProgram {
    private static final long RELOAD_CHECK_INTERVAL_MS = 1000L;
    private static final long MAX_IMAGE_FILE_BYTES = 2L * 1024L * 1024L;
    private static final int MAX_IMAGE_DIM = 512;
    private static final long MAX_IMAGE_PIXELS = 512L * 512L;
    private static final int MAX_CACHED_IMAGES = 16;
    private static final long MAX_TOTAL_CACHED_PIXELS = 1_048_576L;
    private static final int MAX_FRAME_INSTRUCTIONS = 100_000;
    private static final long MAX_FRAME_MILLIS = 15L;

    private record CachedImage(long mtimeMs, int width, int height, int[] pixels, LuaTable luaTable) {}

    private final String cartridgeId;
    private Globals globals;
    private long lastFileModified = -1;
    private long lastCheckTimeMs = 0;
    private String lastError = null;
    private long errorRetryAfterMs = 0;

    private MFDBlockEntity currentBe = null;
    private long cachedImagePixelsTotal = 0L;

    private final Map<String, CachedImage> imageCache = new LinkedHashMap<>(16, 0.75f, true);

    public CartridgeProgram(String cartridgeId) {
        this.cartridgeId = cartridgeId;
    }

    public String getCartridgeId() {
        return cartridgeId;
    }

    @Override
    public String getName() {
        return "Cartridge: " + cartridgeId;
    }

    private Path resolveContainedFile(String path) {
        if (path == null || path.trim().isEmpty()) return null;
        String clean = path.replace('\\', '/').trim();
        if (clean.startsWith("/") || clean.contains("..") || clean.indexOf('\0') >= 0) return null;

        Path existingDir = CartridgeManager.getCartridgeDirIfPresent(cartridgeId);
        if (existingDir == null) return null;
        Path cartridgeDir = existingDir.toAbsolutePath().normalize();
        Path assetsDir = cartridgeDir.resolve("assets").normalize();
        try {
            Path direct = cartridgeDir.resolve(clean).normalize();
            if (direct.startsWith(cartridgeDir) && Files.isRegularFile(direct)) {
                Path realDir = cartridgeDir.toRealPath();
                Path realFile = direct.toRealPath();
                if (realFile.startsWith(realDir)) return realFile;
            }
            Path asset = assetsDir.resolve(clean).normalize();
            if (asset.startsWith(assetsDir) && Files.isRegularFile(asset)) {
                Path realAssets = assetsDir.toRealPath();
                Path realFile = asset.toRealPath();
                if (realFile.startsWith(realAssets)) return realFile;
            }
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static LuaTable toLuaImageTable(int width, int height, int[] raw) {
        LuaTable table = new LuaTable();
        table.set("w", LuaValue.valueOf(width));
        table.set("h", LuaValue.valueOf(height));
        LuaTable pixels = new LuaTable();
        for (int i = 0; i < raw.length; i++) {
            pixels.set(i + 1, LuaValue.valueOf(raw[i]));
        }
        table.set("pixels", pixels);
        return table;
    }

    private LuaTable loadImageTable(String path) {
        Path file = resolveContainedFile(path);
        if (file == null) return null;

        long mtime;
        long size;
        try {
            size = Files.size(file);
            if (size <= 0 || size > MAX_IMAGE_FILE_BYTES) return null;
            mtime = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException | RuntimeException e) {
            return null;
        }

        synchronized (imageCache) {
            CachedImage cached = imageCache.get(path);
            if (cached != null && cached.mtimeMs() == mtime) {
                return cached.luaTable();
            }
        }

        try {
            int w;
            int h;
            try (InputStream probe = Files.newInputStream(file);
                 ImageInputStream iis = ImageIO.createImageInputStream(probe)) {
                if (iis == null) return null;
                Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
                if (!readers.hasNext()) return null;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(iis, true, true);
                    w = reader.getWidth(0);
                    h = reader.getHeight(0);
                } finally {
                    reader.dispose();
                }
            }

            if (w <= 0 || h <= 0 || w > MAX_IMAGE_DIM || h > MAX_IMAGE_DIM || (long) w * (long) h > MAX_IMAGE_PIXELS) {
                return null;
            }

            try (InputStream is = Files.newInputStream(file)) {
                BufferedImage bImg = ImageIO.read(is);
                if (bImg == null) return null;
                int actualW = bImg.getWidth();
                int actualH = bImg.getHeight();
                if (actualW <= 0 || actualH <= 0 || actualW > MAX_IMAGE_DIM || actualH > MAX_IMAGE_DIM
                        || (long) actualW * (long) actualH > MAX_IMAGE_PIXELS) {
                    return null;
                }
                int[] raw = new int[actualW * actualH];
                bImg.getRGB(0, 0, actualW, actualH, raw, 0, actualW);

                LuaTable luaTable = toLuaImageTable(actualW, actualH, raw);
                CachedImage entry = new CachedImage(mtime, actualW, actualH, raw, luaTable);
                synchronized (imageCache) {
                    CachedImage prev = imageCache.remove(path);
                    if (prev != null) {
                        cachedImagePixelsTotal = Math.max(0L, cachedImagePixelsTotal - prev.pixels().length);
                    }
                    while (!imageCache.isEmpty() && (imageCache.size() >= MAX_CACHED_IMAGES
                            || cachedImagePixelsTotal + raw.length > MAX_TOTAL_CACHED_PIXELS)) {
                        var it = imageCache.entrySet().iterator();
                        if (!it.hasNext()) break;
                        CachedImage evicted = it.next().getValue();
                        it.remove();
                        cachedImagePixelsTotal = Math.max(0L, cachedImagePixelsTotal - evicted.pixels().length);
                    }
                    imageCache.put(path, entry);
                    cachedImagePixelsTotal += raw.length;
                }
                return luaTable;
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void ensureInitialized(MFDCanvas canvas, MFDBlockEntity be) {
        long now = System.currentTimeMillis();
        // H-46 / L-13: Honor error retry backoff even when globals == null (init/missing-file errors)
        if (errorRetryAfterMs > 0L && now < errorRetryAfterMs) {
            return;
        }
        if (globals != null && now - lastCheckTimeMs < RELOAD_CHECK_INTERVAL_MS) {
            return;
        }
        lastCheckTimeMs = now;

        Path cartridgeDir = CartridgeManager.getCartridgeDirIfPresent(cartridgeId);
        Path mainLua = cartridgeDir != null ? cartridgeDir.resolve("main.lua") : null;
        if (mainLua == null || !Files.exists(mainLua)) {
            globals = null;
            lastFileModified = -1;
            lastError = "main.lua not found in " + cartridgeId;
            errorRetryAfterMs = now + 2000L;
            return;
        }

        try {
            long modified = Files.getLastModifiedTime(mainLua).toMillis();
            if (globals == null || modified != lastFileModified) {
                long fileSize = Files.size(mainLua);
                if (fileSize > LuaSandbox.MAX_SCRIPT_CHARS) {
                    globals = null;
                    lastFileModified = -1;
                    lastError = "main.lua exceeds max size (" + (LuaSandbox.MAX_SCRIPT_CHARS / 1024) + " KB)";
                    errorRetryAfterMs = now + 2000L;
                    return;
                }

                synchronized (imageCache) {
                    imageCache.clear();
                    cachedImagePixelsTotal = 0L;
                }

                Globals candidate = LuaSandbox.createSandboxedGlobals(MAX_FRAME_INSTRUCTIONS, MAX_FRAME_MILLIS);
                bindApi(candidate, canvas);

                String script = Files.readString(mainLua);
                LuaValue chunk = LuaSandbox.loadTextScript(candidate, script, "main.lua");
                chunk.call();

                LuaValue initFunc = candidate.get("init");
                if (initFunc.isfunction()) {
                    LuaSandbox.resetBudget(candidate);
                    initFunc.call();
                }

                globals = candidate;
                lastFileModified = modified;
                lastError = null;
                errorRetryAfterMs = 0;
            }
        } catch (Throwable t) {
            globals = null;
            lastFileModified = -1;
            lastError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            errorRetryAfterMs = now + 2000L;
        }
    }

    private void bindApi(Globals g, MFDCanvas canvas) {
        LuaValue setPixelFunc = new ThreeArgFunction() {
            @Override
            public LuaValue call(LuaValue x, LuaValue y, LuaValue col) {
                int px = x.toint();
                int py = y.toint();
                if (px >= 0 && px < 64 && py >= 0 && py < 64) {
                    int c = (int) col.tolong();
                    if ((c & 0xFF000000) == 0) {
                        c |= 0xFF000000;
                    }
                    canvas.setPixelFast(px, py, c);
                }
                return NIL;
            }
        };

        LuaValue clearFunc = new OneArgFunction() {
            @Override
            public LuaValue call(LuaValue col) {
                int c = (int) col.tolong();
                if ((c & 0xFF000000) == 0) {
                    c |= 0xFF000000;
                }
                canvas.clear(c);
                return NIL;
            }
        };

        LuaValue getImageFunc = new OneArgFunction() {
            @Override
            public LuaValue call(LuaValue pathVal) {
                LuaTable t = loadImageTable(pathVal.tojstring());
                return t != null ? t : NIL;
            }
        };

        LuaValue isDownFunc = new OneArgFunction() {
            @Override
            public LuaValue call(LuaValue keyVal) {
                return LuaValue.valueOf(MFDInputManager.isKeyDown(keyVal.tojstring()));
            }
        };

        g.set("setPixel", setPixelFunc);
        g.set("clear", clearFunc);
        g.set("getImage", getImageFunc);
        g.set("isDown", isDownFunc);

        LuaTable input = new LuaTable();
        input.set("isDown", isDownFunc);
        g.set("input", input);
        g.set("playSound", new VarArgFunction() {
            @Override
            public LuaValue invoke(Varargs args) {
                MFDBlockEntity be = currentBe;
                if (be == null) return NIL;
                String fileName = args.arg(1).tojstring();
                float volume = args.narg() >= 2 ? (float) args.arg(2).todouble() : 1.0f;
                float pitch = args.narg() >= 3 ? (float) args.arg(3).todouble() : 1.0f;
                boolean loop = args.narg() >= 4 && args.arg(4).toboolean();
                Path assetPath = resolveAssetPath(fileName);
                if (assetPath != null) {
                    dev.devce.rocketnautics.client.MFDAudioEngine.play(
                            be.getBlockPos(), assetPath, volume, pitch, loop);
                } else {
                    dev.devce.rocketnautics.RocketNautics.LOGGER.warn(
                            "[MFD Lua] playSound: file not found in assets: {}", fileName);
                }
                return NIL;
            }
        });
        g.set("stopSound", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                MFDBlockEntity be = currentBe;
                if (be != null) dev.devce.rocketnautics.client.MFDAudioEngine.stop(be.getBlockPos());
                return NIL;
            }
        });
        g.set("isPlaying", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                MFDBlockEntity be = currentBe;
                if (be == null) return FALSE;
                return LuaValue.valueOf(
                        dev.devce.rocketnautics.client.MFDAudioEngine.isPlaying(be.getBlockPos()));
            }
        });
        g.set("getEnvironment", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                LuaTable t = new LuaTable();
                MFDBlockEntity be = currentBe;
                if (be != null && be.getLevel() != null) {
                    var level = be.getLevel();
                    var pos = be.getBlockPos();
                    t.set("gravity", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.getGravityAcceleration(level, pos)));
                    float temp = dev.devce.rocketnautics.compat.transit.TransitCompat.getTemperatureCelsius(level, pos);
                    t.set("temperature", Float.isFinite(temp) ? LuaValue.valueOf(temp) : LuaValue.valueOf(20.0));
                    t.set("isSpace", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.isSpace(level)));
                    t.set("hasAtmosphere", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.hasAtmosphere(level)));
                    t.set("breathable", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.hasBreathableOxygen(level)));
                    t.set("solarMultiplier", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.getSolarMultiplier(level)));
                }
                return t;
            }
        });
        g.set("getTransitInfo", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                LuaTable t = new LuaTable();
                MFDBlockEntity be = currentBe;
                int[] st = be != null ? be.getShipTransitState() : null;
                t.set("active", LuaValue.valueOf(dev.devce.rocketnautics.compat.transit.TransitCompat.isActive()));
                t.set("tier", LuaValue.valueOf(st != null && st.length > 0 ? st[0] : 0));
                t.set("ready", LuaValue.valueOf(st != null && st.length > 1 && st[1] != 0));
                t.set("inOrbit", LuaValue.valueOf(st != null && st.length > 2 && st[2] != 0));
                return t;
            }
        });
        g.set("getLifeSupportInfo", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                LuaTable t = new LuaTable();
                MFDBlockEntity be = currentBe;
                int[] ls = be != null ? be.getCabinLifeSupportState() : null;
                boolean active = ls != null && ls.length >= 7 && ls[0] != 0;
                t.set("active", LuaValue.valueOf(active));
                if (active) {
                    var statuses = dev.devce.rocketnautics.compat.transit.CabinStatusRules.Status.values();
                    String statusName = (ls[1] >= 0 && ls[1] < statuses.length) ? statuses[ls[1]].name() : "OFFLINE";
                    t.set("status", LuaValue.valueOf(statusName));
                    t.set("cabinOxygen", LuaValue.valueOf(ls[2] != 0));
                    t.set("distributedBlocks", LuaValue.valueOf(ls[3]));
                    t.set("blockLimit", LuaValue.valueOf(ls[4]));
                    t.set("fluidPerTick", LuaValue.valueOf(ls[5] / 10.0));
                    t.set("energyPerTick", LuaValue.valueOf(ls[6]));
                }
                return t;
            }
        });
        g.set("getShipResources", new ZeroArgFunction() {
            @Override
            public LuaValue call() {
                LuaTable t = new LuaTable();
                MFDBlockEntity be = currentBe;
                int[] res = be != null ? be.getShipResourceState() : null;
                if (res != null && res.length >= 10) {
                    t.set("fuelPct", LuaValue.valueOf(res[0]));
                    t.set("oxidizerPct", LuaValue.valueOf(res[1]));
                    t.set("rcsPct", LuaValue.valueOf(res[2]));
                    t.set("maxPressure", LuaValue.valueOf(res[3] / 10.0));
                    t.set("activeEngines", LuaValue.valueOf(res[4]));
                    t.set("totalEngines", LuaValue.valueOf(res[5]));
                    t.set("totalThrust", LuaValue.valueOf(res[6]));
                    t.set("energyPct", LuaValue.valueOf(res[7]));
                    t.set("solarGen", LuaValue.valueOf(res[8]));
                    t.set("energyDraw", LuaValue.valueOf(res[9]));
                }
                return t;
            }
        });
    }

    private void updateInput(Globals g, MFDBlockEntity be) {
        if (g == null || be == null) return;
        LuaValue inputVal = g.get("input");
        if (!inputVal.istable()) return;
        LuaTable input = (LuaTable) inputVal;

        input.set("w", LuaValue.valueOf(MFDInputManager.isKeyDown("w")));
        input.set("s", LuaValue.valueOf(MFDInputManager.isKeyDown("s")));
        input.set("a", LuaValue.valueOf(MFDInputManager.isKeyDown("a")));
        input.set("d", LuaValue.valueOf(MFDInputManager.isKeyDown("d")));
        input.set("space", LuaValue.valueOf(MFDInputManager.isKeyDown("space")));
        input.set("shift", LuaValue.valueOf(MFDInputManager.isKeyDown("shift")));
        input.set("up", LuaValue.valueOf(MFDInputManager.isKeyDown("up")));
        input.set("down", LuaValue.valueOf(MFDInputManager.isKeyDown("down")));
        input.set("left", LuaValue.valueOf(MFDInputManager.isKeyDown("left")));
        input.set("right", LuaValue.valueOf(MFDInputManager.isKeyDown("right")));
        input.set("enter", LuaValue.valueOf(MFDInputManager.isKeyDown("enter")));
        input.set("z", LuaValue.valueOf(MFDInputManager.isKeyDown("z")));
        input.set("x", LuaValue.valueOf(MFDInputManager.isKeyDown("x")));
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        this.currentBe = blockEntity;
        ensureInitialized(canvas, blockEntity);

        if (lastError != null) {
            long now = System.currentTimeMillis();
            if (globals != null && errorRetryAfterMs > 0 && now >= errorRetryAfterMs) {
                lastError = null;
                errorRetryAfterMs = 0;
            } else {
                canvas.clear(0xFF180A0A);
                canvas.drawString("Lua Error:", 2, 4, 0xFFFF4444);
                String line1 = lastError.length() > 15 ? lastError.substring(0, 15) : lastError;
                canvas.drawString(line1, 2, 14, 0xFFFFAAAA);
                if (lastError.length() > 15) {
                    String line2 = lastError.length() > 30 ? lastError.substring(15, 30) : lastError.substring(15);
                    canvas.drawString(line2, 2, 22, 0xFFFFAAAA);
                }
                return;
            }
        }

        if (globals != null) {
            updateInput(globals, blockEntity);
            LuaValue updateFunc = globals.get("update");
            if (updateFunc.isfunction()) {
                try {
                    LuaSandbox.resetBudget(globals);
                    updateFunc.call();
                } catch (Throwable t) {
                    lastError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                    errorRetryAfterMs = System.currentTimeMillis() + 2000L;
                }
            } else {
                canvas.clear(0xFF0A1018);
                canvas.drawString("NO update()", 6, 26, 0xFFFFCC44);
            }
        }
    }

    private Path resolveAssetPath(String name) {
        if (name == null || name.trim().isEmpty()) return null;
        String clean = name.replace('\\', '/').trim();
        if (clean.startsWith("/") || clean.contains("..") || clean.indexOf('\0') >= 0) return null;
        Path existingDir = CartridgeManager.getCartridgeDirIfPresent(cartridgeId);
        if (existingDir == null) return null;
        Path assetsDir = existingDir.toAbsolutePath().normalize().resolve("assets").normalize();
        try {
            Path resolved = assetsDir.resolve(clean).normalize();
            if (!resolved.startsWith(assetsDir) || !Files.isRegularFile(resolved)) return null;
            Path realAssets = assetsDir.toRealPath();
            Path realFile = resolved.toRealPath();
            return realFile.startsWith(realAssets) ? realFile : null;
        } catch (Exception e) {
            return null;
        }
    }
}
