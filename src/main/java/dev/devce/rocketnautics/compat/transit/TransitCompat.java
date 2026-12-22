package dev.devce.rocketnautics.compat.transit;

import dev.devce.rocketnautics.RocketNautics;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

public final class TransitCompat {
   private static TransitService service;
   private static boolean lifeSupportActive = false;

   public static void init(IEventBus modBus, ModContainer container) {
      boolean hasAdAstra = ModList.get().isLoaded("ad_astra");
      boolean hasDimensionalSable = ModList.get().isLoaded("dimensional_sable");

      if (hasAdAstra) {
         ShipLifeSupport.init();
         lifeSupportActive = true;
      }

      if (hasAdAstra && hasDimensionalSable) {
         service = new TransitService(modBus, container);
         RocketNautics.LOGGER.info("[Cosmonautics] Ad Astra and Dimensional Sable detected; Astra Transit enabled.");
      } else {
         RocketNautics.LOGGER.info(
            "[Cosmonautics] Optional Astra Transit inactive (ad_astra={}, dimensional_sable={}); running in standalone aerospace parts mode.",
            hasAdAstra,
            hasDimensionalSable
         );
      }
   }

   public static boolean isActive() {
      return service != null;
   }

   public static boolean openAdminDrive(net.minecraft.server.level.ServerPlayer player, int tier) {
      return service != null && player != null && service.openAdminDrive(player, tier);
   }

   public static boolean isLifeSupportActive() {
      return lifeSupportActive;
   }

   public static boolean isShipPressurized(Collection<ServerSubLevel> group) {
      return lifeSupportActive && ShipLifeSupport.isGroupPressurized(group);
   }

   public static boolean isShipCabinOxygenated(@Nullable ServerSubLevel ship, @Nullable BlockPos localCheckPos) {
      return lifeSupportActive && ship != null && ShipLifeSupport.inspectShip(ship, localCheckPos).cabinOxygen();
   }

   public static void grantTransitOxygenGrace(Collection<ServerSubLevel> ships, long now) {
      if (lifeSupportActive) {
         ShipLifeSupport.grantTransitGrace(ships, now);
      }
   }

   public static Map<String, Object> getLifeSupportTelemetry(@Nullable ServerSubLevel ship, @Nullable BlockPos localCheckPos) {
      if (lifeSupportActive && ship != null) {
         return ShipLifeSupport.inspectShip(ship, localCheckPos).toLuaMap();
      }

      Map<String, Object> inactive = new LinkedHashMap<>();
      inactive.put("active", false);
      inactive.put("status", CabinStatusRules.Status.OFFLINE.name());
      inactive.put("sealed", false);
      inactive.put("hullBreach", false);
      inactive.put("cabinOxygen", false);
      inactive.put("distributorCount", 0);
      inactive.put("distributedBlocks", 0);
      inactive.put("blockLimit", 0);
      inactive.put("fluidPerTick", 0.0);
      inactive.put("energyPerTick", 0.0);
      return inactive;
   }

   public static int[] getLifeSupportMfdState(@Nullable ServerSubLevel ship, @Nullable BlockPos localCheckPos) {
      if (!lifeSupportActive || ship == null) {
         return null;
      }
      ShipLifeSupport.Snapshot snap = ShipLifeSupport.inspectShip(ship, localCheckPos);
      return new int[]{
         snap.active() ? 1 : 0,
         snap.status().ordinal(),
         snap.cabinOxygen() ? 1 : 0,
         snap.distributedBlocks(),
         snap.blockLimit(),
         Math.round(snap.fluidPerTick() * 10.0f),
         (int) Math.min(Integer.MAX_VALUE, snap.energyPerTick())
      };
   }

   public static Map<String, Object> getShipTelemetry(ServerSubLevel ship) {
      if (service != null && ship != null) {
         return service.shipTelemetry(ship);
      }

      Map<String, Object> inactive = new LinkedHashMap<>();
      inactive.put("active", false);
      inactive.put("enabled", false);
      inactive.put("orbitalStaging", false);
      inactive.put("inOrbit", false);
      inactive.put("dimension", "");
      inactive.put("altitude", 0.0);
      inactive.put("threshold", 0.0);
      inactive.put("startY", 0.0);
      inactive.put("progress", 0.0);
      inactive.put("ready", false);
      inactive.put("tierGating", false);
      inactive.put("shipTier", 0);
      inactive.put("unlockedTargets", List.of());
      return inactive;
   }

   public static boolean isSpace(@Nullable net.minecraft.world.level.Level level) {
      if (level == null) {
         return false;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.isSpace(level);
      }
      return level.dimension().location().getPath().endsWith("_orbit");
   }

   public static boolean isVacuum(@Nullable net.minecraft.world.level.Level level) {
      if (level == null) {
         return false;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.isVacuum(level);
      }
      String dimId = level.dimension().location().toString();
      return dimId.endsWith("_orbit") || dimId.equals("ad_astra:moon") || dimId.equals("ad_astra:mercury");
   }

   public static boolean hasAtmosphere(@Nullable net.minecraft.world.level.Level level) {
      if (level == null) {
         return false;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.hasAtmosphere(level);
      }
      return level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
   }

   public static boolean hasBreathableOxygen(@Nullable net.minecraft.world.level.Level level) {
      if (level == null) {
         return false;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.hasBreathableOxygen(level);
      }
      return level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
   }

   public static boolean hasBreathableOxygenAt(@Nullable net.minecraft.world.level.Level level, @Nullable BlockPos pos) {
      if (level == null) {
         return false;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.hasBreathableOxygenAt(level, pos);
      }
      return level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
   }

   public static double getSolarMultiplier(@Nullable net.minecraft.world.level.Level level) {
      if (level == null) {
         return 1.0;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.getSolarMultiplier(level);
      }
      if (isSpace(level)) {
         return 2.667;
      }
      return isVacuum(level) ? 1.5 : 1.0;
   }

   public static double getGravityAcceleration(@Nullable net.minecraft.world.level.Level level, @Nullable BlockPos pos) {
      if (level == null) {
         return 9.807;
      }
      if (lifeSupportActive) {
         return AdAstraEnvBridge.getGravityAcceleration(level, pos);
      }
      return isSpace(level) ? 0.0 : 9.807;
   }

   public static float getTemperatureCelsius(@Nullable net.minecraft.world.level.Level level, @Nullable BlockPos pos) {
      if (level == null || !lifeSupportActive) {
         return Float.NaN;
      }
      return AdAstraEnvBridge.getTemperatureCelsius(level, pos);
   }

   @Nullable
   public static int[] getShipTransitMfdState(@Nullable ServerSubLevel ship) {
      if (service == null || ship == null) {
         return null;
      }
      Map<String, Object> info = service.shipTelemetry(ship);
      int tier = info.get("shipTier") instanceof Number n ? n.intValue() : 0;
      int ready = Boolean.TRUE.equals(info.get("ready")) ? 1 : 0;
      int inOrbit = Boolean.TRUE.equals(info.get("inOrbit")) ? 1 : 0;
      return new int[]{tier, ready, inOrbit};
   }

   public static boolean openNavigationConsole(net.minecraft.server.level.ServerPlayer player) {
      return service != null && player != null && service.openNavigationConsole(player);
   }

   private TransitCompat() {
   }
}
