package dev.devce.rocketnautics.content.blocks.railgun;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class CargoRailgunBlock extends DirectionalBlock implements IBE<CargoRailgunBlockEntity>, IWrenchable {

    public static final MapCodec<CargoRailgunBlock> CODEC = simpleCodec(CargoRailgunBlock::new);
    private static final VoxelShape SHAPE_Y = Block.box(1, 0, 1, 15, 16, 15);
    private static final VoxelShape SHAPE_Z = Block.box(1, 1, 0, 15, 15, 16);
    private static final VoxelShape SHAPE_X = Block.box(0, 1, 1, 16, 15, 15);

    public CargoRailgunBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction dir = (context.getPlayer() != null && context.getPlayer().isShiftKeyDown())
                ? context.getNearestLookingDirection().getOpposite()
                : context.getClickedFace();
        return defaultBlockState().setValue(FACING, dir);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING).getAxis()) {
            case X -> SHAPE_X;
            case Z -> SHAPE_Z;
            case Y -> SHAPE_Y;
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof net.minecraft.server.level.ServerPlayer sp
                && level.getBlockEntity(pos) instanceof CargoRailgunBlockEntity be) {
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
            level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.5f, 1.2f);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof CargoRailgunBlockEntity be) {
                for (int i = 0; i < be.inventory.getSlots(); i++) {
                    ItemStack stack = be.inventory.getStackInSlot(i);
                    if (!stack.isEmpty()) {
                        Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack.copy());
                    }
                }
            }
        }
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<CargoRailgunBlockEntity> getBlockEntityClass() {
        return CargoRailgunBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CargoRailgunBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.CARGO_RAILGUN.get();
    }
}
