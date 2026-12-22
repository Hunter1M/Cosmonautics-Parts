package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.api.FreeMotionEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDInputManager;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.ui.MFDCartridgeEditorScreen;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.ui.MFDFocusScreen;
import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.network.SputnikCommsStatusPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikOpenClientPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikSaveResultPayload;
import dev.devce.rocketnautics.content.sputnik.storage.SputnikStorageManager;
import dev.devce.rocketnautics.network.FreeMotionSyncPayload;
import dev.devce.rocketnautics.network.PlayAudioPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * Client-only entry points invoked from common code behind Dist.CLIENT / isClientSide guards.
 * Keeping all net.minecraft.client.* references isolated here prevents NoClassDefFoundError
 * and NoSuchMethodError on dedicated servers.
 */
public final class RocketClientHooks {

    public static void handleFreeMotionClientSync(FreeMotionSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(payload.entityId());

        if (entity instanceof FreeMotionEntity fme) {
            fme.setOrientation(payload.orientation());
            fme.set6DOFEnabled(payload.freeMotionEnabled());
            fme.setAmbulant(payload.ambulant());
            if (!payload.freeMotionEnabled()) {
                entity.setSwimming(false);
                if (entity instanceof Player player) {
                    player.setPose(Pose.STANDING);
                }
            }
            FreeMotionHandler.putThrustStrength(payload.entityId(), payload.thrustStrength());
        }
    }

    public static void handleSputnikOpenClient(SputnikOpenClientPayload payload) {
        SputnikGraph graph = SputnikStorageManager.deserializeFromGzip(payload.graphBytes());
        Minecraft.getInstance().setScreen(
                new dev.devce.rocketnautics.client.ui.imgui.SputnikImGuiScreen(payload.pos(), payload.sputnikId(), graph));
    }

    public static void handleSputnikSaveResult(SputnikSaveResultPayload payload) {
        dev.devce.rocketnautics.client.ui.imgui.SputnikNodeGraphPanel.onSaveResult(
                payload.pos(), payload.sputnikId(), payload.success(), payload.message());
    }

    public static void handleSputnikCommsStatus(SputnikCommsStatusPayload payload) {
        dev.devce.rocketnautics.client.ui.imgui.SputnikNodeGraphPanel.onCommsStatus(payload);
    }

    public static void handlePlayAudio(PlayAudioPayload payload) {
        ClientSynthAudio.play(payload);
    }

    public static void openMFDFocusScreen(BlockPos pos) {
        MFDInputManager.setFocusedPos(pos);
        Minecraft.getInstance().setScreen(new MFDFocusScreen(pos));
    }

    public static void openMFDCartridgeEditor(String id, InteractionHand hand) {
        Minecraft.getInstance().setScreen(new MFDCartridgeEditorScreen(id));
    }

    public static void openMicrowavePowerScreen(BlockPos pos, boolean isTransmitter) {
        Minecraft.getInstance().setScreen(
                new dev.devce.rocketnautics.client.screen.MicrowavePowerScreen(pos, isTransmitter));
    }

    public static void openGravityControllerScreen(BlockPos pos) {
        Minecraft.getInstance().setScreen(
                new dev.devce.rocketnautics.client.screen.GravityControllerScreen(pos));
    }

    public static void stopMFDAudio(BlockPos pos) {
        MFDAudioEngine.stop(pos);
    }

    public static void closeMFDCanvas(dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas canvas) {
        canvas.close();
    }

    public static boolean hasShiftDown() {
        return Screen.hasShiftDown();
    }

    private RocketClientHooks() {
    }
}
