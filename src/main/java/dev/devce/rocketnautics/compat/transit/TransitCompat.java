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
      boolean hasAeroPortals = ModList.get().isLoaded("aeroportals");

      if (hasAdAstra) {
         ShipLifeSupport.init();
         lifeSupportActive = true;
      }

      if (hasAdAstra && hasAeroPortals) {
         service = new TransitService(modBus, container);
         RocketNautics.LOGGER.info("[Cosmonautics] Ad Astra and AeroPortals detected; Astra Transit enabled.");
      } else {
         RocketNautics.LOGGER.info(
            "[Cosmonautics] Optional Astra Transit inactive (ad_astra={}, aeroportals={}); running in standalone aerospace parts mode.",
            hasAdAstra,
            hasAeroPortals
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
      inactive.put("shipTier", 0);
      inactive.put("unlockedTargets", List.of());
      return inactive;
   }

   private TransitCompat() {
   }
}
