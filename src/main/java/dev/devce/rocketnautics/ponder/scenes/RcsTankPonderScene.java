package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.RCSThrusterBlockEntity;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Documents the RCS Tank & Built-in Atmospheric Recycler:
 * direct attachment behind RCS Thrusters, pipe supply, and FE atmospheric replenishment.
 */
public final class RcsTankPonderScene {
    private RcsTankPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("rcs_tank", "RCS Tank & Atmospheric Recycler");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos tank = util.grid().at(2, 1, 2);
        BlockPos rcs = util.grid().at(1, 1, 2);
        BlockPos wire = util.grid().at(3, 1, 2);
        BlockPos solar = util.grid().at(4, 1, 2);

        scene.world().setBlock(tank, RocketBlocks.RCS_TANK.getDefaultState(), false);
        scene.world().setBlock(rcs, RocketBlocks.RCS_THRUSTER.getDefaultState()
                .setValue(net.minecraft.world.level.block.DirectionalBlock.FACING, Direction.WEST), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "rcs_direct", util.select().fromTo(1, 1, 2, 2, 1, 2), 90);
        scene.overlay().showText(90)
                .text("rocketnautics.ponder.rcs_tank.text_1")
                .pointAt(util.vector().topOf(tank))
                .placeNearTarget();
        scene.idle(100);

        scene.addKeyframe();
        scene.world().setBlock(wire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(dev.devce.rocketnautics.content.blocks.wire.CopperWireBlock.WEST, true)
                .setValue(dev.devce.rocketnautics.content.blocks.wire.CopperWireBlock.EAST, true), false);
        scene.world().setBlock(solar, RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.effects().indicateSuccess(tank);

        scene.overlay().showText(100)
                .text("rocketnautics.ponder.rcs_tank.text_2")
                .pointAt(util.vector().topOf(wire))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.world().modifyBlockEntityNBT(util.select().position(rcs), RCSThrusterBlockEntity.class, nbt -> nbt.putBoolean("Burning", true));
        scene.effects().emitParticles(util.vector().centerOf(rcs).add(-0.5, 0, 0),
                scene.effects().particleEmitterWithinBlockSpace(net.minecraft.core.particles.ParticleTypes.CLOUD, new Vec3(-0.15, 0, 0)),
                0.4f, 80);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.rcs_tank.text_3")
                .pointAt(util.vector().topOf(rcs))
                .placeNearTarget();
        scene.idle(110);
    }
}
