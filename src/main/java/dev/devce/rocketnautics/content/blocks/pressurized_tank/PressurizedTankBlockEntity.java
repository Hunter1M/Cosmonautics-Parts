package dev.devce.rocketnautics.content.blocks.pressurized_tank;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.physics.SubLevelFuelMassTracker;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reinforced Titanium Pressurized Ship Tank (16,000 mB).
 * Immune to high-altitude overpressure explosions for deep-space craft.
 */
public class PressurizedTankBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int CAPACITY = 16000;

    public final FluidTank fluidTank = new FluidTank(CAPACITY) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            sendData();
        }
    };

    public PressurizedTankBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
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

    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return fluidTank;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        CompoundTag fTag = new CompoundTag();
        fluidTank.writeToNBT(registries, fTag);
        tag.put("FluidTank", fTag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("FluidTank")) {
            fluidTank.readFromNBT(registries, tag.getCompound("FluidTank"));
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.pressurized_tank").withStyle(ChatFormatting.GOLD)));
        String name = fluidTank.isEmpty() ? "Empty" : fluidTank.getFluid().getHoverName().getString();
        int pct = Math.round((fluidTank.getFluidAmount() * 100.0f) / CAPACITY);
        tooltip.add(Component.literal("  Stored: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fluidTank.getFluidAmount() + " / " + CAPACITY + " mB (" + pct + "% " + name + ")")
                        .withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Hull: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("Overpressure-Rated (Safe at All Altitudes)").withStyle(ChatFormatting.GREEN)));
        return true;
    }
}
