package dev.devce.rocketnautics.compat.computercraft.generic;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import dev.devce.rocketnautics.content.blocks.drain_valve.DrainValveBlockEntity;
import dev.devce.rocketnautics.content.blocks.energy_tank.EnergyTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.solar.SolarPanelBlockEntity;
import dev.devce.rocketnautics.content.fluids.ITankPressure;
import org.jspecify.annotations.NonNull;

import static dev.devce.rocketnautics.RocketNautics.MODID;

/**
 * Generic ComputerCraft peripheral methods for Cosmonautics utility blocks:
 * Solar Panels, Energy Tanks, Drain Valves, and RCS Tanks.
 */
public class RocketMachineMethods implements GenericPeripheral {
    @Override
    public @NonNull PeripheralType getType() {
        return PeripheralType.ofAdditional("rocketnautics_machine");
    }

    @Override
    public @NonNull String id() {
        return MODID + ":machine";
    }

    // --- Solar Panel ---
    @LuaFunction(mainThread = true)
    public final int getGeneration(SolarPanelBlockEntity panel) {
        return panel.getCurrentGeneration();
    }

    @LuaFunction(mainThread = true)
    public final double getEfficiency(SolarPanelBlockEntity panel) {
        return panel.getEfficiency();
    }

    @LuaFunction(mainThread = true)
    public final int getArraySize(SolarPanelBlockEntity panel) {
        return panel.getConnectedPanelsCount();
    }

    @LuaFunction(mainThread = true)
    public final int getArrayGeneration(SolarPanelBlockEntity panel) {
        return panel.getTotalArrayGeneration();
    }

    // --- Energy Tank ---
    @LuaFunction(mainThread = true)
    public final int getClusterEnergy(EnergyTankBlockEntity tank) {
        return tank.getEnergyStorage(null).getEnergyStored();
    }

    @LuaFunction(mainThread = true)
    public final int getClusterCapacity(EnergyTankBlockEntity tank) {
        return tank.getEnergyStorage(null).getMaxEnergyStored();
    }

    @LuaFunction(mainThread = true)
    public final int getClusterSize(EnergyTankBlockEntity tank) {
        return tank.getConnectedCluster().size();
    }

    // --- Drain Valve ---
    @LuaFunction(mainThread = true)
    public final boolean isVenting(DrainValveBlockEntity valve) {
        return valve.isPowered() && valve.getTank() != null;
    }

    @LuaFunction(mainThread = true)
    public final double getTankPressure(DrainValveBlockEntity valve) {
        FluidTankBlockEntity tank = valve.getTank();
        return tank instanceof ITankPressure pt ? pt.getPressure() : 0.0;
    }

    // --- RCS Tank ---
    @LuaFunction(mainThread = true)
    public final int getPropellantStored(RCSTankBlockEntity rcsTank) {
        return rcsTank.getPropellantStored();
    }

    @LuaFunction(mainThread = true)
    public final int getPropellantCapacity(RCSTankBlockEntity rcsTank) {
        return rcsTank.getPropellantCapacity();
    }

    @LuaFunction(mainThread = true)
    public final String getRecyclerStatus(RCSTankBlockEntity rcsTank) {
        return rcsTank.getRecyclerStatus().name();
    }

    @LuaFunction(mainThread = true)
    public final int getRecyclerEnergy(RCSTankBlockEntity rcsTank) {
        return rcsTank.energyStorage.getEnergyStored();
    }

    // --- Docking Port ---
    @LuaFunction(mainThread = true)
    public final boolean isDocked(dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity port) {
        var ctrl = port.getController();
        return ctrl != null && ctrl.isDocked();
    }

    @LuaFunction(mainThread = true)
    public final int getDockingRingSize(dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity port) {
        var ctrl = port.getController();
        return ctrl != null ? ctrl.getRingSize() : port.getRingSize();
    }

    @LuaFunction(mainThread = true)
    public final void undock(dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity port) {
        var ctrl = port.getController();
        if (ctrl != null && ctrl.isDocked()) {
            ctrl.undock(true);
        }
    }

    // --- Monitoring Station ---
    @LuaFunction(mainThread = true)
    public final java.util.Map<String, Object> getShipTelemetry(dev.devce.rocketnautics.content.blocks.monitoring.MonitoringStationBlockEntity station) {
        return station.getTelemetryMap();
    }

    // --- Orbital Laser Drill ---
    @LuaFunction(mainThread = true)
    public final boolean isDrilling(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
        return drill.isDrilling();
    }

    @LuaFunction(mainThread = true)
    public final String getDrillStatus(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
        return drill.getStatusText();
    }

    @LuaFunction(mainThread = true)
    public final String getTargetPlanet(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
        return drill.getPlanetDisplayName();
    }

    @LuaFunction(mainThread = true)
    public final int getTotalMined(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill) {
        return drill.getTotalMined();
    }

    @LuaFunction(mainThread = true)
    public final void setDrillEnabled(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill, boolean enabled) {
        drill.setEnabled(enabled);
    }

    @LuaFunction(mainThread = true)
    public final void setVoidStone(dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity drill, boolean voidStone) {
        drill.setVoidStone(voidStone);
    }

    // --- Cargo Railgun ---
    @LuaFunction(mainThread = true)
    public final int getRailgunChannel(dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity railgun) {
        return railgun.getChannel();
    }

    @LuaFunction(mainThread = true)
    public final void setRailgunChannel(dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity railgun, int channel) {
        railgun.setChannel(channel);
    }

    @LuaFunction(mainThread = true)
    public final boolean isRailgunSendMode(dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity railgun) {
        return railgun.isSendMode();
    }

    @LuaFunction(mainThread = true)
    public final void setRailgunSendMode(dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlockEntity railgun, boolean send) {
        railgun.setSendMode(send);
    }

    // --- Area Gravity Controller ---
    @LuaFunction(mainThread = true)
    public final double getTargetGravity(dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc) {
        return gc.getTargetGravity();
    }

    @LuaFunction(mainThread = true)
    public final void setTargetGravity(dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc, double g) {
        gc.setTargetGravity((float) g);
    }

    @LuaFunction(mainThread = true)
    public final int getGravityRadius(dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc) {
        return gc.getRadius();
    }

    @LuaFunction(mainThread = true)
    public final void setGravityRadius(dev.devce.rocketnautics.content.blocks.gravity.GravityControllerBlockEntity gc, int r) {
        gc.setRadius(r);
    }

    // --- Atmosphere Detector ---
    @LuaFunction(mainThread = true)
    public final boolean isOxygenDetected(dev.devce.rocketnautics.content.blocks.atmosphere.AtmosphereDetectorBlockEntity detector) {
        return detector.isOxygenDetected();
    }

    @LuaFunction(mainThread = true)
    public final boolean isBreachAlarmMode(dev.devce.rocketnautics.content.blocks.atmosphere.AtmosphereDetectorBlockEntity detector) {
        return detector.isBreachAlarmMode();
    }
}
