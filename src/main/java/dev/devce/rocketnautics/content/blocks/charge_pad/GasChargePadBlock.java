package dev.devce.rocketnautics.content.blocks.charge_pad;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class GasChargePadBlock extends Block implements IWrenchable, IBE<GasChargePadBlockEntity> {

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 8, 16);

    public GasChargePadBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public Class<GasChargePadBlockEntity> getBlockEntityClass() {
        return GasChargePadBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends GasChargePadBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.GAS_CHARGE_PAD.get();
    }
}
