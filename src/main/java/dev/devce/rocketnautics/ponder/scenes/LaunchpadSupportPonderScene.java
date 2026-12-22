package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.umbilical.FuelingUmbilicalBlock;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/**
 * Documents Launchpad Ground Support: Landing Pads, Fueling Umbilicals, and Gas & Suit Charge Pads.
 */
public final class LaunchpadSupportPonderScene {
    private LaunchpadSupportPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("launchpad_support", "Launchpad Ground Support");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        // 3x3 Landing Pad
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                scene.world().setBlock(util.grid().at(x, 1, z), RocketBlocks.LANDING_PAD.getDefaultState(), false);
            }
        }
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "lp_grid", util.select().fromTo(1, 1, 1, 3, 1, 3), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.launchpad_support.text_1")
                .pointAt(util.vector().topOf(util.grid().at(2, 1, 2)))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        BlockPos umbilical = util.grid().at(0, 2, 2);
        scene.world().setBlock(util.grid().at(0, 1, 2), RocketBlocks.PRESSURIZED_TANK.getDefaultState(), false);
        scene.world().setBlock(umbilical, RocketBlocks.FUELING_UMBILICAL.getDefaultState()
                .setValue(FuelingUmbilicalBlock.FACING, Direction.EAST), false);
        scene.effects().indicateSuccess(umbilical);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.launchpad_support.text_2")
                .pointAt(util.vector().topOf(umbilical))
                .placeNearTarget();
        scene.idle(110);

        scene.addKeyframe();
        BlockPos chargePad = util.grid().at(4, 1, 2);
        scene.world().setBlock(chargePad, RocketBlocks.GAS_CHARGE_PAD.getDefaultState(), false);
        scene.effects().indicateSuccess(chargePad);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.launchpad_support.text_3")
                .pointAt(util.vector().topOf(chargePad))
                .placeNearTarget();
        scene.idle(110);
    }
}
