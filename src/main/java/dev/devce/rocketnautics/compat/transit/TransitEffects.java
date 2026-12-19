package dev.devce.rocketnautics.compat.transit;

import java.util.Collection;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

final class TransitEffects {
   private long budgetTick = Long.MIN_VALUE;
   private int bursts;

   void completed(ServerLevel source, ServerLevel destination, Vec3 departure, Vec3 arrival, Collection<UUID> travelers, boolean ship) {
      this.burst(source, departure, false);
      boolean playerArrived = false;

      for (UUID id : travelers) {
         ServerPlayer player = destination.getServer().getPlayerList().getPlayer(id);
         if (player != null && player.serverLevel() == destination) {
            playerArrived = true;
            this.burst(destination, player.position(), true);
            if (TransitConfig.ARRIVAL_MESSAGES.get()) {
               String place = NavigationTargets.name(destination.dimension().location());
               Component message = ship
                  ? Component.translatableWithFallback("message.rocketnautics.arrived_ship", "Arrived in %s | Ship stabilizing", place)
                  : Component.translatableWithFallback("message.rocketnautics.arrived", "Arrived in %s", place);
               player.displayClientMessage(message.copy().withStyle(ChatFormatting.AQUA), true);
            }
         }
      }

      if (!playerArrived) {
         this.burst(destination, arrival, true);
      }
   }

   void clear() {
      this.budgetTick = Long.MIN_VALUE;
      this.bursts = 0;
   }

   private void burst(ServerLevel level, Vec3 point, boolean arrival) {
      if (TransitConfig.EFFECT_PARTICLES.get() || TransitConfig.EFFECT_SOUNDS.get()) {
         long tick = level.getServer().getTickCount();
         if (this.budgetTick != tick) {
            this.budgetTick = tick;
            this.bursts = 0;
         }

         if (this.bursts < TransitConfig.EFFECT_BUDGET.get()) {
            this.bursts++;
            if (TransitConfig.EFFECT_PARTICLES.get()) {
               SimpleParticleType particle = arrival ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL;
               int points = TransitConfig.EFFECT_RING_POINTS.get();

               for (int i = 0; i < points; i++) {
                  double angle = (Math.PI * 2) * (double)i / (double)points;
                  level.sendParticles(particle, point.x + 1.6 * Math.cos(angle), point.y + 0.7, point.z + 1.6 * Math.sin(angle), 1, 0.02, 0.08, 0.02, 0.01);
               }

               level.sendParticles(particle, point.x, point.y + 1.0, point.z, 12, 0.5, 0.8, 0.5, 0.05);
            }

            if (TransitConfig.EFFECT_SOUNDS.get()) {
               level.playSound(
                  null,
                  point.x,
                  point.y + 1.0,
                  point.z,
                  arrival ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.ENDERMAN_TELEPORT,
                  SoundSource.PLAYERS,
                  0.55F,
                  arrival ? 1.2F : 0.7F
               );
            }
         }
      }
   }
}
