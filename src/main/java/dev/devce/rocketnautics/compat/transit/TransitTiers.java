package dev.devce.rocketnautics.compat.transit;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

public final class TransitTiers {
   public static final int MAX_TIER = TransitTierRules.MAX_TIER;

   public static boolean canTravel(boolean gatingEnabled, boolean allowEarthReturn, int availableTier, int requiredTier, boolean isEarthSurface) {
      return TransitTierRules.canTravel(gatingEnabled, allowEarthReturn, availableTier, requiredTier, isEarthSurface);
   }

   public static int requiredTier(ResourceLocation dimension) {
      NavigationTargets.Body body = NavigationTargets.body(dimension);
      if (body == null) {
         return 0;
      }

      if (body.id().equals("earth")) {
         return body.orbit().equals(dimension) ? TransitConfig.TIER_EARTH_ORBIT.get() : TransitConfig.TIER_EARTH.get();
      }

      return switch (body.id()) {
         case "moon" -> TransitConfig.TIER_MOON.get();
         case "mars" -> TransitConfig.TIER_MARS.get();
         case "venus" -> TransitConfig.TIER_VENUS.get();
         case "mercury" -> TransitConfig.TIER_MERCURY.get();
         case "glacio" -> TransitConfig.TIER_GLACIO.get();
         default -> 0;
      };
   }

   public static boolean isLocalOrbitAscent(ResourceLocation source, ResourceLocation destination) {
      if (source == null || destination == null) {
         return false;
      }
      NavigationTargets.Body body = NavigationTargets.body(source);
      return body != null
         && ((body.surface().equals(source) && body.orbit().equals(destination))
            || (body.orbit().equals(source) && body.surface().equals(destination)));
   }

   public static boolean canTravelTo(ResourceLocation destination, int availableTier) {
      return canTravelTo(null, destination, availableTier);
   }

   public static boolean canTravelTo(ResourceLocation source, ResourceLocation destination, int availableTier) {
      if (isLocalOrbitAscent(source, destination)) {
         return true;
      }
      return canTravel(
         TransitConfig.TIER_GATING.get(),
         TransitConfig.TIER_ALLOW_EARTH_RETURN.get(),
         availableTier,
         requiredTier(destination),
         Level.OVERWORLD.location().equals(destination)
      );
   }

   public static boolean canNonShipTravel(ResourceLocation source, ResourceLocation destination) {
      return canTravelTo(source, destination, TransitConfig.TIER_NON_SHIP_MAX.get());
   }

   public static boolean canPlayerTravel(ServerPlayer player, ShipAccess ships, ResourceLocation destination) {
      if (!TransitConfig.TIER_GATING.get()) {
         return true;
      }

      int available = ships.usesShipPhysics(player) ? ships.shipTier(player) : TransitConfig.TIER_NON_SHIP_MAX.get();
      return canTravelTo(player.level().dimension().location(), destination, available);
   }

   private TransitTiers() {
   }
}
