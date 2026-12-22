package dev.devce.rocketnautics.content.blocks.monitoring;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.physics.ShipResourceScanner;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Ground-control Rocket Monitoring Station.
 * Tracks any active Sable ship in the dimension and reports live altitude, speed,
 * fuel %, energy %, and active engines via Goggles, chat, and ComputerCraft.
 */
public class MonitoringStationBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    @Nullable
    private UUID targetShipId = null;
    private double shipAlt = 0.0;
    private double shipSpeed = 0.0;
    private int fuelPct = 0;
    private int energyPct = 0;
    private int activeEngines = 0;
    private boolean signalLocked = false;
    private int syncCooldown = 0;

    public MonitoringStationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (++syncCooldown < 20) return;
        syncCooldown = 0;

        ServerSubLevel ship = resolveTargetShip(sl);
        if (ship == null) {
            if (signalLocked) {
                signalLocked = false;
                setChanged();
                sendData();
            }
            return;
        }

        Vector3dc pos = ship.logicalPose().position();
        Vector3dc prev = ship.lastPose().position();
        double newAlt = pos.y();
        double newSpeed = pos.distance(prev) * 20.0;
        ShipResourceScanner.Snapshot snap = ShipResourceScanner.scan(ship);
        int newFuel = (int) Math.round(snap.fuelPercent() * 100.0);
        int newEnergy = (int) Math.round(snap.energyPercent() * 100.0);
        int newActiveEngines = snap.activeEngines();

        boolean changed = !signalLocked
                || Math.abs(newAlt - shipAlt) >= 0.1
                || Math.abs(newSpeed - shipSpeed) >= 0.1
                || newFuel != fuelPct
                || newEnergy != energyPct
                || newActiveEngines != activeEngines;

        shipAlt = newAlt;
        shipSpeed = newSpeed;
        fuelPct = newFuel;
        energyPct = newEnergy;
        activeEngines = newActiveEngines;
        signalLocked = true;

        if (changed) {
            setChanged();
            sendData();
        }
    }

    @Nullable
    private ServerSubLevel resolveTargetShip(ServerLevel sl) {
        var container = SubLevelContainer.getContainer(sl);
        if (container == null) return null;
        ServerSubLevel firstAvailable = null;
        for (var sub : container.getAllSubLevels()) {
            if (!(sub instanceof ServerSubLevel ssl) || ssl.isRemoved()) continue;
            if (firstAvailable == null) firstAvailable = ssl;
            if (targetShipId != null && targetShipId.equals(ssl.getUniqueId())) {
                return ssl;
            }
        }
        // Only auto-acquire when no ship was previously locked; otherwise report SIGNAL LOST
        if (targetShipId == null && firstAvailable != null) {
            targetShipId = firstAvailable.getUniqueId();
            setChanged();
            return firstAvailable;
        }
        return null;
    }

    public void cycleTargetShip() {
        if (!(level instanceof ServerLevel sl)) return;
        var container = SubLevelContainer.getContainer(sl);
        if (container == null) return;
        List<UUID> ids = new ArrayList<>();
        for (var sub : container.getAllSubLevels()) {
            if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                ids.add(ssl.getUniqueId());
            }
        }
        if (ids.isEmpty()) {
            targetShipId = null;
            signalLocked = false;
            sendData();
            return;
        }
        int idx = targetShipId != null ? ids.indexOf(targetShipId) : -1;
        targetShipId = ids.get((idx + 1) % ids.size());
        setChanged();
        sendData();
    }

    public String getTargetLabel() {
        return targetShipId == null ? "NONE" : targetShipId.toString().substring(0, 8);
    }

    public String getSummaryLine() {
        if (!signalLocked) return "[Monitoring Station] No ship telemetry lock.";
        return String.format(Locale.ROOT,
                "[Telemetry %s] ALT: %.1fm | SPD: %.1f m/s | FUEL: %d%% | PWR: %d%% | ENG: %d",
                getTargetLabel(), shipAlt, shipSpeed, fuelPct, energyPct, activeEngines);
    }

    public Map<String, Object> getTelemetryMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("locked", signalLocked);
        m.put("shipId", targetShipId != null ? targetShipId.toString() : "");
        m.put("altitude", shipAlt);
        m.put("speed", shipSpeed);
        m.put("fuelPct", fuelPct);
        m.put("energyPct", energyPct);
        m.put("activeEngines", activeEngines);
        return m;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (targetShipId != null) tag.putUUID("TargetShip", targetShipId);
        tag.putDouble("Alt", shipAlt);
        tag.putDouble("Spd", shipSpeed);
        tag.putInt("Fuel", fuelPct);
        tag.putInt("Energy", energyPct);
        tag.putInt("Eng", activeEngines);
        tag.putBoolean("Locked", signalLocked);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        targetShipId = tag.hasUUID("TargetShip") ? tag.getUUID("TargetShip") : null;
        shipAlt = tag.getDouble("Alt");
        shipSpeed = tag.getDouble("Spd");
        fuelPct = tag.getInt("Fuel");
        energyPct = tag.getInt("Energy");
        activeEngines = tag.getInt("Eng");
        signalLocked = tag.getBoolean("Locked");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.monitoring_station").withStyle(ChatFormatting.GOLD)));
        if (!signalLocked) {
            tooltip.add(Component.literal("  Status: " + (targetShipId != null ? "SIGNAL LOST (" + getTargetLabel() + ")" : "NO SIGNAL"))
                    .withStyle(ChatFormatting.RED));
            return true;
        }
        tooltip.add(Component.literal("  Ship: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(getTargetLabel()).withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "  Alt: %.1fm | Spd: %.1f m/s", shipAlt, shipSpeed))
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "  Fuel: %d%% | Power: %d%% | Eng: %d", fuelPct, energyPct, activeEngines))
                .withStyle(ChatFormatting.GREEN));
        return true;
    }
}
