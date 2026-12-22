package dev.devce.rocketnautics.content.blocks.umbilical;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.blocks.energy_tank.EnergyTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.pressurized_tank.PressurizedTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

import java.util.List;

/**
 * Automated Launchpad Fueling Umbilical.
 * Detects stationary Sable ships within 8 blocks and automatically transfers
 * fluid propellants and FE into the ship's Fluid Tanks, RCS Tanks, and Energy Tanks.
 * Powering with Redstone detaches the umbilical for launch.
 */
public class FuelingUmbilicalBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int FLUID_CAPACITY = 16000;
    public static final int ENERGY_CAPACITY = 64000;
    public static final int ENERGY_MAX_TRANSFER = 2000;
    private static final double LINK_RANGE = 8.0;
    private static final int FLUID_PUSH_RATE = 250;

    public final CustomEnergyStorage energyStorage = new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_TRANSFER, 0, this::setChanged);
    public final FluidTank fluidTank = new FluidTank(FLUID_CAPACITY) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null && !level.isClientSide) sendData();
        }
    };

    private boolean connectedToShip = false;
    private boolean detachedByRedstone = false;
    private int tickCooldown = 0;
    private int lastSyncedEnergy = -1;

    public FuelingUmbilicalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;

        boolean redstone = level.hasNeighborSignal(worldPosition);
        if (redstone) {
            if (connectedToShip || !detachedByRedstone) {
                connectedToShip = false;
                detachedByRedstone = true;
                tickCooldown = 0;
                setChanged();
                sendData();
            }
            return;
        }
        if (detachedByRedstone) {
            detachedByRedstone = false;
            tickCooldown = 0;
            setChanged();
            sendData();
        }

        int interval = connectedToShip ? 10 : 20;
        if (++tickCooldown < interval) return;
        tickCooldown = 0;

        if (Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 500) {
            lastSyncedEnergy = energyStorage.getEnergyStored();
            sendData();
        }

        ServerSubLevel targetShip = findNearbyStationaryShip(sl);
        boolean found = targetShip != null;
        if (found) {
            transferToShip(targetShip);
        }

        if (found != connectedToShip) {
            connectedToShip = found;
            setChanged();
            sendData();
        }
    }

    @Nullable
    private ServerSubLevel findNearbyStationaryShip(ServerLevel sl) {
        var container = SubLevelContainer.getContainer(sl);
        if (container == null) return null;

        double cx = worldPosition.getX() + 0.5;
        double cy = worldPosition.getY() + 0.5;
        double cz = worldPosition.getZ() + 0.5;
        double maxDistSq = LINK_RANGE * LINK_RANGE;

        ServerSubLevel best = null;
        double bestDistSq = maxDistSq;
        for (var sub : container.getAllSubLevels()) {
            if (!(sub instanceof ServerSubLevel ssl) || ssl.isRemoved()) continue;
            Vector3dc pos = ssl.logicalPose().position();
            Vector3dc prev = ssl.lastPose().position();
            double speed = pos.distance(prev) * 20.0;
            if (speed > 2.5) continue; // Ship has lifted off -> auto-detach!

            ssl.updateBoundingBox();
            AABB box = ssl.boundingBox().toMojang();
            double clampedX = Math.clamp(cx, box.minX, box.maxX);
            double clampedY = Math.clamp(cy, box.minY, box.maxY);
            double clampedZ = Math.clamp(cz, box.minZ, box.maxZ);
            double dx = clampedX - cx;
            double dy = clampedY - cy;
            double dz = clampedZ - cz;
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = ssl;
            }
        }
        return best;
    }

    private void transferToShip(ServerSubLevel ship) {
        ServerLevelPlot plot = ship.getPlot();
        if (plot == null) return;

        boolean changed = false;
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (be.isRemoved()) continue;

                if (!fluidTank.isEmpty()) {
                    if (be instanceof RCSTankBlockEntity rcsTank) {
                        FluidStack sim = fluidTank.drain(FLUID_PUSH_RATE, IFluidHandler.FluidAction.SIMULATE);
                        int filled = rcsTank.propellantTank.fill(sim, IFluidHandler.FluidAction.EXECUTE);
                        if (filled > 0) {
                            fluidTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                            changed = true;
                        }
                    } else if (be instanceof PressurizedTankBlockEntity pt) {
                        FluidStack sim = fluidTank.drain(FLUID_PUSH_RATE, IFluidHandler.FluidAction.SIMULATE);
                        int filled = pt.fluidTank.fill(sim, IFluidHandler.FluidAction.EXECUTE);
                        if (filled > 0) {
                            fluidTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                            changed = true;
                        }
                    } else if (be instanceof FluidTankBlockEntity ft && ft.isController()) {
                        IFluidHandler target = ft.getTankInventory();
                        if (target != null) {
                            FluidStack sim = fluidTank.drain(FLUID_PUSH_RATE, IFluidHandler.FluidAction.SIMULATE);
                            int filled = target.fill(sim, IFluidHandler.FluidAction.EXECUTE);
                            if (filled > 0) {
                                fluidTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                                changed = true;
                            }
                        }
                    } else if (!(be instanceof FuelingUmbilicalBlockEntity) && !(be instanceof FluidTankBlockEntity)) {
                        IFluidHandler target = ship.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, be.getBlockPos(), null);
                        if (target != null) {
                            FluidStack sim = fluidTank.drain(FLUID_PUSH_RATE, IFluidHandler.FluidAction.SIMULATE);
                            int filled = target.fill(sim, IFluidHandler.FluidAction.EXECUTE);
                            if (filled > 0) {
                                fluidTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                                changed = true;
                            }
                        }
                    }
                }

                if (energyStorage.getEnergyStored() > 0) {
                    if (be instanceof EnergyTankBlockEntity et) {
                        int avail = Math.min(ENERGY_MAX_TRANSFER, energyStorage.getEnergyStored());
                        int accepted = et.getEnergyStorage(null).receiveEnergy(avail, false);
                        if (accepted > 0) {
                            energyStorage.extractEnergyInternal(accepted);
                            changed = true;
                        }
                    } else if (be instanceof RCSTankBlockEntity rcsTank) {
                        int avail = Math.min(500, energyStorage.getEnergyStored());
                        int accepted = rcsTank.energyStorage.receiveEnergy(avail, false);
                        if (accepted > 0) {
                            energyStorage.extractEnergyInternal(accepted);
                            changed = true;
                        }
                    } else if (!(be instanceof FuelingUmbilicalBlockEntity)) {
                        IEnergyStorage target = ship.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, be.getBlockPos(), null);
                        if (target != null && target.canReceive()) {
                            int avail = Math.min(ENERGY_MAX_TRANSFER, energyStorage.getEnergyStored());
                            int accepted = target.receiveEnergy(avail, false);
                            if (accepted > 0) {
                                energyStorage.extractEnergyInternal(accepted);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }
        if (changed) {
            setChanged();
            sendData();
        }
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return fluidTank;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        CompoundTag fTag = new CompoundTag();
        fluidTank.writeToNBT(registries, fTag);
        tag.put("FluidTank", fTag);
        tag.putBoolean("Connected", connectedToShip);
        tag.putBoolean("Detached", detachedByRedstone);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        if (tag.contains("FluidTank")) fluidTank.readFromNBT(registries, tag.getCompound("FluidTank"));
        connectedToShip = tag.getBoolean("Connected");
        detachedByRedstone = tag.getBoolean("Detached");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.fueling_umbilical").withStyle(ChatFormatting.GOLD)));
        String status = detachedByRedstone ? "DETACHED (Redstone)" : (connectedToShip ? "LINKED TO SHIP" : "STANDBY");
        ChatFormatting col = detachedByRedstone ? ChatFormatting.YELLOW : (connectedToShip ? ChatFormatting.GREEN : ChatFormatting.GRAY);
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(status).withStyle(col)));
        tooltip.add(Component.literal("  Fluid: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fluidTank.getFluidAmount() + " / " + fluidTank.getCapacity() + " mB").withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE").withStyle(ChatFormatting.GREEN)));
        return true;
    }
}
