package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.docking.DockingPortBlock;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Documents Free-Form Spacecraft Docking Ports: 1x1 or 3x3 walk-through rings,
 * automatic Sable constraint locking, FE/fluid bridging, and wrench/redstone undocking.
 */
public final class DockingPortPonderScene {
    private DockingPortPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("docking_port", "Spacecraft Docking Ports");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        BlockState portEast = RocketBlocks.DOCKING_PORT.getDefaultState()
                .setValue(DockingPortBlock.FACING, Direction.EAST);
        BlockState portWest = RocketBlocks.DOCKING_PORT.getDefaultState()
                .setValue(DockingPortBlock.FACING, Direction.WEST);

        // 3x3 hollow ring on X=1 facing EAST
        for (int y = 1; y <= 3; y++) {
            for (int z = 1; z <= 3; z++) {
                if (y == 2 && z == 2) continue;
                scene.world().setBlock(util.grid().at(1, y, z), portEast, false);
            }
        }
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "dock_ring", util.select().fromTo(1, 1, 1, 1, 3, 3), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.docking_port.text_1")
                .pointAt(util.vector().centerOf(util.grid().at(1, 2, 2)))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        // Opposing 3x3 ring on X=2 facing WEST, and engage docked collar on both rings
        BlockState portEastDocked = portEast.setValue(DockingPortBlock.DOCKED, true);
        BlockState portWestDocked = portWest.setValue(DockingPortBlock.DOCKED, true);
        for (int y = 1; y <= 3; y++) {
            for (int z = 1; z <= 3; z++) {
                if (y == 2 && z == 2) continue;
                scene.world().setBlock(util.grid().at(1, y, z), portEastDocked, false);
                scene.world().setBlock(util.grid().at(2, y, z), portWestDocked, false);
            }
        }
        scene.effects().indicateSuccess(util.grid().at(2, 2, 1));
        scene.overlay().showOutline(PonderPalette.GREEN, "dock_locked", util.select().fromTo(1, 1, 1, 2, 3, 3), 90);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.docking_port.text_2")
                .pointAt(util.vector().topOf(util.grid().at(2, 3, 2)))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        BlockPos topPort = util.grid().at(2, 3, 2);
        scene.overlay().showControls(util.vector().topOf(topPort), Pointing.DOWN, 55).rightClick();
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.docking_port.text_3")
                .pointAt(util.vector().topOf(topPort))
                .placeNearTarget();
        scene.idle(110);
    }
}
