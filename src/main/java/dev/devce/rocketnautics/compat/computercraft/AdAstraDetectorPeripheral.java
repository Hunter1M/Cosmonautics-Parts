package dev.devce.rocketnautics.compat.computercraft;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import earth.terrarium.adastra.api.planets.PlanetApi;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import earth.terrarium.adastra.common.blockentities.machines.DetectorBlockEntity;
import earth.terrarium.adastra.common.blocks.base.MachineBlock;
import earth.terrarium.adastra.common.blocks.machines.DetectorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ComputerCraft peripheral for Ad Astra's Oxygen / Gravity / Temperature Sensor
 * ({@link DetectorBlockEntity}).
 */
public class AdAstraDetectorPeripheral implements IPeripheral {
    private static final double EARTH_GRAVITY_MS2 = 9.807;
    private final DetectorBlockEntity detector;

    public AdAstraDetectorPeripheral(DetectorBlockEntity detector) {
        this.detector = detector;
    }

    @NotNull
    @Override
    public String getType() {
        return "environment_sensor";
    }

    @Nullable
    @Override
    public Object getTarget() {
        return this.detector;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof AdAstraDetectorPeripheral o && o.detector == this.detector;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this.detector);
    }

    private BlockPos samplePos(BlockState state) {
        Direction facing = state.hasProperty(MachineBlock.FACING) ? state.getValue(MachineBlock.FACING) : Direction.UP;
        return detector.getBlockPos().relative(facing);
    }

    @LuaFunction(mainThread = true)
    public final String getMode() {
        BlockState state = detector.getBlockState();
        if (!state.hasProperty(DetectorBlock.DETECTION_TYPE)) {
            return "oxygen";
        }
        return state.getValue(DetectorBlock.DETECTION_TYPE).getSerializedName();
    }

    @LuaFunction(mainThread = true)
    public final void setMode(String mode) throws LuaException {
        if (detector.getLevel() == null || detector.getLevel().isClientSide()) {
            return;
        }
        if (mode == null) {
            throw new LuaException("Expected mode: oxygen, gravity, or temperature");
        }
        String normalized = mode.trim().toLowerCase(Locale.ROOT);
        DetectorBlock.DetectionType target = switch (normalized) {
            case "oxygen", "o2" -> DetectorBlock.DetectionType.OXYGEN;
            case "gravity", "grav" -> DetectorBlock.DetectionType.GRAVITY;
            case "temperature", "temp" -> DetectorBlock.DetectionType.TEMPERATURE;
            default -> throw new LuaException("Invalid mode '" + mode + "'. Valid: oxygen, gravity, temperature");
        };
        BlockState state = detector.getBlockState();
        if (state.hasProperty(DetectorBlock.DETECTION_TYPE) && state.getValue(DetectorBlock.DETECTION_TYPE) != target) {
            detector.getLevel().setBlockAndUpdate(detector.getBlockPos(), state.setValue(DetectorBlock.DETECTION_TYPE, target));
        }
    }

    @LuaFunction(mainThread = true)
    public final boolean isInverted() {
        BlockState state = detector.getBlockState();
        return state.hasProperty(DetectorBlock.INVERTED) && state.getValue(DetectorBlock.INVERTED);
    }

    @LuaFunction(mainThread = true)
    public final void setInverted(boolean inverted) {
        if (detector.getLevel() == null || detector.getLevel().isClientSide()) {
            return;
        }
        BlockState state = detector.getBlockState();
        if (state.hasProperty(DetectorBlock.INVERTED) && state.getValue(DetectorBlock.INVERTED) != inverted) {
            detector.getLevel().setBlockAndUpdate(detector.getBlockPos(), state.setValue(DetectorBlock.INVERTED, inverted));
        }
    }

    @LuaFunction(mainThread = true)
    public final boolean isTriggered() {
        BlockState state = detector.getBlockState();
        return state.hasProperty(DetectorBlock.POWERED) && state.getValue(DetectorBlock.POWERED);
    }

    @LuaFunction(mainThread = true)
    public final boolean hasOxygen() {
        if (!(detector.getLevel() instanceof ServerLevel serverLevel)) {
            return false;
        }
        return detector.hasOxygen(serverLevel, detector.getBlockPos(), false);
    }

    @LuaFunction(mainThread = true)
    public final boolean hasNormalGravity() {
        if (!(detector.getLevel() instanceof ServerLevel serverLevel)) {
            return false;
        }
        return detector.hasNormalGravity(serverLevel, detector.getBlockPos(), false);
    }

    @LuaFunction(mainThread = true)
    public final boolean hasSafeTemperature() {
        if (!(detector.getLevel() instanceof ServerLevel serverLevel)) {
            return false;
        }
        return detector.hasSafeTemperature(serverLevel, detector.getBlockPos(), false);
    }

    @LuaFunction(mainThread = true)
    public final double getGravityG() {
        if (detector.getLevel() == null) {
            return 0.0;
        }
        return GravityApi.API.getGravity(detector.getLevel(), samplePos(detector.getBlockState()));
    }

    @LuaFunction(mainThread = true)
    public final double getGravity() {
        return getGravityG() * EARTH_GRAVITY_MS2;
    }

    @LuaFunction(mainThread = true)
    public final double getTemperature() {
        if (detector.getLevel() == null) {
            return 0.0;
        }
        return TemperatureApi.API.getTemperature(detector.getLevel(), samplePos(detector.getBlockState()));
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getEnvironment() {
        Map<String, Object> data = new LinkedHashMap<>();
        BlockState state = detector.getBlockState();
        data.put("mode", getMode());
        data.put("inverted", isInverted());
        data.put("triggered", isTriggered());
        if (detector.getLevel() instanceof ServerLevel serverLevel) {
            BlockPos pos = detector.getBlockPos();
            BlockPos sample = samplePos(state);
            double gravityG = GravityApi.API.getGravity(serverLevel, sample);
            data.put("hasOxygen", detector.hasOxygen(serverLevel, pos, false));
            data.put("hasNormalGravity", detector.hasNormalGravity(serverLevel, pos, false));
            data.put("hasSafeTemperature", detector.hasSafeTemperature(serverLevel, pos, false));
            data.put("gravityG", gravityG);
            data.put("gravity", gravityG * EARTH_GRAVITY_MS2);
            data.put("temperature", (double) TemperatureApi.API.getTemperature(serverLevel, sample));
            data.put("dimension", serverLevel.dimension().location().toString());
            data.put("isSpace", PlanetApi.API.isSpace(serverLevel));
        }
        return data;
    }
}
