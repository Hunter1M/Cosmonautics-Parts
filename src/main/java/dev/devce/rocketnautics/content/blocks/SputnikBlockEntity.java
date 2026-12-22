package dev.devce.rocketnautics.content.blocks;

import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.storage.SputnikStorageManager;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.Direction;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SputnikBlockEntity extends BlockEntity implements IHaveGoggleInformation {
    public static final int ENERGY_CONSUMPTION_RATE = 0;
    public static final int ENERGY_CAPACITY = 5000;

    private int sputnikId = 0;
    @Nullable
    private UUID ownerUuid = null;
    private SputnikGraph graph;
    private final Map<String, String> displayBridge = new ConcurrentHashMap<>();
    private final CustomEnergyStorage energyStorage = new CustomEnergyStorage(ENERGY_CAPACITY, 500, 0, this::setChanged);
    private int syncCooldown = 0;
    private int lastSyncedEnergy = -1;
    private int lastSyncedSputnikId = -1;
    private long cachedResourceTick = Long.MIN_VALUE;
    private dev.devce.rocketnautics.content.physics.ShipResourceScanner.Snapshot cachedResourceSnapshot =
            dev.devce.rocketnautics.content.physics.ShipResourceScanner.Snapshot.EMPTY;

    public SputnikBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int getSputnikId() {
        return sputnikId;
    }

    public void setSputnikId(int sputnikId) {
        this.sputnikId = sputnikId;
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public boolean canPlayerEdit(net.minecraft.world.entity.player.Player player) {
        if (player == null || player.isSpectator()) return false;
        if (ownerUuid == null) return true;
        return ownerUuid.equals(player.getUUID()) || player.hasPermissions(2);
    }

    public void claimIfUnowned(net.minecraft.world.entity.player.Player player) {
        if (ownerUuid == null && player != null && !player.isSpectator() && level != null && !level.isClientSide) {
            ownerUuid = player.getUUID();
            setChanged();
        }
    }

    public SputnikGraph getGraph() {
        if (graph == null) {
            if (level != null && !level.isClientSide() && level.getServer() != null && sputnikId > 0) {
                graph = SputnikStorageManager.loadGraph(level.getServer(), sputnikId);
            }
        }
        return graph != null ? graph : SputnikGraph.createDefault();
    }

    public record DisplayTargetInfo(int nodeId, String label, String bridgeKey) {
        public boolean isBridge() {
            return bridgeKey != null && !bridgeKey.isEmpty();
        }
        public String stableKey() {
            return isBridge() ? "bridge:" + bridgeKey : "node:" + nodeId;
        }
    }

    private final List<DisplayTargetInfo> syncedDisplayTargets = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void setGraph(SputnikGraph graph) {
        this.graph = graph;
        this.displayBridge.clear();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    public List<DisplayTargetInfo> getDisplayTargets() {
        if (level != null && level.isClientSide()) {
            return syncedDisplayTargets;
        }
        List<DisplayTargetInfo> targets = new java.util.ArrayList<>();
        SputnikGraph g = getGraph();
        g.getNodes().stream()
                .filter(n -> {
                    var handler = dev.devce.rocketnautics.content.sputnik.node.SputnikNodeRegistry.get(n.getTypeId());
                    return handler != null && "Display".equals(handler.getCategory());
                })
                .sorted(java.util.Comparator.comparingInt(dev.devce.rocketnautics.content.sputnik.model.SputnikNode::getId))
                .forEach(n -> targets.add(new DisplayTargetInfo(n.getId(), "Node #" + n.getId() + ": " + n.getTitle(), "")));
        displayBridge.keySet().stream()
                .filter(k -> !k.startsWith("node_"))
                .sorted()
                .forEach(k -> targets.add(new DisplayTargetInfo(-1, "Bridge: " + k, k)));
        return targets;
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public boolean isPowered() {
        return true;
    }

    public Map<String, String> getDisplayBridge() {
        return displayBridge;
    }

    public int getEnergyStored() {
        return energyStorage.getEnergyStored();
    }

    private SubLevel getSubLevel() {
        if (level == null) return null;
        if (level.isClientSide()) {
            var csl = dev.ryanhcode.sable.Sable.HELPER.getContainingClient(this);
            if (csl != null) return csl;
        }
        return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, worldPosition);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SputnikBlockEntity blockEntity) {
        if (!level.isClientSide) {
            if (blockEntity.sputnikId <= 0 && level.getServer() != null) {
                blockEntity.sputnikId = SputnikStorageManager.allocateId(level.getServer());
                blockEntity.setChanged();
            }

            blockEntity.tickNodes();
            blockEntity.syncCooldown++;
            boolean energyChanged = Math.abs(blockEntity.energyStorage.getEnergyStored() - blockEntity.lastSyncedEnergy) >= 50;
            boolean idChanged = blockEntity.sputnikId != blockEntity.lastSyncedSputnikId;
            if (idChanged || (energyChanged && blockEntity.syncCooldown >= 10)) {
                blockEntity.syncCooldown = 0;
                blockEntity.lastSyncedEnergy = blockEntity.energyStorage.getEnergyStored();
                blockEntity.lastSyncedSputnikId = blockEntity.sputnikId;
                level.sendBlockUpdated(pos, state, state, 2);
            }
        }
    }

    private void tickNodes() {
        getGraph().evaluate(this);
    }

    public double getX() { return getGlobalPos().x; }
    public double getY() { return getGlobalPos().y; }
    public double getZ() { return getGlobalPos().z; }

    public double getAltitude() {
        return getGlobalPos().y;
    }

    public double getVelocity() {
        SubLevel subLevel = getSubLevel();
        if (subLevel != null) {
            var pose = subLevel.logicalPose();
            var lastPose = subLevel.lastPose();
            return new Vector3d(pose.position()).distance(lastPose.position()) * 20.0;
        }
        return 0;
    }

    public Vector3d getVelocityVector() {
        SubLevel subLevel = getSubLevel();
        if (subLevel != null) {
            var pose = subLevel.logicalPose();
            var lastPose = subLevel.lastPose();
            return new Vector3d(pose.position()).sub(lastPose.position()).mul(20.0);
        }
        return new Vector3d(0, 0, 0);
    }

    public Vector3d getAngularVelocity() {
        SubLevel subLevel = getSubLevel();
        if (subLevel != null) {
            Vector3d currentEuler = subLevel.logicalPose().orientation().getEulerAnglesYXZ(new Vector3d());
            Vector3d lastEuler = subLevel.lastPose().orientation().getEulerAnglesYXZ(new Vector3d());

            double dx = Math.toDegrees(currentEuler.x - lastEuler.x);
            double dy = Math.toDegrees(currentEuler.y - lastEuler.y);
            double dz = Math.toDegrees(currentEuler.z - lastEuler.z);

            dx = normalizeAngleDifference(dx);
            dy = normalizeAngleDifference(dy);
            dz = normalizeAngleDifference(dz);

            return new Vector3d(dx * 20.0, dy * 20.0, dz * 20.0);
        }
        return new Vector3d(0, 0, 0);
    }

    private double normalizeAngleDifference(double angle) {
        while (angle < -180.0) angle += 360.0;
        while (angle > 180.0) angle -= 360.0;
        return angle;
    }

    public Quaterniond getOrientation() {
        SubLevel subLevel = getSubLevel();
        if (subLevel != null) {
            if (subLevel instanceof dev.ryanhcode.sable.sublevel.ClientSubLevel csl) {
                return new Quaterniond(csl.renderPose().orientation());
            }
            return new Quaterniond(subLevel.logicalPose().orientation());
        }
        return new Quaterniond();
    }

    public Vector3d getForwardVector() {
        Quaterniond rot = getOrientation();
        Vector3d fwd = new Vector3d(0, 0, 1);
        rot.transform(fwd);
        return fwd;
    }

    public double getAttitudePitch() {
        Vector3d fwd = getForwardVector();
        return Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, fwd.y))));
    }

    public double getAttitudeYaw() {
        Vector3d fwd = getForwardVector();
        return (Math.toDegrees(Math.atan2(fwd.x, fwd.z)) + 360.0) % 360.0;
    }

    public double getAttitudeRoll() {
        Quaterniond rot = getOrientation();
        Vector3d camUp = new Vector3d(0, 1, 0);
        rot.transformInverse(camUp);
        return Math.toDegrees(Math.atan2(camUp.x, camUp.y));
    }

    public double getPitch() {
        return getAttitudePitch();
    }

    public double getYaw() {
        return getAttitudeYaw();
    }

    public double getRoll() {
        return getAttitudeRoll();
    }

    public double getShipMass() {
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            var tracker = ssl.getMassTracker();
            if (tracker != null) {
                return tracker.getMass();
            }
        }
        return 0.0;
    }

    public Vector3d getInertiaTensorDiagonal() {
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            var tracker = ssl.getMassTracker();
            if (tracker != null) {
                var matrix = tracker.getInertiaTensor();
                if (matrix != null) {
                    return new Vector3d(matrix.m00(), matrix.m11(), matrix.m22());
                }
            }
        }
        return new Vector3d(0, 0, 0);
    }

    private BlockPos getSampleWorldPos() {
        if (level == null) return worldPosition;
        Vector3d global = getGlobalPos();
        int clampedY = Math.clamp((int) Math.floor(global.y), level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        return BlockPos.containing(global.x, clampedY, global.z);
    }

    public int getBiomeColor() {
        if (level == null) return 0;
        Biome biome = level.getBiome(getSampleWorldPos()).value();
        return biome.getFoliageColor();
    }

    public String getBiomeName() {
        if (level == null) return "Unknown";
        return level.getBiome(getSampleWorldPos()).getRegisteredName();
    }

    public Vector3d getGlobalPos() {
        Vector3d localCenter = new Vector3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        SubLevel subLevel = getSubLevel();
        if (subLevel != null) {
            return subLevel.logicalPose().transformPosition(localCenter, new Vector3d());
        }
        return localCenter;
    }

    @Nullable
    private net.minecraft.core.Holder<Biome> getGlobalBiomeHolder() {
        if (level == null) return null;
        return level.getBiome(getSampleWorldPos());
    }

    public Biome getGlobalBiome() {
        var holder = getGlobalBiomeHolder();
        return holder != null ? holder.value() : null;
    }

    public int getGlobalBiomeColor() {
        Biome b = getGlobalBiome();
        return b != null ? b.getFoliageColor() : 0;
    }

    public String getGlobalBiomeName() {
        var holder = getGlobalBiomeHolder();
        return holder != null ? holder.getRegisteredName() : getBiomeName();
    }

    public int getLightLevel() {
        if (level == null) return 0;
        return level.getMaxLocalRawBrightness(getSampleWorldPos());
    }

    public float getTemperature() {
        if (level == null) return 0f;
        BlockPos samplePos = getSampleWorldPos();
        float planetTemp = dev.devce.rocketnautics.compat.transit.TransitCompat.getTemperatureCelsius(level, samplePos);
        if (Float.isFinite(planetTemp)) {
            return planetTemp;
        }
        return level.getBiome(samplePos).value().getBaseTemperature() * 25.0f;
    }

    private dev.devce.rocketnautics.content.physics.ShipResourceScanner.Snapshot getShipResourceSnapshot() {
        if (level == null) {
            return dev.devce.rocketnautics.content.physics.ShipResourceScanner.Snapshot.EMPTY;
        }
        long now = level.getGameTime();
        if (cachedResourceTick == now) {
            return cachedResourceSnapshot;
        }
        cachedResourceTick = now;
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            cachedResourceSnapshot = dev.devce.rocketnautics.content.physics.ShipResourceScanner.scan(ssl);
        } else {
            cachedResourceSnapshot = dev.devce.rocketnautics.content.physics.ShipResourceScanner.Snapshot.EMPTY;
        }
        return cachedResourceSnapshot;
    }

    public double getShipFuelPercent() {
        return getShipResourceSnapshot().fuelPercent();
    }

    public double getShipEnergyPercent() {
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel) {
            return getShipResourceSnapshot().energyPercent();
        }
        int max = energyStorage.getMaxEnergyStored();
        return max > 0 ? (double) energyStorage.getEnergyStored() / max : 0.0;
    }

    public double getShipMaxTankPressure() {
        return getShipResourceSnapshot().maxPressure();
    }

    public int getTransitTier() {
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            int[] state = dev.devce.rocketnautics.compat.transit.TransitCompat.getShipTransitMfdState(ssl);
            return state != null && state.length > 0 ? state[0] : 0;
        }
        return 0;
    }

    public double getTransitProgress() {
        if (level == null || level.isClientSide) return 0.0;
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            var info = dev.devce.rocketnautics.compat.transit.TransitCompat.getShipTelemetry(ssl);
            return info.get("progress") instanceof Number n ? n.doubleValue() : 0.0;
        }
        return 0.0;
    }

    public boolean isTransitReady() {
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            int[] state = dev.devce.rocketnautics.compat.transit.TransitCompat.getShipTransitMfdState(ssl);
            return state != null && state.length > 1 && state[1] != 0;
        }
        return false;
    }

    public boolean isCabinSealed() {
        if (level == null || level.isClientSide) return false;
        SubLevel subLevel = getSubLevel();
        if (subLevel instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel ssl) {
            var ls = dev.devce.rocketnautics.compat.transit.TransitCompat.getLifeSupportTelemetry(ssl, worldPosition);
            return Boolean.TRUE.equals(ls.get("sealed"));
        }
        return false;
    }

    public String getDimensionId() {
        if (level == null) return "unknown";
        return level.dimension().location().toString();
    }

    public long getWorldTime() {
        if (level == null) return 0L;
        return level.getDayTime();
    }

    public double getSpeed() {
        return getVelocityVector().length();
    }

    public boolean isInDeepSpace() {
        return dev.devce.rocketnautics.compat.transit.TransitCompat.isSpace(level);
    }

    public double getOrbitalSemiMajorAxis() {
        return Double.NaN;
    }

    public double getOrbitalEccentricity() {
        return Double.NaN;
    }

    public double getOrbitalInclination() {
        return Double.NaN;
    }

    public double getOrbitalPeriod() {
        return Double.NaN;
    }

    public double getOrbitalSpeed() {
        return 0;
    }

    public double getGravityAcceleration() {
        return dev.devce.rocketnautics.compat.transit.TransitCompat.getGravityAcceleration(level, getSampleWorldPos());
    }

    public String getParentBodyName() {
        return getDimensionId();
    }

    public double getParentBodyRadius() {
        return 0;
    }

    public double getDistanceToPlanet() {
        return Double.NaN;
    }

    public boolean isInAtmosphere() {
        return hasAtmosphere();
    }

    public boolean hasAtmosphere() {
        return dev.devce.rocketnautics.compat.transit.TransitCompat.hasAtmosphere(level);
    }

    public boolean isAtmosphereBreathable() {
        return dev.devce.rocketnautics.compat.transit.TransitCompat.hasBreathableOxygen(level);
    }

    public String getAtmosphereFlags() {
        return "";
    }

    public long getUniverseTime() {
        return level != null ? level.getGameTime() : 0L;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        tag.remove("OwnerUuid");
        net.minecraft.nbt.ListTag targetList = new net.minecraft.nbt.ListTag();
        for (DisplayTargetInfo info : getDisplayTargets()) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Id", info.nodeId());
            entry.putString("Label", info.label());
            if (info.isBridge()) {
                entry.putString("Bridge", info.bridgeKey());
            }
            targetList.add(entry);
        }
        tag.put("DisplayTargets", targetList);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("block.rocketnautics.sputnik").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  ").append(Component.translatable("rocketnautics.goggles.status")).append(": ")
                .append(Component.translatable("rocketnautics.goggles.active").withStyle(ChatFormatting.GREEN)));
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("SputnikId", sputnikId);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        if (ownerUuid != null) {
            tag.putUUID("OwnerUuid", ownerUuid);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("SputnikId")) {
            int loadedId = tag.getInt("SputnikId");
            if (loadedId != this.sputnikId) {
                this.sputnikId = loadedId;
                this.graph = null;
            }
        }
        if (tag.contains("Energy")) {
            energyStorage.setEnergy(tag.getInt("Energy"));
        }
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
        if (tag.contains("DisplayTargets", net.minecraft.nbt.Tag.TAG_LIST)) {
            net.minecraft.nbt.ListTag list = tag.getList("DisplayTargets", net.minecraft.nbt.Tag.TAG_COMPOUND);
            List<DisplayTargetInfo> parsed = new java.util.ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                parsed.add(new DisplayTargetInfo(
                        entry.getInt("Id"),
                        entry.getString("Label"),
                        entry.getString("Bridge")));
            }
            syncedDisplayTargets.clear();
            syncedDisplayTargets.addAll(parsed);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide()) {
            dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.onSputnikRemoved(this.sputnikId);
            dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager.onSputnikRemoved(this.sputnikId);
        }
    }
}
