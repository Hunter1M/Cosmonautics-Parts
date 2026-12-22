package dev.devce.rocketnautics.registry;

import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public class RocketSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, RocketNautics.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_THRUST = SOUNDS.register("rocket_thrust",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "rocket_thrust")));

    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_BRITTLE_RILLE = SOUNDS.register("music.brittle_rille",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "music.brittle_rille")));

    public static final DeferredHolder<SoundEvent, SoundEvent> SONIC_BOOM = SOUNDS.register("sonic_boom",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "sonic_boom")));

    public static final DeferredHolder<SoundEvent, SoundEvent> TANK_EXPLOSION = SOUNDS.register("tank_explosion",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "tank_explosion")));

    public static final DeferredHolder<SoundEvent, SoundEvent> DRIVE_ACTIVE = SOUNDS.register("drive_active",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "drive_active")));

    public static final DeferredHolder<SoundEvent, SoundEvent> CANNOT_DO_THAT = SOUNDS.register("you_cannot_do_that",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "you_cannot_do_that")));

    public static final DeferredHolder<SoundEvent, SoundEvent> AIR_HISS = SOUNDS.register("air_hiss",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "air_hiss")));

    public static final DeferredHolder<SoundEvent, SoundEvent> UI_BLIP = SOUNDS.register("ui_blip",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "ui_blip")));

    public static final DeferredHolder<SoundEvent, SoundEvent> GRAVITY_HUM = SOUNDS.register("gravity_hum",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "gravity_hum")));

    public static final DeferredHolder<SoundEvent, SoundEvent> WARNING_SHOCK = SOUNDS.register("warning_shock",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "warning_shock")));

    public static final DeferredHolder<SoundEvent, SoundEvent> LASER_DRILL = SOUNDS.register("laser_drill",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "laser_drill")));

    public static final DeferredHolder<SoundEvent, SoundEvent> RAILGUN_FIRE = SOUNDS.register("railgun_fire",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "railgun_fire")));

    public static final DeferredHolder<SoundEvent, SoundEvent> MINING_LASER = SOUNDS.register("mining_laser",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "mining_laser")));

    public static void register(IEventBus eventBus) {
        SOUNDS.register(eventBus);
    }
}
