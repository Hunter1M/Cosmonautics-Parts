package dev.devce.rocketnautics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.util.List;

/**
 * High-Performance Cyberpunk/Sci-Fi Debug & FPS Monitor Widget.
 * Optimized to run with ZERO GC allocations during frame rendering.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public class FpsMonitorOverlay {
    public static boolean enabled = false;

    private static final int MAX_SAMPLES = 60;
    private static final float[] fpsRing = new float[MAX_SAMPLES];
    private static int fpsRingHead = 0;
    private static int fpsRingCount = 0;

    private static long lastGcCount = -1;
    private static long lastGcTime = -1;
    private static long lastGcSampleMs = -1;
    private static boolean wasEnabled = false;
    private static float gcRate = 0.0f;

    private static long lastFrameTimeNano = System.nanoTime();
    private static float lastFrameMs = 16.6f;

    // Cached strings to avoid string allocations during render
    private static String cachedFpsStr = "0";
    private static String cachedFrameTimeStr = "16.6 ms";
    private static String cachedRamStr = "0MB / 0MB (0%)";
    private static String cachedGcStr = "0.0%";
    private static String cachedPosStr = "Pos: X:0 Y:0 Z:0";
    private static String cachedAltStr = "0m";
    private static String cachedDimStr = "overworld";
    private static String cachedChunkStr = "0";
    private static String cachedEntitiesStr = "0";
    private static String cachedParticlesStr = "0";

    private static int updateTicker = 0;
    private static final List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
    private static final MemoryMXBean memBean = ManagementFactory.getMemoryMXBean();

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!enabled) {
            wasEnabled = false;
            return;
        }
        if (!wasEnabled) {
            wasEnabled = true;
            lastGcCount = -1;
            lastGcTime = -1;
            lastGcSampleMs = -1;
            lastFrameTimeNano = System.nanoTime();
            fpsRingHead = 0;
            fpsRingCount = 0;
            updateTicker = 0;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        // Sample FPS every tick
        int currentFps = mc.getFps();
        fpsRing[fpsRingHead] = (float) currentFps;
        fpsRingHead = (fpsRingHead + 1) % MAX_SAMPLES;
        if (fpsRingCount < MAX_SAMPLES) fpsRingCount++;

        // Throttle heavier stats calculation (GC, RAM, Strings) to every 5 ticks (4 times per second)
        updateTicker++;
        if (updateTicker % 5 != 0) return;

        // 1. GC Stats
        long totalGcCount = 0;
        long totalGcTime = 0;
        for (int i = 0; i < gcBeans.size(); i++) {
            GarbageCollectorMXBean gc = gcBeans.get(i);
            long count = gc.getCollectionCount();
            long time = gc.getCollectionTime();
            if (count > 0) totalGcCount += count;
            if (time > 0) totalGcTime += time;
        }

        long nowMs = System.currentTimeMillis();
        if (lastGcCount != -1 && lastGcSampleMs > 0) {
            long timeDiff = Math.max(0L, totalGcTime - lastGcTime);
            long elapsed = Math.max(1L, nowMs - lastGcSampleMs);
            gcRate = Mth.clamp((timeDiff / (float) elapsed) * 100.0f, 0.0f, 100.0f);
        }
        lastGcCount = totalGcCount;
        lastGcTime = totalGcTime;
        lastGcSampleMs = nowMs;
        cachedGcStr = (int) gcRate + "." + (int) ((gcRate * 10) % 10) + "%";

        // 2. RAM Stats
        MemoryUsage heap = memBean.getHeapMemoryUsage();
        long usedMb = heap.getUsed() >> 20;
        long maxMb = heap.getMax() >> 20;
        int memPercent = maxMb > 0 ? (int) ((usedMb * 100) / maxMb) : 0;
        cachedRamStr = usedMb + "MB / " + maxMb + "MB (" + memPercent + "%)";

        // 3. Simple text string caches
        cachedFpsStr = Integer.toString(currentFps);
        cachedFrameTimeStr = (int) lastFrameMs + "." + (int) ((lastFrameMs * 10) % 10) + " ms";

        Vec3 p = mc.player.position();
        cachedPosStr = "Pos: X:" + (int) p.x + " Y:" + (int) p.y + " Z:" + (int) p.z;

        double camY = mc.gameRenderer.getMainCamera().getPosition().y;
        cachedAltStr = (int) camY + "m";
        cachedDimStr = mc.level.dimension().location().getPath();

        cachedChunkStr = mc.level.getChunkSource().gatherStats();
        cachedEntitiesStr = mc.levelRenderer.getEntityStatistics();
        cachedParticlesStr = mc.particleEngine.countParticles();
    }

    private static final net.minecraft.resources.ResourceLocation TARGET_LAYER =
            net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiLayerEvent.Post event) {
        if (!enabled || !TARGET_LAYER.equals(event.getName())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;

        // Calculate frame time
        long now = System.nanoTime();
        lastFrameMs = (now - lastFrameTimeNano) / 1_000_000.0f;
        lastFrameTimeNano = now;

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;

        int width = 230;
        int x = 10;
        int y = 10;

        int baseHeight = 185;

        // Render Panel Backdrop
        g.fill(x, y, x + width, y + baseHeight, 0xDD0B0F19);
        g.fill(x, y, x + width, y + 2, 0xFF00E5FF);          // Neon Cyan Top
        g.fill(x, y + baseHeight - 1, x + width, y + baseHeight, 0x4400E5FF);
        g.fill(x, y, x + 1, y + baseHeight, 0x4400E5FF);
        g.fill(x + width - 1, y, x + width, y + baseHeight, 0x4400E5FF);

        int curY = y + 6;

        // Header
        g.drawString(font, "COSMONAUTICS MONITOR", x + 10, curY, 0xFF00E5FF, false);
        curY += 14;

        g.fill(x + 6, curY, x + width - 6, curY + 1, 0x33FFFFFF);
        curY += 6;

        // --- PERFORMANCE SECTION ---
        int currentFps = mc.getFps();
        int fpsColor = currentFps >= 60 ? 0xFF00FF66 : (currentFps >= 30 ? 0xFFFFCC00 : 0xFFFF3344);
        g.drawString(font, "FPS: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedFpsStr, x + 35, curY, fpsColor, true);

        g.drawString(font, "FrameTime: ", x + 90, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedFrameTimeStr, x + 155, curY, 0xFF00E5FF, false);
        curY += 12;

        // Mini FPS Graph
        renderMiniGraph(g, x + 8, curY, width - 16, 25, 0, 144, 0xFF00E5FF);
        curY += 29;

        // RAM Heap
        g.drawString(font, "RAM Heap: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedRamStr, x + 65, curY, 0xFF00FF66, false);
        curY += 12;

        // GC & Stats
        g.drawString(font, "GC Rate: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedGcStr, x + 60, curY, gcRate > 15.0f ? 0xFFFF3344 : 0xFF88FF88, false);

        g.drawString(font, "Chunks: ", x + 115, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedChunkStr, x + 160, curY, 0xFFDDDDDD, false);
        curY += 12;

        g.drawString(font, "Entities: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedEntitiesStr, x + 60, curY, 0xFFDDDDDD, false);

        g.drawString(font, "Particles: ", x + 125, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedParticlesStr, x + 180, curY, 0xFF00FFCC, false);
        curY += 14;

        g.fill(x + 6, curY, x + width - 6, curY + 1, 0x33FFFFFF);
        curY += 6;

        // --- WORLD TELEMETRY ---
        g.drawString(font, "WORLD TELEMETRY", x + 10, curY, 0xFFFFCC00, false);
        curY += 12;

        g.drawString(font, "Dimension: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedDimStr, x + 70, curY, 0xFF00FFCC, false);
        curY += 12;

        g.drawString(font, cachedPosStr, x + 8, curY, 0xFFCCCCCC, false);
        curY += 12;

        g.drawString(font, "Altitude: ", x + 8, curY, 0xFFAAAAAA, false);
        g.drawString(font, cachedAltStr, x + 85, curY, 0xFF00E5FF, false);
        curY += 14;
    }

    private static void renderMiniGraph(GuiGraphics g, int x, int y, int w, int h, float minVal, float maxVal, int lineColor) {
        g.fill(x, y, x + w, y + h, 0xFF10141D);

        if (fpsRingCount < 2) return;

        // Draw graph directly using ring buffer indices
        int denom = Math.max(1, fpsRingCount - 1);
        for (int i = 0; i < fpsRingCount - 1; i++) {
            int idx1 = (fpsRingHead - fpsRingCount + i + MAX_SAMPLES) % MAX_SAMPLES;
            int idx2 = (fpsRingHead - fpsRingCount + i + 1 + MAX_SAMPLES) % MAX_SAMPLES;

            float v1 = Mth.clamp(fpsRing[idx1], minVal, maxVal);
            float v2 = Mth.clamp(fpsRing[idx2], minVal, maxVal);

            int x1 = x + (i * w) / denom;
            int x2 = x + ((i + 1) * w) / denom;

            int y1 = y + h - (int) (((v1 - minVal) / (maxVal - minVal)) * h);
            int y2 = y + h - (int) (((v2 - minVal) / (maxVal - minVal)) * h);

            y1 = Mth.clamp(y1, y, y + h);
            y2 = Mth.clamp(y2, y, y + h);

            g.fill(x1, Math.min(y1, y2), x2 + 1, Math.max(y1, y2) + 1, lineColor);
        }
    }
}
