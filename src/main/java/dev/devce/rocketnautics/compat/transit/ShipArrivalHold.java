package dev.devce.rocketnautics.compat.transit;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class ShipArrivalHold {
   private static final int HOLD_TICKS = 100;
   private final Map<UUID, ShipArrivalHold.Hold> held = new HashMap<>();

   ShipArrivalHold() {
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::beforePhysics);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterPhysics);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterTick);
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> this.held.clear());
   }

   void arrive(List<ServerSubLevel> ships, long now) {
      for (ServerSubLevel ship : ships) {
         Pose3d pose = ship.logicalPose();
         ShipArrivalHold.Hold hold = new ShipArrivalHold.Hold(ship, new Vector3d(pose.position()), new Quaterniond(pose.orientation()), now + 100L);
         this.held.put(ship.getUniqueId(), hold);
         pin(hold.ship, hold.position, hold.orientation, SubLevelPhysicsSystem.require(ship.getLevel()));
      }
   }

   boolean active(ServerSubLevel ship) {
      ShipArrivalHold.Hold hold = this.held.get(ship.getUniqueId());
      return hold != null && hold.ship == ship && !ship.isRemoved() && (long)ship.getLevel().getServer().getTickCount() < hold.until;
   }

   private void beforePhysics(ForgeSablePrePhysicsTickEvent event) {
      this.hold(event.getPhysicsSystem());
   }

   private void afterPhysics(ForgeSablePostPhysicsTickEvent event) {
      this.hold(event.getPhysicsSystem());
   }

   private void hold(SubLevelPhysicsSystem system) {
      long now = (long)system.getLevel().getServer().getTickCount();
      Iterator<ShipArrivalHold.Hold> iterator = this.held.values().iterator();

      while (iterator.hasNext()) {
         ShipArrivalHold.Hold hold = iterator.next();
         if (hold.ship.isRemoved()) {
            iterator.remove();
         } else if (hold.ship.getLevel() == system.getLevel()) {
            if (now >= hold.until) {
               iterator.remove();
            } else {
               pin(hold.ship, hold.position, hold.orientation, system);
            }
         }
      }
   }

   private void afterTick(Post event) {
      for (ShipArrivalHold.Hold hold : List.copyOf(this.held.values())) {
         if (this.active(hold.ship)) {
            pin(hold.ship, hold.position, hold.orientation, SubLevelPhysicsSystem.require(hold.ship.getLevel()));
         } else {
            this.held.remove(hold.ship.getUniqueId(), hold);
         }
      }
   }

   static void pin(ServerSubLevel ship, Vector3d position, Quaterniond orientation, SubLevelPhysicsSystem system) {
      RigidBodyHandle handle = system.getPhysicsHandle(ship);
      if (handle != null && handle.isValid()) {
         PhysicsPipeline pipeline = system.getPipeline();
         pipeline.resetVelocity(ship);
         pipeline.teleport(ship, position, orientation);
      }

      ship.logicalPose().position().set(position);
      ship.logicalPose().orientation().set(orientation);
      ship.updateLastPose();
      ship.latestLinearVelocity.zero();
      ship.latestAngularVelocity.zero();
      ship.updateBoundingBox();
   }

   private static record Hold(ServerSubLevel ship, Vector3d position, Quaterniond orientation, long until) {
   }
}
