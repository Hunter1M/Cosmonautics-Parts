package dev.devce.rocketnautics.content.blocks.holo;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * BlockEntity for the Cosmonautics Hologram Table.
 * Allows adjusting the floating solar system hologram size (1-5 blocks) via Create's scroll wheel UI.
 */
public class HoloPlanetSelectorBlockEntity extends SmartBlockEntity {

    public ScrollValueBehaviour holoSize;

    public HoloPlanetSelectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        holoSize = new ScrollValueBehaviour(Component.translatable("gui.rocketnautics.holo_size"), this, new SideValueBox())
                .between(1, 5);
        holoSize.value = 2;
        holoSize.withCallback(v -> {
            invalidateRenderBoundingBox();
            notifyUpdate();
        });
        behaviours.add(holoSize);
    }

    public int getHoloSize() {
        return holoSize != null ? Math.clamp(holoSize.getValue(), 1, 5) : 2;
    }

    @Override
    protected net.minecraft.world.phys.AABB createRenderBoundingBox() {
        double inflate = getHoloSize() * 0.65 + 1.5;
        return super.createRenderBoundingBox().inflate(inflate, inflate + 1.5, inflate);
    }

    private static class SideValueBox extends ValueBoxTransform.Sided {
        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            return direction.getAxis().isHorizontal();
        }

        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 5, 16);
        }
    }
}
