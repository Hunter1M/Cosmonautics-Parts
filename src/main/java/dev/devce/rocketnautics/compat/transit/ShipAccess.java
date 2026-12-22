package dev.devce.rocketnautics.compat.transit;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

interface ShipAccess {
   ShipAccess NONE = new ShipAccess() {
      @Override
      public void tick(List<ServerLevel> levels, long now) {
      }

      @Override
      public boolean handleEntity(Entity entity, TransitService.Route route, long now) {
         return false;
      }

      @Override
      public Entity allowTransfer(Entity entity, Supplier<Entity> action) {
         return action.get();
      }
   };

   void tick(List<ServerLevel> levels, long now);

   default void tickReentry(List<ServerLevel> levels, long now) {
   }

   boolean handleEntity(Entity entity, TransitService.Route route, long now);

   Entity allowTransfer(Entity entity, Supplier<Entity> action);

   default double ascentAltitude(Entity entity) {
      return TransitConfig.ENTITIES.get() ? entity.getY() : Double.NaN;
   }

   default boolean usesShipPhysics(Entity entity) {
      return false;
   }

   default UUID navigationVehicle(Entity entity) {
      return entity.getRootVehicle().getUUID();
   }

   default boolean navigate(Entity entity, TransitService.Route route, long now) {
      return navigate(entity, route, now, -1);
   }

   default boolean navigate(Entity entity, TransitService.Route route, long now, int tierOverride) {
      return false;
   }

   default void holdNavigation(Entity entity, UUID token, long until) {
   }

   default void releaseNavigation(UUID player) {
   }

   default int shipTier(Entity entity) {
      return 0;
   }
}
