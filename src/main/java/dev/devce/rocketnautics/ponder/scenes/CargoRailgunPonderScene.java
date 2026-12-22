package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunBlock;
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
 * Documents the Orbital Cargo Railgun: 6-way aiming, SEND/RECEIVE channels,
 * FE auto-launching, connected status, and chunk-loader support.
 */
public final class CargoRailgunPonderScene {
    private CargoRailgunPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("cargo_railgun", "Orbital Cargo Railgun");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos sender = util.grid().at(1, 3, 2);
        BlockPos wire = util.grid().at(1, 3, 3);
        BlockPos energy = util.grid().at(1, 3, 4);
        BlockPos receiver = util.grid().at(3, 1, 2);
        BlockPos chest = util.grid().at(4, 1, 2);

        scene.world().setBlock(sender, RocketBlocks.CARGO_RAILGUN.getDefaultState()
                .setValue(CargoRailgunBlock.FACING, Direction.DOWN), false);
        scene.world().setBlock(wire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.NORTH, true)
                .setValue(CopperWireBlock.SOUTH, true), false);
        scene.world().setBlock(energy, RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "rg_send", util.select().position(sender), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.cargo_railgun.text_1")
                .pointAt(util.vector().centerOf(sender))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(receiver, RocketBlocks.CARGO_RAILGUN.getDefaultState()
                .setValue(CargoRailgunBlock.FACING, Direction.UP), false);
        scene.world().setBlock(chest, Blocks.CHEST.defaultBlockState(), false);
        scene.effects().indicateSuccess(receiver);
        scene.overlay().showControls(util.vector().topOf(receiver), Pointing.DOWN, 50).rightClick();
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.cargo_railgun.text_2")
                .pointAt(util.vector().topOf(receiver))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.effects().emitParticles(util.vector().centerOf(sender).add(0, -0.6, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.FLAME, new Vec3(0, -0.25, 0)),
                0.8f, 35);
        scene.effects().emitParticles(util.vector().centerOf(receiver).add(0, 0.6, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.ELECTRIC_SPARK, new Vec3(0, 0.15, 0)),
                0.6f, 50);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.cargo_railgun.text_3")
                .pointAt(util.vector().centerOf(sender))
                .placeNearTarget();
        scene.idle(110);
    }
}
