package dev.devce.rocketnautics.network;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.api.FreeMotionEntity;
import dev.devce.rocketnautics.client.RocketClientHooks;
import dev.devce.rocketnautics.content.blocks.SputnikBlockEntity;
import dev.devce.rocketnautics.content.items.JetpackItem;
import dev.devce.rocketnautics.content.items.LegThrustersItem;
import dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager;
import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.network.SputnikCommsRequestPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikCommsStatusPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikOpenClientPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikOpenRequestPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikSaveGraphPayload;
import dev.devce.rocketnautics.content.sputnik.network.SputnikSaveResultPayload;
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
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkHandler {
    private static final double MAX_SPUTNIK_REACH_SQR = 24.0 * 24.0;
    private static final int MAX_GRAPH_BYTES = 256 * 1024;
    private static final double MAX_FREE_MOTION_SPEED_SQR = 50.0 * 50.0;
    private static final Map<UUID, Long> LAST_SPUTNIK_OPEN_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SPUTNIK_SAVE_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_SPUTNIK_COMMS_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_FREE_MOTION_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_ORBITAL_ACTION_MS = new ConcurrentHashMap<>();

    public static void clearPlayerState(UUID uuid) {
        if (uuid == null) return;
        LAST_SPUTNIK_OPEN_MS.remove(uuid);
        LAST_SPUTNIK_SAVE_MS.remove(uuid);
        LAST_SPUTNIK_COMMS_MS.remove(uuid);
        LAST_FREE_MOTION_MS.remove(uuid);
        LAST_ORBITAL_ACTION_MS.remove(uuid);
    }

    public static void clearAllRateLimits() {
        LAST_SPUTNIK_OPEN_MS.clear();
        LAST_SPUTNIK_SAVE_MS.clear();
        LAST_SPUTNIK_COMMS_MS.clear();
        LAST_FREE_MOTION_MS.clear();
        LAST_ORBITAL_ACTION_MS.clear();
    }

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
            SputnikSaveResultPayload.TYPE,
            SputnikSaveResultPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    RocketClientHooks.handleSputnikSaveResult(payload);
                }
            })
        );

        registrar.playToServer(
            SputnikCommsRequestPayload.TYPE,
            SputnikCommsRequestPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleSputnikCommsRequest(context.player(), payload.pos()))
        );

        registrar.playToClient(
            SputnikCommsStatusPayload.TYPE,
            SputnikCommsStatusPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    RocketClientHooks.handleSputnikCommsStatus(payload);
                }
            })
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

        registrar.playToServer(
            OrbitalMachineActionPayload.TYPE,
            OrbitalMachineActionPayload.CODEC,
            (payload, context) -> context.enqueueWork(() -> handleOrbitalMachineAction(context.player(), payload))
        );
    }

    private static void handleOrbitalMachineAction(Player player, OrbitalMachineActionPayload payload) {
        if (!(player instanceof ServerPlayer sp) || sp.isSpectator()) return;
        long now = System.currentTimeMillis();
        Long last = LAST_ORBITAL_ACTION_MS.get(sp.getUUID());
        if (last != null && now - last < 50L) return;
        LAST_ORBITAL_ACTION_MS.put(sp.getUUID(), now);

        ServerLevel level = sp.serverLevel();
        BlockPos pos = payload.pos();
        if (!level.isLoaded(pos)) return;
        Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(pos));
        if (sp.distanceToSqr(worldCenter) > 64.0) return;

        var be = level.getBlockEntity(pos);
        boolean acted = false;
        if (be instanceof dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity rg) {
            if (!(sp.containerMenu instanceof dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunMenu m)
                    || !pos.equals(m.getBlockPos())) {
                return;
            }
            switch (payload.action()) {
                case OrbitalMachineActionPayload.ACTION_SET_CHANNEL -> { rg.setChannel(payload.value()); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_MODE -> { rg.toggleSendMode(); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER -> { rg.toggleChunkLoader(); acted = true; }
                case OrbitalMachineActionPayload.ACTION_LAUNCH_NOW -> acted = rg.launchNow();
                default -> {}
            }
        } else if (be instanceof dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
            if (!(sp.containerMenu instanceof dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillMenu m)
                    || !pos.equals(m.getBlockPos())) {
                return;
            }
            switch (payload.action()) {
                case OrbitalMachineActionPayload.ACTION_TOGGLE_ENABLED -> { drill.toggleEnabled(); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_MODE -> { drill.toggleVoidStone(); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER -> { drill.toggleChunkLoader(); acted = true; }
                default -> {}
            }
        } else if (be instanceof dev.devce.rocketnautics.content.blocks.microwave.MicrowaveTransmitterBlockEntity tx) {
            switch (payload.action()) {
                case OrbitalMachineActionPayload.ACTION_SET_CHANNEL -> { tx.setChannel(payload.value()); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER -> { tx.toggleChunkLoader(); acted = true; }
                default -> {}
            }
        } else if (be instanceof dev.devce.rocketnautics.content.blocks.microwave.MicrowaveReceiverBlockEntity rx) {
            switch (payload.action()) {
                case OrbitalMachineActionPayload.ACTION_SET_CHANNEL -> { rx.setChannel(payload.value()); acted = true; }
                case OrbitalMachineActionPayload.ACTION_TOGGLE_CHUNK_LOADER -> { rx.toggleChunkLoader(); acted = true; }
                default -> {}
            }
        } else if (be instanceof dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc) {
            switch (payload.action()) {
                case OrbitalMachineActionPayload.ACTION_SET_GRAVITY_CENTI -> { gc.setTargetGravity(payload.value() / 100.0f); acted = true; }
                case OrbitalMachineActionPayload.ACTION_SET_RADIUS -> { gc.setRadius(payload.value()); acted = true; }
                default -> {}
            }
        }

        if (acted) {
            level.playSound(null, worldCenter.x, worldCenter.y, worldCenter.z,
                    dev.devce.rocketnautics.registry.RocketSounds.UI_BLIP.get(),
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.45f, 1.15f);
        }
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
        if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isSleeping()) return;
        if (!(player instanceof FreeMotionEntity fme) || !fme.is6DOFEnabled()) return;

        long now = System.currentTimeMillis();
        Long last = LAST_FREE_MOTION_MS.get(player.getUUID());
        if (last != null && now - last < 20L) return;
        LAST_FREE_MOTION_MS.put(player.getUUID(), now);

        Quaternionf q = payload.orientation();
        if (q == null || !Float.isFinite(q.x) || !Float.isFinite(q.y) || !Float.isFinite(q.z) || !Float.isFinite(q.w)) {
            return;
        }
        float normSq = q.lengthSquared();
        if (!Float.isFinite(normSq) || normSq < 0.5f || normSq > 1.5f) {
            return;
        }
        Quaternionf normalizedQ = new Quaternionf(q).normalize();

        Vector3f thrust = payload.thrustStrength();
        if (thrust == null || !Float.isFinite(thrust.x) || !Float.isFinite(thrust.y) || !Float.isFinite(thrust.z)) {
            return;
        }
        Vector3f clampedThrust = new Vector3f(
                Math.clamp(thrust.x, -4.0f, 4.0f),
                Math.clamp(thrust.y, -4.0f, 4.0f),
                Math.clamp(thrust.z, -4.0f, 4.0f)
        );

        Vec3 vel = new Vec3(payload.deltaMovement());
        if (!Double.isFinite(vel.x) || !Double.isFinite(vel.y) || !Double.isFinite(vel.z) || vel.lengthSqr() > MAX_FREE_MOTION_SPEED_SQR) {
            return;
        }

        fme.setOrientation(normalizedQ);
        player.setDeltaMovement(vel);

        FreeMotionSyncPayload sync = new FreeMotionSyncPayload(
                player.getId(),
                fme.is6DOFEnabled(),
                fme.isAmbulant(),
                normalizedQ,
                clampedThrust
        );

        PacketDistributor.sendToPlayersTrackingEntity(player, sync);
    }

    private static void handleSputnikOpenRequest(Player player, BlockPos pos) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_SPUTNIK_OPEN_MS.get(serverPlayer.getUUID());
        if (last != null && now - last < 200L) return;
        LAST_SPUTNIK_OPEN_MS.put(serverPlayer.getUUID(), now);

        SputnikBlockEntity sputnik = findReachableSputnik(serverPlayer, pos);
        if (sputnik != null) {
            sputnik.claimIfUnowned(serverPlayer);
            int spId = sputnik.getSputnikId();
            if (spId <= 0) {
                spId = SputnikStorageManager.allocateId(serverPlayer.getServer());
                sputnik.setSputnikId(spId);
                sputnik.setChanged();
            }
            SputnikGraph graph = sputnik.getGraph();
            byte[] bytes = SputnikStorageManager.serializeToGzip(graph);
            if (bytes.length > 0 && bytes.length <= MAX_GRAPH_BYTES) {
                PacketDistributor.sendToPlayer(serverPlayer, new SputnikOpenClientPayload(pos, spId, bytes));
                sendCommsStatusSnapshot(serverPlayer, spId);
            } else if (bytes.length > MAX_GRAPH_BYTES) {
                serverPlayer.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("[Sputnik] Graph exceeds network size limit (" + (MAX_GRAPH_BYTES / 1024) + " KB).")
                                .withStyle(net.minecraft.ChatFormatting.RED), true);
            }
        }
    }

    private static void handleSputnikCommsRequest(Player player, BlockPos pos) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_SPUTNIK_COMMS_MS.get(serverPlayer.getUUID());
        if (last != null && now - last < 400L) return;
        LAST_SPUTNIK_COMMS_MS.put(serverPlayer.getUUID(), now);

        SputnikBlockEntity sputnik = findReachableSputnik(serverPlayer, pos);
        if (sputnik != null && sputnik.getSputnikId() > 0) {
            sendCommsStatusSnapshot(serverPlayer, sputnik.getSputnikId());
        }
    }

    private static void sendCommsStatusSnapshot(ServerPlayer serverPlayer, int sputnikId) {
        String dim = serverPlayer.level().dimension().location().toString();
        long gameTime = serverPlayer.level().getGameTime();
        var packets = SputnikCommsManager.snapshotDimension(dim, gameTime, SputnikCommsStatusPayload.MAX_ENTRIES);
        java.util.List<SputnikCommsStatusPayload.ChannelEntry> entries = new java.util.ArrayList<>(packets.size());
        for (var p : packets) {
            entries.add(new SputnikCommsStatusPayload.ChannelEntry(p.channel, p.senderSputnikId, p.data));
        }
        PacketDistributor.sendToPlayer(serverPlayer, new SputnikCommsStatusPayload(sputnikId, entries));
    }

    private static void handleSputnikSaveGraph(Player player, BlockPos pos, int sputnikId, byte[] graphBytes) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_SPUTNIK_SAVE_MS.get(serverPlayer.getUUID());
        if (last != null && now - last < 50L) {
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, sputnikId, false, "Rate limited; try again"));
            return;
        }

        if (graphBytes == null || graphBytes.length == 0) {
            LAST_SPUTNIK_SAVE_MS.put(serverPlayer.getUUID(), now);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, sputnikId, false, "Empty graph payload"));
            return;
        }
        if (graphBytes.length > MAX_GRAPH_BYTES) {
            LAST_SPUTNIK_SAVE_MS.put(serverPlayer.getUUID(), now);
            String msg = "Graph too large (max " + (MAX_GRAPH_BYTES / 1024) + " KB)";
            serverPlayer.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("[Sputnik] " + msg + ".")
                            .withStyle(net.minecraft.ChatFormatting.RED), true);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, sputnikId, false, msg));
            return;
        }

        SputnikBlockEntity sputnik = findReachableSputnik(serverPlayer, pos);
        if (sputnik == null) {
            LAST_SPUTNIK_SAVE_MS.put(serverPlayer.getUUID(), now);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, sputnikId, false, "Out of range or unauthorized"));
            return;
        }

        SputnikGraph graph = SputnikStorageManager.deserializeFromGzipStrict(graphBytes);
        if (graph == null) {
            LAST_SPUTNIK_SAVE_MS.put(serverPlayer.getUUID(), now);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, sputnik.getSputnikId(), false, "Invalid graph or exceeds limits"));
            return;
        }

        LAST_SPUTNIK_SAVE_MS.put(serverPlayer.getUUID(), now);
        sputnik.claimIfUnowned(serverPlayer);

        // Always use server-assigned ID (never trust client-provided ID to prevent cross-satellite overwrite)
        int effectiveId = sputnik.getSputnikId();
        if (effectiveId <= 0) {
            effectiveId = SputnikStorageManager.allocateId(serverPlayer.getServer());
        }

        if (!SputnikStorageManager.saveGraph(serverPlayer.getServer(), effectiveId, graph)) {
            String msg = "Failed to persist graph (exceeds size limit)";
            serverPlayer.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("[Sputnik] " + msg + ".")
                            .withStyle(net.minecraft.ChatFormatting.RED), true);
            PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, effectiveId, false, msg));
            return;
        }
        sputnik.setSputnikId(effectiveId);
        sputnik.setGraph(graph);
        sputnik.setChanged();
        PacketDistributor.sendToPlayer(serverPlayer, new SputnikSaveResultPayload(pos, effectiveId, true, "Saved"));
    }

    private static SputnikBlockEntity findReachableSputnik(Player player, BlockPos pos) {
        if (player == null || pos == null) return null;
        Level level = player.level();
        if (!level.isLoaded(pos)) return null;
        if (!(level.getBlockEntity(pos) instanceof SputnikBlockEntity sputnik) || sputnik.isRemoved()) {
            return null;
        }

        if (!sputnik.canPlayerEdit(player)) {
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("[Sputnik] This flight computer belongs to another player.")
                                .withStyle(net.minecraft.ChatFormatting.RED), true);
            }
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
