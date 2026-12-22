package dev.devce.rocketnautics.content.blocks.landing_pad;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class LandingPadBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    private String padName = "";

    public LandingPadBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level instanceof ServerLevel sl) {
            LandingPadRegistry.get(sl).register(worldPosition, getPadName());
        }
    }

    public String getPadName() {
        if (padName == null || padName.isBlank()) {
            return "Pad " + worldPosition.getX() + "," + worldPosition.getZ();
        }
        return padName;
    }

    public void setPadName(String name) {
        this.padName = name != null ? name.trim() : "";
        setChanged();
        sendData();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putString("PadName", padName != null ? padName : "");
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        padName = tag.getString("PadName");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.landing_pad").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Beacon: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(getPadName()).withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Use a Name Tag to rename; ships descending nearby auto-align to this pad.")
                .withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
