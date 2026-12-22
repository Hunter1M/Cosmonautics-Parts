package dev.devce.rocketnautics.compat.transit;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class ShipNavigationHold {
   private final Map<UUID, ShipNavigationHold.Lease> owners = new HashMap<>();
   private final Map<UUID, ShipNavigationHold.Pose> poses = new HashMap<>();

   ShipNavigationHold() {
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ForgeSablePrePhysicsTickEvent e) -> this.pinAll(e.getPhysicsSystem()));
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ForgeSablePostPhysicsTickEvent e) -> this.pinAll(e.getPhysicsSystem()));
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterTick);
      NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e) -> {
         if (e.getLevel() instanceof ServerLevel sl) {
            this.poses.values().removeIf(pose -> pose.level == sl);
            this.owners.values().removeIf(lease -> lease.ships.stream().noneMatch(this.poses::containsKey));
         }
      });
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
         this.owners.clear();
         this.poses.clear();
      });
   }

   void hold(UUID player, UUID token, List<ServerSubLevel> group, long until) {
      HashSet<UUID> ids = new HashSet<>();

      for (ServerSubLevel ship : group) {
         if (!ship.isRemoved()) {
            ids.add(ship.getUniqueId());
            ShipNavigationHold.Pose previous = this.poses.get(ship.getUniqueId());
            if (previous == null || previous.ship != ship || previous.level != ship.getLevel()) {
               Pose3d pose = ship.logicalPose();
               Vector3d savedLinVel = new Vector3d();
               Vector3d savedAngVel = new Vector3d();
               SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(ship.getLevel());
               if (sys != null) {
                  var handle = sys.getPhysicsHandle(ship);
                  if (handle != null && handle.isValid()) {
                     handle.getLinearVelocity(savedLinVel);
                     handle.getAngularVelocity(savedAngVel);
                  }
               }
               this.poses
                  .put(
                     ship.getUniqueId(),
                     new ShipNavigationHold.Pose(ship, ship.getLevel(), new Vector3d(pose.position()), new Quaterniond(pose.orientation()), savedLinVel, savedAngVel)
                  );
            }
         }
      }

      if (ids.isEmpty()) {
         this.release(player);
      } else {
         this.owners.put(player, new ShipNavigationHold.Lease(token, Set.copyOf(ids), until));
         ShipNavigationHold.Pose firstPose = this.poses.get(ids.iterator().next());
         if (firstPose != null && firstPose.level.getServer() != null) {
            this.prune(firstPose.level.getServer().getTickCount());
         }

         for (UUID id : ids) {
            ShipNavigationHold.Pose pose = this.poses.get(id);
            if (pose != null) {
               SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(pose.level);
               if (sys != null) {
                  pin(pose, sys);
               }
            }
         }
      }
   }

   void release(UUID player) {
      this.owners.remove(player);
      this.removeUnowned(true);
   }

   void transferred(List<ServerSubLevel> group) {
      HashSet<UUID> ids = new HashSet<>();
      group.forEach(ship -> ids.add(ship.getUniqueId()));
      this.owners.values().removeIf(lease -> !Collections.disjoint(lease.ships, ids));
      this.removeUnowned(false);
   }

   private void prune(long now) {
      this.owners.values().removeIf(lease -> now >= lease.until);
      this.poses.values().removeIf(pose -> pose.ship.isRemoved() || pose.ship.getLevel() != pose.level);
      this.owners.values().removeIf(lease -> lease.ships.stream().noneMatch(this.poses::containsKey));
      this.removeUnowned(true);
   }

   private void removeUnowned(boolean restoreVelocity) {
      HashSet<UUID> referenced = new HashSet<>();
      this.owners.values().forEach(lease -> referenced.addAll(lease.ships));
      var it = this.poses.entrySet().iterator();
      while (it.hasNext()) {
         var entry = it.next();
         if (!referenced.contains(entry.getKey())) {
            ShipNavigationHold.Pose released = entry.getValue();
            it.remove();
            if (restoreVelocity && !released.ship.isRemoved() && released.ship.getLevel() == released.level) {
               SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(released.level);
               if (sys != null) {
                  var handle = sys.getPhysicsHandle(released.ship);
                  if (handle != null && handle.isValid()) {
                     handle.addLinearAndAngularVelocity(released.savedLinearVelocity, released.savedAngularVelocity);
                  }
               }
            }
         }
      }
   }

   private void pinAll(SubLevelPhysicsSystem system) {
      if (!this.poses.isEmpty() && system != null && system.getLevel().getServer() != null) {
         this.prune((long)system.getLevel().getServer().getTickCount());

         for (ShipNavigationHold.Pose pose : List.copyOf(this.poses.values())) {
            if (pose.level == system.getLevel()) {
               pin(pose, system);
            }
         }
      }
   }

   private void afterTick(Post event) {
      if (!this.poses.isEmpty()) {
         this.prune((long)event.getServer().getTickCount());

         for (ShipNavigationHold.Pose pose : List.copyOf(this.poses.values())) {
            SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(pose.level);
            if (sys != null) {
               pin(pose, sys);
            }
         }
      }
   }

   private static void pin(ShipNavigationHold.Pose pose, SubLevelPhysicsSystem system) {
      if (system != null && !pose.ship.isRemoved() && pose.ship.getLevel() == pose.level) {
         ShipArrivalHold.pin(pose.ship, pose.position, pose.orientation, system);
      }
   }

   private static record Lease(UUID token, Set<UUID> ships, long until) {
   }

   private static record Pose(ServerSubLevel ship, ServerLevel level, Vector3d position, Quaterniond orientation, Vector3d savedLinearVelocity, Vector3d savedAngularVelocity) {
   }
}
