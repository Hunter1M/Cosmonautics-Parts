package dev.devce.rocketnautics.content.blocks.pressurized_tank;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public class PressurizedTankBlock extends Block implements IWrenchable, IBE<PressurizedTankBlockEntity> {

    public PressurizedTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Class<PressurizedTankBlockEntity> getBlockEntityClass() {
        return PressurizedTankBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PressurizedTankBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.PRESSURIZED_TANK.get();
    }
}
