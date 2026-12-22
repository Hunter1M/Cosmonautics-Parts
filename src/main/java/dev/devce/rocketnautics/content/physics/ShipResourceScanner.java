package dev.devce.rocketnautics.content.physics;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.AbstractThrusterBlockEntity;
import dev.devce.rocketnautics.content.blocks.ThrusterMountBlockEntity;
import dev.devce.rocketnautics.content.blocks.energy_tank.EnergyTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.gyrodyne.GyrodyneBlockEntity;
import dev.devce.rocketnautics.content.blocks.ion.IonEngineBlockEntity;
import dev.devce.rocketnautics.content.blocks.pressurized_tank.PressurizedTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.solar.SolarPanelBlockEntity;
import dev.devce.rocketnautics.content.fluids.ITankPressure;
import dev.devce.rocketnautics.registry.RocketTags;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.IFluidTank;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight cached scanner for ship-wide fluid, energy, pressure, and propulsion telemetry.
 * Used by Sputnik flight computer sensor nodes and MFD cockpit status pages.
 */
public final class ShipResourceScanner {
    private static final long CACHE_TICKS = 20L;
    private static final Map<UUID, Cached> CACHE = new ConcurrentHashMap<>();

    public static void clearCache() {
        CACHE.clear();
    }

    public record Snapshot(
            long fuelStored,
            long fuelCapacity,
            long oxidizerStored,
            long oxidizerCapacity,
            long rcsStored,
            long rcsCapacity,
            double maxPressure,
            int activeEngines,
            int totalEngines,
            double totalThrustN,
            long energyStored,
            long energyCapacity,
            int solarGenPerTick,
            int energyDrawPerTick
    ) {
        public static final Snapshot EMPTY = new Snapshot(0, 0, 0, 0, 0, 0, 0.0, 0, 0, 0.0, 0, 0, 0, 0);

        public double fuelPercent() {
            return fuelCapacity > 0 ? Math.clamp((double) fuelStored / fuelCapacity, 0.0, 1.0) : 0.0;
        }

        public double oxidizerPercent() {
            return oxidizerCapacity > 0 ? Math.clamp((double) oxidizerStored / oxidizerCapacity, 0.0, 1.0) : 0.0;
        }

        public double rcsPercent() {
            return rcsCapacity > 0 ? Math.clamp((double) rcsStored / rcsCapacity, 0.0, 1.0) : 0.0;
        }

        public double energyPercent() {
            return energyCapacity > 0 ? Math.clamp((double) energyStored / energyCapacity, 0.0, 1.0) : 0.0;
        }

        /**
         * Packs compact telemetry for MFD client sync:
         * [0] fuelPct (0-100), [1] oxPct (0-100), [2] rcsPct (0-100),
         * [3] maxPressure*10 (bars x10), [4] activeEngines, [5] totalEngines,
         * [6] totalThrustN (rounded), [7] energyPct (0-100),
         * [8] solarGenPerTick, [9] energyDrawPerTick
         */
        public int[] toMfdArray() {
            return new int[]{
                    (int) Math.round(fuelPercent() * 100.0),
                    (int) Math.round(oxidizerPercent() * 100.0),
                    (int) Math.round(rcsPercent() * 100.0),
                    (int) Math.round(maxPressure * 10.0),
                    activeEngines,
                    totalEngines,
                    (int) Math.round(totalThrustN),
                    (int) Math.round(energyPercent() * 100.0),
                    solarGenPerTick,
                    energyDrawPerTick
            };
        }
    }

    private record Cached(long tick, Snapshot snapshot) {}

    public static Snapshot scan(ServerSubLevel ship) {
        if (ship == null) return Snapshot.EMPTY;
        ServerLevelPlot plot = ship.getPlot();
        if (plot == null) return Snapshot.EMPTY;

        long now = ship.getLevel().getGameTime();
        UUID id = ship.getUniqueId();
        Cached existing = CACHE.get(id);
        if (existing != null && now - existing.tick >= 0L && now - existing.tick < CACHE_TICKS) {
            return existing.snapshot;
        }
        if (CACHE.size() > 128) {
            CACHE.entrySet().removeIf(e -> now - e.getValue().tick >= CACHE_TICKS * 4L);
            if (CACHE.size() > 256) CACHE.clear();
        }

        long fuelStored = 0, fuelCap = 0;
        long oxStored = 0, oxCap = 0;
        long rcsStored = 0, rcsCap = 0;
        double maxPressure = 0.0;
        int activeEngines = 0, totalEngines = 0;
        double totalThrustN = 0.0;
        long energyStored = 0, energyCap = 0;
        int solarGen = 0, energyDraw = 0;

        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (be.isRemoved()) continue;

                if (be instanceof FluidTankBlockEntity tank && tank.isController()) {
                    IFluidTank ft = tank.getTank(0);
                    if (ft != null) {
                        FluidStack fs = ft.getFluid();
                        int cap = ft.getCapacity();
                        if (fs.isEmpty()) {
                            fuelCap += cap;
                        } else if (fs.getFluid().is(RocketTags.FluidTags.ROCKET_FUEL.tag)
                                || fs.getFluid().is(RocketTags.FluidTags.HYDROGEN_FUEL.tag)) {
                            fuelStored += fs.getAmount();
                            fuelCap += cap;
                        } else if (fs.getFluid().is(RocketTags.FluidTags.OXIDIZER.tag)) {
                            oxStored += fs.getAmount();
                            oxCap += cap;
                        } else if (fs.getFluid().is(RocketTags.FluidTags.RCS_PROPELLANT.tag)) {
                            rcsStored += fs.getAmount();
                            rcsCap += cap;
                        }
                    }
                    if (tank instanceof ITankPressure pt) {
                        maxPressure = Math.max(maxPressure, pt.getPressure());
                    }
                } else if (be instanceof PressurizedTankBlockEntity pt) {
                    FluidStack fs = pt.fluidTank.getFluid();
                    int cap = pt.fluidTank.getCapacity();
                    if (fs.isEmpty()) {
                        fuelCap += cap;
                    } else if (fs.getFluid().is(RocketTags.FluidTags.ROCKET_FUEL.tag)
                            || fs.getFluid().is(RocketTags.FluidTags.HYDROGEN_FUEL.tag)) {
                        fuelStored += fs.getAmount();
                        fuelCap += cap;
                    } else if (fs.getFluid().is(RocketTags.FluidTags.OXIDIZER.tag)) {
                        oxStored += fs.getAmount();
                        oxCap += cap;
                    } else if (fs.getFluid().is(RocketTags.FluidTags.RCS_PROPELLANT.tag)) {
                        rcsStored += fs.getAmount();
                        rcsCap += cap;
                    }
                } else if (be instanceof RCSTankBlockEntity rcsTank) {
                    rcsStored += rcsTank.getPropellantStored();
                    rcsCap += rcsTank.getPropellantCapacity();
                    if (rcsTank.getRecyclerStatus() == RCSTankBlockEntity.RecyclerStatus.REPLENISHING) {
                        energyDraw += RocketConfig.SERVER.rcsRecyclerEnergyPerTick.getAsInt();
                    }
                } else if (be instanceof EnergyTankBlockEntity energyTank) {
                    energyStored += energyTank.energyStorage.getEnergyStored();
                    energyCap += energyTank.energyStorage.getMaxEnergyStored();
                } else if (be instanceof SolarPanelBlockEntity solar) {
                    solarGen += solar.getCurrentGeneration();
                } else if (be instanceof GyrodyneBlockEntity gyro) {
                    if (gyro.isActive()) {
                        energyDraw += GyrodyneBlockEntity.ENERGY_CONSUMPTION_RATE;
                    }
                } else if (be instanceof dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
                    if (drill.isDrilling()) {
                        energyDraw += RocketConfig.SERVER.orbitalLaserEnergyPerTick.get();
                    }
                } else if (be instanceof dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc) {
                    if (gc.isActive()) {
                        energyDraw += Math.max(0, Math.round(RocketConfig.SERVER.gravityControllerEnergyPerTick.get() * (gc.getRadius() / 12.0f)));
                    }
                } else if (be instanceof dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldProjectorBlockEntity ff) {
                    if (ff.energyStorage.getEnergyStored() >= dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldProjectorBlockEntity.ENERGY_PER_TICK
                            && ff.getLevel() != null && !ff.getLevel().hasNeighborSignal(ff.getBlockPos())) {
                        energyDraw += dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldProjectorBlockEntity.ENERGY_PER_TICK;
                    }
                } else if (be instanceof dev.devce.rocketnautics.content.blocks.microwave.MicrowaveTransmitterBlockEntity tx) {
                    energyDraw += tx.getLastBeamed();
                } else if (be instanceof AbstractThrusterBlockEntity thruster) {
                    totalEngines++;
                    if (thruster.isActive()) {
                        activeEngines++;
                        totalThrustN += thruster.readValue("thrust");
                    }
                    if (thruster instanceof IonEngineBlockEntity ion && ion.isActive()) {
                        energyDraw += ion.getCurrentEnergyUsage();
                    }
                } else if (be instanceof ThrusterMountBlockEntity mount) {
                    totalEngines++;
                    if (mount.isActive()) {
                        activeEngines++;
                        totalThrustN += mount.readValue("thrust");
                    }
                }
            }
        }

        Snapshot snap = new Snapshot(
                fuelStored, fuelCap,
                oxStored, oxCap,
                rcsStored, rcsCap,
                maxPressure,
                activeEngines, totalEngines, totalThrustN,
                energyStored, energyCap,
                solarGen, energyDraw
        );
        CACHE.put(id, new Cached(now, snap));
        return snap;
    }

    private ShipResourceScanner() {}
}
