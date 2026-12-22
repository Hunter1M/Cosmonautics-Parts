package dev.devce.rocketnautics.compat.transit;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

final class AeronauticsAccess implements ShipAccess {
   private final TransitService transit;
   private final AeroTransfer transfer;
   private final ShipNavigationHold navigationHold;
   private boolean warned;

   AeronauticsAccess(TransitService transit, boolean dimensionalSable) {
      this.transit = transit;
      this.transfer = dimensionalSable ? new AeroTransfer(transit) : null;
      this.navigationHold = dimensionalSable ? new ShipNavigationHold() : null;
      if (dimensionalSable) {
         new ShipAscentLimiter(transit);
      }
   }

   @Override
   public void tick(List<ServerLevel> levels, long now) {
      if (this.transfer == null) {
         this.warn();
      } else {
         ArrayList<ServerSubLevel> present = new ArrayList<>();

         for (ServerLevel level : levels) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) {
               present.addAll(List.copyOf(container.getAllSubLevels()));
            }
         }

         for (ServerSubLevel sub : present) {
            if (!sub.isRemoved() && !this.transfer.held(sub) && !this.transit.onCooldown(sub.getUniqueId(), now)) {
               TransitService.Route route = this.transit.route(sub.getLevel());
               if (route != null && sub.logicalPose().position().y() >= route.triggerY() && !this.waiting(sub)) {
                  this.transfer.move(sub, route, now);
               }
            }
         }
      }
   }

   @Override
   public void tickReentry(List<ServerLevel> levels, long now) {
      if (this.transfer == null) {
         return;
      }

      ArrayList<ServerSubLevel> present = new ArrayList<>();
      for (ServerLevel level : levels) {
         ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
         if (container != null) {
            present.addAll(List.copyOf(container.getAllSubLevels()));
         }
      }

      for (ServerSubLevel sub : present) {
         if (!sub.isRemoved() && !this.transfer.held(sub) && !this.transit.onCooldown(sub.getUniqueId(), now)) {
            TransitService.Route reentry = this.transit.reentryRoute(sub.getLevel());
            if (reentry != null && sub.logicalPose().position().y() <= reentry.triggerY()) {
               this.transfer.move(sub, reentry, now);
            }
         }
      }
   }

   void clear() {
      if (this.transfer != null) {
         this.transfer.clear();
      }
   }

   @Override
   public boolean handleEntity(Entity entity, TransitService.Route route, long now) {
      if (!TransitConfig.SHIPS.get()) {
         return false;
      }

      SubLevel containing = Sable.HELPER.getContaining(entity);
      if (containing != null) {
         return true;
      }

      ServerSubLevel ship = this.navigationShip(entity);
      if (ship == null || ship.isRemoved()) {
         return false;
      }

      if (this.waiting(ship)) {
         return true;
      }

      if (entity.getY() >= route.triggerY() && TransitConfig.SHIPS.get() && !this.transit.onCooldown(ship.getUniqueId(), now)) {
         if (this.transfer != null) {
            this.transfer.move(ship, route, now, ship.logicalPose().position().y() + route.arrivalY() - entity.getY());
         } else {
            this.warn();
         }
      }

      return true;
   }

   @Override
   public Entity allowTransfer(Entity entity, Supplier<Entity> action) {
      return this.transfer == null ? action.get() : this.transfer.allowTransfer(entity, action);
   }

   @Override
   public double ascentAltitude(Entity entity) {
      return worldAltitude(entity, this.transfer != null);
   }

   private static SubLevel resolveTrackingSubLevel(Entity entity) {
      if (entity.isPassenger() && entity.getVehicle() != null) {
         SubLevel vehicleSub = Sable.HELPER.getContaining(entity.getVehicle());
         if (vehicleSub != null && !vehicleSub.isRemoved()) {
            return vehicleSub;
         }
      }
      SubLevel sub = Sable.HELPER.getTrackingOrVehicleSubLevel(entity);
      if (sub == null) {
         SubLevel last = Sable.HELPER.getLastTrackingSubLevel(entity);
         if (last != null && !last.isRemoved() && last.boundingBox().toMojang().inflate(1.5).intersects(entity.getBoundingBox())) {
            sub = last;
         }
      }
      if (sub == null && entity.level() instanceof ServerLevel sl) {
         ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
         if (container != null) {
            for (SubLevel candidate : container.getAllSubLevels()) {
               if (!candidate.isRemoved() && candidate.boundingBox().toMojang().inflate(1.5).intersects(entity.getBoundingBox())) {
                  return candidate;
               }
            }
         }
      }

      return sub;
   }

   private static double worldAltitude(Entity entity, boolean canMoveShips) {
      if (!TransitConfig.SHIPS.get()) {
         return TransitConfig.ENTITIES.get() ? entity.getY() : Double.NaN;
      }
      SubLevel containing = Sable.HELPER.getContaining(entity);
      SubLevel sub = containing != null ? containing : resolveTrackingSubLevel(entity);
      if (sub == null) {
         return TransitConfig.ENTITIES.get() ? entity.getY() : Double.NaN;
      } else if (!sub.isRemoved() && canMoveShips) {
         return containing != null ? sub.logicalPose().position().y() : Math.max(entity.getY(), sub.logicalPose().position().y());
      } else {
         return Double.NaN;
      }
   }

   @Override
   public boolean usesShipPhysics(Entity entity) {
      return this.navigationShip(entity) != null;
   }

   private ServerSubLevel navigationShip(Entity entity) {
      SubLevel sub = Sable.HELPER.getContaining(entity);
      if (sub == null) {
         sub = resolveTrackingSubLevel(entity);
      }

      if (sub instanceof ServerSubLevel ship && !ship.isRemoved()) {
         return ship;
      }

      return null;
   }

   @Override
   public UUID navigationVehicle(Entity entity) {
      ServerSubLevel sub = this.navigationShip(entity);
      return sub == null ? entity.getRootVehicle().getUUID() : sub.getUniqueId();
   }

   private boolean waiting(ServerSubLevel ship) {
      if (TransitConfig.ORBITAL_STAGING.get() && !NavigationTargets.isOrbit(ship.getLevel().dimension().location())) {
         return false;
      }
      List<ServerSubLevel> group = this.transfer == null ? List.of(ship) : this.transfer.group(ship);
      return ship.getLevel()
         .players()
         .stream()
         .anyMatch(
            p -> this.transit.navigation.supported(p)
                  && group.stream()
                     .anyMatch(member -> member == this.navigationShip(p) || member.boundingBox().toMojang().inflate(1.0).intersects(p.getBoundingBox()))
         );
   }

   @Override
   public boolean navigate(Entity entity, TransitService.Route route, long now, int tierOverride) {
      ServerSubLevel ship = this.navigationShip(entity);
      if (ship != null && this.transfer != null && !this.transfer.held(ship)) {
         double arrival = Sable.HELPER.getContaining(entity) != null ? route.arrivalY() : ship.logicalPose().position().y() + route.arrivalY() - entity.getY();
         List<ServerSubLevel> group = this.transfer.group(ship);
         boolean moved = this.transfer.move(ship, route, now, arrival, tierOverride);
         if (moved) {
            this.navigationHold.transferred(group);
         }

         return moved;
      } else {
         return false;
      }
   }

   @Override
   public void holdNavigation(Entity entity, UUID token, long until) {
      ServerSubLevel ship = this.navigationShip(entity);
      if (ship != null && this.transfer != null) {
         this.navigationHold.hold(entity.getUUID(), token, this.transfer.group(ship), until);
      }
   }

   @Override
   public void releaseNavigation(UUID player) {
      if (this.navigationHold != null) {
         this.navigationHold.release(player);
      }
   }

   @Override
   public int shipTier(Entity entity) {
      ServerSubLevel ship = this.navigationShip(entity);
      return this.shipTier(ship);
   }

   int shipTier(ServerSubLevel ship) {
      return ship != null && this.transfer != null ? this.transfer.shipTier(ship) : 0;
   }

   private void warn() {
      if (!this.warned) {
         this.warned = true;
         TransitService.LOGGER.warn("Dimensional Sable is required to enable whole-ship Astra Transit. Ship passengers will stay with their ship.");
      }
   }
}
