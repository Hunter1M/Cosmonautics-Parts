package dev.devce.rocketnautics.client.screen;

import dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity;
import dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunMenu;
import dev.devce.rocketnautics.content.blocks.railgun.OrbitalCargoRegistry;
import dev.devce.rocketnautics.network.OrbitalMachineActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

public class CargoRailgunScreen extends AbstractContainerScreen<CargoRailgunMenu> {

    private static final int BG_COLOR = 0xEE181B22;
    private static final int BORDER_COLOR = 0xFF3A4458;
    private static final int ACCENT_GOLD = 0xFFFFC857;
    private static final int SLOT_BG = 0xFF101318;
    private static final int SLOT_BORDER = 0xFF2D3546;

    private Button modeButton;
    private Button launchButton;
    private Button chunkLoaderButton;

    public CargoRailgunScreen(CargoRailgunMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = 214;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        addRenderableWidget(Button.builder(Component.literal("-"), b -> changeChannel(-1))
                .bounds(x + 8, y + 36, 18, 16).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changeChannel(1))
                .bounds(x + 62, y + 36, 18, 16).build());

        modeButton = addRenderableWidget(Button.builder(Component.literal("SEND"), b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_MODE, 0))
                .bounds(x + 86, y + 36, 82, 16).build());

        chunkLoaderButton = addRenderableWidget(Button.builder(Component.literal("Chunk: OFF"), b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER, 0))
                .bounds(x + 8, y + 56, 98, 16).build());

        launchButton = addRenderableWidget(Button.builder(Component.literal("Launch"), b -> sendAction(OrbitalMachineActionPayload.ACTION_LAUNCH_NOW, 0))
                .bounds(x + 110, y + 56, 58, 16).build());
    }

    private void changeChannel(int delta) {
        CargoRailgunBlockEntity be = menu.getBlockEntity();
        if (be == null) return;
        int next = be.getChannel() + delta;
        if (next < OrbitalCargoRegistry.MIN_CHANNEL) next = OrbitalCargoRegistry.MAX_CHANNEL;
        if (next > OrbitalCargoRegistry.MAX_CHANNEL) next = OrbitalCargoRegistry.MIN_CHANNEL;
        sendAction(OrbitalMachineActionPayload.ACTION_SET_CHANNEL, next);
    }

    private void sendAction(int action, int value) {
        PacketDistributor.sendToServer(new OrbitalMachineActionPayload(menu.getBlockPos(), action, value));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        CargoRailgunBlockEntity be = menu.getBlockEntity();
        if (be == null) return;
        modeButton.setMessage(Component.literal(be.isSendMode() ? "Mode: SEND" : "Mode: RECV"));
        launchButton.active = be.isSendMode();
        String clLabel;
        if (!be.isChunkLoaderEnabled()) {
            clLabel = "Chunk: OFF";
        } else if (be.isChunkLoaderActive()) {
            clLabel = be.isChunkLoaderSable() ? "Chunk: ON (Ship)" : "Chunk: ON";
        } else {
            clLabel = "Chunk: WAIT FE";
        }
        chunkLoaderButton.setMessage(Component.literal(clLabel));
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        // Main panel
        gui.fill(x, y, x + imageWidth, y + imageHeight, BG_COLOR);
        gui.renderOutline(x, y, imageWidth, imageHeight, BORDER_COLOR);
        gui.fill(x + 1, y + 1, x + imageWidth - 1, y + 18, 0xFF222733);
        gui.fill(x + 1, y + 18, x + imageWidth - 1, y + 19, ACCENT_GOLD);

        // Buffer slots (1x9)
        drawSlotGrid(gui, x + CargoRailgunMenu.SLOT_START_X - 1, y + CargoRailgunMenu.BUFFER_Y - 1, 9, 1);
        // Player inventory (3x9)
        drawSlotGrid(gui, x + CargoRailgunMenu.SLOT_START_X - 1, y + CargoRailgunMenu.PLAYER_INV_Y - 1, 9, 3);
        // Hotbar (1x9)
        drawSlotGrid(gui, x + CargoRailgunMenu.SLOT_START_X - 1, y + CargoRailgunMenu.HOTBAR_Y - 1, 9, 1);

        CargoRailgunBlockEntity be = menu.getBlockEntity();
        if (be != null) {
            // Energy bar
            int barX = x + 8;
            int barY = y + 77;
            int barW = 160;
            int barH = 8;
            gui.fill(barX, barY, barX + barW, barY + barH, SLOT_BG);
            gui.renderOutline(barX, barY, barW, barH, SLOT_BORDER);
            int energy = be.energyStorage.getEnergyStored();
            int maxEnergy = Math.max(1, be.energyStorage.getMaxEnergyStored());
            int fillW = (int) ((barW - 2) * (energy / (float) maxEnergy));
            if (fillW > 0) {
                gui.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, 0xFF3FD67A);
            }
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

        CargoRailgunBlockEntity be = menu.getBlockEntity();
        if (be == null) return;

        // Connected status line
        boolean connected = be.isChannelConnected();
        boolean paired = be.hasMatchingPartner();
        int linkColor = paired ? 0xFF55FF55 : (connected ? 0xFF55FFFF : 0xFFFF6B6B);
        String linkText = connected
                ? (paired ? "CONNECTED" : "LINKED") + " (" + be.getLinkedSenders() + " TX / " + be.getLinkedReceivers() + " RX)"
                : "NO PARTNER ON CH #" + be.getChannel();
        gui.drawString(font, linkText, 8, 23, linkColor, false);

        // Channel number centered between - and +
        String chStr = "CH #" + be.getChannel();
        int chW = font.width(chStr);
        gui.drawString(font, chStr, 26 + (36 - chW) / 2, 40, 0xFFFFE066, false);

        // Buffer & queue header
        String bufLabel = "Buffer  |  Queue: " + be.getCachedChannelQueue() + "/" + OrbitalCargoRegistry.MAX_QUEUE_PER_CHANNEL;
        gui.drawString(font, bufLabel, 8, 88, 0xFFB8C4D8, false);

        gui.drawString(font, playerInventoryTitle, 8, CargoRailgunMenu.PLAYER_INV_Y - 11, 0xFF9EA8BC, false);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        renderTooltip(gui, mouseX, mouseY);

        CargoRailgunBlockEntity be = menu.getBlockEntity();
        if (be != null && isHovering(8, 77, 160, 8, mouseX, mouseY)) {
            gui.renderTooltip(font, Component.literal(
                    be.energyStorage.getEnergyStored() + " / " + be.energyStorage.getMaxEnergyStored() + " FE"), mouseX, mouseY);
        }
    }
}
