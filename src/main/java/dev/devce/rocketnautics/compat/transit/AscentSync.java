package dev.devce.rocketnautics.compat.transit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class AscentSync {
   private record LastSent(boolean show, double altitude, ResourceLocation dim, long sentTick) {}

   private final Map<UUID, LastSent> lastSent = new HashMap<>();

   void tick(MinecraftServer server, TransitService transit, ShipAccess ships) {
      int tick = server.getTickCount();
      if (tick % 200 == 0) {
         this.lastSent.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
      }

      boolean enabled = TransitConfig.ENABLED.get();
      boolean hud = TransitConfig.ASCENT_HUD.get();
      double startY = TransitConfig.ASCENT_START.get();
      double slowdownY = TransitConfig.SLOWDOWN_START.get();
      boolean limitAscent = TransitConfig.LIMIT_ASCENT.get() && TransitConfig.ENTITIES.get();
      double ascentSpeed = TransitConfig.ASCENT_SPEED.get();
      Map<net.minecraft.server.level.ServerLevel, TransitService.Route> routeCache = enabled ? new HashMap<>() : Map.of();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player.connection.hasChannel(AscentPayload.TYPE)) {
            TransitService.Route route = enabled && !player.isSpectator()
               ? routeCache.computeIfAbsent(player.serverLevel(), transit::route)
               : null;
            double y = route == null ? 0.0 : ships.ascentAltitude(player);
            ResourceLocation dim = player.level().dimension().location();
            double triggerY = route == null ? 0.0 : route.triggerY();
            boolean show = route != null && hud && Double.isFinite(y) && Double.isFinite(startY) && Double.isFinite(triggerY) && triggerY > startY;
            LastSent prev = this.lastSent.get(player.getUUID());
            boolean shouldSend = prev == null
               || prev.show != show
               || !dim.equals(prev.dim)
               || (show && tick - prev.sentTick >= 4L)
               || (!show && tick - prev.sentTick >= 40L);
            if (shouldSend) {
               AscentPayload packet = new AscentPayload(
                  dim,
                  route != null && hud,
                  y,
                  startY,
                  triggerY,
                  slowdownY,
                  route != null && Double.isFinite(y) && limitAscent && !ships.usesShipPhysics(player) ? ascentSpeed : 0.0
               );
               this.lastSent.put(player.getUUID(), new LastSent(show, y, dim, tick));
               player.connection.send(packet);
            }
         }
      }
   }

   void clear() {
      this.lastSent.clear();
   }
}
