package dev.devce.rocketnautics.content.blocks.docking;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Free-form Spacecraft Docking Port.
 * Place as a single 1x1 block, a 3x3 hollow walk-through airlock ring, or any custom coplanar frame.
 * Opposing rings on different ships (or ship-to-station) lock rigidly via Sable's FixedConstraint
 * and automatically bridge fluids and FE across the dock.
 */
public class DockingPortBlock extends DirectionalBlock implements IWrenchable, IBE<DockingPortBlockEntity>, BlockSubLevelAssemblyListener {

    public static final MapCodec<DockingPortBlock> CODEC = simpleCodec(DockingPortBlock::new);
    public static final BooleanProperty DOCKED = BooleanProperty.create("docked");

    public DockingPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(DOCKED, false));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, DOCKED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getClickedFace())
                .setValue(DOCKED, false);
    }

    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        boolean facingChanged = state.is(newState.getBlock()) && state.getValue(FACING) != newState.getValue(FACING);
        if ((!state.is(newState.getBlock()) || facingChanged) && !level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof DockingPortBlockEntity port) {
                port.onPortRemoved();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(
            net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hitResult) {
        // Allow any mod's wrench (#c:tools/wrench) to undock or rotate the docking port facing
        if (stack.is(net.neoforged.neoforge.common.Tags.Items.TOOLS_WRENCH)) {
            if (!level.isClientSide) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof DockingPortBlockEntity port && port.getController() != null && port.getController().isDocked()) {
                    port.getController().undock(true);
                    player.displayClientMessage(
                            Component.literal("[Docking Port] Undocked!").withStyle(ChatFormatting.YELLOW), true);
                    return net.minecraft.world.ItemInteractionResult.SUCCESS;
                }
                Direction current = state.getValue(FACING);
                Direction[] dirs = Direction.values();
                Direction next = player.isShiftKeyDown()
                        ? hitResult.getDirection()
                        : dirs[(current.ordinal() + 1) % dirs.length];
                if (next == current) {
                    next = dirs[(current.ordinal() + 1) % dirs.length];
                }
                level.setBlock(pos, state.setValue(FACING, next).setValue(DOCKED, false), Block.UPDATE_ALL);
                level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
                player.displayClientMessage(
                        Component.literal("[Docking Port] Facing: " + next.getName().toUpperCase(java.util.Locale.ROOT))
                                .withStyle(ChatFormatting.AQUA), true);
            }
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(context.getClickedPos());
            if (be instanceof DockingPortBlockEntity port && port.getController() != null && port.getController().isDocked()) {
                port.getController().undock(true);
                if (context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(
                            Component.literal("[Docking Port] Undocked!").withStyle(ChatFormatting.YELLOW), true);
                }
                return InteractionResult.SUCCESS;
            }
        }
        return IWrenchable.super.onWrenched(state, context);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof DockingPortBlockEntity port) {
                DockingPortBlockEntity ctrl = port.getController();
                if (ctrl != null) {
                    if (player.isShiftKeyDown() && ctrl.isDocked()) {
                        ctrl.undock(true);
                        player.displayClientMessage(Component.literal("[Docking Port] Released docking clamp!")
                                .withStyle(ChatFormatting.YELLOW), true);
                    } else {
                        String st = ctrl.isDocked() ? "DOCKED (Shift+Click or Redstone to undock)" : "READY (" + ctrl.getRingSize() + "-block ring)";
                        player.displayClientMessage(Component.literal("[Docking Port] " + st)
                                .withStyle(ctrl.isDocked() ? ChatFormatting.GREEN : ChatFormatting.AQUA), true);
                        level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.6f, 1.1f);
                    }
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public Class<DockingPortBlockEntity> getBlockEntityClass() {
        return DockingPortBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends DockingPortBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.DOCKING_PORT.get();
    }

    @Override
    public void beforeMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState newState, BlockPos oldPos, BlockPos newPos) {
        if (originLevel.getBlockEntity(oldPos) instanceof DockingPortBlockEntity port) {
            DockingPortBlockEntity ctrl = port.getController();
            if (ctrl != null && ctrl.isDocked()) {
                ctrl.undock(false);
            }
        }
    }

    @Override
    public void afterMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState newState, BlockPos oldPos, BlockPos newPos) {
        // Sable copies the old block entity NBT to the new plot position. Clear any retained dock
        // state on the moved copy and let the new ring re-scan at its new local coordinates.
        if (resultingLevel.getBlockEntity(newPos) instanceof DockingPortBlockEntity newPort) {
            newPort.resetAfterAssemblyMove();
            newPort.refreshRingNow();
        }
    }
}
