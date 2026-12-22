package dev.devce.rocketnautics.content.blocks.rcs_tank;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public class RCSTankBlock extends Block implements IWrenchable, IBE<RCSTankBlockEntity> {

    public RCSTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Class<RCSTankBlockEntity> getBlockEntityClass() {
        return RCSTankBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RCSTankBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.RCS_TANK.get();
    }
}
