package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.ion.IonEngineBlock;
import dev.devce.rocketnautics.content.blocks.nuclear.NuclearThrusterBlock;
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
 * Documents specialized deep-space propulsion: Hydrogen Thruster, Ion Engine,
 * and Reinforced Pressurized Ship Tanks.
 */
public final class AdvancedPropulsionPonderScene {
    private AdvancedPropulsionPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("advanced_propulsion", "Hydrogen Thruster, Ion Engine & Pressurized Tanks");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos pTank = util.grid().at(1, 3, 2);
        BlockPos hThruster = util.grid().at(1, 2, 2);
        BlockPos eTank = util.grid().at(3, 3, 2);
        BlockPos ion = util.grid().at(3, 2, 2);

        scene.world().setBlock(pTank, RocketBlocks.PRESSURIZED_TANK.getDefaultState(), false);
        scene.world().setBlock(hThruster, RocketBlocks.NUCLEAR_THRUSTER.getDefaultState()
                .setValue(NuclearThrusterBlock.FACING, Direction.DOWN), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "h2_stack", util.select().fromTo(1, 2, 2, 1, 3, 2), 90);
        scene.effects().emitParticles(util.vector().centerOf(hThruster).add(0, -0.6, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.SOUL_FIRE_FLAME, new Vec3(0, -0.22, 0)),
                0.7f, 80);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.advanced_propulsion.text_1")
                .pointAt(util.vector().centerOf(hThruster))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(eTank, RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.world().setBlock(ion, RocketBlocks.ION_ENGINE.getDefaultState()
                .setValue(IonEngineBlock.FACING, Direction.DOWN), false);
        scene.effects().emitParticles(util.vector().centerOf(ion).add(0, -0.5, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.ELECTRIC_SPARK, new Vec3(0, -0.15, 0)),
                0.5f, 80);
        scene.overlay().showOutline(PonderPalette.GREEN, "ion_stack", util.select().fromTo(3, 2, 2, 3, 3, 2), 90);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.advanced_propulsion.text_2")
                .pointAt(util.vector().centerOf(ion))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.advanced_propulsion.text_3")
                .pointAt(util.vector().topOf(pTank))
                .placeNearTarget();
        scene.idle(105);
    }
}
