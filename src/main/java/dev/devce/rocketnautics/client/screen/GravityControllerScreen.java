package dev.devce.rocketnautics.client.screen;

import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity;
import dev.devce.rocketnautics.network.OrbitalMachineActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

public class GravityControllerScreen extends Screen {

    private static final int PANEL_W = 232;
    private static final int PANEL_H = 154;
    private static final int BG_COLOR = 0xEE181B22;
    private static final int BORDER_COLOR = 0xFF3A4458;
    private static final int ACCENT_GOLD = 0xFFFFC857;
    private static final int BAR_BG = 0xFF101318;
    private static final int BAR_BORDER = 0xFF2D3546;

    private final BlockPos pos;
    private int leftPos;
    private int topPos;

    public GravityControllerScreen(BlockPos pos) {
        super(Component.translatable("block.rocketnautics.gravity_controller"));
        this.pos = pos;
    }

    @Override
    protected void init() {
        leftPos = (width - PANEL_W) / 2;
        topPos = (height - PANEL_H) / 2;

        // Gravity preset buttons (row 1)
        int py = topPos + 46;
        int[][] presets = {
                {0, 0}, {16, 1}, {38, 2}, {100, 3}, {150, 4}, {200, 5}
        };
        String[] labels = {"0.0g", "0.16g", "0.38g", "1.0g", "1.5g", "2.0g"};
        int btnW = 34;
        for (int i = 0; i < presets.length; i++) {
            int centiG = presets[i][0];
            addRenderableWidget(Button.builder(Component.literal(labels[i]),
                            b -> sendAction(OrbitalMachineActionPayload.ACTION_SET_GRAVITY_CENTI, centiG))
                    .bounds(leftPos + 10 + i * (btnW + 2), py, btnW, 16).build());
        }

        // Fine gravity adjust + radius adjust (row 2)
        int r2y = topPos + 70;
        addRenderableWidget(Button.builder(Component.literal("-0.05g"), b -> adjustGravity(-5))
                .bounds(leftPos + 10, r2y, 48, 16).build());
        addRenderableWidget(Button.builder(Component.literal("+0.05g"), b -> adjustGravity(5))
                .bounds(leftPos + 62, r2y, 48, 16).build());

        addRenderableWidget(Button.builder(Component.literal("R -2"), b -> adjustRadius(-2))
                .bounds(leftPos + 124, r2y, 46, 16).build());
        addRenderableWidget(Button.builder(Component.literal("R +2"), b -> adjustRadius(2))
                .bounds(leftPos + 174, r2y, 48, 16).build());

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(leftPos + (PANEL_W - 64) / 2, topPos + PANEL_H - 24, 64, 16).build());
    }

    private GravityControllerBlockEntity getBe() {
        Level level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(pos) instanceof GravityControllerBlockEntity be) {
            return be;
        }
        return null;
    }

    private void adjustGravity(int deltaCenti) {
        GravityControllerBlockEntity be = getBe();
        if (be == null) return;
        int next = Math.clamp(Math.round(be.getTargetGravity() * 100.0f) + deltaCenti, 0, 200);
        sendAction(OrbitalMachineActionPayload.ACTION_SET_GRAVITY_CENTI, next);
    }

    private void adjustRadius(int delta) {
        GravityControllerBlockEntity be = getBe();
        if (be == null) return;
        int maxR = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.gravityControllerMaxRadius.get() : 24;
        int next = Math.clamp(be.getRadius() + delta, 4, maxR);
        sendAction(OrbitalMachineActionPayload.ACTION_SET_RADIUS, next);
    }

    private void sendAction(int action, int value) {
        PacketDistributor.sendToServer(new OrbitalMachineActionPayload(pos, action, value));
    }

    @Override
    public void tick() {
        super.tick();
        if (getBe() == null) {
            onClose();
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

        GravityControllerBlockEntity be = getBe();
        if (be != null) {
            boolean active = be.isActive();
            gui.drawString(font, active ? "FIELD ACTIVE" : "OFFLINE (LOW FE / REDSTONE)",
                    x + 10, y + 26, active ? 0xFF55FF55 : 0xFFFF6B6B, false);

            int maxR = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.gravityControllerMaxRadius.get() : 24;
            int baseCost = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.gravityControllerEnergyPerTick.get() : 60;
            int effR = be.getRadius();
            int cost = Math.max(0, Math.round(baseCost * (effR / 12.0f)));

            gui.drawString(font, String.format(Locale.ROOT, "Target: %.2fg   |   Radius: %d / %d blk",
                    be.getTargetGravity(), effR, maxR), x + 10, y + 36, 0xFF55FFFF, false);

            int energy = be.energyStorage.getEnergyStored();
            int cap = Math.max(1, be.energyStorage.getMaxEnergyStored());
            gui.drawString(font, "Energy: " + energy + " / " + cap + " FE  (" + cost + " FE/t)",
                    x + 10, y + 96, 0xFFB8C4D8, false);

            int bx = x + 10;
            int by = y + 108;
            int bw = PANEL_W - 20;
            int bh = 10;
            gui.fill(bx, by, bx + bw, by + bh, BAR_BG);
            gui.renderOutline(bx, by, bw, bh, BAR_BORDER);
            int fillW = (int) ((bw - 2) * Math.min(1.0f, Math.max(0.0f, energy / (float) cap)));
            if (fillW > 0) {
                gui.fill(bx + 1, by + 1, bx + 1 + fillW, by + bh - 1, 0xFF3FD67A);
            }
        }
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
