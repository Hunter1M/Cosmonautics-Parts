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
   private static final int RESEAT_TICKS = 15;
   private final Map<UUID, ShipArrivalHold.Hold> held = new HashMap<>();
   private final Map<UUID, PendingReseat> pendingReseats = new HashMap<>();

   private record PendingReseat(UUID playerId, ServerSubLevel ship, net.minecraft.core.BlockPos seatPlotPos, long until) {}

   ShipArrivalHold() {
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::beforePhysics);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterPhysics);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterTick);
      NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
         if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
            this.held.values().removeIf(h -> h.ship.getLevel() == sl);
         }
      });
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
         this.held.clear();
         this.pendingReseats.clear();
      });
   }

   void arrive(List<ServerSubLevel> ships, long now) {
      for (ServerSubLevel ship : ships) {
         Pose3d pose = ship.logicalPose();
         ShipArrivalHold.Hold hold = new ShipArrivalHold.Hold(ship, new Vector3d(pose.position()), new Quaterniond(pose.orientation()), now + (long)HOLD_TICKS);
         this.held.put(ship.getUniqueId(), hold);
         SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(ship.getLevel());
         if (sys != null) {
            pin(hold.ship, hold.position, hold.orientation, sys);
         }
      }
   }

   boolean active(ServerSubLevel ship) {
      ShipArrivalHold.Hold hold = this.held.get(ship.getUniqueId());
      if (hold == null || hold.ship != ship || ship.isRemoved()) return false;
      var server = ship.getLevel().getServer();
      return server != null && (long)server.getTickCount() < hold.until;
   }

   private void beforePhysics(ForgeSablePrePhysicsTickEvent event) {
      this.hold(event.getPhysicsSystem());
   }

   private void afterPhysics(ForgeSablePostPhysicsTickEvent event) {
      this.hold(event.getPhysicsSystem());
   }

   private void hold(SubLevelPhysicsSystem system) {
      if (system == null || system.getLevel().getServer() == null) return;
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

   void scheduleReseat(UUID playerId, ServerSubLevel ship, net.minecraft.core.BlockPos seatPlotPos, long now) {
      if (playerId != null && ship != null && seatPlotPos != null) {
         this.pendingReseats.put(playerId, new PendingReseat(playerId, ship, seatPlotPos.immutable(), now + RESEAT_TICKS));
      }
   }

   static void tryReseatPlayer(net.minecraft.server.level.ServerPlayer player, ServerSubLevel ship, net.minecraft.core.BlockPos seatPlotPos) {
      if (player == null || player.isRemoved() || player.isPassenger() || ship == null || ship.isRemoved()) return;
      net.minecraft.server.level.ServerLevel dest = ship.getLevel();
      if (player.level() != dest || !dest.isLoaded(seatPlotPos)) return;
      net.minecraft.world.level.block.state.BlockState state = dest.getBlockState(seatPlotPos);
      if (state.getBlock() instanceof dev.devce.rocketnautics.content.blocks.AirplaneSeatBlock airSeat) {
         airSeat.sitPlayerDown(dest, seatPlotPos, player);
      } else if (state.getBlock() instanceof com.simibubi.create.content.contraptions.actors.seat.SeatBlock) {
         com.simibubi.create.content.contraptions.actors.seat.SeatBlock.sitDown(dest, seatPlotPos, player);
      }
   }

   private void afterTick(Post event) {
      for (ShipArrivalHold.Hold hold : List.copyOf(this.held.values())) {
         if (this.active(hold.ship)) {
            SubLevelPhysicsSystem sys = SubLevelPhysicsSystem.get(hold.ship.getLevel());
            if (sys != null) {
               pin(hold.ship, hold.position, hold.orientation, sys);
            }
         } else {
            this.held.remove(hold.ship.getUniqueId(), hold);
         }
      }
      if (!this.pendingReseats.isEmpty()) {
         long now = event.getServer().getTickCount();
         var it = this.pendingReseats.entrySet().iterator();
         while (it.hasNext()) {
            PendingReseat pr = it.next().getValue();
            if (now >= pr.until || pr.ship.isRemoved()) {
               it.remove();
               continue;
            }
            net.minecraft.server.level.ServerPlayer sp = event.getServer().getPlayerList().getPlayer(pr.playerId);
            if (sp == null || sp.isRemoved() || sp.level() != pr.ship.getLevel()) {
               it.remove();
               continue;
            }
            if (sp.isPassenger()) {
               it.remove();
               continue;
            }
            tryReseatPlayer(sp, pr.ship, pr.seatPlotPos);
            if (sp.isPassenger()) {
               it.remove();
            }
         }
      }
   }

   static void pin(ServerSubLevel ship, Vector3d position, Quaterniond orientation, SubLevelPhysicsSystem system) {
      if (system == null) return;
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
