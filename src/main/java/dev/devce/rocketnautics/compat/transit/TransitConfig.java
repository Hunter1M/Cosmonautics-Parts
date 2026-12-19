package dev.devce.rocketnautics.compat.transit;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import org.slf4j.Logger;

public final class TransitConfig {
   public static final ModConfigSpec SPEC;
   public static final BooleanValue ENABLED;
   public static final BooleanValue ENTITIES;
   public static final BooleanValue SHIPS;
   public static final BooleanValue EFFECT_PARTICLES;
   public static final BooleanValue EFFECT_SOUNDS;
   public static final BooleanValue ARRIVAL_MESSAGES;
   public static final IntValue EFFECT_RING_POINTS;
   public static final IntValue EFFECT_BUDGET;
   public static final IntValue COOLDOWN;
   public static final DoubleValue OVERWORLD_TRIGGER;
   public static final DoubleValue MOON_ARRIVAL;
   public static final DoubleValue MOON_TRIGGER;
   public static final DoubleValue OVERWORLD_ARRIVAL;
   public static final BooleanValue ASCENT_HUD;
   public static final DoubleValue ASCENT_START;
   public static final BooleanValue LIMIT_ASCENT;
   public static final DoubleValue SLOWDOWN_START;
   public static final DoubleValue ASCENT_SPEED;
   public static final BooleanValue NAVIGATION;
   public static final BooleanValue ORBITAL_STAGING;
   public static final BooleanValue SEAMLESS_TRANSITIONS;
   public static final DoubleValue ORBIT_ARRIVAL;
   public static final DoubleValue ORBIT_REENTRY;
   public static final DoubleValue OTHER_TRIGGER;
   public static final DoubleValue OTHER_ARRIVAL;
   public static final BooleanValue PREVENT_MOON_PHANTOMS;
   public static final BooleanValue TIER_GATING;
   public static final BooleanValue TIER_ALLOW_EARTH_RETURN;
   public static final IntValue TIER_NON_SHIP_MAX;
   public static final IntValue TIER_EARTH;
   public static final IntValue TIER_EARTH_ORBIT;
   public static final IntValue TIER_MOON;
   public static final IntValue TIER_MARS;
   public static final IntValue TIER_VENUS;
   public static final IntValue TIER_MERCURY;
   public static final IntValue TIER_GLACIO;

   private static DoubleValue height(Builder b, String key, double value, String comment) {
      return b.comment(comment).defineInRange(key, value, -2.0E7, 2.0E7);
   }

   static void warnInvalidHeights(Logger logger) {
      if (OVERWORLD_ARRIVAL.get() >= OVERWORLD_TRIGGER.get()) {
         logger.warn(
            "Astra Transit config: Overworld arrival_y ({}) >= trigger_y ({}); returning travelers may loop back immediately after cooldown.",
            OVERWORLD_ARRIVAL.get(),
            OVERWORLD_TRIGGER.get()
         );
      }

      if (MOON_ARRIVAL.get() >= MOON_TRIGGER.get()) {
         logger.warn(
            "Astra Transit config: Moon arrival_y ({}) >= trigger_y ({}); arriving travelers may loop back immediately after cooldown.",
            MOON_ARRIVAL.get(),
            MOON_TRIGGER.get()
         );
      }

      if (OTHER_ARRIVAL.get() >= OTHER_TRIGGER.get()) {
         logger.warn(
            "Astra Transit config: other_dimensions_arrival_y ({}) >= other_dimensions_trigger_y ({}); arriving travelers may loop back immediately after cooldown.",
            OTHER_ARRIVAL.get(),
            OTHER_TRIGGER.get()
         );
      }
   }

   private TransitConfig() {
   }

   static {
      Builder b = new Builder();
      ENABLED = b.comment("Enable automatic altitude travel.").define("enabled", true);
      ENTITIES = b.comment("Move players, mobs, dropped items, projectiles, vehicles and other dimension-capable entities.").define("teleport_entities", true);
      SHIPS = b.comment("Move entire Sable / Create Aeronautics ships. Requires Sable and a compatible AeroPortals 1.4.x release (1.4.1 or newer).")
         .define("teleport_ships", true);
      COOLDOWN = b.comment("Ticks before a transferred entity or ship may travel again. 20 ticks = 1 second.").defineInRange("cooldown_ticks", 100, 1, 12000);
      b.push("overworld_to_moon");
      OVERWORLD_TRIGGER = height(b, "trigger_y", 1000.0, "Transfer at or above this world Y coordinate in the Overworld.");
      MOON_ARRIVAL = height(b, "arrival_y", 600.0, "Moon arrival Y. X and Z are preserved without dimension scaling.");
      b.pop().push("moon_to_overworld");
      MOON_TRIGGER = height(b, "trigger_y", 1000.0, "Transfer at or above this world Y coordinate on the Moon.");
      OVERWORLD_ARRIVAL = height(b, "arrival_y", 600.0, "Overworld arrival Y. X and Z are preserved without dimension scaling.");
      b.pop();
      b.push("space_navigation");
      NAVIGATION = b.comment(
            "Open an immersive planet selector at transit height for compatible clients. Clicking a planet travels immediately. Older clients and unmanned vehicles retain automatic routes."
         )
         .define("enabled", true);
      ORBITAL_STAGING = b.comment(
            "When enabled, ascending past trigger_y on any planet seamlessly transitions into that planet's orbit with no menu interruption. Press the navigation key anywhere in orbit to jump to other planets, or descend below orbit_reentry_y to re-enter the surface."
         )
         .define("orbital_staging", true);
      SEAMLESS_TRANSITIONS = b.comment(
            "Suppress Minecraft's 'Loading terrain' screen during Astra Transit dimension changes and smoothly fade while ship chunks sync."
         )
         .define("seamless_transitions", true);
      ORBIT_ARRIVAL = height(
         b,
         "orbit_arrival_y",
         160.0,
         "Arrival Y coordinate in orbit dimensions when ascending from a planet surface in orbital_staging mode."
      );
      ORBIT_REENTRY = height(
         b,
         "orbit_reentry_y",
         0.0,
         "Descending at or below this Y coordinate in an orbit dimension seamlessly re-enters the planet's upper atmosphere."
      );
      OTHER_TRIGGER = height(
         b,
         "other_dimensions_trigger_y",
         1000.0,
         "Navigation threshold in other planets and orbit dimensions. Overworld and Moon retain their existing trigger_y settings."
      );
      OTHER_ARRIVAL = height(
         b,
         "other_dimensions_arrival_y",
         600.0,
         "Arrival height in other planets and orbit dimensions. Overworld and Moon retain their existing arrival_y settings."
      );
      b.pop();
      b.push("environment");
      PREVENT_MOON_PHANTOMS = b.comment(
            "Prevent insomnia-triggered phantom spawns on Ad Astra's Moon. Does not change Overworld spawns, existing mobs or spawn eggs."
         )
         .define("prevent_moon_phantoms", true);
      b.pop();
      b.push("effects");
      EFFECT_PARTICLES = b.comment("Show a rift ring at departure and a star ring on arrival. Uses vanilla particles.").define("particles", true);
      EFFECT_SOUNDS = b.comment("Play a short departure whoosh and arrival chime.").define("sounds", true);
      ARRIVAL_MESSAGES = b.comment("Show the destination in the action bar of successfully transferred players.").define("arrival_messages", true);
      EFFECT_RING_POINTS = b.comment("Points in each particle ring. Lower values reduce particle traffic.").defineInRange("ring_points", 16, 8, 48);
      EFFECT_BUDGET = b.comment(
            "Maximum particle/sound bursts per server tick across all travel. Excess effects are skipped; travel and arrival messages still work."
         )
         .defineInRange("max_bursts_per_tick", 8, 1, 32);
      b.pop();
      b.push("ascent_hud");
      ASCENT_HUD = b.comment("Send altitude progress to clients with Cosmonautics: Parts & Astra Transit installed. Clients without it can still travel.").define("enabled", true);
      ASCENT_START = height(
         b, "start_y", 600.0, "Show the ascent meter above this world altitude, filling toward this dimension's trigger_y. Hidden if start_y >= trigger_y."
      );
      b.pop();
      b.push("ascent_speed");
      LIMIT_ASCENT = b.comment("Optional upward speed limit near departure. Disabled by default. Horizontal steering and downward movement are preserved.")
         .define("enabled", false);
      SLOWDOWN_START = height(
         b, "start_y", 850.0, "Begin limiting fast upward travel at this world altitude. A predictive check prevents skipping the band in one physics step."
      );
      ASCENT_SPEED = b.comment("Maximum upward speed in blocks per second after start_y. Slower vehicles are never sped up.")
         .defineInRange("blocks_per_second", 100.0, 0.5, 100.0);
      b.pop();
      b.push("tier_gating");
      TIER_GATING = b.comment(
            "Require a tiered Transit Module block attached to a Sable / Create Aeronautics ship to unlock planetary destinations (matching Ad Astra rocket tiers)."
         )
         .define("enabled", true);
      TIER_ALLOW_EARTH_RETURN = b.comment(
            "When tier gating is enabled, always allow returning to Earth (Overworld) even without a Transit Module so travelers cannot be stranded."
         )
         .define("allow_return_to_earth", true);
      TIER_NON_SHIP_MAX = b.comment(
            "Maximum destination tier allowed for players and entities NOT aboard a ship when tier gating is enabled (0 = ship required for all gated planets, 4 = unrestricted)."
         )
         .defineInRange("non_ship_max_tier", 0, 0, 4);
      b.push("planet_tiers");
      TIER_EARTH = b.comment("Required Transit Module tier to travel to Earth (Overworld).").defineInRange("earth", 1, 0, 4);
      TIER_EARTH_ORBIT = b.comment("Required Transit Module tier to travel to Earth Orbit (0 = ungated; local planet-to-orbit ascent is always ungated).").defineInRange("earth_orbit", 0, 0, 4);
      TIER_MOON = b.comment("Required Transit Module tier to travel to the Moon.").defineInRange("moon", 1, 0, 4);
      TIER_MARS = b.comment("Required Transit Module tier to travel to Mars.").defineInRange("mars", 2, 0, 4);
      TIER_VENUS = b.comment("Required Transit Module tier to travel to Venus.").defineInRange("venus", 3, 0, 4);
      TIER_MERCURY = b.comment("Required Transit Module tier to travel to Mercury.").defineInRange("mercury", 3, 0, 4);
      TIER_GLACIO = b.comment("Required Transit Module tier to travel to Glacio.").defineInRange("glacio", 4, 0, 4);
      b.pop();
      b.pop();
      SPEC = b.build();
   }
}
