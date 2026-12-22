package dev.devce.rocketnautics.ponder.scenes;

import dev.devce.rocketnautics.content.blocks.wire.CopperWireBlock;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

/**
 * Documents Solar Panels, Copper Wire, and Modular Multiblock Energy Tanks.
 */
public final class SolarPowerGridPonderScene {
    private SolarPowerGridPonderScene() {}

    public static void show(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("solar_power_grid", "Solar Arrays, Wiring & Energy Tanks");
        scene.configureBasePlate(0, 0, 5);
        scene.world().showSection(util.select().everywhere(), Direction.DOWN);
        scene.world().setBlocks(util.select().layersFrom(1), Blocks.AIR.defaultBlockState(), false);

        // 2x2 half-slab Solar Panel array
        scene.world().setBlock(util.grid().at(0, 1, 1), RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(0, 1, 2), RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(1, 1, 1), RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(1, 1, 2), RocketBlocks.SOLAR_PANEL.getDefaultState(), false);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.BLUE, "solar_arr", util.select().fromTo(0, 1, 1, 1, 1, 2), 90);
        scene.overlay().showText(95)
                .text("rocketnautics.ponder.solar_power_grid.text_1")
                .pointAt(util.vector().topOf(util.grid().at(1, 1, 2)))
                .placeNearTarget();
        scene.idle(105);

        scene.addKeyframe();
        BlockPos wire = util.grid().at(2, 1, 2);
        scene.world().setBlock(wire, RocketBlocks.COPPER_WIRE.getDefaultState()
                .setValue(CopperWireBlock.WEST, true)
                .setValue(CopperWireBlock.EAST, true), false);
        scene.overlay().showOutline(PonderPalette.GREEN, "copper_wire", util.select().position(wire), 85);
        scene.overlay().showText(90)
                .text("rocketnautics.ponder.solar_power_grid.text_2")
                .pointAt(util.vector().centerOf(wire))
                .placeNearTarget();
        scene.idle(100);

        scene.addKeyframe();
        // 2x2 Energy Tank multiblock
        scene.world().setBlock(util.grid().at(3, 1, 1), RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(3, 1, 2), RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(4, 1, 1), RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.world().setBlock(util.grid().at(4, 1, 2), RocketBlocks.ENERGY_TANK.getDefaultState(), false);
        scene.effects().indicateSuccess(util.grid().at(3, 1, 2));
        scene.overlay().showOutline(PonderPalette.BLUE, "energy_tanks", util.select().fromTo(3, 1, 1, 4, 1, 2), 95);
        scene.overlay().showText(100)
                .text("rocketnautics.ponder.solar_power_grid.text_3")
                .pointAt(util.vector().topOf(util.grid().at(3, 1, 2)))
                .placeNearTarget();
        scene.idle(110);
    }
}
