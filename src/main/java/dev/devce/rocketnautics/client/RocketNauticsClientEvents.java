package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.RocketNauticsClient;
import dev.devce.rocketnautics.content.items.JetpackItem;
import dev.devce.rocketnautics.content.items.LegThrustersItem;
import dev.devce.rocketnautics.network.DampenersTogglePayload;
import dev.devce.rocketnautics.network.JetpackTogglePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Event subscriber for game-bus client-side events.
 * Manages camera shake, jetpack/dampener input, and ImGui editor rendering.
 */
public class RocketNauticsClientEvents {

    /**
     * Handles jetpack input processing and camera shake every tick.
     */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        MFDAudioEngine.tick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen) return;

        dev.simulated_team.simulated.content.blocks.rope.strand.client.ClientLevelRopeManager ropeManager =
                dev.simulated_team.simulated.content.blocks.rope.strand.client.ClientLevelRopeManager.getOrCreate(mc.level);
        if (ropeManager != null) {
            ropeManager.tickInterpolation((double) mc.level.getGameTime());
        }

        while (RocketNauticsClient.JETPACK_TOGGLE.consumeClick()) {
            if (mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof JetpackItem) {
                PacketDistributor.sendToServer(new JetpackTogglePayload());
            }
        }

        while (RocketNauticsClient.DAMPENERS_TOGGLE.consumeClick()) {
            if (mc.player.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof LegThrustersItem) {
                PacketDistributor.sendToServer(new DampenersTogglePayload());
            }
        }

        CameraShakeHandler.tick();
        tickAtmosphericReentryEffects(mc);
    }

    private static void tickAtmosphericReentryEffects(Minecraft mc) {
        if (mc.isPaused() || mc.level == null || mc.player == null) return;
        if (!dev.devce.rocketnautics.compat.transit.TransitCompat.hasAtmosphere(mc.level)) return;
        if (mc.player.getY() < 110.0) return;

        double downSpeed = -mc.player.getDeltaMovement().y * 20.0;
        var vehicle = mc.player.getRootVehicle();
        if (vehicle != null && vehicle != mc.player) {
            downSpeed = Math.max(downSpeed, -vehicle.getDeltaMovement().y * 20.0);
        }
        if (downSpeed < 28.0) return;

        float intensity = (float) Math.clamp((downSpeed - 28.0) / 50.0, 0.05, 0.45);
        float shakeScale = (float) dev.devce.rocketnautics.RocketConfig.CLIENT.shakeIntensity.getAsDouble();
        if (shakeScale > 0.0f) {
            CameraShakeHandler.addShake(intensity * 0.25f * shakeScale);
        }

        var rand = mc.level.random;
        int count = Math.min(6, 1 + (int) (intensity * 10));
        for (int i = 0; i < count; i++) {
            double ox = (rand.nextDouble() - 0.5) * 8.0;
            double oz = (rand.nextDouble() - 0.5) * 8.0;
            double oy = -1.5 - rand.nextDouble() * 2.5;
            mc.level.addParticle(
                    net.minecraft.core.particles.ParticleTypes.FLAME,
                    mc.player.getX() + ox,
                    mc.player.getY() + oy,
                    mc.player.getZ() + oz,
                    (rand.nextDouble() - 0.5) * 0.15,
                    0.45 + rand.nextDouble() * 0.35,
                    (rand.nextDouble() - 0.5) * 0.15
            );
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float[] angles = new float[]{event.getPitch(), event.getYaw(), event.getRoll()};
        CameraShakeHandler.applyShake((float)event.getPartialTick(), angles);
        event.setPitch(angles[0]);
        event.setYaw(angles[1]);
        event.setRoll(angles[2]);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        RocketNauticsClient.onRenderLevelStage(event);
    }

    @SubscribeEvent
    public static void onRenderGui(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        if (dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()) {
            dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().render();
        }
    }

    @SubscribeEvent
    public static void onKeyInput(net.neoforged.neoforge.client.event.InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getAction() == org.lwjgl.glfw.GLFW.GLFW_PRESS && event.getKey() == org.lwjgl.glfw.GLFW.GLFW_KEY_F8 && mc.screen == null) {
            if (dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()
                    && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().hasRenderHooks()) {
                dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().toggle();
            }
            return;
        }

        // Only forward keys here for overlay mode (mc.screen == null); ImGui Screens forward keys directly
        if (mc.screen == null
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().isOpen()
                && mc.getWindow() != null) {
            dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().onKey(
                    mc.getWindow().getWindow(), event.getKey(), event.getScanCode(), event.getAction(), event.getModifiers());
        }
    }

    @SubscribeEvent
    public static void onMouseButtonInput(net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().isOpen()
                && mc.getWindow() != null) {
            var imgui = dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance();
            imgui.onMouseClick(mc.getWindow().getWindow(), event.getButton(), event.getAction(), event.getModifiers());
            if (imgui.isWantCaptureMouse()) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onMouseScrollInput(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()
                && dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().isOpen()) {
            var imgui = dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance();
            imgui.onMouseScroll(event.getScrollDeltaX(), event.getScrollDeltaY());
            if (imgui.isWantCaptureMouse()) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onClientLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            dev.devce.rocketnautics.client.render.ExhaustClientRenderer.clear();
            MFDAudioEngine.stopAll();
        }
    }

    @SubscribeEvent
    public static void onClientLoggingOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        MFDAudioEngine.stopAll();
        dev.devce.rocketnautics.client.render.ExhaustClientRenderer.clear();
        dev.devce.rocketnautics.client.render.JetpackLayer.clearTransforms();
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.clearClient();
        if (dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.hasInstance()) {
            dev.devce.rocketnautics.client.ui.imgui.ImGuiManager.getInstance().setOpen(false);
        }
    }
}
