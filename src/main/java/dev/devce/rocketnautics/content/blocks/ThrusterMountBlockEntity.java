package dev.devce.rocketnautics.content.blocks;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.devce.rocketnautics.registry.RocketBlocks;
import dev.devce.rocketnautics.registry.RocketTags;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.NotNull;
import net.minecraft.world.phys.Vec3;

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import java.util.List;

public class ThrusterMountBlockEntity extends SmartBlockEntity
        implements IHaveGoggleInformation, BlockEntitySubLevelActor, IThruster {

    public boolean hasPipes = false;
    public int pipeType = 0; // 0 = Closed, 1 = Open, 2 = Full-flow, 3 = Expander
    public int nozzleType = 0; // 0 = None, 1 = Copper, 2 = Titanium

    // Tank 1 is strictly fuel, Tank 2 is strictly oxidizer to prevent propellant deadlock
    public final FluidTank tank1 = new FluidTank(1000, this::isRocketFuel);
    public final FluidTank tank2 = new FluidTank(1000, this::isOxidizer);

    private boolean computerEnabled = true;
    public boolean isThrusting = false;
    private boolean lastThrusting = false;
    public ThrustBehaviour thrust;

    public final IFluidHandler combinedFluidHandler = new IFluidHandler() {
        @Override
        public int getTanks() {
            return 2;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tank) {
            if (tank == 0) return tank1.getFluid();
            if (tank == 1) return tank2.getFluid();
            return FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            return (tank == 0 || tank == 1) ? 1000 : 0;
        }

        @Override
        public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
            if (tank == 0) return tank1.isFluidValid(stack);
            if (tank == 1) return tank2.isFluidValid(stack);
            return false;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return 0;
            if (isRocketFuel(resource)) {
                return tank1.fill(resource, action);
            }
            if (isOxidizer(resource)) {
                return tank2.fill(resource, action);
            }
            return 0;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            FluidStack drained = tank1.drain(resource, action);
            if (!drained.isEmpty())
                return drained;
            return tank2.drain(resource, action);
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            FluidStack drained = tank1.drain(maxDrain, action);
            if (!drained.isEmpty())
                return drained;
            return tank2.drain(maxDrain, action);
        }
    };

    public Direction getInput1(Direction facing) {
        if (facing.getAxis() == Direction.Axis.Y)
            return Direction.EAST;
        return facing.getClockWise();
    }

    public Direction getInput2(Direction facing) {
        if (facing.getAxis() == Direction.Axis.Y)
            return Direction.WEST;
        return facing.getCounterClockWise();
    }

    public ScrollValueBehaviour thrustLimit;

    public ThrusterMountBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(
            List<com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour> behaviours) {
        thrust = new ThrustBehaviour(this)
                .withType(ThrustBehaviour.EngineType.ROCKET);

        thrustLimit = new ScrollValueBehaviour(
                Component.translatable("gui.rocketnautics.max_thrust"),
                this,
                new ThrusterMountValueBox());
        thrustLimit.between(0, 200);
        thrustLimit.withFormatter(v -> (v * 50) + " N");
        thrustLimit.setValue(200);

        behaviours.add(thrust);
        behaviours.add(thrustLimit);
    }

    @Override
    public com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour getThrustPower() {
        return thrustLimit;
    }

    @Override
    public boolean isActive() {
        return isThrusting;
    }

    private int ensureThrustLimitRange() {
        int targetMax = Math.max(1, (int) (200 * getThrustModifier()));
        if (thrustLimit != null) {
            thrustLimit.between(0, targetMax);
        }
        return targetMax;
    }

    @Override
    public void setActive(boolean active) {
        this.computerEnabled = active;
        if (active && thrustLimit != null && thrustLimit.getValue() <= 0) {
            int targetMax = ensureThrustLimitRange();
            thrustLimit.setValue(targetMax);
        }
        setChanged();
        sendData();
    }

    @Override
    public void setThrottle(float throttle) {
        if (thrustLimit != null && Float.isFinite(throttle)) {
            int targetMax = ensureThrustLimitRange();
            float c = Math.clamp(throttle, 0.0f, 1.0f);
            int clamped = c > 0.0f ? Math.max(1, Math.min(targetMax, Math.round(c * targetMax))) : 0;
            thrustLimit.setValue(clamped);
            this.computerEnabled = clamped > 0;
            setChanged();
            sendData();
        }
    }

    @Override
    public void setGimbal(double pitch, double yaw) {
    }

    @Override
    public float getFlow() {
        if (!isThrusting || thrustLimit == null) return 0.0f;
        float maxLimit = 200.0f * getThrustModifier();
        return maxLimit > 0 ? Math.clamp(thrustLimit.getValue() / maxLimit, 0.0f, 1.0f) : 0.0f;
    }

    @Override
    public double readValue(String key) {
        if ("active".equals(key) || "ignition".equals(key)) return isActive() ? 1.0 : 0.0;
        if ("thrust".equals(key)) return isThrusting && thrustLimit != null ? thrustLimit.getValue() * 50.0 : 0.0;
        if ("throttle".equals(key)) return getFlow();
        return 0;
    }

    @Override
    public void writeValue(String key, double value) {
        if (!Double.isFinite(value)) return;
        if ("ignition".equals(key) || "active".equals(key)) {
            setActive(value > 0.5);
        } else if ("throttle".equals(key)) {
            setThrottle((float) value);
        } else if ("thrust".equals(key)) {
            setActive(value > 0);
            float maxN = 200.0f * getThrustModifier() * 50.0f;
            setThrottle(maxN > 0 ? (float) (value / maxN) : 0.0f);
        }
    }

    @Override
    public String getPeripheralType() {
        return "modular_thruster";
    }

    private int peripheralId = -1;

    @Override
    public int getPeripheralId() {
        return peripheralId;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            if (peripheralId <= 0) {
                peripheralId = dev.devce.rocketnautics.api.peripherals.EngineIdManager.getNextPeripheralId(level);
                notifyUpdate();
            } else {
                dev.devce.rocketnautics.api.peripherals.EngineIdManager.observePeripheralId(level, peripheralId);
            }
            dev.devce.rocketnautics.api.peripherals.PeripheralRegistry.register(level, this);
        }
    }

    @Override
    public void remove() {
        super.remove();
        if (level != null && !level.isClientSide) {
            dev.devce.rocketnautics.api.peripherals.PeripheralRegistry.unregister(level, this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide) {
            dev.devce.rocketnautics.api.peripherals.PeripheralRegistry.unregister(level, this);
        }
    }

    private java.util.UUID uniqueId = java.util.UUID.randomUUID();

    @Override
    public java.util.UUID getUniqueId() {
        return uniqueId;
    }

    public float getThrustModifier() {
        float nozzleMod = nozzleType == 2 ? 1.3f : 1.0f;
        return switch (pipeType) {
            case 2 -> 2.0f * nozzleMod; // Full-flow
            case 3 -> 0.8f * nozzleMod; // Expander
            case 0 -> 1.0f * nozzleMod; // Closed
            default -> 1.6f * nozzleMod; // Open
        };
    }

    public float getEfficiencyModifier() {
        float nozzleMod = nozzleType == 2 ? 0.9f : 1.0f;
        return switch (pipeType) {
            case 2 -> 0.8f * nozzleMod; // Full-flow: Good
            case 3 -> 0.6f * nozzleMod; // Expander: Amazing
            case 0 -> 1.0f * nozzleMod; // Closed: Standard
            default -> 1.5f * nozzleMod; // Open: Poor
        };
    }

    public float getHeatModifier() {
        float nozzleMod = nozzleType == 2 ? 0.7f : 1.0f;
        return switch (pipeType) {
            case 2 -> 2.5f * nozzleMod; // Full-flow: Extreme
            case 1 -> 0.8f * nozzleMod; // Open: Low
            case 3 -> 0.5f * nozzleMod; // Expander: Very Low
            default -> 1.0f * nozzleMod; // Closed: Standard
        };
    }

    private boolean isRocketFuel(FluidStack stack) {
        return !stack.isEmpty() && stack.is(RocketTags.FluidTags.ROCKET_FUEL.tag);
    }
    private boolean isOxidizer(FluidStack stack) {
        return !stack.isEmpty() && stack.is(RocketTags.FluidTags.OXIDIZER.tag);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, ThrusterMountBlockEntity be) {
        if (level == null)
            return;

        Direction facing = state.getValue(ThrusterMountBlock.FACING);
        Direction exhaustDir = facing.getOpposite();
        BlockPos pipePos = pos.relative(exhaustDir);
        BlockPos nozzlePos = pos.relative(exhaustDir, 2);

        boolean hasPipesInWorld = level.getBlockState(pipePos).is(RocketBlocks.ENGINE_PIPES.get());
        boolean hasNozzleInWorld = level.getBlockState(nozzlePos).is(RocketBlocks.ENGINE_NOZZLE.get());

        be.hasPipes = hasPipesInWorld;
        if (hasNozzleInWorld) {
            BlockState nozzleState = level.getBlockState(nozzlePos);
            be.nozzleType = nozzleState.getValue(EngineNozzleBlock.NOZZLE_TYPE);
        } else {
            be.nozzleType = 0;
        }

        if (hasPipesInWorld) {
            be.pipeType = level.getBlockState(pipePos).getValue(EnginePipesBlock.PIPE_TYPE);
        } else {
            be.pipeType = 0;
        }

        if (!level.isClientSide) {
            boolean tankChanged = false;
            Direction[] horizontalDirs = new Direction[] { Direction.NORTH, Direction.SOUTH, Direction.EAST,
                    Direction.WEST };
            for (Direction d : horizontalDirs) {
                if (d.getAxis() == facing.getAxis())
                    continue;
                BlockPos neighborPos = pos.relative(d);
                if (!level.isLoaded(neighborPos)) continue;
                if (level.getBlockEntity(neighborPos) instanceof ThrusterMountBlockEntity neighbor) {
                    if (neighbor.getBlockState().getValue(ThrusterMountBlock.FACING) == facing) {
                        tankChanged |= balanceTank(be.tank1, neighbor.tank1, neighbor);
                        tankChanged |= balanceTank(be.tank2, neighbor.tank2, neighbor);
                    }
                }
            }

            boolean hasFuel = be.isRocketFuel(be.tank1.getFluid());
            boolean hasOxidizer = be.isOxidizer(be.tank2.getFluid());
            FluidStack fuel = be.tank1.getFluid();

            int targetMax = (int) (200 * be.getThrustModifier());
            if (be.thrustLimit != null) {
                if (be.thrustLimit.getValue() > targetMax) {
                    be.thrustLimit.between(0, targetMax);
                    be.thrustLimit.setValue(targetMax);
                } else if (level.getGameTime() % 20 == 0) {
                    be.thrustLimit.between(0, targetMax);
                }
            }

            boolean canThrust = be.computerEnabled && be.hasPipes && be.nozzleType > 0 && be.thrustLimit != null
                    && be.thrustLimit.getValue() > 0 && hasFuel && hasOxidizer;

            if (canThrust) {
                float baseConsumption = 200.0f;
                float maxLimit = 200 * be.getThrustModifier();
                float throttle = maxLimit > 0 ? Math.clamp(be.thrustLimit.getValue() / maxLimit, 0.0f, 1.0f) : 0f;
                float fuelEfficiency = RocketFuelProperties.forFuel(fuel).consumptionMultiplier();
                int consumption = Math.max(1, (int) Math.ceil(baseConsumption * be.getEfficiencyModifier() * fuelEfficiency * throttle));

                if (be.tank1.getFluidAmount() >= consumption && be.tank2.getFluidAmount() >= consumption) {
                    be.tank1.drain(consumption, IFluidHandler.FluidAction.EXECUTE);
                    be.tank2.drain(consumption, IFluidHandler.FluidAction.EXECUTE);
                    be.isThrusting = true;
                    tankChanged = true;
                } else {
                    be.isThrusting = false;
                }
            } else {
                be.isThrusting = false;
            }

            if (tankChanged) {
                be.setChanged();
                if (level.getGameTime() % 5 == 0) {
                    be.sendData();
                }
            }
            if (be.lastThrusting != be.isThrusting) {
                be.lastThrusting = be.isThrusting;
                be.notifyUpdate();
                be.setChanged();
            }
        }

        be.thrust.withOffset(new Vec3(0.5, 0.5, 0.5).add(
                exhaustDir.getStepX() * 2.5,
                exhaustDir.getStepY() * 2.5,
                exhaustDir.getStepZ() * 2.5));

        float force = 0.0f;
        if (be.isThrusting && be.thrustLimit != null) {
            force = be.thrustLimit.getValue() * 50.0f; // Each step is 50 N
        }

        be.thrust.update(
                force,
                be.getFlow(),
                new Vec3(exhaustDir.getStepX(), exhaustDir.getStepY(), exhaustDir.getStepZ()),
                be.isThrusting && be.nozzleType > 0);

        be.tick();
    }

    private static boolean balanceTank(FluidTank source, FluidTank target, ThrusterMountBlockEntity neighbor) {
        FluidStack ourFluid = source.getFluid();
        if (ourFluid.isEmpty()) return false;
        if (!target.isEmpty() && !target.getFluid().getFluid().isSame(ourFluid.getFluid())) return false;
        int total = source.getFluidAmount() + target.getFluidAmount();
        int avg = total / 2;
        if (source.getFluidAmount() <= avg + 1) return false;
        int toMove = source.getFluidAmount() - avg;
        int accepted = target.fill(source.drain(toMove, IFluidHandler.FluidAction.SIMULATE), IFluidHandler.FluidAction.SIMULATE);
        if (accepted <= 0) return false;
        FluidStack drained = source.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
        target.fill(drained, IFluidHandler.FluidAction.EXECUTE);
        neighbor.setChanged();
        return true;
    }

    @Override
    public void sable$physicsTick(ServerSubLevel serverSubLevel, RigidBodyHandle handle, double deltaTime) {
        thrust.applyPhysicsForce(handle, deltaTime);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("UniqueId", uniqueId);
        tag.putBoolean("HasPipes", hasPipes);
        tag.putInt("PipeType", pipeType);
        tag.putInt("NozzleType", nozzleType);
        tag.putBoolean("IsThrusting", isThrusting);
        tag.putBoolean("ComputerEnabled", computerEnabled);
        tag.put("Tank1", tank1.writeToNBT(registries, new CompoundTag()));
        tag.put("Tank2", tank2.writeToNBT(registries, new CompoundTag()));
        tag.putInt("PeripheralId", peripheralId);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.hasUUID("UniqueId")) {
            uniqueId = tag.getUUID("UniqueId");
        }
        hasPipes = tag.getBoolean("HasPipes");
        pipeType = tag.getInt("PipeType");
        nozzleType = tag.getInt("NozzleType");
        isThrusting = tag.getBoolean("IsThrusting");
        computerEnabled = !tag.contains("ComputerEnabled") || tag.getBoolean("ComputerEnabled");
        if (tag.contains("Tank1"))
            tank1.readFromNBT(registries, tag.getCompound("Tank1"));
        if (tag.contains("Tank2"))
            tank2.readFromNBT(registries, tag.getCompound("Tank2"));
        // Migrate legacy worlds where oxidizer was placed in tank1 or fuel in tank2
        if ((isOxidizer(tank1.getFluid()) && (tank2.isEmpty() || isRocketFuel(tank2.getFluid())))
                || (isRocketFuel(tank2.getFluid()) && tank1.isEmpty())) {
            FluidStack old1 = tank1.getFluid().copy();
            FluidStack old2 = tank2.getFluid().copy();
            tank1.setFluid(old2);
            tank2.setFluid(old1);
        }
        if (tag.contains("PeripheralId")) {
            peripheralId = tag.getInt("PeripheralId");
        } else {
            peripheralId = -1;
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(
                Component.literal("    ").append(Component.translatable(getBlockState().getBlock().getDescriptionId())
                        .withStyle(net.minecraft.ChatFormatting.GOLD)));

        tooltip.add(Component.literal("  Engine ID: ")
                .append(Component.literal(String.valueOf(getPeripheralId())).withStyle(net.minecraft.ChatFormatting.GOLD)));

        if (nozzleType > 0) {
            Component nozzleName = nozzleType == 1 ? Component.translatable("item.rocketnautics.copper_nozzle")
                    : Component.translatable("item.rocketnautics.titanium_nozzle");
            tooltip.add(Component.literal("  Nozzle: ")
                    .append(nozzleName.copy().withStyle(net.minecraft.ChatFormatting.GREEN)));
        }

        if (hasPipes) {
            Component cycle = switch (pipeType) {
                case 0 -> Component.translatable("gui.rocketnautics.cycle.closed");
                case 1 -> Component.translatable("gui.rocketnautics.cycle.open");
                case 2 -> Component.translatable("gui.rocketnautics.cycle.fullflow");
                default -> Component.translatable("gui.rocketnautics.cycle.expander");
            };
            tooltip.add(
                    Component.literal("  Cycle: ").append(cycle.copy().withStyle(net.minecraft.ChatFormatting.AQUA)));
        }

        if (isThrusting) {
            float totalThrust = thrustLimit != null ? (thrustLimit.getValue() * 0.05f) : (10.0f * getThrustModifier());
            FluidStack fuel = tank1.getFluid().is(RocketTags.FluidTags.ROCKET_FUEL.tag) ? tank1.getFluid() : tank2.getFluid();
            float consumptionMultiplier = getEfficiencyModifier() * RocketFuelProperties.forFuel(fuel).consumptionMultiplier();
            tooltip.add(Component.literal("  Thrust: ").append(Component.literal(String.format(java.util.Locale.ROOT, "%.1f kN", totalThrust))
                    .withStyle(net.minecraft.ChatFormatting.YELLOW)));
            tooltip.add(Component.literal("  Efficiency: ")
                    .append(Component.literal(String.format(java.util.Locale.ROOT, "%.1f%%", 100.0f / consumptionMultiplier))
                            .withStyle(net.minecraft.ChatFormatting.AQUA)));
        }

        if (nozzleType > 0 && level != null) {
            Direction facing = getBlockState().getValue(ThrusterMountBlock.FACING);
            net.minecraft.world.level.block.entity.BlockEntity nozzleBe = level
                    .getBlockEntity(worldPosition.relative(facing.getOpposite(), 2));
            if (nozzleBe instanceof EngineNozzleBlockEntity nozzle) {
                if (nozzle.heat > 0.5f) {
                    tooltip.add(Component.literal("  Temperature: ")
                            .append(Component.literal(String.format(java.util.Locale.ROOT, "%.0f°C", 200 + nozzle.heat * 800))
                                    .withStyle(nozzle.heat > 1.2f ? net.minecraft.ChatFormatting.RED
                                            : net.minecraft.ChatFormatting.GOLD)));
                }
            }
        }

        // Tank 1 info
        if (!tank1.getFluid().isEmpty()) {
            tooltip.add(Component.literal("  Tank 1: ")
                    .append(Component
                            .literal(tank1.getFluid().getHoverName().getString() + " (" + tank1.getFluidAmount()
                                    + "/1000 mB)")
                            .withStyle(net.minecraft.ChatFormatting.AQUA)));
        } else {
            tooltip.add(Component.literal("  Tank 1: ")
                    .append(Component.literal("Empty").withStyle(net.minecraft.ChatFormatting.GRAY)));
        }

        // Tank 2 info
        if (!tank2.getFluid().isEmpty()) {
            tooltip.add(Component.literal("  Tank 2: ")
                    .append(Component
                            .literal(tank2.getFluid().getHoverName().getString() + " (" + tank2.getFluidAmount()
                                    + "/1000 mB)")
                            .withStyle(net.minecraft.ChatFormatting.AQUA)));
        } else {
            tooltip.add(Component.literal("  Tank 2: ")
                    .append(Component.literal("Empty").withStyle(net.minecraft.ChatFormatting.GRAY)));
        }

        return true;
    }

    public static class ThrusterMountValueBox
            extends com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform.Sided {
        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            Direction facing = state.getValue(ThrusterMountBlock.FACING);
            if (direction == facing || direction == facing.getOpposite())
                return false;
            Direction in1 = facing.getAxis() == Direction.Axis.Y ? Direction.EAST : facing.getClockWise();
            Direction in2 = in1.getOpposite();
            return direction != in1 && direction != in2;
        }

        @Override
        protected Vec3 getSouthLocation() {
            return net.createmod.catnip.math.VecHelper.voxelSpace(8, 13, 16.05);
        }
    }
}
