package dev.devce.rocketnautics.content.blocks.forcefield;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Translucent walk-through Forcefield Airlock barrier.
 * Entities pass through freely while Ad Astra's Oxygen Distributor treats it as airtight.
 * Automatically dissipates if its sustaining projector is removed or deactivated.
 */
public class ForcefieldBlock extends Block implements IWrenchable {

    public ForcefieldBlock(Properties properties) {
        super(properties);
    }

    /**
     * Checks whether any active ForcefieldProjector within MAX_RANGE along any cardinal axis
     * owns this block position. Returns true if an unloaded chunk might hold the projector
     * so we never prematurely collapse a live beam across a chunk boundary.
     */
    public static boolean isSustained(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            for (int dist = 1; dist <= ForcefieldProjectorBlockEntity.MAX_RANGE; dist++) {
                BlockPos check = pos.relative(dir, dist);
                if (!level.isLoaded(check)) {
                    return true;
                }
                BlockState state = level.getBlockState(check);
                if (state.getBlock() instanceof ForcefieldProjectorBlock) {
                    if (state.getValue(ForcefieldProjectorBlock.FACING) == dir.getOpposite()) {
                        BlockEntity be = level.getBlockEntity(check);
                        if (be instanceof ForcefieldProjectorBlockEntity proj
                                && !proj.isRemoved()
                                && proj.ownsProjectedPos(pos)) {
                            return true;
                        }
                    }
                    break;
                }
                if (!(state.getBlock() instanceof ForcefieldBlock)) {
                    break;
                }
            }
        }
        return false;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && !isSustained(level, pos)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!level.isClientSide && !isSustained(level, pos)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacentState, Direction side) {
        return adjacentState.is(this) || super.skipRendering(state, adjacentState, side);
    }

    @Override
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }
}
