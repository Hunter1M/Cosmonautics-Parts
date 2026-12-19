package dev.devce.rocketnautics.compat.transit;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Pre;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Post;

final class AscentLimiter {
   private final TransitService transit;
   private final ShipAccess ships;

   AscentLimiter(TransitService transit, ShipAccess ships) {
      this.transit = transit;
      this.ships = ships;
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (Pre e) -> this.limit(e.getEntity()));
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (Post e) -> this.limit(e.getEntity()));
   }

   private void limit(Entity entity) {
      if (TransitConfig.ENABLED.get()
         && TransitConfig.LIMIT_ASCENT.get()
         && TransitConfig.ENTITIES.get()
         && entity.level() instanceof ServerLevel level
         && !entity.isPassenger()
         && !entity.isRemoved()
         && (entity instanceof LivingEntity || entity instanceof VehicleEntity || entity.isVehicle())
         && (!(entity instanceof Player p) || !p.isSpectator())) {
         Vec3 v = entity.getDeltaMovement();
         double cap = TransitConfig.ASCENT_SPEED.get() / 20.0;
         if (v.y > cap
            && entity.getY() + v.y >= TransitConfig.SLOWDOWN_START.get()
            && !this.ships.usesShipPhysics(entity)
            && this.transit.route(level) != null) {
            entity.setDeltaMovement(v.x, cap, v.z);
            entity.hurtMarked = true;
            entity.hasImpulse = true;
         }
      }
   }
}
