package dev.devce.rocketnautics.content.blocks.mfd.cartridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

public class CartridgeManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, CachedMeta> METADATA_CACHE = new ConcurrentHashMap<>();
    private static final long CACHE_CHECK_INTERVAL_MS = 2000L;

    private record CachedMeta(long lastCheckedMs, long lastModifiedMs, CartridgeMetadata meta) {}

    public static class CartridgeMetadata {
        public String title = "";
        public String author = "";
        public String version = "1.0.0";
        public String description = "";

        public CartridgeMetadata() {}

        public CartridgeMetadata(String title, String author, String version, String description) {
            this.title = title;
            this.author = author;
            this.version = version;
            this.description = description;
        }
    }

    private static String sanitizeId(String id) {
        if (id == null || id.trim().isEmpty()) {
            return "default";
        }
        return id.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    /**
     * Read-only lookup for an existing cartridge directory. Never creates directories or files on disk.
     */
    public static Path getCartridgeDirIfPresent(String id) {
        return resolveExistingCartridgeDir(id);
    }

    private static Path resolveExistingCartridgeDir(String id) {
        String cleanId = sanitizeId(id);
        Path gameDirCartridge = FMLPaths.GAMEDIR.get().resolve("cartridges").resolve(cleanId);
        if (Files.exists(gameDirCartridge.resolve("main.lua")) || Files.exists(gameDirCartridge.resolve("metadata.json"))) {
            return gameDirCartridge;
        }
        try {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                Path worldCartridge = server.getWorldPath(LevelResource.ROOT).resolve("cartridges").resolve(cleanId);
                if (Files.exists(worldCartridge.resolve("main.lua")) || Files.exists(worldCartridge.resolve("metadata.json"))) {
                    return worldCartridge;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Read-only metadata lookup suitable for client tooltips. Never creates directories or files.
     */
    public static CartridgeMetadata getMetadataIfPresent(String id) {
        String cleanId = sanitizeId(id);
        long now = System.currentTimeMillis();
        CachedMeta cached = METADATA_CACHE.get(cleanId);
        if (cached != null && now - cached.lastCheckedMs < CACHE_CHECK_INTERVAL_MS) {
            return cached.meta;
        }

        Path dir = resolveExistingCartridgeDir(cleanId);
        if (dir == null) {
            CartridgeMetadata fallback = new CartridgeMetadata(id, "Anonymous", "1.0.0", "");
            METADATA_CACHE.put(cleanId, new CachedMeta(now, -1L, fallback));
            return fallback;
        }

        Path metaFile = dir.resolve("metadata.json");
        if (Files.exists(metaFile)) {
            try {
                long mtime = Files.getLastModifiedTime(metaFile).toMillis();
                if (cached != null && cached.lastModifiedMs == mtime) {
                    METADATA_CACHE.put(cleanId, new CachedMeta(now, mtime, cached.meta));
                    return cached.meta;
                }
                try (Reader reader = Files.newBufferedReader(metaFile)) {
                    CartridgeMetadata meta = GSON.fromJson(reader, CartridgeMetadata.class);
                    if (meta != null) {
                        METADATA_CACHE.put(cleanId, new CachedMeta(now, mtime, meta));
                        return meta;
                    }
                }
            } catch (Exception e) {
                RocketNautics.LOGGER.warn("[CartridgeManager] Failed to read metadata for '{}': {}", cleanId, e.getMessage());
            }
        }

        CartridgeMetadata fallback = new CartridgeMetadata(id, "Anonymous", "1.0.0", "");
        METADATA_CACHE.put(cleanId, new CachedMeta(now, -1L, fallback));
        return fallback;
    }

    public static CartridgeMetadata getMetadata(String id) {
        return getMetadataIfPresent(id);
    }

    public static boolean saveMetadata(String id, CartridgeMetadata meta) {
        String cleanId = sanitizeId(id);
        Path metaFile = getCartridgeDir(cleanId).resolve("metadata.json");
        Path tmpFile = metaFile.resolveSibling("metadata.json.tmp");
        try {
            Files.createDirectories(metaFile.getParent());
            try (Writer writer = Files.newBufferedWriter(tmpFile)) {
                GSON.toJson(meta, writer);
            }
            try {
                Files.move(tmpFile, metaFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmpFile, metaFile, StandardCopyOption.REPLACE_EXISTING);
            }
            long mtime = Files.exists(metaFile) ? Files.getLastModifiedTime(metaFile).toMillis() : -1L;
            METADATA_CACHE.put(cleanId, new CachedMeta(System.currentTimeMillis(), mtime, meta));
            return true;
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tmpFile);
            } catch (IOException ignored) {}
            RocketNautics.LOGGER.error("[CartridgeManager] Failed to save metadata for '{}'", cleanId, e);
            return false;
        }
    }

    public static Path getCartridgesDir() {
        Path dir = FMLPaths.GAMEDIR.get().resolve("cartridges");
        if (!Files.exists(dir)) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                RocketNautics.LOGGER.warn("[CartridgeManager] Failed to create cartridges dir: {}", e.getMessage());
            }
        }
        return dir;
    }

    public static Path getCartridgeDir(String id) {
        String cleanId = sanitizeId(id);

        Path gameDirCartridge = FMLPaths.GAMEDIR.get().resolve("cartridges").resolve(cleanId);
        if (Files.exists(gameDirCartridge.resolve("main.lua"))) {
            return gameDirCartridge;
        }

        try {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                Path worldCartridge = server.getWorldPath(LevelResource.ROOT).resolve("cartridges").resolve(cleanId);
                if (Files.exists(worldCartridge.resolve("main.lua"))) {
                    return worldCartridge;
                }
            }
        } catch (Throwable ignored) {}

        if (!Files.exists(gameDirCartridge)) {
            try {
                Files.createDirectories(gameDirCartridge.resolve("assets"));
                Path mainLua = gameDirCartridge.resolve("main.lua");
                if (!Files.exists(mainLua)) {
                    Files.writeString(mainLua, """
                            function init()
                                x = 32
                                y = 32
                            end

                            function update()
                                clear(0x0C1018)
                                setPixel(32, 32, 0x00FFCC)
                            end
                            """);
                }
            } catch (IOException e) {
                RocketNautics.LOGGER.error("[CartridgeManager] Failed to initialize cartridge '{}'", cleanId, e);
            }
        }
        return gameDirCartridge;
    }

    public static List<String> listCartridges() {
        Set<String> names = new LinkedHashSet<>();
        listDirsInto(FMLPaths.GAMEDIR.get().resolve("cartridges"), names);
        try {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                listDirsInto(server.getWorldPath(LevelResource.ROOT).resolve("cartridges"), names);
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>(names);
    }

    private static void listDirsInto(Path base, Set<String> out) {
        if (base != null && Files.exists(base) && Files.isDirectory(base)) {
            try (Stream<Path> stream = Files.list(base)) {
                stream.filter(Files::isDirectory)
                        .map(p -> p.getFileName().toString())
                        .forEach(out::add);
            } catch (IOException e) {
                RocketNautics.LOGGER.warn("[CartridgeManager] Failed to list cartridges in '{}': {}", base, e.getMessage());
            }
        }
    }
}
