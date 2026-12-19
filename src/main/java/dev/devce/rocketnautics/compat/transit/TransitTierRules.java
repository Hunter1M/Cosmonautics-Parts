package dev.devce.rocketnautics.compat.transit;

public final class TransitTierRules {
   public static final int MAX_TIER = 4;

   public static boolean canTravel(boolean gatingEnabled, boolean allowEarthReturn, int availableTier, int requiredTier, boolean isEarthSurface) {
      if (!gatingEnabled || requiredTier <= 0) {
         return true;
      }

      if (allowEarthReturn && isEarthSurface) {
         return true;
      }

      return availableTier >= requiredTier;
   }

   private TransitTierRules() {
   }
}
