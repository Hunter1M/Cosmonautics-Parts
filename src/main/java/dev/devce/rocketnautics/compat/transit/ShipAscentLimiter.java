package dev.devce.rocketnautics.compat.transit;

import com.breakinblocks.aeroportals.portal.PortalTeleport;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3d;

final class ShipAscentLimiter {
   private final TransitService transit;

   ShipAscentLimiter(TransitService transit) {
      this.transit = transit;
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ForgeSablePrePhysicsTickEvent e) -> this.limit(e.getPhysicsSystem(), e.getTimeStep()));
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ForgeSablePostPhysicsTickEvent e) -> this.limit(e.getPhysicsSystem(), e.getTimeStep()));
   }

   private void limit(SubLevelPhysicsSystem system, double step) {
      if (TransitConfig.ENABLED.get()
         && TransitConfig.LIMIT_ASCENT.get()
         && TransitConfig.SHIPS.get()
         && this.transit.route(system.getLevel()) != null) {
         ServerSubLevelContainer container = SubLevelContainer.getContainer(system.getLevel());
         if (container != null) {
            PhysicsPipeline pipeline = system.getPipeline();
            HashSet<UUID> processed = new HashSet<>();
            double start = TransitConfig.SLOWDOWN_START.get();
            double cap = TransitConfig.ASCENT_SPEED.get();

            for (ServerSubLevel ship : List.copyOf(container.getAllSubLevels())) {
               if (!ship.isRemoved() && !processed.contains(ship.getUniqueId())) {
                  RigidBodyHandle handle = system.getPhysicsHandle(ship);
                  if (handle != null && handle.isValid()) {
                     Vector3d velocity = pipeline.getLinearVelocity(ship, new Vector3d());
                     if (Double.isFinite(velocity.y)
                        && velocity.y > cap
                        && ship.logicalPose().position().y() + velocity.y * step >= start) {
                        for (ServerSubLevel member : PortalTeleport.transferGroup(system.getLevel(), ship)) {
                           if (!member.isRemoved() && processed.add(member.getUniqueId())) {
                              handle = system.getPhysicsHandle(member);
                              if (handle != null && handle.isValid()) {
                                 velocity = pipeline.getLinearVelocity(member, new Vector3d());
                                 if (Double.isFinite(velocity.y) && velocity.y > cap) {
                                    pipeline.addLinearAndAngularVelocity(member, new Vector3d(0.0, cap - velocity.y, 0.0), new Vector3d());
                                    member.latestLinearVelocity.y = cap;
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }
}
