package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.wire.CopperWireBlock;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Documents the Area Gravity Controller: FE supply, GUI gravity/radius presets,
 * and Redstone disable support.
 */
public final class GravityControllerPonderScene {
    private GravityControllerPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("gravity_controller", "Area Gravity Controller");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos ctrl = util.grid().at(2, 1, 2);
        BlockPos wire = util.grid().at(3, 1, 2);
        BlockPos tank = util.grid().at(4, 1, 2);
        BlockPos lever = util.grid().at(1, 1, 2);

        scene.world().setBlock(ctrl, RocketBlocks.GRAVITY_CONTROLLER.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "grav_field", util.select().fromTo(0, 1, 0, 4, 3, 4), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.gravity_controller.text_1")
                .pointAt(util.vector().topOf(ctrl))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(wire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.WEST, true)
                .setValue(CopperWireBlock.EAST, true), false);
        scene.world().setBlock(tank, RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.effects().emitParticles(util.vector().topOf(ctrl),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.END_ROD, new Vec3(0, 0.08, 0)),
                0.35f, 80);
        scene.overlay().showControls(util.vector().topOf(ctrl), Pointing.DOWN, 50).rightClick();
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.gravity_controller.text_2")
                .pointAt(util.vector().topOf(ctrl))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.world().setBlock(lever, Blocks.LEVER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR), false);
        scene.overlay().showText(90)
                .text("rocketnautics.ponder.gravity_controller.text_3")
                .pointAt(util.vector().topOf(lever))
                .placeNearTarget();
        scene.idle(100);
    }
}
