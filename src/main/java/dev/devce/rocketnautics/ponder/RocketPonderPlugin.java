package dev.devce.rocketnautics.ponder;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.ponder.scenes.AdvancedPropulsionPonderScene;
import dev.devce.rocketnautics.ponder.scenes.BoosterThrusterPonderScene;
import dev.devce.rocketnautics.ponder.scenes.CargoRailgunPonderScene;
import dev.devce.rocketnautics.ponder.scenes.CreativeThrusterPonderScene;
import dev.devce.rocketnautics.ponder.scenes.DockingPortPonderScene;
import dev.devce.rocketnautics.ponder.scenes.ForcefieldAirlockPonderScene;
import dev.devce.rocketnautics.ponder.scenes.GravityControllerPonderScene;
import dev.devce.rocketnautics.ponder.scenes.GyrodynePonderScene;
import dev.devce.rocketnautics.ponder.scenes.LaunchpadSupportPonderScene;
import dev.devce.rocketnautics.ponder.scenes.MicrowavePowerPonderScene;
import dev.devce.rocketnautics.ponder.scenes.OrbitalLaserDrillPonderScene;
import dev.devce.rocketnautics.ponder.scenes.RcsTankPonderScene;
import dev.devce.rocketnautics.ponder.scenes.RcsThrusterPonderScene;
import dev.devce.rocketnautics.ponder.scenes.RocketThrusterPonderScene;
import dev.devce.rocketnautics.ponder.scenes.SolarPowerGridPonderScene;
import dev.devce.rocketnautics.ponder.scenes.StageSeparatorPonderScene;
import dev.devce.rocketnautics.ponder.scenes.ThrusterMountPonderScene;
import dev.devce.rocketnautics.ponder.scenes.VectorThrusterPonderScene;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * Registers each Ponder component with its structure template and storyboard.
 */
public class RocketPonderPlugin implements PonderPlugin {
        @Override
        public String getModId() {
                return RocketNautics.MODID;
        }

        @Override
        public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
                ResourceLocation rocketFinal = ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "rocket_final");
                ResourceLocation basePlate = ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "rcs_rocket");
                ResourceLocation full5x5 = ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "ponder_5x5x5");

                helper.forComponents(RocketBlocks.ROCKET_THRUSTER.getId())
                                .addStoryBoard(rocketFinal, RocketThrusterPonderScene::show);
                helper.forComponents(RocketBlocks.CREATIVE_THRUSTER.getId())
                                .addStoryBoard(rocketFinal, CreativeThrusterPonderScene::show);
                helper.forComponents(RocketBlocks.VECTOR_THRUSTER.getId())
                                .addStoryBoard(rocketFinal, VectorThrusterPonderScene::show);
                helper.forComponents(RocketBlocks.BOOSTER_THRUSTER.getId())
                                .addStoryBoard(rocketFinal, BoosterThrusterPonderScene::show);
                helper.forComponents(
                                RocketBlocks.THRUSTER_MOUNT.getId(),
                                RocketBlocks.ENGINE_PIPES.getId(),
                                RocketBlocks.ENGINE_NOZZLE.getId())
                                .addStoryBoard(rocketFinal, ThrusterMountPonderScene::show);
                helper.forComponents(
                                RocketBlocks.RCS_THRUSTER.getId(),
                                RocketBlocks.BRASS_ENCASED_RCS_THRUSTER.getId(),
                                RocketBlocks.COPPER_ENCASED_RCS_THRUSTER.getId(),
                                RocketBlocks.RAILWAY_ENCASED_RCS_THRUSTER.getId())
                                .addStoryBoard(basePlate, RcsThrusterPonderScene::show);
                helper.forComponents(RocketBlocks.RCS_TANK.getId())
                                .addStoryBoard(basePlate, RcsTankPonderScene::show);
                helper.forComponents(RocketBlocks.GYRODYNE.getId())
                                .addStoryBoard(rocketFinal, GyrodynePonderScene::show);

                // Orbital machines, power, docking, airlocks, staging, and launchpad support
                helper.forComponents(RocketBlocks.ORBITAL_LASER_DRILL.getId())
                                .addStoryBoard(full5x5, OrbitalLaserDrillPonderScene::show);
                helper.forComponents(RocketBlocks.CARGO_RAILGUN.getId())
                                .addStoryBoard(full5x5, CargoRailgunPonderScene::show);
                helper.forComponents(
                                RocketBlocks.MICROWAVE_TRANSMITTER.getId(),
                                RocketBlocks.MICROWAVE_RECEIVER.getId())
                                .addStoryBoard(full5x5, MicrowavePowerPonderScene::show);
                helper.forComponents(RocketBlocks.DOCKING_PORT.getId())
                                .addStoryBoard(full5x5, DockingPortPonderScene::show);
                helper.forComponents(RocketBlocks.FORCEFIELD_PROJECTOR.getId())
                                .addStoryBoard(full5x5, ForcefieldAirlockPonderScene::show);
                helper.forComponents(RocketBlocks.GRAVITY_CONTROLLER.getId())
                                .addStoryBoard(full5x5, GravityControllerPonderScene::show);
                helper.forComponents(
                                RocketBlocks.SEPARATOR.getId(),
                                RocketBlocks.SEPARATOR_CHARGE.getId(),
                                RocketBlocks.SEPARATOR_SHAFT.getId())
                                .addStoryBoard(full5x5, StageSeparatorPonderScene::show);
                helper.forComponents(
                                RocketBlocks.SOLAR_PANEL.getId(),
                                RocketBlocks.COPPER_WIRE.getId(),
                                RocketBlocks.ENERGY_TANK.getId())
                                .addStoryBoard(full5x5, SolarPowerGridPonderScene::show);
                helper.forComponents(
                                RocketBlocks.LANDING_PAD.getId(),
                                RocketBlocks.FUELING_UMBILICAL.getId(),
                                RocketBlocks.GAS_CHARGE_PAD.getId())
                                .addStoryBoard(full5x5, LaunchpadSupportPonderScene::show);
                helper.forComponents(
                                RocketBlocks.NUCLEAR_THRUSTER.getId(),
                                RocketBlocks.ION_ENGINE.getId(),
                                RocketBlocks.PRESSURIZED_TANK.getId())
                                .addStoryBoard(full5x5, AdvancedPropulsionPonderScene::show);
        }
}
