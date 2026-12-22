package dev.devce.rocketnautics.content.blocks.forcefield;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

public class ForcefieldProjectorBlock extends DirectionalBlock implements IWrenchable, IBE<ForcefieldProjectorBlockEntity> {

    public static final MapCodec<ForcefieldProjectorBlock> CODEC = simpleCodec(ForcefieldProjectorBlock::new);

    public ForcefieldProjectorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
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
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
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
            if (be instanceof ForcefieldProjectorBlockEntity projector) {
                projector.clearField();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public Class<ForcefieldProjectorBlockEntity> getBlockEntityClass() {
        return ForcefieldProjectorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ForcefieldProjectorBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.FORCEFIELD_PROJECTOR.get();
    }
}
