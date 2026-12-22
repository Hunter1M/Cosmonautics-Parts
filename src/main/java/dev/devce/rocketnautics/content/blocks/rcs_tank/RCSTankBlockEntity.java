package dev.devce.rocketnautics.content.blocks.rcs_tank;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.RCSThrusterBlockEntity;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.content.physics.SubLevelFuelMassTracker;
import dev.devce.rocketnautics.registry.RocketTags;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/**
 * Pressurized RCS Propellant Tank with a built-in Atmospheric Recycler.
 * <p>
 * Stores propellant ({@code #rocketnautics:rcs_propellant}) for RCS thrusters.
 * Can supply adjacent RCS thrusters directly (including behind an RCS nozzle) or
 * feed distant thrusters through Create fluid pipes. When powered by FE (e.g., via
 * Copper Wire) in a dimension with an atmosphere, the built-in recycler automatically
 * compresses atmospheric gas to replenish the tank.
 */
public class RCSTankBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int DEFAULT_CAPACITY = 8000;
    public static final int ENERGY_CAPACITY = 16000;
    public static final int ENERGY_MAX_RECEIVE = 500;
    private static final int DIRECT_PUSH_RATE = 20;

    public enum RecyclerStatus {
        REPLENISHING,
        FULL,
        NO_POWER,
        NO_ATMOSPHERE
    }

    public final CustomEnergyStorage energyStorage;
    public final FluidTank propellantTank;

    private RecyclerStatus recyclerStatus = RecyclerStatus.NO_POWER;
    private int syncCooldown = 0;
    private int lastSyncedFluid = -1;
    private int lastSyncedEnergy = -1;
    private RecyclerStatus lastSyncedStatus = null;
    private int pipeScanCooldown = 0;
    private final List<BlockPos> cachedPipeThrusters = new ArrayList<>();
    private static final int MAX_PIPE_SCAN_BLOCKS = 64;

    public RCSTankBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.energyStorage = new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);
        this.propellantTank = new FluidTank(DEFAULT_CAPACITY, RCSTankBlockEntity::isValidPropellant) {
            @Override
            protected void onContentsChanged() {
                setChanged();
            }
        };
    }

    public static boolean isValidPropellant(FluidStack stack) {
        if (stack.isEmpty()) return false;
        return stack.getFluid().is(RocketTags.FluidTags.RCS_PROPELLANT.tag)
                || stack.getFluid().is(RocketTags.FluidTags.OXIDIZER.tag);
    }

    private static Fluid resolveDefaultAtmosphericFluid() {
        Fluid adAstraOxygen = BuiltInRegistries.FLUID.getOptional(
                ResourceLocation.fromNamespaceAndPath("ad_astra", "oxygen")).orElse(Fluids.EMPTY);
        if (adAstraOxygen != Fluids.EMPTY) {
            return adAstraOxygen;
        }
        return Fluids.WATER;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide && Sable.HELPER.getContaining(level, worldPosition) instanceof ServerSubLevel serverSubLevel) {
            SubLevelFuelMassTracker.registerTank(serverSubLevel, this);
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && !level.isClientSide && Sable.HELPER.getContaining(level, worldPosition) instanceof ServerSubLevel serverSubLevel) {
            SubLevelFuelMassTracker.unregisterTank(serverSubLevel, this);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;

        int configuredCap = RocketConfig.SERVER.rcsTankCapacity.getAsInt();
        if (propellantTank.getCapacity() != configuredCap) {
            propellantTank.setCapacity(configuredCap);
            if (propellantTank.getFluidAmount() > configuredCap) {
                propellantTank.getFluid().setAmount(configuredCap);
            }
            setChanged();
        }

        // 1. Built-in atmospheric recycler
        boolean hasAtmo = TransitCompat.hasAtmosphere(level);
        int energyCost = RocketConfig.SERVER.rcsRecyclerEnergyPerTick.getAsInt();
        int fillRate = RocketConfig.SERVER.rcsRecyclerFillPerTick.getAsInt();

        if (propellantTank.getSpace() <= 0) {
            recyclerStatus = RecyclerStatus.FULL;
        } else if (!hasAtmo) {
            recyclerStatus = RecyclerStatus.NO_ATMOSPHERE;
        } else if (energyStorage.getEnergyStored() < energyCost) {
            recyclerStatus = RecyclerStatus.NO_POWER;
        } else {
            if (energyCost > 0) {
                energyStorage.extractEnergyInternal(energyCost);
            }
            Fluid fluid = propellantTank.isEmpty()
                    ? resolveDefaultAtmosphericFluid()
                    : propellantTank.getFluid().getFluid();
            int filled = propellantTank.fill(new FluidStack(fluid, fillRate), IFluidHandler.FluidAction.EXECUTE);
            recyclerStatus = filled > 0 ? RecyclerStatus.REPLENISHING : RecyclerStatus.FULL;
            setChanged();
        }

        // 2. Direct + pressurized pipe-network supply to connected RCS thrusters
        if (--pipeScanCooldown <= 0) {
            pipeScanCooldown = 20;
            refreshConnectedThrusters();
        }
        if (!propellantTank.isEmpty() && !cachedPipeThrusters.isEmpty()) {
            for (BlockPos thrusterPos : cachedPipeThrusters) {
                if (propellantTank.isEmpty()) break;
                if (!level.isLoaded(thrusterPos)) continue;
                BlockEntity be = level.getBlockEntity(thrusterPos);
                if (be instanceof RCSThrusterBlockEntity rcs && !rcs.isRemoved()) {
                    FluidStack available = propellantTank.drain(DIRECT_PUSH_RATE, IFluidHandler.FluidAction.SIMULATE);
                    if (!available.isEmpty()) {
                        int accepted = rcs.propellantTank.fill(available, IFluidHandler.FluidAction.EXECUTE);
                        if (accepted > 0) {
                            propellantTank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
                            setChanged();
                        }
                    }
                }
            }
        }

        // 3. Throttled client sync
        syncCooldown++;
        int currentFluid = propellantTank.getFluidAmount();
        int currentEnergy = energyStorage.getEnergyStored();
        boolean statusChanged = recyclerStatus != lastSyncedStatus;
        boolean amountChanged = Math.abs(currentFluid - lastSyncedFluid) >= 20
                || Math.abs(currentEnergy - lastSyncedEnergy) >= 100;

        if (statusChanged || (amountChanged && syncCooldown >= 10)) {
            syncCooldown = 0;
            lastSyncedFluid = currentFluid;
            lastSyncedEnergy = currentEnergy;
            lastSyncedStatus = recyclerStatus;
            sendData();
        }
    }

    private void refreshConnectedThrusters() {
        cachedPipeThrusters.clear();
        if (level == null) return;

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        visited.add(worldPosition);
        queue.add(worldPosition);

        int scanned = 0;
        while (!queue.isEmpty() && scanned < MAX_PIPE_SCAN_BLOCKS) {
            BlockPos cur = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !level.isLoaded(next)) continue;

                BlockEntity be = level.getBlockEntity(next);
                if (be instanceof RCSThrusterBlockEntity rcs && !rcs.isRemoved()) {
                    cachedPipeThrusters.add(next.immutable());
                    continue;
                }
                if (isFluidPipeBlock(next)) {
                    scanned++;
                    queue.add(next);
                }
            }
        }
    }

    private boolean isFluidPipeBlock(BlockPos pos) {
        if (level == null) return false;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof com.simibubi.create.content.fluids.pipes.FluidPipeBlock
                || state.getBlock() instanceof com.simibubi.create.content.fluids.pipes.EncasedPipeBlock
                || state.getBlock() instanceof com.simibubi.create.content.fluids.pipes.GlassFluidPipeBlock
                || state.getBlock() instanceof com.simibubi.create.content.fluids.pump.PumpBlock) {
            return true;
        }
        // Also traverse any Create SmartBlockEntity with FluidTransportBehaviour (valves, smart pipes, etc.)
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof SmartBlockEntity sbe
                && sbe.getBehaviour(com.simibubi.create.content.fluids.FluidTransportBehaviour.TYPE) != null;
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return propellantTank;
    }

    public RecyclerStatus getRecyclerStatus() {
        return recyclerStatus;
    }

    public int getPropellantStored() {
        return propellantTank.getFluidAmount();
    }

    public int getPropellantCapacity() {
        return propellantTank.getCapacity();
    }

    public double getPropellantFraction() {
        int cap = propellantTank.getCapacity();
        return cap > 0 ? (double) propellantTank.getFluidAmount() / cap : 0.0;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        CompoundTag tankTag = new CompoundTag();
        propellantTank.writeToNBT(registries, tankTag);
        tag.put("PropellantTank", tankTag);
        tag.putInt("PropellantCapacity", propellantTank.getCapacity());
        tag.putString("RecyclerStatus", recyclerStatus.name());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) {
            energyStorage.setEnergy(tag.getInt("Energy"));
        }
        if (tag.contains("PropellantCapacity")) {
            int cap = Math.max(1000, tag.getInt("PropellantCapacity"));
            propellantTank.setCapacity(cap);
        }
        if (tag.contains("PropellantTank")) {
            propellantTank.readFromNBT(registries, tag.getCompound("PropellantTank"));
        }
        if (tag.contains("RecyclerStatus")) {
            try {
                recyclerStatus = RecyclerStatus.valueOf(tag.getString("RecyclerStatus"));
            } catch (IllegalArgumentException ignored) {
                recyclerStatus = RecyclerStatus.NO_POWER;
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.rcs_tank").withStyle(ChatFormatting.GOLD)));

        int stored = propellantTank.getFluidAmount();
        int cap = propellantTank.getCapacity();
        int pct = cap > 0 ? Math.round(((float) stored / cap) * 100.0f) : 0;
        ChatFormatting fluidColor = pct >= 50 ? ChatFormatting.AQUA : (pct >= 15 ? ChatFormatting.YELLOW : ChatFormatting.RED);

        String fluidLabel = propellantTank.isEmpty()
                ? "Empty"
                : propellantTank.getFluid().getHoverName().getString();
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.rcs_propellant").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(Component.literal(stored + " / " + cap + " mB").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" (" + pct + "% " + fluidLabel + ")").withStyle(fluidColor)));

        int energy = energyStorage.getEnergyStored();
        int maxEnergy = energyStorage.getMaxEnergyStored();
        int energyPct = maxEnergy > 0 ? Math.round(((float) energy / maxEnergy) * 100.0f) : 0;
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.energy_stored").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(Component.literal(energy + " / " + maxEnergy + " FE").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" (" + energyPct + "%)").withStyle(
                        energyPct >= 25 ? ChatFormatting.GREEN : ChatFormatting.RED)));

        Component statusText = switch (recyclerStatus) {
            case REPLENISHING -> Component.translatable("gui.rocketnautics.goggles.rcs_recycler_active")
                    .withStyle(ChatFormatting.GREEN);
            case FULL -> Component.translatable("gui.rocketnautics.goggles.rcs_recycler_full")
                    .withStyle(ChatFormatting.AQUA);
            case NO_POWER -> Component.translatable("gui.rocketnautics.goggles.rcs_recycler_no_power")
                    .withStyle(ChatFormatting.RED);
            case NO_ATMOSPHERE -> Component.translatable("gui.rocketnautics.goggles.rcs_recycler_vacuum")
                    .withStyle(ChatFormatting.YELLOW);
        };
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.rcs_recycler").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(statusText));

        return true;
    }
}
