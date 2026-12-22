package dev.devce.rocketnautics.client.screen;

import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity;
import dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillMenu;
import dev.devce.rocketnautics.network.OrbitalMachineActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

public class OrbitalLaserDrillScreen extends AbstractContainerScreen<OrbitalLaserDrillMenu> {

    private static final int BG_COLOR = 0xEE181B22;
    private static final int BORDER_COLOR = 0xFF3A4458;
    private static final int ACCENT_GOLD = 0xFFFFC857;
    private static final int SLOT_BG = 0xFF101318;
    private static final int SLOT_BORDER = 0xFF2D3546;

    private Button powerButton;
    private Button filterButton;
    private Button chunkLoaderButton;

    public OrbitalLaserDrillScreen(OrbitalLaserDrillMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = 218;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        powerButton = addRenderableWidget(Button.builder(Component.literal("ONLINE"), b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_ENABLED))
                .bounds(x + 8, y + 40, 76, 16).build());
        filterButton = addRenderableWidget(Button.builder(Component.literal("Pure Ores"), b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_MODE))
                .bounds(x + 88, y + 40, 80, 16).build());
        chunkLoaderButton = addRenderableWidget(Button.builder(Component.literal("Chunk Loader: OFF"), b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER))
                .bounds(x + 8, y + 60, 160, 16).build());
    }

    private void sendAction(int action) {
        PacketDistributor.sendToServer(new OrbitalMachineActionPayload(menu.getBlockPos(), action, 0));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        OrbitalLaserDrillBlockEntity be = menu.getBlockEntity();
        if (be == null) return;
        powerButton.setMessage(Component.literal(be.isEnabled() ? "Power: ON" : "Power: OFF"));
        filterButton.setMessage(Component.literal(be.isVoidStone() ? "Filter: Ores" : "Filter: All"));
        String clLabel;
        if (!be.isChunkLoaderEnabled()) {
            clLabel = "Chunk Loader: OFF";
        } else if (be.isChunkLoaderActive()) {
            clLabel = be.isChunkLoaderSable() ? "Chunk Loader: ON (Sable Ship)" : "Chunk Loader: ON (Chunk)";
        } else {
            clLabel = "Chunk Loader: WAIT FE";
        }
        chunkLoaderButton.setMessage(Component.literal(clLabel));
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        gui.fill(x, y, x + imageWidth, y + imageHeight, BG_COLOR);
        gui.renderOutline(x, y, imageWidth, imageHeight, BORDER_COLOR);
        gui.fill(x + 1, y + 1, x + imageWidth - 1, y + 18, 0xFF222733);
        gui.fill(x + 1, y + 18, x + imageWidth - 1, y + 19, ACCENT_GOLD);

        drawSlotGrid(gui, x + OrbitalLaserDrillMenu.SLOT_START_X - 1, y + OrbitalLaserDrillMenu.OUTPUT_Y - 1, 9, 1);
        drawSlotGrid(gui, x + OrbitalLaserDrillMenu.SLOT_START_X - 1, y + OrbitalLaserDrillMenu.PLAYER_INV_Y - 1, 9, 3);
        drawSlotGrid(gui, x + OrbitalLaserDrillMenu.SLOT_START_X - 1, y + OrbitalLaserDrillMenu.HOTBAR_Y - 1, 9, 1);

        OrbitalLaserDrillBlockEntity be = menu.getBlockEntity();
        if (be != null) {
            // Energy bar
            drawBar(gui, x + 8, y + 80, 100, 8,
                    be.energyStorage.getEnergyStored(), Math.max(1, be.energyStorage.getMaxEnergyStored()), 0xFF3FD67A);
            // Progress bar
            int maxTicks = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.orbitalLaserTicksPerOperation.get() : 80;
            drawBar(gui, x + 112, y + 80, 56, 8,
                    be.getProgress(), Math.max(1, maxTicks), 0xFF4CC9F0);
        }
    }

    private void drawBar(GuiGraphics gui, int bx, int by, int bw, int bh, int val, int max, int fillColor) {
        gui.fill(bx, by, bx + bw, by + bh, SLOT_BG);
        gui.renderOutline(bx, by, bw, bh, SLOT_BORDER);
        int fillW = (int) ((bw - 2) * Math.min(1.0f, Math.max(0.0f, val / (float) max)));
        if (fillW > 0) {
            gui.fill(bx + 1, by + 1, bx + 1 + fillW, by + bh - 1, fillColor);
        }
    }

    private void drawSlotGrid(GuiGraphics gui, int startX, int startY, int cols, int rows) {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int sx = startX + c * 18;
                int sy = startY + r * 18;
                gui.fill(sx, sy, sx + 18, sy + 18, SLOT_BG);
                gui.renderOutline(sx, sy, 18, 18, SLOT_BORDER);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        gui.drawString(font, title, 8, 6, ACCENT_GOLD, false);

        OrbitalLaserDrillBlockEntity be = menu.getBlockEntity();
        if (be == null) return;

        String status = be.getStatusText();
        int statusColor = be.isDrilling() ? 0xFF55FF55
                : ("STANDBY".equals(status) || "REDSTONE PAUSED".equals(status) ? 0xFFFFE066 : 0xFFFF6B6B);
        gui.drawString(font, status + "  |  " + be.getPlanetDisplayName(), 8, 22, statusColor, false);

        String last = be.getLastOreName().isEmpty()
                ? "Mined: " + be.getTotalMined()
                : "Last: " + be.getLastOreName() + " (" + be.getTotalMined() + ")";
        if (font.width(last) > 160) {
            last = font.plainSubstrByWidth(last, 154) + "...";
        }
        gui.drawString(font, last, 8, 31, 0xFFB8C4D8, false);

        gui.drawString(font, "Output Buffer (Extract Only)", 8, 92, 0xFFB8C4D8, false);
        gui.drawString(font, playerInventoryTitle, 8, OrbitalLaserDrillMenu.PLAYER_INV_Y - 11, 0xFF9EA8BC, false);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        renderTooltip(gui, mouseX, mouseY);

        OrbitalLaserDrillBlockEntity be = menu.getBlockEntity();
        if (be != null) {
            if (isHovering(8, 80, 100, 8, mouseX, mouseY)) {
                gui.renderTooltip(font, Component.literal(
                        be.energyStorage.getEnergyStored() + " / " + be.energyStorage.getMaxEnergyStored() + " FE"), mouseX, mouseY);
            } else if (isHovering(112, 80, 56, 8, mouseX, mouseY)) {
                int maxTicks = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.orbitalLaserTicksPerOperation.get() : 80;
                int pct = Math.min(100, (be.getProgress() * 100) / Math.max(1, maxTicks));
                gui.renderTooltip(font, Component.literal("Cycle Progress: " + pct + "%"), mouseX, mouseY);
            }
        }
    }
}
