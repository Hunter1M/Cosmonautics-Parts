package dev.devce.rocketnautics.compat.transit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;

final class NavigationService {
   private final Map<UUID, NavigationService.Session> sessions = new HashMap<>();
   private final Map<UUID, Long> requests = new HashMap<>();
   private final Map<UUID, Long> reopenRequests = new HashMap<>();
   private final Map<UUID, Long> activityRequests = new HashMap<>();
   private final Map<UUID, Long> shipMenuLeases = new HashMap<>();
   private final Set<UUID> timedOutMenus = new HashSet<>();
   private final Set<UUID> offered = new HashSet<>();
   private final Map<UUID, ServerGamePacketListenerImpl> navigationConnections = new HashMap<>();
   private final TransitService transit;
   private final ShipAccess ships;

   NavigationService(TransitService transit, ShipAccess ships) {
      this.transit = transit;
      this.ships = ships;
   }

   boolean supported(ServerPlayer p) {
      if (!TransitConfig.NAVIGATION.get()) {
         return false;
      }

      if (this.navigationConnections.get(p.getUUID()) == p.connection) {
         return true;
      }

      if (p.connection.hasChannel(NavigationPackets.View.TYPE)
         && p.connection.hasChannel(NavigationPackets.Select.TYPE)
         && p.connection.hasChannel(NavigationPackets.Result.TYPE)) {
         this.navigationConnections.put(p.getUUID(), p.connection);
         return true;
      }

      return false;
   }

   boolean controls(Entity root) {
      if (TransitConfig.ORBITAL_STAGING.get() && !NavigationTargets.isOrbit(root.level().dimension().location())) {
         return false;
      }
      return root.getSelfAndPassengers().anyMatch(e -> {
         if (e instanceof ServerPlayer p && this.supported(p)) {
            return true;
         }

         return false;
      });
   }

   private boolean ready(ServerPlayer p) {
      ResourceLocation dim = p.level().dimension().location();
      if (TransitConfig.ENABLED.get()
         && this.supported(p)
         && p.isAlive()
         && !p.isSpectator()
         && NavigationTargets.allowed(dim)
         && !this.transit.onCooldown(p.getUUID(), p.server.getTickCount())) {
         boolean ship = this.ships.usesShipPhysics(p);
         if (ship ? TransitConfig.SHIPS.get() : TransitConfig.ENTITIES.get()) {
            double y = this.ships.ascentAltitude(p);
            if (!Double.isFinite(y) || this.transit.onCooldown(this.ships.navigationVehicle(p), p.server.getTickCount())) {
               return false;
            }
            if (TransitConfig.ORBITAL_STAGING.get()) {
               return NavigationTargets.isOrbit(dim) && y > TransitConfig.ORBIT_REENTRY.get();
            }
            return y >= this.transit.navigationThreshold(p.serverLevel());
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private List<ResourceLocation> targets(ServerPlayer p, int tierOverride) {
      ArrayList<ResourceLocation> result = new ArrayList<>();
      ResourceLocation source = p.level().dimension().location();

      for (NavigationTargets.Body body : NavigationTargets.BODIES) {
         for (boolean orbit : List.of(false, true)) {
            if (!orbit || body.hasOrbitChoice()) {
               ResourceLocation id = body.destination(orbit);
               boolean allowed = tierOverride >= 0
                  ? TransitTiers.canTravelTo(source, id, tierOverride)
                  : TransitTiers.canPlayerTravel(p, this.ships, id);
               if (!id.equals(source)
                  && p.server.getLevel(NavigationTargets.key(id)) != null
                  && allowed) {
                  result.add(id);
               }
            }
         }
      }

      return result;
   }

   void tick(MinecraftServer server) {
      if (server.getTickCount() % 200 == 0) {
         this.sessions.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.requests.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.reopenRequests.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.activityRequests.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.shipMenuLeases.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.timedOutMenus.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.offered.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
         this.navigationConnections.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            return player == null || player.connection != entry.getValue();
         });
      }

      for (ServerPlayer p : server.getPlayerList().getPlayers()) {
         if (p.connection.hasChannel(NavigationPackets.View.TYPE)) {
            boolean ready = this.ready(p);
            NavigationService.Session current = this.sessions.get(p.getUUID());
            Long lease = this.shipMenuLeases.get(p.getUUID());
            if (current != null && lease != null && (long)server.getTickCount() >= lease) {
               this.sessions.remove(p.getUUID());
               this.shipMenuLeases.remove(p.getUUID());
               this.ships.releaseNavigation(p.getUUID());
               this.timedOutMenus.add(p.getUUID());
               this.send(p, false, false);
               current = null;
            }

            if (current != null && ((!ready && !current.adminBypass()) || !this.matches(p, current) || current.expires < (long)server.getTickCount())) {
               this.sessions.remove(p.getUUID());
               this.shipMenuLeases.remove(p.getUUID());
               this.ships.releaseNavigation(p.getUUID());
               if (!this.matches(p, current)) {
                  this.offered.remove(p.getUUID());
               }
               current = null;
            }

            boolean admin = current != null && current.adminBypass();
            if (!ready && !admin) {
               this.offered.remove(p.getUUID());
               this.timedOutMenus.remove(p.getUUID());
               if (current != null || server.getTickCount() % 20 == 0) {
                  this.send(p, false, false);
               }
            } else if (!admin && !TransitConfig.ORBITAL_STAGING.get() && !this.timedOutMenus.contains(p.getUUID()) && this.offered.add(p.getUUID())) {
               this.open(p);
            } else if (server.getTickCount() % 20 == 0) {
               this.send(p, true, false);
            }
         }
      }
   }

   private boolean matches(ServerPlayer p, NavigationService.Session s) {
      return s.source.equals(p.level().dimension().location()) && s.vehicle.equals(this.ships.navigationVehicle(p));
   }

   private void open(ServerPlayer p) {
      this.openSession(p, -1);
   }

   boolean openAdmin(ServerPlayer p, int tier) {
      if (!this.supported(p)) {
         return false;
      }
      int clamped = Math.clamp(tier, 0, TransitTiers.MAX_TIER);
      this.openSession(p, clamped);
      return true;
   }

   private void openSession(ServerPlayer p, int tierOverride) {
      this.reset(p);
      this.offered.add(p.getUUID());
      NavigationService.Session session = new NavigationService.Session(
         UUID.randomUUID(), p.level().dimension().location(), this.ships.navigationVehicle(p), (long)(p.server.getTickCount() + 2400), tierOverride
      );
      this.sessions.put(p.getUUID(), session);
      if (p.connection.hasChannel(NavigationPackets.Activity.TYPE) && this.ships.usesShipPhysics(p)) {
         this.shipMenuLeases.put(p.getUUID(), (long)p.server.getTickCount() + 100L);
         this.ships.holdNavigation(p, session.token, (long)(p.server.getTickCount() + 100));
      }

      this.send(p, true, true);
   }

   void activity(ServerPlayer p, NavigationPackets.Activity packet) {
      NavigationService.Session session = this.sessions.get(p.getUUID());
      long now = p.server.getTickCount();
      if (session != null && session.token.equals(packet.token()) && session.expires >= now) {
         if (!packet.open()) {
            this.sessions.remove(p.getUUID());
            this.shipMenuLeases.remove(p.getUUID());
            this.ships.releaseNavigation(p.getUUID());
         } else if (this.activityRequests.getOrDefault(p.getUUID(), Long.MIN_VALUE) <= now
            && this.matches(p, session)
            && (session.adminBypass() || this.ready(p))) {
            this.activityRequests.put(p.getUUID(), now + 5L);
            this.sessions.put(p.getUUID(), new NavigationService.Session(session.token, session.source, session.vehicle, now + 2400L, session.tierOverride));
            if (this.ships.usesShipPhysics(p)) {
               this.shipMenuLeases.put(p.getUUID(), now + 60L);
               this.ships.holdNavigation(p, session.token, now + 60L);
            }
         }
      }
   }

   private void send(ServerPlayer p, boolean ready, boolean open) {
      if (p.connection.hasChannel(NavigationPackets.View.TYPE)) {
         NavigationService.Session s = this.sessions.get(p.getUUID());
         boolean viewReady = ready && (s != null || TransitConfig.ORBITAL_STAGING.get());
         int tierOverride = s == null ? -1 : s.tierOverride;
         p.connection
            .send(
               new NavigationPackets.View(
                  s == null ? NavigationPackets.NONE : s.token,
                  p.level().dimension().location(),
                  this.ships.ascentAltitude(p),
                  this.transit.navigationThreshold(p.serverLevel()),
                  this.supported(p) && TransitConfig.ENABLED.get(),
                  viewReady,
                  open,
                  viewReady ? this.targets(p, tierOverride) : List.of()
               )
            );
      }
   }

   void select(ServerPlayer p, NavigationPackets.Select packet) {
      if (this.supported(p)) {
         long now = (long)p.server.getTickCount();
         if (packet.request()) {
            if (this.reopenRequests.getOrDefault(p.getUUID(), Long.MIN_VALUE) <= now) {
               this.reopenRequests.put(p.getUUID(), now + 10L);
               if (this.ready(p)) {
                  this.open(p);
               } else {
                  this.result(
                     p,
                     false,
                     TransitConfig.ORBITAL_STAGING.get()
                        ? "Reach orbit before opening celestial navigation."
                        : "Reach the transit height before navigating."
                  );
               }
            }
         } else if (this.requests.getOrDefault(p.getUUID(), Long.MIN_VALUE) <= now) {
            this.requests.put(p.getUUID(), now + 10L);
            NavigationService.Session s = this.sessions.get(p.getUUID());
            if (s == null || !s.token.equals(packet.token()) || s.expires < now || !this.matches(p, s) || (!s.adminBypass() && !this.ready(p))) {
               this.result(p, false, "Navigation expired. Return to transit height and use your navigation key.");
            } else if (!this.targets(p, s.tierOverride).contains(packet.destination())) {
               if (packet.destination().equals(p.level().dimension().location())) {
                  this.result(p, false, "Vessel is already at these coordinates.");
               } else if (NavigationTargets.selectable(packet.destination())
                  && p.server.getLevel(NavigationTargets.key(packet.destination())) != null
                  && !(s.adminBypass()
                     ? TransitTiers.canTravelTo(p.level().dimension().location(), packet.destination(), s.tierOverride)
                     : TransitTiers.canPlayerTravel(p, this.ships, packet.destination()))) {
                  int required = TransitTiers.requiredTier(packet.destination());
                  String message = s.adminBypass()
                     ? "Requires a Tier " + required + " Transit Drive (simulated: Tier " + s.tierOverride + ")."
                     : (this.ships.usesShipPhysics(p)
                        ? "Requires a Tier " + required + " Transit Drive attached to your ship."
                        : "Attach a Tier " + required + " Transit Drive to a ship to travel there.");
                  this.result(p, false, message);
               } else {
                  this.result(p, false, "Course unavailable from current coordinates.");
               }
            } else {
               ServerLevel destination = p.server.getLevel(NavigationTargets.key(packet.destination()));
               if (destination == null) {
                  this.result(p, false, "Course unavailable from current coordinates.");
               } else {
                  TransitService.Route route = new TransitService.Route(
                     destination, this.transit.navigationThreshold(p.serverLevel()), this.transit.navigationArrival(destination)
                  );
                  boolean moved;
                  if (this.ships.usesShipPhysics(p)) {
                     moved = this.ships.navigate(p, route, now);
                  } else {
                     Entity root = p.getRootVehicle();
                     moved = this.transit.transferEntity(root, destination, root.position().add(0.0, route.arrivalY() - p.getY(), 0.0), now, false);
                  }

                  if (moved) {
                     this.reset(p);
                     this.result(p, true, "Traveling to " + NavigationTargets.name(packet.destination()));
                  } else {
                     this.result(p, false, "Travel was blocked. Check the destination border or ship connection.");
                  }
               }
            }
         }
      }
   }

   private void result(ServerPlayer p, boolean success, String message) {
      if (p.connection.hasChannel(NavigationPackets.Result.TYPE)) {
         p.connection.send(new NavigationPackets.Result(success, message));
      }
   }

   void reset(ServerPlayer p) {
      this.sessions.remove(p.getUUID());
      this.offered.remove(p.getUUID());
      this.shipMenuLeases.remove(p.getUUID());
      this.timedOutMenus.remove(p.getUUID());
      this.ships.releaseNavigation(p.getUUID());
   }

   void disconnected(ServerPlayer p) {
      this.reset(p);
      this.requests.remove(p.getUUID());
      this.reopenRequests.remove(p.getUUID());
      this.activityRequests.remove(p.getUUID());
      this.navigationConnections.remove(p.getUUID());
   }

   void clear() {
      this.sessions.keySet().forEach(this.ships::releaseNavigation);
      this.sessions.clear();
      this.requests.clear();
      this.reopenRequests.clear();
      this.activityRequests.clear();
      this.offered.clear();
      this.shipMenuLeases.clear();
      this.timedOutMenus.clear();
      this.navigationConnections.clear();
   }

   private static record Session(UUID token, ResourceLocation source, UUID vehicle, long expires, int tierOverride) {
      boolean adminBypass() {
         return this.tierOverride >= 0;
      }
   }
}
