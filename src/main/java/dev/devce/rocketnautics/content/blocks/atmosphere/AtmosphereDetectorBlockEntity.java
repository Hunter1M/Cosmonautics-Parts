package dev.devce.rocketnautics.content.blocks.atmosphere;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Atmosphere & Cabin Pressure Detector.
 * Samples adjacent open air blocks for breathable oxygen (integrating directly with
 * Ad Astra's OxygenApi when installed) and emits a Redstone signal either on
 * hull breach (vacuum detected) or when oxygen is present.
 */
public class AtmosphereDetectorBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    private boolean breachAlarmMode = true;
    private boolean oxygenDetected = false;
    private int checkTicker = 0;

    public AtmosphereDetectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public boolean isBreachAlarmMode() {
        return breachAlarmMode;
    }

    public boolean isOxygenDetected() {
        return oxygenDetected;
    }

    public boolean toggleBreachAlarmMode() {
        breachAlarmMode = !breachAlarmMode;
        evaluateAndApply();
        setChanged();
        sendData();
        return breachAlarmMode;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;

        if (++checkTicker >= 10) {
            checkTicker = 0;
            evaluateAndApply();
        }
    }

    private void evaluateAndApply() {
        if (level == null || level.isClientSide) return;

        boolean hasO2 = false;
        if (TransitCompat.hasBreathableOxygen(level)) {
            hasO2 = true;
        } else {
            var sub = Sable.HELPER.getContaining(level, worldPosition);
            ServerSubLevel ship = sub instanceof ServerSubLevel ssl ? ssl : null;
            for (Direction dir : Direction.values()) {
                BlockPos sample = worldPosition.relative(dir);
                if (!level.getBlockState(sample).isSolidRender(level, sample)) {
                    if (TransitCompat.hasBreathableOxygenAt(level, sample)
                            || (ship != null && TransitCompat.isShipCabinOxygenated(ship, sample))) {
                        hasO2 = true;
                        break;
                    }
                }
            }
        }

        boolean shouldPower = breachAlarmMode ? !hasO2 : hasO2;
        boolean stateChanged = (hasO2 != oxygenDetected);
        oxygenDetected = hasO2;

        BlockState state = getBlockState();
        if (state.hasProperty(AtmosphereDetectorBlock.POWERED)
                && state.getValue(AtmosphereDetectorBlock.POWERED) != shouldPower) {
            level.setBlock(worldPosition, state.setValue(AtmosphereDetectorBlock.POWERED, shouldPower), Block.UPDATE_ALL);
            level.updateNeighborsAt(worldPosition, state.getBlock());
            stateChanged = true;
        }

        if (stateChanged) {
            setChanged();
            sendData();
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("BreachAlarmMode", breachAlarmMode);
        tag.putBoolean("OxygenDetected", oxygenDetected);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("BreachAlarmMode")) breachAlarmMode = tag.getBoolean("BreachAlarmMode");
        oxygenDetected = tag.getBoolean("OxygenDetected");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.atmosphere_detector").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Atmosphere: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(oxygenDetected ? "BREATHABLE OXYGEN" : "VACUUM / NO OXYGEN")
                        .withStyle(oxygenDetected ? ChatFormatting.GREEN : ChatFormatting.RED)));
        tooltip.add(Component.literal("  Mode: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(breachAlarmMode ? "Breach Alarm (Signal on Vacuum)" : "Oxygen Present (Signal on Air)")
                        .withStyle(ChatFormatting.AQUA)));
        boolean powered = getBlockState().hasProperty(AtmosphereDetectorBlock.POWERED)
                && getBlockState().getValue(AtmosphereDetectorBlock.POWERED);
        tooltip.add(Component.literal("  Redstone Output: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(powered ? "15 (ACTIVE)" : "0 (OFF)")
                        .withStyle(powered ? ChatFormatting.YELLOW : ChatFormatting.DARK_GRAY)));
        return true;
    }
}
