package dev.devce.rocketnautics.content.blocks;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import java.util.List;

public class RCSThrusterBlockEntity extends AbstractThrusterBlockEntity {
    public static final int PROPELLANT_BUFFER_CAPACITY = 500;
    private static final int BACK_PULL_RATE = 20;

    public ThrustBehaviour thrust;
    public boolean currentlyBurning = false;
    private boolean computerActive = false;
    private int syncCooldown = 0;
    private int lastSyncedPropellant = -1;

    public final FluidTank propellantTank = new FluidTank(PROPELLANT_BUFFER_CAPACITY, RCSTankBlockEntity::isValidPropellant) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    public RCSThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        thrust = new ThrustBehaviour(this)
                .withType(ThrustBehaviour.EngineType.RCS)
                .withOffset(new Vec3(0.5, 0.5, 0.5));
        behaviours.add(thrust);
    }

    @Override
    public ScrollValueBehaviour getThrustPower() {
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;

        Direction facing = getThrustDirection();

        if (!level.isClientSide) {
            pullPropellantFromBehind(facing);

            boolean commanded = isCommandedActive();
            boolean requiresPropellant = RocketConfig.SERVER.rcsRequiresPropellant.getAsBoolean();
            double requestedThrust = commanded ? calculateRcsThrust() : 0.0;
            boolean active = false;

            if (commanded && requestedThrust > 0.0) {
                if (!requiresPropellant) {
                    active = true;
                } else {
                    int maxRate = RocketConfig.SERVER.rcsConsumptionPerTick.getAsInt();
                    int needed = Math.max(1, (int) Math.round(maxRate * (requestedThrust / 105.0)));
                    FluidStack drained = propellantTank.drain(needed, IFluidHandler.FluidAction.SIMULATE);
                    if (drained.getAmount() >= needed) {
                        propellantTank.drain(needed, IFluidHandler.FluidAction.EXECUTE);
                        active = true;
                    }
                }
            }

            syncCooldown++;
            int currentPropellant = propellantTank.getFluidAmount();
            boolean propellantChanged = Math.abs(currentPropellant - lastSyncedPropellant) >= 10
                    || (currentPropellant == 0 && lastSyncedPropellant > 0)
                    || (currentPropellant > 0 && lastSyncedPropellant == 0);
            if (active != currentlyBurning || (propellantChanged && syncCooldown >= 10)) {
                currentlyBurning = active;
                lastSyncedPropellant = currentPropellant;
                syncCooldown = 0;
                sendData();
            }
        }

        boolean active = isActive();
        thrust.withOffset(new Vec3(0.5, 0.5, 0.5).add(facing.getStepX() * 0.5, facing.getStepY() * 0.5, facing.getStepZ() * 0.5));
        thrust.update(
                active ? (float) calculateRcsThrust() : 0.0f,
                active ? 1.0f : 0.0f,
                new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()),
                active
        );
    }

    private void pullPropellantFromBehind(Direction facing) {
        if (level == null || propellantTank.getSpace() <= 0) return;
        Direction behindDir = facing.getOpposite();
        BlockPos behindPos = worldPosition.relative(behindDir);
        if (!level.isLoaded(behindPos)) return;
        IFluidHandler source = level.getCapability(Capabilities.FluidHandler.BLOCK, behindPos, facing);
        if (source == null) return;
        int toPull = Math.min(BACK_PULL_RATE, propellantTank.getSpace());
        FluidStack sim = source.drain(toPull, IFluidHandler.FluidAction.SIMULATE);
        if (!sim.isEmpty() && RCSTankBlockEntity.isValidPropellant(sim)) {
            int accepted = propellantTank.fill(sim, IFluidHandler.FluidAction.EXECUTE);
            if (accepted > 0) {
                source.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    private boolean isCommandedActive() {
        if (level == null) return false;
        return level.hasNeighborSignal(worldPosition) || computerActive;
    }

    public boolean hasPropellant() {
        return !propellantTank.isEmpty();
    }

    @Override
    public void sable$physicsTick(ServerSubLevel serverSubLevel, RigidBodyHandle handle, double deltaTime) {
        thrust.applyPhysicsForce(handle, deltaTime);
    }

    @Override
    public int getWarmupTime() {
        return 0;
    }

    @Override
    public boolean isActive() {
        if (level == null) return false;
        if (level.isClientSide) return currentlyBurning;
        return currentlyBurning;
    }

    private float computerThrottle = 0.0f;

    @Override
    public void setActive(boolean active) {
        this.computerActive = active;
        if (active && this.computerThrottle <= 0.0f) {
            this.computerThrottle = 1.0f;
        }
        notifyUpdate();
    }

    @Override
    public void setThrottle(float throttle) {
        float clamped = Float.isFinite(throttle) ? Math.clamp(throttle, 0.0f, 1.0f) : 0.0f;
        this.computerThrottle = clamped;
        this.computerActive = clamped > 0.0f;
        notifyUpdate();
    }

    @Override
    public void setGimbal(double pitch, double yaw) {
        // RCS has no gimbal
    }

    @Override
    public float getFlow() {
        if (!isActive()) return 0.0f;
        return (float) Math.clamp(calculateRcsThrust() / 105.0, 0.0, 1.0);
    }

    @Override
    public double readValue(String key) {
        if ("active".equals(key) || "ignition".equals(key)) return isActive() ? 1.0 : 0.0;
        if ("thrust".equals(key)) return isActive() ? calculateRcsThrust() : 0.0;
        if ("throttle".equals(key)) return computerActive ? computerThrottle : getFlow();
        if ("propellant".equals(key)) return propellantTank.getFluidAmount();
        if ("propellant_capacity".equals(key)) return propellantTank.getCapacity();
        if ("propellant_pct".equals(key)) return propellantTank.getCapacity() > 0
                ? (double) propellantTank.getFluidAmount() / propellantTank.getCapacity() : 0.0;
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
            setActive(value > 0.0);
            setThrottle((float) (value / 105.0));
        }
    }

    private double calculateRcsThrust() {
        if (level == null) return 0;

        double maxThrust = 105.0;

        if (computerActive) {
            return Math.clamp(computerThrottle, 0.0f, 1.0f) * maxThrust;
        }

        return Math.min(7 * level.getBestNeighborSignal(worldPosition), maxThrust);
    }

    public Direction getThrustDirection() {
        return getBlockState().getValue(RocketThrusterBlock.FACING);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("Burning", currentlyBurning);
        tag.putBoolean("ComputerActive", computerActive);
        tag.putFloat("ComputerThrottle", computerThrottle);
        CompoundTag tankTag = new CompoundTag();
        propellantTank.writeToNBT(registries, tankTag);
        tag.put("PropellantTank", tankTag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        currentlyBurning = tag.getBoolean("Burning");
        computerActive = tag.getBoolean("ComputerActive");
        computerThrottle = tag.getFloat("ComputerThrottle");
        if (tag.contains("PropellantTank")) {
            propellantTank.readFromNBT(registries, tag.getCompound("PropellantTank"));
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable(getBlockState().getBlock().getDescriptionId()).withStyle(ChatFormatting.GOLD)));

        tooltip.add(Component.literal("  Engine ID: ")
                .append(Component.literal(String.valueOf(getPeripheralId())).withStyle(ChatFormatting.GOLD)));

        tooltip.add(Component.literal("  ").append(Component.translatable("rocketnautics.goggles.status")).append(": ")
                .append(isActive() ? Component.translatable("rocketnautics.goggles.active").withStyle(ChatFormatting.GREEN) :
                        Component.translatable("rocketnautics.goggles.inactive").withStyle(ChatFormatting.RED)));

        double thrustForce = isActive() ? calculateRcsThrust() : 0.0;
        tooltip.add(Component.literal("  ").append(Component.translatable("rocketnautics.goggles.thrust")).append(": ")
                .append(Component.literal(String.format(java.util.Locale.ROOT, "%.1f N", thrustForce)).withStyle(ChatFormatting.GOLD)));

        int stored = propellantTank.getFluidAmount();
        int cap = propellantTank.getCapacity();
        ChatFormatting propColor = stored > 0 ? ChatFormatting.AQUA : ChatFormatting.RED;
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.rcs_propellant").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(Component.literal(stored + " / " + cap + " mB").withStyle(propColor)));

        if (stored <= 0 && RocketConfig.SERVER.rcsRequiresPropellant.getAsBoolean()) {
            tooltip.add(Component.literal("  ")
                    .append(Component.translatable("gui.rocketnautics.goggles.rcs_no_propellant").withStyle(ChatFormatting.RED)));
        }

        return true;
    }

    @Override
    public String getPeripheralType() {
        return "rcs";
    }
}
