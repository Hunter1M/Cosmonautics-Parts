package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldProjectorBlock;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/**
 * Documents the Forcefield Airlock Projector: framing an airlock doorway,
 * powering with FE to project a walk-through airtight barrier, and redstone toggle.
 */
public final class ForcefieldAirlockPonderScene {
    private ForcefieldAirlockPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("forcefield_projector", "Forcefield Airlock Projector");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        // Build a 3x3 doorway frame at Z=2
        for (int y = 1; y <= 3; y++) {
            scene.world().setBlock(util.grid().at(1, y, 2), RocketBlocks.TITANIUM_CASING.getDefaultState(), false);
            scene.world().setBlock(util.grid().at(3, y, 2), RocketBlocks.TITANIUM_CASING.getDefaultState(), false);
        }
        scene.world().setBlock(util.grid().at(2, 3, 2), RocketBlocks.TITANIUM_CASING.getDefaultState(), false);

        BlockPos projector = util.grid().at(2, 3, 2);
        scene.world().setBlock(projector, RocketBlocks.FORCEFIELD_PROJECTOR.getDefaultState()
                .setValue(ForcefieldProjectorBlock.FACING, Direction.DOWN), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "ff_proj", util.select().position(projector), 85);
        scene.overlay().showText(90)
                .text("rocketnautics.ponder.forcefield_projector.text_1")
                .pointAt(util.vector().centerOf(projector))
                .placeNearTarget();
        scene.idle(100);

        scene.addKeyframe();
        BlockPos tank = util.grid().at(2, 4, 2);
        scene.world().setBlock(tank, RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(2, 2, 2), RocketBlocks.FORCEFIELD.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(2, 1, 2), RocketBlocks.FORCEFIELD.getDefaultState(), false);
        scene.effects().indicateSuccess(util.grid().at(2, 2, 2));

        scene.overlay().showOutline(PonderPalette.GREEN, "ff_field", util.select().fromTo(2, 1, 2, 2, 2, 2), 90);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.forcefield_projector.text_2")
                .pointAt(util.vector().centerOf(util.grid().at(2, 2, 2)))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        scene.world().setBlock(util.grid().at(2, 2, 2), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(util.grid().at(2, 1, 2), Blocks.AIR.defaultBlockState(), false);
        scene.overlay().showText(90)
                .text("rocketnautics.ponder.forcefield_projector.text_3")
                .pointAt(util.vector().centerOf(projector))
                .placeNearTarget();
        scene.idle(100);
    }
}
