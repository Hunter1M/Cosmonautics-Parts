package dev.devce.rocketnautics.content.blocks.nuclear;

import com.mojang.serialization.MapCodec;
import dev.devce.rocketnautics.content.blocks.AbstractRocketThrusterBlock;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

public class NuclearThrusterBlock extends AbstractRocketThrusterBlock<NuclearThrusterBlockEntity> {

    public static final MapCodec<NuclearThrusterBlock> CODEC = simpleCodec(NuclearThrusterBlock::new);

    public NuclearThrusterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    public Class<NuclearThrusterBlockEntity> getBlockEntityClass() {
        return NuclearThrusterBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends NuclearThrusterBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.NUCLEAR_THRUSTER.get();
    }
}
