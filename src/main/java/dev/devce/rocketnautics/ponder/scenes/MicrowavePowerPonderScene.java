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
 * Documents Orbital Microwave Power Transfer:
 * orbital Microwave Transmitter beaming solar FE to planetary Microwave Receivers on matching channels.
 */
public final class MicrowavePowerPonderScene {
    private MicrowavePowerPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("microwave_power", "Orbital Microwave Power Transfer");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos solar = util.grid().at(0, 3, 2);
        BlockPos txWire = util.grid().at(1, 3, 2);
        BlockPos tx = util.grid().at(2, 3, 2);
        BlockPos rx = util.grid().at(2, 1, 2);
        BlockPos rxWire = util.grid().at(3, 1, 2);
        BlockPos tank = util.grid().at(4, 1, 2);

        scene.world().setBlock(solar, RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.world().setBlock(txWire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.WEST, true)
                .setValue(CopperWireBlock.EAST, true), false);
        scene.world().setBlock(tx, RocketBlocks.MICROWAVE_TRANSMITTER.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "mw_tx", util.select().position(tx), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.microwave_power.text_1")
                .pointAt(util.vector().topOf(tx))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(rx, RocketBlocks.MICROWAVE_RECEIVER.getDefaultState(), false);
        scene.world().setBlock(rxWire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.WEST, true)
                .setValue(CopperWireBlock.EAST, true), false);
        scene.world().setBlock(tank, RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.effects().emitParticles(util.vector().centerOf(tx).add(0, -0.3, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.ELECTRIC_SPARK, new Vec3(0, -0.18, 0)),
                0.5f, 80);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.microwave_power.text_2")
                .pointAt(util.vector().topOf(rx))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.overlay().showControls(util.vector().topOf(rx), Pointing.DOWN, 50).rightClick();
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.microwave_power.text_3")
                .pointAt(util.vector().topOf(rx))
                .placeNearTarget();
        scene.idle(110);
    }
}
