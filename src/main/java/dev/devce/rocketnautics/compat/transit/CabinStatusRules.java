package dev.devce.rocketnautics.compat.transit;

public final class CabinStatusRules {
   public enum Status {
      OFFLINE,
      SEALED,
      BREACH,
      NO_OXYGEN
   }

   public static Status evaluate(int distributorCount, int distributedBlocks, int blockLimit, boolean wasPreviouslySealed, boolean hasPowerOrActive) {
      if (distributorCount <= 0) {
         return Status.OFFLINE;
      }

      if (blockLimit > 0 && distributedBlocks >= blockLimit) {
         return Status.BREACH;
      }

      if (distributedBlocks > 0) {
         return Status.SEALED;
      }

      if (wasPreviouslySealed && hasPowerOrActive) {
         return Status.BREACH;
      }

      return Status.NO_OXYGEN;
   }

   private CabinStatusRules() {
   }
}
