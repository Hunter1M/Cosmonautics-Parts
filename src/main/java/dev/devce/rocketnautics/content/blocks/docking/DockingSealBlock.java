package dev.devce.rocketnautics.content.blocks.docking;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible, walk-through, airtight pressure seal placed automatically inside the
 * hollow interior of a docked {@link DockingPortBlock} ring (e.g., the center of a 3x3 ring).
 * Tagged in {@code #ad_astra:blocks_flood_fill} so both Ad Astra Oxygen Distributors
 * and Cosmonautics cabin seal checks recognize docked ships as airtight while letting
 * players and items pass through freely.
 */
public class DockingSealBlock extends Block {

    public DockingSealBlock(Properties properties) {
        super(properties);
    }

    /**
     * Checks whether any docked {@link DockingPortBlockEntity} within range owns this seal position.
     */
    public static boolean isSustained(Level level, BlockPos pos) {
        // Scan outward along cardinal axes (coplanar ring frame) up to 8 blocks
        for (Direction dir : Direction.values()) {
            for (int dist = 1; dist <= 8; dist++) {
                BlockPos check = pos.relative(dir, dist);
                if (!level.isLoaded(check)) {
                    return true;
                }
                BlockState state = level.getBlockState(check);
                if (state.getBlock() instanceof DockingPortBlock) {
                    BlockEntity be = level.getBlockEntity(check);
                    if (be instanceof DockingPortBlockEntity port && !port.isRemoved()) {
                        DockingPortBlockEntity ctrl = port.getController();
                        if (ctrl != null && ctrl.isDocked() && ctrl.ownsSealPos(pos)) {
                            return true;
                        }
                    }
                    break;
                }
                if (!(state.getBlock() instanceof DockingSealBlock)) {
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
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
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
