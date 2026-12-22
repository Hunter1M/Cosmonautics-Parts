package dev.devce.rocketnautics.client.screen;

import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.microwave.MicrowaveReceiverBlockEntity;
import dev.devce.rocketnautics.content.blocks.microwave.MicrowaveTransmitterBlockEntity;
import dev.devce.rocketnautics.content.blocks.microwave.OrbitalPowerRegistry;
import dev.devce.rocketnautics.network.OrbitalMachineActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shared control screen for Microwave Power Transmitter and Microwave Power Receiver.
 * Displays live channel connection status (connected when 2+ devices share the channel),
 * transfer rate, local/orbital energy buffers, and the chunk-loader toggle.
 */
public class MicrowavePowerScreen extends Screen {

    private static final int PANEL_W = 220;
    private static final int PANEL_H = 148;
    private static final int BG_COLOR = 0xEE181B22;
    private static final int BORDER_COLOR = 0xFF3A4458;
    private static final int ACCENT_GOLD = 0xFFFFC857;
    private static final int BAR_BG = 0xFF101318;
    private static final int BAR_BORDER = 0xFF2D3546;

    private final BlockPos pos;
    private final boolean isTransmitter;
    private int leftPos;
    private int topPos;
    private Button chunkLoaderButton;

    public MicrowavePowerScreen(BlockPos pos, boolean isTransmitter) {
        super(Component.translatable(isTransmitter
                ? "block.rocketnautics.microwave_transmitter"
                : "block.rocketnautics.microwave_receiver"));
        this.pos = pos;
        this.isTransmitter = isTransmitter;
    }

    @Override
    protected void init() {
        leftPos = (width - PANEL_W) / 2;
        topPos = (height - PANEL_H) / 2;

        addRenderableWidget(Button.builder(Component.literal("-"), b -> changeChannel(-1))
                .bounds(leftPos + 12, topPos + 46, 22, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changeChannel(1))
                .bounds(leftPos + 92, topPos + 46, 22, 18).build());

        chunkLoaderButton = addRenderableWidget(Button.builder(Component.literal("Chunk: OFF"),
                        b -> sendAction(OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER, 0))
                .bounds(leftPos + 120, topPos + 46, 88, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(leftPos + (PANEL_W - 64) / 2, topPos + PANEL_H - 24, 64, 16).build());
    }

    private void changeChannel(int delta) {
        int current = getChannel();
        int next = current + delta;
        if (next < OrbitalPowerRegistry.MIN_CHANNEL) next = OrbitalPowerRegistry.MAX_CHANNEL;
        if (next > OrbitalPowerRegistry.MAX_CHANNEL) next = OrbitalPowerRegistry.MIN_CHANNEL;
        sendAction(OrbitalMachineActionPayload.ACTION_SET_CHANNEL, next);
    }

    private void sendAction(int action, int value) {
        PacketDistributor.sendToServer(new OrbitalMachineActionPayload(pos, action, value));
    }

    private BlockEntity getBe() {
        Level level = Minecraft.getInstance().level;
        return level != null ? level.getBlockEntity(pos) : null;
    }

    private int getChannel() {
        BlockEntity be = getBe();
        if (be instanceof MicrowaveTransmitterBlockEntity tx) return tx.getChannel();
        if (be instanceof MicrowaveReceiverBlockEntity rx) return rx.getChannel();
        return 1;
    }

    @Override
    public void tick() {
        super.tick();
        BlockEntity be = getBe();
        boolean clEnabled = false;
        boolean clActive = false;
        boolean clSable = false;
        if (be instanceof MicrowaveTransmitterBlockEntity tx) {
            clEnabled = tx.isChunkLoaderEnabled();
            clActive = tx.isChunkLoaderActive();
            clSable = tx.isChunkLoaderSable();
        } else if (be instanceof MicrowaveReceiverBlockEntity rx) {
            clEnabled = rx.isChunkLoaderEnabled();
            clActive = rx.isChunkLoaderActive();
            clSable = rx.isChunkLoaderSable();
        } else {
            onClose();
            return;
        }

        if (!clEnabled) {
            chunkLoaderButton.setMessage(Component.literal("Chunk: OFF"));
        } else if (clActive) {
            chunkLoaderButton.setMessage(Component.literal(clSable ? "Chunk: Ship" : "Chunk: ON"));
        } else {
            chunkLoaderButton.setMessage(Component.literal("Chunk: WAIT"));
        }
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(gui, mouseX, mouseY, partialTick);

        int x = leftPos;
        int y = topPos;

        gui.fill(x, y, x + PANEL_W, y + PANEL_H, BG_COLOR);
        gui.renderOutline(x, y, PANEL_W, PANEL_H, BORDER_COLOR);
        gui.fill(x + 1, y + 1, x + PANEL_W - 1, y + 19, 0xFF222733);
        gui.fill(x + 1, y + 19, x + PANEL_W - 1, y + 20, ACCENT_GOLD);

        gui.drawString(font, title, x + 10, y + 6, ACCENT_GOLD, false);

        Level level = Minecraft.getInstance().level;
        BlockEntity be = getBe();
        int channel = 1;
        int txCount = 0;
        int rxCount = 0;
        int rate = 0;
        int localEnergy = 0;
        int localCap = 100000;
        long chanStored = 0L;
        boolean envOk = true;

        if (be instanceof MicrowaveTransmitterBlockEntity tx) {
            channel = tx.getChannel();
            txCount = tx.getLinkedTransmitters();
            rxCount = tx.getLinkedReceivers();
            rate = tx.getLastBeamed();
            localEnergy = tx.energyStorage.getEnergyStored();
            localCap = tx.energyStorage.getMaxEnergyStored();
            chanStored = tx.getChannelStored();
            envOk = level != null && TransitCompat.isSpace(level);
        } else if (be instanceof MicrowaveReceiverBlockEntity rx) {
            channel = rx.getChannel();
            txCount = rx.getLinkedTransmitters();
            rxCount = rx.getLinkedReceivers();
            rate = rx.getLastReceived();
            localEnergy = rx.energyStorage.getEnergyStored();
            localCap = rx.energyStorage.getMaxEnergyStored();
            chanStored = rx.getChannelStored();
            envOk = level != null && !TransitCompat.isSpace(level);
        }

        boolean connected = (txCount + rxCount) >= 2;
        boolean paired = isTransmitter ? rxCount > 0 : txCount > 0;
        int linkColor = paired ? 0xFF55FF55 : (connected ? 0xFF55FFFF : 0xFFFF6B6B);
        String linkText = connected
                ? (paired ? "CONNECTED" : "LINKED") + " (" + txCount + " TX, " + rxCount + " RX)"
                : "NO PARTNER ON CH #" + channel;
        gui.drawString(font, linkText, x + 12, y + 26, linkColor, false);

        String envText = isTransmitter
                ? (envOk ? "ORBIT OK" : "NEEDS ORBIT")
                : (envOk ? "SURFACE OK" : "NEEDS SURFACE");
        int envW = font.width(envText);
        gui.drawString(font, envText, x + PANEL_W - 10 - envW, y + 36, envOk ? 0xFF55FF55 : 0xFFFF6B6B, false);

        String rateLabel = (isTransmitter ? "Beaming: " : "Receiving: ") + rate + " FE/t";
        gui.drawString(font, rateLabel, x + 12, y + 36, rate > 0 ? 0xFF55FF55 : 0xFFFFE066, false);

        String chStr = "CH #" + channel;
        int chW = font.width(chStr);
        gui.drawString(font, chStr, x + 34 + (58 - chW) / 2, y + 51, 0xFFFFE066, false);

        // Local FE bar
        gui.drawString(font, "Local Buffer: " + localEnergy + " / " + localCap + " FE", x + 12, y + 70, 0xFFB8C4D8, false);
        drawBar(gui, x + 12, y + 81, PANEL_W - 24, 8, localEnergy, Math.max(1, localCap), 0xFF3FD67A);

        // Shared Channel FE bar
        gui.drawString(font, "Channel #" + channel + ": " + chanStored + " / " + OrbitalPowerRegistry.MAX_CHANNEL_BUFFER + " FE",
                x + 12, y + 95, 0xFFB8C4D8, false);
        drawBar(gui, x + 12, y + 106, PANEL_W - 24, 8,
                (int) Math.min(Integer.MAX_VALUE, chanStored), (int) OrbitalPowerRegistry.MAX_CHANNEL_BUFFER, 0xFF4CC9F0);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
    }

    private void drawBar(GuiGraphics gui, int bx, int by, int bw, int bh, int val, int max, int color) {
        gui.fill(bx, by, bx + bw, by + bh, BAR_BG);
        gui.renderOutline(bx, by, bw, bh, BAR_BORDER);
        int fillW = (int) ((bw - 2) * Math.min(1.0f, Math.max(0.0f, val / (float) max)));
        if (fillW > 0) {
            gui.fill(bx + 1, by + 1, bx + 1 + fillW, by + bh - 1, color);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
