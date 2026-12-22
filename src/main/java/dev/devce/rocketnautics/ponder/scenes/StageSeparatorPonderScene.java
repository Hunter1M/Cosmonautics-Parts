package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Documents Stage Separators (Standard, Charge, and Shaft):
 * linking rocket stages and decoupling them cleanly with Redstone.
 */
public final class StageSeparatorPonderScene {
    private StageSeparatorPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("stage_separator", "Stage Separators");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos lower = util.grid().at(2, 1, 2);
        BlockPos sep = util.grid().at(2, 2, 2);
        BlockPos upper = util.grid().at(2, 3, 2);
        BlockPos charge = util.grid().at(1, 2, 2);
        BlockPos shaft = util.grid().at(3, 2, 2);
        BlockPos lever = util.grid().at(2, 2, 3);

        scene.world().setBlock(lower, RocketBlocks.TITANIUM_CASING.getDefaultState(), false);
        scene.world().setBlock(sep, RocketBlocks.SEPARATOR.getDefaultState(), false);
        scene.world().setBlock(upper, RocketBlocks.TITANIUM_CASING.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "sep_core", util.select().position(sep), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.stage_separator.text_1")
                .pointAt(util.vector().centerOf(sep))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(charge, RocketBlocks.SEPARATOR_CHARGE.getDefaultState(), false);
        scene.world().setBlock(shaft, RocketBlocks.SEPARATOR_SHAFT.getDefaultState(), false);
        scene.overlay().showOutline(PonderPalette.GREEN, "sep_variants", util.select().fromTo(1, 2, 2, 3, 2, 2), 90);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.stage_separator.text_2")
                .pointAt(util.vector().topOf(charge))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.world().setBlock(lever, Blocks.LEVER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR), false);
        scene.effects().emitParticles(util.vector().centerOf(sep),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.EXPLOSION, new Vec3(0, 0.1, 0)),
                0.3f, 20);
        scene.world().setBlock(sep, Blocks.AIR.defaultBlockState(), false);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.stage_separator.text_3")
                .pointAt(util.vector().centerOf(upper))
                .placeNearTarget();
        scene.idle(105);
    }
}
