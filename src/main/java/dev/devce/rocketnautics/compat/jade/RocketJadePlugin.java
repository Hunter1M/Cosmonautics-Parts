package dev.devce.rocketnautics.compat.jade;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.content.blocks.RCSThrusterBlock;
import dev.devce.rocketnautics.content.blocks.RCSThrusterBlockEntity;
import dev.devce.rocketnautics.content.blocks.RocketThrusterBlock;
import dev.devce.rocketnautics.content.blocks.RocketThrusterBlockEntity;
import dev.devce.rocketnautics.content.blocks.drain_valve.DrainValveBlock;
import dev.devce.rocketnautics.content.blocks.drain_valve.DrainValveBlockEntity;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlock;
import dev.devce.rocketnautics.content.blocks.rcs_tank.RCSTankBlockEntity;
import dev.devce.rocketnautics.content.blocks.solar.SolarPanelBlock;
import dev.devce.rocketnautics.content.blocks.solar.SolarPanelBlockEntity;
import dev.devce.rocketnautics.content.fluids.ITankPressure;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.Locale;

/**
 * Jade / WAILA tooltip integration for Cosmonautics blocks.
 * Loaded dynamically by Jade only when Jade is installed.
 */
@WailaPlugin
public class RocketJadePlugin implements IWailaPlugin {

    private static final ResourceLocation UID_THRUSTER = RocketNautics.path("jade_thruster");
    private static final ResourceLocation UID_RCS = RocketNautics.path("jade_rcs");
    private static final ResourceLocation UID_RCS_TANK = RocketNautics.path("jade_rcs_tank");
    private static final ResourceLocation UID_SOLAR = RocketNautics.path("jade_solar");
    private static final ResourceLocation UID_VALVE = RocketNautics.path("jade_drain_valve");

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(ThrusterProvider.INSTANCE, RocketThrusterBlock.class);
        registration.registerBlockComponent(RcsProvider.INSTANCE, RCSThrusterBlock.class);
        registration.registerBlockComponent(RcsTankProvider.INSTANCE, RCSTankBlock.class);
        registration.registerBlockComponent(SolarProvider.INSTANCE, SolarPanelBlock.class);
        registration.registerBlockComponent(DrainValveProvider.INSTANCE, DrainValveBlock.class);
    }

    private enum ThrusterProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof RocketThrusterBlockEntity be)) return;
            String fuelName = be.fuelTank.isEmpty() ? "Empty" : be.fuelTank.getFluid().getHoverName().getString();
            tooltip.add(Component.literal("Fuel: " + fuelName + " (" + be.fuelTank.getFluidAmount() + "/" + be.fuelTank.getCapacity() + " mB)")
                    .withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "ISP: %.2fx | Burn: %.2fx",
                    be.getCurrentIspMultiplier(), be.getCurrentEfficiencyMultiplier()))
                    .withStyle(ChatFormatting.AQUA));
        }

        @Override
        public ResourceLocation getUid() {
            return UID_THRUSTER;
        }
    }

    private enum RcsProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof RCSThrusterBlockEntity be)) return;
            int stored = be.propellantTank.getFluidAmount();
            int cap = be.propellantTank.getCapacity();
            tooltip.add(Component.literal("RCS Propellant: " + stored + " / " + cap + " mB")
                    .withStyle(stored > 0 ? ChatFormatting.AQUA : ChatFormatting.RED));
        }

        @Override
        public ResourceLocation getUid() {
            return UID_RCS;
        }
    }

    private enum RcsTankProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof RCSTankBlockEntity be)) return;
            tooltip.add(Component.literal("Propellant: " + be.getPropellantStored() + " / " + be.getPropellantCapacity() + " mB")
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal("Recycler: " + be.getRecyclerStatus().name().replace('_', ' '))
                    .withStyle(be.getRecyclerStatus() == RCSTankBlockEntity.RecyclerStatus.REPLENISHING
                            ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }

        @Override
        public ResourceLocation getUid() {
            return UID_RCS_TANK;
        }
    }

    private enum SolarProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof SolarPanelBlockEntity be)) return;
            tooltip.add(Component.literal(String.format(Locale.ROOT, "Output: %d FE/t (%.0f%%) | Array: %d panels",
                    be.getCurrentGeneration(), be.getEfficiency() * 100.0f, be.getConnectedPanelsCount()))
                    .withStyle(ChatFormatting.YELLOW));
        }

        @Override
        public ResourceLocation getUid() {
            return UID_SOLAR;
        }
    }

    private enum DrainValveProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockEntity() instanceof DrainValveBlockEntity be)) return;
            var tank = be.getTank();
            if (tank instanceof ITankPressure pt) {
                tooltip.add(Component.literal(String.format(Locale.ROOT, "Tank Pressure: %.2f bar%s",
                        pt.getPressure(), be.isPowered() ? " (VENTING)" : ""))
                        .withStyle(pt.getPressure() >= 4.0f ? ChatFormatting.RED : ChatFormatting.AQUA));
            }
        }

        @Override
        public ResourceLocation getUid() {
            return UID_VALVE;
        }
    }
}
