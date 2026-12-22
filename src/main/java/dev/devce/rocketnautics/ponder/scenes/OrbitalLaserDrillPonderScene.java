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
 * Documents the Orbital Laser Drill: orbital/high-altitude placement, FE supply,
 * control panel (filter + chunk loader), and automatic ore output.
 */
public final class OrbitalLaserDrillPonderScene {
    private OrbitalLaserDrillPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("orbital_laser_drill", "Orbital Laser Drill");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockPos drill = util.grid().at(2, 3, 2);
        BlockPos wire = util.grid().at(3, 3, 2);
        BlockPos solar = util.grid().at(4, 3, 2);
        BlockPos chest = util.grid().at(1, 3, 2);

        scene.world().setBlock(drill, RocketBlocks.ORBITAL_LASER_DRILL.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "drill_beam", util.select().fromTo(2, 1, 2, 2, 2, 2), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.orbital_laser_drill.text_1")
                .pointAt(util.vector().centerOf(drill))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(wire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.WEST, true)
                .setValue(CopperWireBlock.EAST, true), false);
        scene.world().setBlock(solar, RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.world().modifyBlockEntityNBT(util.select().position(drill),
                dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity.class,
                nbt -> {
                    nbt.putInt("Energy", 200_000);
                    nbt.putBoolean("Drilling", true);
                    nbt.putString("Status", "DRILLING");
                });
        scene.effects().emitParticles(util.vector().centerOf(drill).add(0, -0.6, 0),
                scene.effects().particleEmitterWithinBlockSpace(ParticleTypes.ELECTRIC_SPARK, new Vec3(0, -0.25, 0)),
                0.5f, 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.orbital_laser_drill.text_2")
                .pointAt(util.vector().topOf(wire))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        scene.world().setBlock(chest, Blocks.CHEST.defaultBlockState(), false);
        scene.effects().indicateSuccess(chest);
        scene.overlay().showControls(util.vector().topOf(drill), Pointing.DOWN, 50).rightClick();
        scene.overlay().showText(105)
                .text("rocketnautics.ponder.orbital_laser_drill.text_3")
                .pointAt(util.vector().topOf(drill))
                .placeNearTarget();
        scene.idle(115);
    }
}
