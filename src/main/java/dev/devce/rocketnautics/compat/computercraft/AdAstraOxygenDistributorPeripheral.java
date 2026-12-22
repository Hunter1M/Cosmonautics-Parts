package dev.devce.rocketnautics.compat.computercraft;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ComputerCraft peripheral for Ad Astra's Oxygen Distributor.
 */
public class AdAstraOxygenDistributorPeripheral implements IPeripheral {
    private final OxygenDistributorBlockEntity be;

    public AdAstraOxygenDistributorPeripheral(OxygenDistributorBlockEntity be) {
        this.be = be;
    }

    @Override
    public String getType() {
        return "oxygen_distributor";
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
    public final double getFluidPerTick() {
        return be.fluidPerTick();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() {
        Map<String, Object> map = new LinkedHashMap<>();
        int count = be.distributedBlocksCount();
        int limit = be.distributedBlocksLimit();
        map.put("distributedBlocks", count);
        map.put("blockLimit", limit);
        map.put("sealed", count > 0 && count < limit);
        map.put("energyPerTick", be.energyPerTick());
        map.put("fluidPerTick", (double) be.fluidPerTick());
        var energy = be.getEnergy(null);
        if (energy != null) {
            map.put("energyStored", energy.getStoredAmount());
            map.put("energyCapacity", energy.getCapacity());
        }
        return map;
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof AdAstraOxygenDistributorPeripheral o && o.be == this.be;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this.be);
    }
}
