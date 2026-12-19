package dev.devce.rocketnautics.network;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.api.FreeMotionEntity;
import dev.devce.rocketnautics.client.RocketClientHooks;
import dev.devce.rocketnautics.content.blocks.SputnikBlockEntity;
import dev.devce.rocketnautics.content.items.JetpackItem;
import dev.devce.rocketnautics.content.items.LegThrustersItem;
import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.network.SputnikOpenClientPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikOpenRequestPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikSaveGraphPayload;
import dev.devce.rocketnautics.content.sputnik.storage.SputnikStorageManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.joml.Quaternionf;
import org.joml.Vector3d;

public class NetworkHandler {
    private static final double MAX_SPUTNIK_REACH_SQR = 64.0 * 64.0;
    private static final int MAX_GRAPH_BYTES = 256 * 1024;
    private static final double MAX_FREE_MOTION_SPEED_SQR = 50.0 * 50.0;

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(RocketNautics.MODID).versioned("1.0");

        registrar.playToClient(
            FreeMotionSetupPayload.TYPE,
            FreeMotionSetupPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleFreeMotionSetup(context, payload))
        );

        registrar.playToServer(
            FreeMotionPayload.TYPE,
            FreeMotionPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleFreeMotionMovement(context, payload))
        );

        registrar.playToClient(
            FreeMotionSyncPayload.TYPE,
            FreeMotionSyncPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    RocketClientHooks.handleFreeMotionClientSync(payload);
                }
            })
        );

        registrar.playToServer(
            JetpackTogglePayload.TYPE,
            JetpackTogglePayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sp) {
                    JetpackItem.toggle(sp);
                }
            })
        );

        registrar.playToServer(
            DampenersTogglePayload.TYPE,
            DampenersTogglePayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sp) {
                    LegThrustersItem.toggle(sp);
                }
            })
        );

        registrar.playToServer(
            SputnikNodeSyncPayload.TYPE,
            SputnikNodeSyncPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleSputnikSync(context.player(), payload.pos(), payload.graphData()))
        );

        registrar.playToServer(
            SputnikOpenRequestPayload.TYPE,
            SputnikOpenRequestPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleSputnikOpenRequest(context.player(), payload.pos()))
        );

        registrar.playToClient(
            SputnikOpenClientPayload.TYPE,
            SputnikOpenClientPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    RocketClientHooks.handleSputnikOpenClient(payload);
                }
            })
        );

        registrar.playToServer(
            SputnikSaveGraphPayload.TYPE,
            SputnikSaveGraphPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleSputnikSaveGraph(context.player(), payload.pos(), payload.sputnikId(), payload.graphBytes()))
        );

        registrar.playToClient(
            PlayAudioPayload.TYPE,
            PlayAudioPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    RocketClientHooks.handlePlayAudio(payload);
                }
            })
        );
    }

    private static void handleFreeMotionSetup(IPayloadContext context, FreeMotionSetupPayload payload) {
        if (context.player() instanceof FreeMotionEntity fme) {
            fme.set6DOFEnabled(payload.is6DOFEnabled());
            fme.setAmbulant(payload.isAmbulant());
            fme.setMovementAcceleration(payload.movementAcceleration());
            fme.setDampenerForce(payload.dampenerForce());
            if (!payload.is6DOFEnabled() && context.player() instanceof Player player) {
                player.setSwimming(false);
                player.setPose(Pose.STANDING);
            }
        }
    }

    private static void handleFreeMotionMovement(IPayloadContext context, FreeMotionPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!(player instanceof FreeMotionEntity fme) || !fme.is6DOFEnabled()) return;

        Quaternionf q = payload.orientation();
        if (q == null || !Float.isFinite(q.x) || !Float.isFinite(q.y) || !Float.isFinite(q.z) || !Float.isFinite(q.w)) {
            return;
        }

        Vec3 vel = new Vec3(payload.deltaMovement());
        if (!Double.isFinite(vel.x) || !Double.isFinite(vel.y) || !Double.isFinite(vel.z) || vel.lengthSqr() > MAX_FREE_MOTION_SPEED_SQR) {
            return;
        }

        fme.setOrientation(q);
        player.setDeltaMovement(vel);

        FreeMotionSyncPayload sync = new FreeMotionSyncPayload(
                player.getId(),
                fme.is6DOFEnabled(),
                fme.isAmbulant(),
                q,
                payload.thrustStrength()
        );

        for (ServerPlayer target : player.serverLevel().players()) {
            if (target == player) continue;
            PacketDistributor.sendToPlayer(target, sync);
        }
    }

    private static void handleSputnikSync(Player player, BlockPos pos, CompoundTag graphData) {
        SputnikBlockEntity sputnik = findReachableSputnik(player, pos);
        if (sputnik != null && sputnik.getLevel() != null) {
            sputnik.setChanged();
            sputnik.getLevel().sendBlockUpdated(pos, sputnik.getBlockState(), sputnik.getBlockState(), 3);
        }
    }

    private static void handleSputnikOpenRequest(Player player, BlockPos pos) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        SputnikBlockEntity sputnik = findReachableSputnik(serverPlayer, pos);
        if (sputnik != null) {
            int spId = sputnik.getSputnikId();
            if (spId <= 0) {
                spId = SputnikStorageManager.allocateId(serverPlayer.getServer());
                sputnik.setSputnikId(spId);
                sputnik.setChanged();
            }
            SputnikGraph graph = sputnik.getGraph();
            byte[] bytes = SputnikStorageManager.serializeToGzip(graph);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikOpenClientPayload(pos, spId, bytes));
        }
    }

    private static void handleSputnikSaveGraph(Player player, BlockPos pos, int sputnikId, byte[] graphBytes) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        if (graphBytes == null || graphBytes.length > MAX_GRAPH_BYTES) return;

        SputnikBlockEntity sputnik = findReachableSputnik(serverPlayer, pos);
        if (sputnik == null) return;

        int effectiveId = sputnik.getSputnikId() > 0 ? sputnik.getSputnikId() : sputnikId;
        if (effectiveId <= 0) return;

        SputnikGraph graph = SputnikStorageManager.deserializeFromGzip(graphBytes);
        SputnikStorageManager.saveGraph(serverPlayer.getServer(), effectiveId, graph);

        sputnik.setSputnikId(effectiveId);
        sputnik.setGraph(graph);
        sputnik.setChanged();
    }

    private static SputnikBlockEntity findReachableSputnik(Player player, BlockPos pos) {
        if (player == null || pos == null) return null;
        Level level = player.level();
        if (!level.isLoaded(pos)) return null;
        if (!(level.getBlockEntity(pos) instanceof SputnikBlockEntity sputnik) || sputnik.isRemoved()) {
            return null;
        }

        Vector3d worldPos = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        SubLevel sub = Sable.HELPER.getContaining(level, pos);
        if (sub != null && !sub.isRemoved()) {
            sub.logicalPose().transformPosition(worldPos);
        }

        if (player.distanceToSqr(worldPos.x, worldPos.y, worldPos.z) > MAX_SPUTNIK_REACH_SQR) {
            return null;
        }
        return sputnik;
    }

    public static void sendPlayAudio(Level level, BlockPos pos, double frequency, double endFrequency, double volume, double duration, String waveform, double attack, double decay, double sustain, double release, double dutyCycle, double fmFreq, double fmDepth, double lfoFreq, double lfoDepth, String harmonics, String formula) {
        if (level instanceof ServerLevel serverLevel) {
            PlayAudioPayload payload = new PlayAudioPayload(pos, frequency, endFrequency, volume, duration, waveform, attack, decay, sustain, release, dutyCycle, fmFreq, fmDepth, lfoFreq, lfoDepth, harmonics, formula);
            PacketDistributor.sendToPlayersNear(serverLevel, null, pos.getX(), pos.getY(), pos.getZ(), 64.0, payload);
        }
    }
}
