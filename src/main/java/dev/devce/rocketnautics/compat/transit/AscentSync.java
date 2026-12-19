package dev.devce.rocketnautics.compat.transit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class AscentSync {
   private final Map<UUID, Boolean> visible = new HashMap<>();

   void tick(MinecraftServer server, TransitService transit, ShipAccess ships) {
      if (server.getTickCount() % 200 == 0) {
         this.visible.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player.connection.hasChannel(AscentPayload.TYPE)) {
            TransitService.Route route = TransitConfig.ENABLED.get() && !player.isSpectator() ? transit.route(player.serverLevel()) : null;
            double y = route == null ? 0.0 : ships.ascentAltitude(player);
            AscentPayload packet = new AscentPayload(
               player.level().dimension().location(),
               route != null && TransitConfig.ASCENT_HUD.get(),
               y,
               TransitConfig.ASCENT_START.get(),
               route == null ? 0.0 : route.triggerY(),
               TransitConfig.SLOWDOWN_START.get(),
               route != null
                     && Double.isFinite(y)
                     && TransitConfig.LIMIT_ASCENT.get()
                     && TransitConfig.ENTITIES.get()
                     && !ships.usesShipPhysics(player)
                  ? TransitConfig.ASCENT_SPEED.get()
                  : 0.0
            );
            boolean show = packet.valid();
            Boolean previous = this.visible.put(player.getUUID(), show);
            if (previous == null || previous != show || show || server.getTickCount() % 20 == 0) {
               player.connection.send(packet);
            }
         }
      }
   }

   void clear() {
      this.visible.clear();
   }
}
