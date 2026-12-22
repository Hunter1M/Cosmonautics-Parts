package dev.devce.rocketnautics.content.blocks.nuclear;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.AbstractThrusterBlockEntity;
import dev.devce.rocketnautics.content.blocks.ThrustBehaviour;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.List;
import java.util.Locale;

/**
 * High-thrust Hydrogen Thruster (Space Engineers style).
 * Burns hydrogen fuel (#rocketnautics:hydrogen_fuel) with strong all-environment thrust:
 * 1.0x in atmosphere (1500 N) and 1.25x in vacuum (1875 N).
 */
public class NuclearThrusterBlockEntity extends AbstractThrusterBlockEntity {

    public static final double BASE_THRUST_N = 1500.0;
    public static final double VACUUM_THRUST_MULT = 1.25;
    public static final double ATMO_THRUST_MULT = 1.0;
    public static final int MAX_BURN_MB_PER_TICK = 12;

    public ThrustBehaviour thrust;
    public final FluidTank propellantTank = new FluidTank(4000, NuclearThrusterBlockEntity::isValidHydrogenFuel) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    public static boolean isValidHydrogenFuel(FluidStack stack) {
        if (stack.isEmpty()) return false;
        return stack.getFluid().is(dev.devce.rocketnautics.registry.RocketTags.FluidTags.HYDROGEN_FUEL.tag);
    }

    private boolean currentlyBurning = false;
    private boolean computerActive = false;
    private float computerThrottle = 1.0f;
    private float currentThrottle = 0.0f;
    private double lastEffectiveThrust = 0.0;
    private int syncCooldown = 0;
    private int lastSyncedPropellant = -1;

    public NuclearThrusterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static double computeEnvironmentThrustMultiplier(boolean isVacuum) {
        return isVacuum ? VACUUM_THRUST_MULT : ATMO_THRUST_MULT;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        thrust = new ThrustBehaviour(this)
                .withType(ThrustBehaviour.EngineType.ROCKET)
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

        Direction facing = getBlockState().getValue(NuclearThrusterBlock.FACING);
        boolean isVacuum = TransitCompat.isVacuum(level);
        double envMult = computeEnvironmentThrustMultiplier(isVacuum);

        if (!level.isClientSide) {
            boolean commanded = level.hasNeighborSignal(worldPosition) || computerActive;
            float throttle = computerActive
                    ? Math.clamp(computerThrottle, 0.0f, 1.0f)
                    : Math.clamp(level.getBestNeighborSignal(worldPosition) / 15.0f, 0.0f, 1.0f);

            boolean active = false;
            double effectiveThrust = 0.0;
            float appliedThrottle = 0.0f;

            if (commanded && throttle > 0.01f) {
                int burn = Math.max(1, (int) Math.round(MAX_BURN_MB_PER_TICK * throttle));
                FluidStack sim = propellantTank.drain(burn, IFluidHandler.FluidAction.SIMULATE);
                if (sim.getAmount() >= burn) {
                    propellantTank.drain(burn, IFluidHandler.FluidAction.EXECUTE);
                    active = true;
                    appliedThrottle = throttle;
                    effectiveThrust = BASE_THRUST_N * envMult * throttle;
                }
            }

            lastEffectiveThrust = effectiveThrust;
            currentThrottle = appliedThrottle;
            int currentPropellant = propellantTank.getFluidAmount();
            boolean propellantChanged = Math.abs(currentPropellant - lastSyncedPropellant) >= 100
                    || (currentPropellant == 0 && lastSyncedPropellant > 0);
            if (active != currentlyBurning || ((active || propellantChanged) && ++syncCooldown >= 10)) {
                currentlyBurning = active;
                lastSyncedPropellant = currentPropellant;
                syncCooldown = 0;
                sendData();
            }
        }

        boolean active = isActive();
        thrust.withOffset(new Vec3(0.5, 0.5, 0.5).add(facing.getStepX() * 0.5, facing.getStepY() * 0.5, facing.getStepZ() * 0.5));
        thrust.update(
                active ? (float) lastEffectiveThrust : 0.0f,
                active ? currentThrottle : 0.0f,
                new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()),
                active
        );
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
        return currentlyBurning;
    }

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
    }

    @Override
    public float getFlow() {
        return currentlyBurning ? currentThrottle : 0.0f;
    }

    @Override
    public double readValue(String key) {
        if ("active".equals(key) || "ignition".equals(key)) return currentlyBurning ? 1.0 : 0.0;
        if ("thrust".equals(key)) return currentlyBurning ? lastEffectiveThrust : 0.0;
        if ("throttle".equals(key)) return currentlyBurning ? currentThrottle : 0.0;
        if ("propellant".equals(key)) return propellantTank.getFluidAmount();
        return 0.0;
    }

    @Override
    public void writeValue(String key, double value) {
        if (!Double.isFinite(value)) return;
        if ("active".equals(key) || "ignition".equals(key)) setActive(value > 0.5);
        else if ("throttle".equals(key)) setThrottle((float) value);
        else if ("thrust".equals(key)) {
            double maxN = BASE_THRUST_N * computeEnvironmentThrustMultiplier(level != null && TransitCompat.isVacuum(level));
            setThrottle(maxN > 0.0 ? (float) (value / maxN) : 0.0f);
        }
    }

    @Override
    public String getPeripheralType() {
        return "hydrogen_thruster";
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("Burning", currentlyBurning);
        tag.putBoolean("ComputerActive", computerActive);
        tag.putFloat("ComputerThrottle", computerThrottle);
        tag.putFloat("CurrentThrottle", currentThrottle);
        tag.putDouble("Thrust", lastEffectiveThrust);
        CompoundTag fTag = new CompoundTag();
        propellantTank.writeToNBT(registries, fTag);
        tag.put("Propellant", fTag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        currentlyBurning = tag.getBoolean("Burning");
        computerActive = tag.getBoolean("ComputerActive");
        computerThrottle = tag.getFloat("ComputerThrottle");
        currentThrottle = tag.contains("CurrentThrottle") ? tag.getFloat("CurrentThrottle") : (currentlyBurning ? 1.0f : 0.0f);
        lastEffectiveThrust = tag.getDouble("Thrust");
        if (tag.contains("Propellant")) propellantTank.readFromNBT(registries, tag.getCompound("Propellant"));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean vac = level != null && TransitCompat.isVacuum(level);
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.nuclear_thruster").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(currentlyBurning ? "ACTIVE" : "STANDBY")
                        .withStyle(currentlyBurning ? ChatFormatting.GREEN : ChatFormatting.RED)));
        tooltip.add(Component.literal("  Environment: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(vac ? "VACUUM (1.25x Boost)" : "ATMOSPHERE (1.0x Full Thrust)")
                        .withStyle(vac ? ChatFormatting.AQUA : ChatFormatting.GREEN)));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "  Thrust: %.0f N | Hydrogen: %d / %d mB",
                currentlyBurning ? lastEffectiveThrust : 0.0, propellantTank.getFluidAmount(), propellantTank.getCapacity()))
                .withStyle(ChatFormatting.WHITE));
        return true;
    }
}
