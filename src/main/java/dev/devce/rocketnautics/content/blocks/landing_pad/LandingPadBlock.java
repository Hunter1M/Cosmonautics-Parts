package dev.devce.rocketnautics.content.blocks.landing_pad;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class LandingPadBlock extends Block implements IWrenchable, IBE<LandingPadBlockEntity> {

    public LandingPadBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!level.isClientSide && level instanceof ServerLevel sl && !state.is(oldState.getBlock())) {
            BlockEntity be = level.getBlockEntity(pos);
            String name = be instanceof LandingPadBlockEntity pad ? pad.getPadName() : ("Pad " + pos.getX() + "," + pos.getZ());
            LandingPadRegistry.get(sl).register(pos, name);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide && level instanceof ServerLevel sl && !state.is(newState.getBlock())) {
            LandingPadRegistry.get(sl).unregister(pos);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hitResult) {
        if (stack.is(Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME)) {
            if (!level.isClientSide && level instanceof ServerLevel sl) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof LandingPadBlockEntity pad) {
                    String newName = stack.getHoverName().getString();
                    pad.setPadName(newName);
                    LandingPadRegistry.get(sl).register(pos, newName);
                    player.displayClientMessage(Component.literal("[Landing Pad] Renamed to: " + newName)
                            .withStyle(ChatFormatting.GREEN), true);
                    level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof LandingPadBlockEntity pad) {
                player.displayClientMessage(Component.literal("[Landing Pad] " + pad.getPadName()
                        + " @ [" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] (Active Guidance Beacon)")
                        .withStyle(ChatFormatting.AQUA), true);
                level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.6f, 1.0f);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public Class<LandingPadBlockEntity> getBlockEntityClass() {
        return LandingPadBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends LandingPadBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.LANDING_PAD.get();
    }
}
