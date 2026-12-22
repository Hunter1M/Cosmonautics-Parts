package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.function.Consumer;

/**
 * Modern, clean Sodium-style configuration interface for Cosmonautics.
 */
@EventBusSubscriber(modid = RocketNautics.MODID, value = Dist.CLIENT)
public class RocketSettingsScreen extends Screen {

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (screen instanceof PauseScreen) {
            int targetX = screen.width / 2 + 104;
            int targetY = screen.height / 4 + 48;

            for (var child : event.getListenersList()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                    // Match the right-column button in the 3rd row (Report Bugs / Feedback row)
                    if (widget.getX() > screen.width / 2 && widget.getY() >= screen.height / 4 + 35 && widget.getY() <= screen.height / 4 + 75) {
                        targetX = widget.getX() + widget.getWidth() + 4;
                        targetY = widget.getY();
                        break;
                    }
                }
            }
            targetX = Math.clamp(targetX, 4, Math.max(4, screen.width - 24));
            targetY = Math.clamp(targetY, 4, Math.max(4, screen.height - 24));
            event.addListener(new QuickConfigButton(targetX, targetY, screen));
        } else if (screen instanceof OptionsScreen) {
            int targetX = screen.width / 2 + 158;
            int targetY = screen.height / 6 + 48 - 6;

            for (var child : event.getListenersList()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                    if (widget.getX() > screen.width / 2 && widget.getY() >= screen.height / 6 + 30 && widget.getY() <= screen.height / 6 + 60) {
                        targetX = widget.getX() + widget.getWidth() + 4;
                        targetY = widget.getY();
                        break;
                    }
                }
            }
            targetX = Math.clamp(targetX, 4, Math.max(4, screen.width - 24));
            targetY = Math.clamp(targetY, 4, Math.max(4, screen.height - 24));
            event.addListener(new QuickConfigButton(targetX, targetY, screen));
        }
    }

    public static class QuickConfigButton extends Button {
        private net.minecraft.world.item.ItemStack iconStack;

        public QuickConfigButton(int x, int y, Screen parent) {
            super(x, y, 20, 20, Component.empty(),
                b -> Minecraft.getInstance().setScreen(new RocketSettingsScreen(parent)),
                DEFAULT_NARRATION);
            this.setTooltip(Tooltip.create(Component.literal("Cosmonautics: Parts & Astra Transit Settings")));
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();

            int bg = hovered ? 0xFF242E3B : 0xFF141A24;
            int border = hovered ? 0xFF38BDF8 : 0xFF28313E;

            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);
            graphics.renderOutline(this.getX(), this.getY(), this.width, this.height, border);

            if (iconStack == null) {
                iconStack = new net.minecraft.world.item.ItemStack(
                    dev.devce.rocketnautics.registry.RocketBlocks.ROCKET_THRUSTER.asItem()
                );
            }
            graphics.renderFakeItem(iconStack, this.getX() + 2, this.getY() + 2);
        }
    }

    public enum Tab {
        VISUALS("Visuals", "Engine plume & debug HUD visuals"),
        CAMERA("Camera", "Camera shake & view effects"),
        PHYSICS("Physics", "Engine thrust, fuel & server logic");

        private final String title;
        private final String desc;

        Tab(String title, String desc) {
            this.title = title;
            this.desc = desc;
        }
    }

    private final Screen lastScreen;
    private Tab activeTab = Tab.VISUALS;

    // Theme Colors
    private static final int BG_COLOR = 0xFF0F141C;
    private static final int SIDEBAR_BG = 0xFF141A24;
    private static final int HEADER_BG = 0xFF0B0F15;
    private static final int BORDER_COLOR = 0xFF222B38;
    private static final int ACCENT_BLUE = 0xFF38BDF8;
    private static final int ACCENT_GREEN = 0xFF10B981;
    private static final int CARD_BG = 0xFF18202C;
    private static final int CARD_HOVER = 0xFF222D3E;
    private static final int TEXT_PRIMARY = 0xFFF1F5F9;
    private static final int TEXT_SECONDARY = 0xFF94A3B8;

    public RocketSettingsScreen(Screen lastScreen) {
        super(Component.literal("Cosmonautics: Parts & Astra Transit Settings"));
        this.lastScreen = lastScreen;
    }

    @Override
    protected void init() {
        this.clearWidgets();

        int sidebarWidth = Math.min(135, Math.max(96, this.width / 3));

        // Add Sidebar Tab Buttons
        int tabY = 48;
        int tabHeight = 28;
        for (Tab tab : Tab.values()) {
            boolean isSelected = (tab == activeTab);
            this.addRenderableWidget(new SidebarButton(8, tabY, sidebarWidth - 16, tabHeight, tab, isSelected, b -> {
                if (activeTab != tab) {
                    activeTab = tab;
                    this.init(this.minecraft, this.width, this.height);
                }
            }));
            tabY += 32;
        }

        // Content Area Layout
        int contentX = sidebarWidth + 16;
        int contentY = 46;
        int contentWidth = Math.max(120, Math.min(this.width - contentX - 16, 460));

        switch (activeTab) {
            case VISUALS -> initVisualsTab(contentX, contentY, contentWidth);
            case CAMERA -> initCameraTab(contentX, contentY, contentWidth);
            case PHYSICS -> initPhysicsTab(contentX, contentY, contentWidth);
        }

        // Bottom Action Buttons
        int bottomY = this.height - 34;
        int doneX = Math.clamp(this.width - 110, sidebarWidth + 104, Math.max(sidebarWidth + 104, this.width - 96));
        int resetX = Math.max(sidebarWidth + 8, doneX - 100);
        this.addRenderableWidget(new ModernButton(doneX, bottomY, 90, 24,
            Component.literal("Done"),
            b -> {
                saveAllConfigs();
                this.minecraft.setScreen(this.lastScreen);
            },
            ACCENT_BLUE));

        this.addRenderableWidget(new ModernButton(resetX, bottomY, 90, 24,
            Component.literal("Reset Tab"),
            b -> {
                resetTabDefaults();
                this.init(this.minecraft, this.width, this.height);
            },
            0xFFEF4444));

        this.addRenderableWidget(new ModernButton(10, bottomY, 115, 24,
            Component.literal("Create Menu"),
            b -> {
                saveAllConfigs();
                net.createmod.catnip.gui.ScreenOpener.open(
                    new net.createmod.catnip.config.ui.BaseConfigScreen(this, RocketNautics.MODID)
                );
            },
            0xFF818CF8));
    }

    private void initVisualsTab(int x, int y, int width) {
        SettingList list = new SettingList(x, y, width);

        list.addToggle(
            "Engine Plume Merging",
            "Clusters adjacent rocket thruster exhaust plumes into unified realistic fiery streams.",
            RocketConfig.CLIENT.enablePlumeMerging.get(),
            val -> RocketConfig.CLIENT.enablePlumeMerging.set(val)
        );

        list.addToggle(
            "Debug Flight Overlay",
            "Displays altitude, velocity, and ship telemetry HUD on screen.",
            RocketConfig.CLIENT.showDebugOverlay.get(),
            val -> RocketConfig.CLIENT.showDebugOverlay.set(val)
        );
    }

    private void initCameraTab(int x, int y, int width) {
        SettingList list = new SettingList(x, y, width);

        list.addSlider(
            "Camera Shake Intensity",
            "Controls the strength of camera vibration near active rocket thrusters and atmospheric re-entry.",
            RocketConfig.CLIENT.shakeIntensity.get(),
            0.0, 5.0, 0.05, "",
            val -> RocketConfig.CLIENT.shakeIntensity.set(val)
        );

        list.addSlider(
            "Camera Shake Radius",
            "Distance in blocks from engines where vibration is felt.",
            RocketConfig.CLIENT.shakeRadius.get(),
            1.0, 64.0, 1.0, "m",
            val -> RocketConfig.CLIENT.shakeRadius.set(val)
        );
    }

    private void initPhysicsTab(int x, int y, int width) {
        SettingList list = new SettingList(x, y, width);

        boolean isLocal = this.minecraft.getSingleplayerServer() != null;
        if (!isLocal) {
            list.addNotice("Server Settings are managed by the remote host.");
            return;
        }

        list.addSlider(
            "Max Engine Fuel Flow",
            "Maximum fuel consumption per engine in mB/tick.",
            RocketConfig.SERVER.maxFuelConsumption.get().doubleValue(),
            1, 1000, 5.0, " mB/t",
            val -> RocketConfig.SERVER.maxFuelConsumption.set(val.intValue())
        );

        list.addSlider(
            "Ignition Fuel Flow",
            "Flow threshold for full rocket engine ignition in mB/tick.",
            RocketConfig.SERVER.ignitionFlow.get().doubleValue(),
            1, 100, 1.0, " mB/t",
            val -> RocketConfig.SERVER.ignitionFlow.set(val.intValue())
        );

        list.addSlider(
            "Jetpack Acceleration",
            "Base propulsion power of the survival jetpack.",
            RocketConfig.SERVER.jetpackThrust.get(),
            0.05, 0.5, 0.01, "",
            val -> RocketConfig.SERVER.jetpackThrust.set(val)
        );

        list.addSlider(
            "Jetpack Dampener Power",
            "Fraction of main jetpack thrust applied by inertia dampeners.",
            RocketConfig.SERVER.legThrusterThrustFactor.get(),
            0.0, 1.0, 0.05, "",
            val -> RocketConfig.SERVER.legThrusterThrustFactor.set(val)
        );

        list.addSlider(
            "Fuel Mass Multiplier",
            "Multiplier applied to ship fluid fuel mass (1.0 = normal, 0.0 = completely weightless fuel).",
            RocketConfig.SERVER.massMultiplier.get(),
            0.0, 100.0, 0.5, "x",
            val -> RocketConfig.SERVER.massMultiplier.set(val)
        );

        list.addToggle(
            "Fuel Mass Enabled",
            "Enable dynamic fluid fuel mass affecting ship inertia and center of mass.",
            RocketConfig.SERVER.fuelMassEnabled.get(),
            val -> RocketConfig.SERVER.fuelMassEnabled.set(val)
        );

        list.addToggle(
            "Engine Debug Logs",
            "Outputs detailed engine performance and thrust data to game logs.",
            RocketConfig.SERVER.enableEngineDebugLogging.get(),
            val -> RocketConfig.SERVER.enableEngineDebugLogging.set(val)
        );
    }

    private void saveAllConfigs() {
        RocketConfig.CLIENT_SPEC.save();
        if (this.minecraft != null && this.minecraft.getSingleplayerServer() != null) {
            RocketConfig.SERVER_SPEC.save();
        }
    }

    private void resetTabDefaults() {
        switch (activeTab) {
            case VISUALS -> {
                RocketConfig.CLIENT.enablePlumeMerging.set(true);
                RocketConfig.CLIENT.showDebugOverlay.set(false);
            }
            case CAMERA -> {
                RocketConfig.CLIENT.shakeIntensity.set(0.5);
                RocketConfig.CLIENT.shakeRadius.set(8.0);
            }
            case PHYSICS -> {
                if (this.minecraft.getSingleplayerServer() != null) {
                    RocketConfig.SERVER.maxFuelConsumption.set(40);
                    RocketConfig.SERVER.ignitionFlow.set(5);
                    RocketConfig.SERVER.jetpackThrust.set(0.1);
                    RocketConfig.SERVER.legThrusterThrustFactor.set(0.8);
                    RocketConfig.SERVER.massMultiplier.set(1.0);
                    RocketConfig.SERVER.fuelMassEnabled.set(true);
                    RocketConfig.SERVER.enableEngineDebugLogging.set(false);
                }
            }
        }
        saveAllConfigs();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally override and fill solid dark background to prevent vanilla blur overlay
        graphics.fill(0, 0, this.width, this.height, BG_COLOR);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 1. Solid Background
        graphics.fill(0, 0, this.width, this.height, BG_COLOR);

        // 2. Sidebar Panel
        int sidebarWidth = Math.min(135, Math.max(96, this.width / 3));
        graphics.fill(0, 0, sidebarWidth, this.height, SIDEBAR_BG);
        graphics.fill(sidebarWidth, 0, sidebarWidth + 1, this.height, BORDER_COLOR);

        // 3. Top Header
        graphics.fill(0, 0, this.width, 42, HEADER_BG);
        graphics.fill(0, 41, this.width, 42, BORDER_COLOR);

        // 4. Bottom Action Bar
        int bottomY = this.height - 42;
        graphics.fill(sidebarWidth + 1, bottomY, this.width, this.height, HEADER_BG);
        graphics.fill(sidebarWidth + 1, bottomY, this.width, bottomY + 1, BORDER_COLOR);

        // 5. Header Texts
        graphics.drawString(this.font, "Cosmonautics: Parts & Astra Transit", 12, 17, ACCENT_BLUE, false);
        int headerX = sidebarWidth + 16;
        graphics.drawString(this.font, activeTab.title, headerX, 10, TEXT_PRIMARY, false);
        graphics.drawString(this.font, activeTab.desc, headerX, 24, TEXT_SECONDARY, false);

        // 6. Render widgets (buttons, sliders, labels, switches)
        for (var widget : this.renderables) {
            widget.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public void onClose() {
        saveAllConfigs();
        this.minecraft.setScreen(this.lastScreen);
    }

    // ==========================================
    // UI Helpers & Modern Widgets
    // ==========================================

    private class SettingList {
        private final int startX;
        private int currentY;
        private final int width;
        private final int rowH;
        private final int rowGap;

        public SettingList(int x, int y, int width) {
            this.startX = x;
            this.currentY = y;
            this.width = width;
            int availH = Math.max(140, RocketSettingsScreen.this.height - y - 46);
            int maxRows = 7;
            int perRow = Math.clamp(availH / maxRows, 22, 40);
            this.rowGap = perRow >= 34 ? 6 : (perRow >= 28 ? 3 : 2);
            this.rowH = Math.max(20, perRow - this.rowGap);
        }

        public void addToggle(String name, String tooltip, boolean initial, Consumer<Boolean> onChange) {
            int btnW = 75;
            int btnH = 20;
            int btnX = startX + width - btnW - 8;
            int btnY = currentY + (rowH - btnH) / 2;

            ModernSwitch toggle = new ModernSwitch(btnX, btnY, btnW, btnH, initial, onChange);
            if (tooltip != null) {
                toggle.setTooltip(Tooltip.create(Component.literal(tooltip)));
            }

            addRenderableWidget(new SettingRowLabel(startX, currentY, width - btnW - 16, rowH, name, tooltip));
            addRenderableWidget(toggle);

            currentY += rowH + rowGap;
        }

        public void addSlider(String name, String tooltip, double current, double min, double max, double step, String suffix, Consumer<Double> onChange) {
            int sliderW = 120;
            int sliderH = 20;
            int sliderX = startX + width - sliderW - 8;
            int sliderY = currentY + (rowH - sliderH) / 2;

            ModernSlider slider = new ModernSlider(sliderX, sliderY, sliderW, sliderH, current, min, max, step, suffix, onChange);
            if (tooltip != null) {
                slider.setTooltip(Tooltip.create(Component.literal(tooltip)));
            }

            addRenderableWidget(new SettingRowLabel(startX, currentY, width - sliderW - 16, rowH, name, tooltip));
            addRenderableWidget(slider);

            currentY += rowH + rowGap;
        }

        public void addNotice(String text) {
            addRenderableWidget(new SettingRowLabel(startX, currentY, width, 30, text, ""));
            currentY += 36;
        }
    }

    private static class SidebarButton extends Button {
        private final Tab tab;
        private final boolean isSelected;

        public SidebarButton(int x, int y, int width, int height, Tab tab, boolean isSelected, OnPress onPress) {
            super(x, y, width, height, Component.literal(tab.title), onPress, DEFAULT_NARRATION);
            this.tab = tab;
            this.isSelected = isSelected;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();

            int bg = isSelected ? 0xFF222B38 : (hovered ? 0xFF1A222E : 0x00000000);
            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);

            if (isSelected) {
                graphics.fill(this.getX(), this.getY() + 3, this.getX() + 3, this.getY() + this.height - 3, ACCENT_BLUE);
            }

            int textColor = isSelected ? ACCENT_BLUE : (hovered ? TEXT_PRIMARY : TEXT_SECONDARY);
            graphics.drawString(Minecraft.getInstance().font, tab.title, this.getX() + 10, this.getY() + 9, textColor, false);
        }
    }

    private static class SettingRowLabel extends Button {
        private final String titleFit;
        private final String descFit;

        public SettingRowLabel(int x, int y, int width, int height, String title, String desc) {
            super(x, y, width, height, Component.literal(title), b -> {}, DEFAULT_NARRATION);
            var font = Minecraft.getInstance().font;
            int availW = Math.max(24, width - 8);
            this.titleFit = font.width(title) > availW ? font.plainSubstrByWidth(title, Math.max(8, availW - 12)) + "..." : title;
            if (desc != null && !desc.isEmpty()) {
                this.descFit = font.width(desc) > availW ? font.plainSubstrByWidth(desc, Math.max(8, availW - 12)) + "..." : desc;
            } else {
                this.descFit = "";
            }
            this.active = false;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            var font = Minecraft.getInstance().font;
            graphics.drawString(font, titleFit, this.getX() + 4, this.getY() + 3, TEXT_PRIMARY, false);
            if (!descFit.isEmpty() && this.height >= 26) {
                graphics.drawString(font, descFit, this.getX() + 4, this.getY() + 14, TEXT_SECONDARY, false);
            }
        }
    }

    private static class ModernButton extends Button {
        private final int accent;

        public ModernButton(int x, int y, int width, int height, Component message, OnPress onPress, int accent) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.accent = accent;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();

            int bg = hovered ? CARD_HOVER : CARD_BG;
            int border = hovered ? accent : BORDER_COLOR;

            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);
            graphics.renderOutline(this.getX(), this.getY(), this.width, this.height, border);

            int textCol = hovered ? TEXT_PRIMARY : TEXT_SECONDARY;
            graphics.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                this.getX() + this.width / 2, this.getY() + (this.height - 8) / 2, textCol);
        }
    }

    private static class ModernSwitch extends Button {
        private boolean state;
        private final Consumer<Boolean> onChange;

        public ModernSwitch(int x, int y, int width, int height, boolean initial, Consumer<Boolean> onChange) {
            super(x, y, width, height, Component.literal(initial ? "ON" : "OFF"), b -> {}, DEFAULT_NARRATION);
            this.state = initial;
            this.onChange = onChange;
        }

        @Override
        public void onPress() {
            this.state = !this.state;
            this.setMessage(Component.literal(state ? "ON" : "OFF"));
            this.onChange.accept(this.state);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();

            int bg = state ? (hovered ? 0xFF059669 : 0xFF10B981) : (hovered ? 0xFF334155 : 0xFF1E293B);
            int border = hovered ? 0xFF94A3B8 : BORDER_COLOR;

            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);
            graphics.renderOutline(this.getX(), this.getY(), this.width, this.height, border);

            int textCol = state ? 0xFFFFFFFF : 0xFF94A3B8;
            graphics.drawCenteredString(Minecraft.getInstance().font, state ? "ON" : "OFF",
                this.getX() + this.width / 2, this.getY() + (this.height - 8) / 2, textCol);
        }
    }

    private static class ModernSlider extends AbstractSliderButton {
        private final double min;
        private final double max;
        private final double step;
        private final String suffix;
        private final Consumer<Double> onChange;

        public ModernSlider(int x, int y, int width, int height, double current, double min, double max, double step, String suffix, Consumer<Double> onChange) {
            super(x, y, width, height, Component.empty(), max > min ? Math.clamp((current - min) / (max - min), 0.0, 1.0) : 0.0);
            this.min = min;
            this.max = max;
            this.step = step;
            this.suffix = suffix;
            this.onChange = onChange;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            double raw = min + this.value * (max - min);
            double snapped = Math.clamp(Math.round(raw / step) * step, min, max);
            if (step >= 1.0) {
                setMessage(Component.literal((int) Math.round(snapped) + suffix));
            } else {
                setMessage(Component.literal(String.format(java.util.Locale.ROOT, "%.2f", snapped) + suffix));
            }
        }

        @Override
        protected void applyValue() {
            double raw = min + this.value * (max - min);
            double snapped = Math.clamp(Math.round(raw / step) * step, min, max);
            this.onChange.accept(snapped);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!this.visible) return;
            boolean hovered = this.isHoveredOrFocused();

            int bg = CARD_BG;
            int border = hovered ? ACCENT_BLUE : BORDER_COLOR;

            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);

            int fillW = (int) (this.value * (this.width - 4));
            if (fillW > 0) {
                graphics.fill(this.getX() + 2, this.getY() + 2, this.getX() + 2 + fillW, this.getY() + this.height - 2, 0x4438BDF8);
                graphics.fill(this.getX() + fillW, this.getY() + 2, this.getX() + fillW + 3, this.getY() + this.height - 2, ACCENT_BLUE);
            }

            graphics.renderOutline(this.getX(), this.getY(), this.width, this.height, border);

            graphics.drawCenteredString(Minecraft.getInstance().font, this.getMessage(),
                this.getX() + this.width / 2, this.getY() + (this.height - 8) / 2, TEXT_PRIMARY);
        }
    }
}
