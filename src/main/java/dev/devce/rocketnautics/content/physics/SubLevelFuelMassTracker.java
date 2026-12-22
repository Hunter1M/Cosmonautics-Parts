package dev.devce.rocketnautics.content.physics;

import com.simibubi.create.content.fluids.tank.CreativeFluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.pressurized_tank.PressurizedTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Vector3d;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class SubLevelFuelMassTracker {
    public record TankFuel(double mass, Vector3d centerPos, double width, double height) {}

    private static final Map<UUID, Set<BlockEntity>> TANKS_BY_SUBLEVEL = new ConcurrentHashMap<>();

    private SubLevelFuelMassTracker() {}

    public static void registerTank(ServerSubLevel subLevel, BlockEntity tank) {
        if (subLevel == null || tank == null || tank.isRemoved()) return;
        if (tank instanceof CreativeFluidTankBlockEntity) return;

        BlockEntity target = tank;
        if (tank instanceof FluidTankBlockEntity ft) {
            FluidTankBlockEntity controller = ft.getControllerBE();
            if (controller instanceof CreativeFluidTankBlockEntity) return;
            target = controller != null ? controller : ft;
        }

        TANKS_BY_SUBLEVEL.computeIfAbsent(subLevel.getUniqueId(), k -> Collections.newSetFromMap(new ConcurrentHashMap<>()))
                .add(target);
    }

    public static void unregisterTank(ServerSubLevel subLevel, BlockEntity tank) {
        if (subLevel == null || tank == null) return;
        Set<BlockEntity> set = TANKS_BY_SUBLEVEL.get(subLevel.getUniqueId());
        if (set != null) {
            if (tank instanceof FluidTankBlockEntity ft && ft.getControllerBE() != null) {
                set.remove(ft.getControllerBE());
            }
            set.remove(tank);
        }
    }

    public static void clearSubLevel(UUID subLevelId) {
        TANKS_BY_SUBLEVEL.remove(subLevelId);
    }

    public static void clear() {
        TANKS_BY_SUBLEVEL.clear();
    }

    public static List<TankFuel> getFuelData(ServerSubLevel subLevel) {
        if (subLevel == null || !RocketConfig.SERVER.fuelMassEnabled.get() || RocketConfig.SERVER.massMultiplier.get() <= 0.0) {
            return Collections.emptyList();
        }

        Set<BlockEntity> tanks = TANKS_BY_SUBLEVEL.get(subLevel.getUniqueId());
        if (tanks == null) {
            scanAndPopulateTanks(subLevel);
            tanks = TANKS_BY_SUBLEVEL.get(subLevel.getUniqueId());
        }

        if (tanks == null || tanks.isEmpty()) {
            return Collections.emptyList();
        }

        List<TankFuel> result = new ArrayList<>(tanks.size());
        Iterator<BlockEntity> it = tanks.iterator();

        while (it.hasNext()) {
            BlockEntity be = it.next();
            if (be == null || be.isRemoved() || be instanceof CreativeFluidTankBlockEntity) {
                it.remove();
                continue;
            }

            FluidStack fluid = FluidStack.EMPTY;
            double width = 1.0;
            double height = 1.0;

            try {
                if (be instanceof FluidTankBlockEntity tank) {
                    var storage = tank.getTank(0);
                    if (storage != null) fluid = storage.getFluid();
                    width = Math.max(1, tank.getWidth());
                    height = Math.max(1, tank.getHeight());
                } else if (be instanceof PressurizedTankBlockEntity pt) {
                    fluid = pt.fluidTank.getFluid();
                } else if (be instanceof RCSTankBlockEntity rcs) {
                    fluid = rcs.propellantTank.getFluid();
                } else {
                    it.remove();
                    continue;
                }
            } catch (Throwable ignored) {}

            if (fluid.isEmpty() || fluid.getAmount() <= 0) {
                continue;
            }

            double bucketMass = FluidMassHelper.getMassPerBucket(fluid);
            if (bucketMass <= 0.0) {
                continue;
            }

            double fuelMass = (fluid.getAmount() / 1000.0) * bucketMass;
            if (fuelMass <= 0.0) {
                continue;
            }

            BlockPos pos = be.getBlockPos();
            Vector3d center = new Vector3d(
                    pos.getX() + width * 0.5,
                    pos.getY() + height * 0.5,
                    pos.getZ() + width * 0.5
            );

            result.add(new TankFuel(fuelMass, center, width, height));
        }

        return result;
    }

    public static double getTotalFuelMass(ServerSubLevel subLevel) {
        List<TankFuel> fuels = getFuelData(subLevel);
        double total = 0.0;
        for (TankFuel f : fuels) {
            total += f.mass();
        }
        return total;
    }

    private static void scanAndPopulateTanks(ServerSubLevel subLevel) {
        ServerLevelPlot plot = subLevel.getPlot();
        if (plot == null) return;
        ServerLevel level = subLevel.getLevel();
        if (level == null) return;

        Set<BlockEntity> set = Collections.newSetFromMap(new ConcurrentHashMap<>());
        for (PlotChunkHolder chunkHolder : plot.getLoadedChunks()) {
            LevelChunk chunk = chunkHolder.getChunk();
            if (chunk == null) continue;
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof FluidTankBlockEntity tankBE && !(be instanceof CreativeFluidTankBlockEntity)) {
                    FluidTankBlockEntity controller = tankBE.getControllerBE();
                    FluidTankBlockEntity target = controller != null ? controller : tankBE;
                    if (!(target instanceof CreativeFluidTankBlockEntity)) {
                        set.add(target);
                    }
                } else if (be instanceof PressurizedTankBlockEntity || be instanceof RCSTankBlockEntity) {
                    set.add(be);
                }
            }
        }
        TANKS_BY_SUBLEVEL.put(subLevel.getUniqueId(), set);
    }
}
