package dev.devce.rocketnautics.compat.computercraft;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ComputerCraft peripheral for Ad Astra's Gravity Normalizer.
 */
public class AdAstraGravityNormalizerPeripheral implements IPeripheral {
    private final GravityNormalizerBlockEntity be;

    public AdAstraGravityNormalizerPeripheral(GravityNormalizerBlockEntity be) {
        this.be = be;
    }

    @Override
    public String getType() {
        return "gravity_normalizer";
    }

    @Nullable
    @Override
    public Object getTarget() {
        return this.be;
    }

    @LuaFunction(mainThread = true)
    public final int getDistributedBlocks() {
        return be.distributedBlocksCount();
    }

    @LuaFunction(mainThread = true)
    public final int getBlockLimit() {
        return be.distributedBlocksLimit();
    }

    @LuaFunction(mainThread = true)
    public final long getEnergyPerTick() {
        return be.energyPerTick();
    }

    @LuaFunction(mainThread = true)
    public final double getTargetGravity() {
        return be.targetGravity();
    }

    @LuaFunction(mainThread = true)
    public final void setTargetGravity(double gravity) {
        if (!Double.isFinite(gravity)) return;
        float clamped = (float) Math.clamp(gravity, 0.0, 2.0);
        be.setTargetGravity(clamped);
        be.setChanged();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("distributedBlocks", be.distributedBlocksCount());
        map.put("blockLimit", be.distributedBlocksLimit());
        map.put("energyPerTick", be.energyPerTick());
        map.put("targetGravity", (double) be.targetGravity());
        var energy = be.getEnergy(null);
        if (energy != null) {
            map.put("energyStored", energy.getStoredAmount());
            map.put("energyCapacity", energy.getCapacity());
        }
        return map;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof AdAstraGravityNormalizerPeripheral o && o.be == this.be;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this.be);
    }
}
