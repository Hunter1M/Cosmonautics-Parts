package dev.devce.rocketnautics.compat.transit;

import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.compat.transit.client.AscentHud;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig.Type;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent.Result;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

public final class TransitService {
   public static final Logger LOGGER = LogUtils.getLogger();
   public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("ad_astra:moon"));
   private final Map<UUID, Long> cooldowns = new HashMap<>();
   private final Set<ResourceKey<Level>> warnedMissing = new HashSet<>();
   private final ShipAccess ships;
   final NavigationService navigation;
   final TransitEffects effects = new TransitEffects();
   private final AscentSync ascent = new AscentSync();

   public TransitService(IEventBus modBus, ModContainer container) {
      container.registerConfig(Type.SERVER, TransitConfig.SPEC, "cosmonautics-transit-server.toml");
      modBus.addListener((ModConfigEvent.Loading event) -> {
         if (event.getConfig().getSpec() == TransitConfig.SPEC) {
            TransitConfig.warnInvalidHeights(LOGGER);
         }
      });
      modBus.addListener((ModConfigEvent.Reloading event) -> {
         if (event.getConfig().getSpec() == TransitConfig.SPEC) {
            TransitConfig.warnInvalidHeights(LOGGER);
         }
      });
      AdAstraRecipeFilter.init(modBus, LOGGER);
      modBus.addListener(AscentPayload::register);
      if (FMLEnvironment.dist == Dist.CLIENT) {
         AscentHud.initialize(modBus, container);
      }

      this.ships = ModList.get().isLoaded("sable") ? new AeronauticsAccess(this, ModList.get().isLoaded("dimensional_sable")) : ShipAccess.NONE;
      this.navigation = new NavigationService(this, this.ships);
      NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.navigation.reset(player);
         }
      });
      NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.navigation.disconnected(player);
         }
      });
      modBus.addListener((RegisterPayloadHandlersEvent e) -> NavigationPackets.register(e, this.navigation));
      new AscentLimiter(this, this.ships);
      NeoForge.EVENT_BUS.addListener(this::tick);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (PlayerSpawnPhantomsEvent event) -> {
         if (TransitConfig.PREVENT_MOON_PHANTOMS.get() && event.getEntity().level().dimension().equals(MOON)) {
            event.setResult(Result.DENY);
         }
      });
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
         this.cooldowns.clear();
         this.warnedMissing.clear();
         this.effects.clear();
         this.ascent.clear();
         this.navigation.clear();
         if (this.ships instanceof AeronauticsAccess aero) {
            aero.clear();
         }
      });
   }

   public boolean openAdminDrive(ServerPlayer player, int tier) {
      return this.navigation.openAdmin(player, tier);
   }

   public boolean openNavigationConsole(ServerPlayer player) {
      return this.navigation.openFromConsole(player);
   }

   public Map<String, Object> shipTelemetry(ServerSubLevel ship) {
      Map<String, Object> data = new LinkedHashMap<>();
      ServerLevel level = ship.getLevel();
      ResourceLocation dimension = level.dimension().location();
      double altitude = ship.logicalPose().position().y();
      boolean orbitalStaging = TransitConfig.ORBITAL_STAGING.get();
      boolean inOrbit = NavigationTargets.isOrbit(dimension);
      double threshold = orbitalStaging && inOrbit ? TransitConfig.ORBIT_REENTRY.get() : this.navigationThreshold(level);
      double startY = TransitConfig.ASCENT_START.get();
      double progress = orbitalStaging && inOrbit
         ? 1.0
         : (threshold > startY ? Math.clamp((altitude - startY) / (threshold - startY), 0.0, 1.0) : 0.0);
      boolean ready = TransitConfig.ENABLED.get()
         && NavigationTargets.allowed(dimension)
         && (orbitalStaging ? (inOrbit && altitude > TransitConfig.ORBIT_REENTRY.get()) : altitude >= threshold);
      int shipTier = this.ships instanceof AeronauticsAccess aero ? aero.shipTier(ship) : 0;

      List<String> unlocked = new ArrayList<>();
      for (NavigationTargets.Body body : NavigationTargets.BODIES) {
         for (boolean orbit : List.of(false, true)) {
            if (!orbit || body.hasOrbitChoice()) {
               ResourceLocation id = body.destination(orbit);
               if (!id.equals(dimension)
                  && level.getServer().getLevel(NavigationTargets.key(id)) != null
                  && TransitTiers.canTravelTo(dimension, id, shipTier)) {
                  unlocked.add(id.toString());
               }
            }
         }
      }

      data.put("active", true);
      data.put("enabled", TransitConfig.ENABLED.get());
      data.put("orbitalStaging", orbitalStaging);
      data.put("inOrbit", inOrbit);
      data.put("dimension", dimension.toString());
      data.put("altitude", altitude);
      data.put("threshold", threshold);
      data.put("startY", startY);
      data.put("progress", progress);
      data.put("ready", ready);
      data.put("tierGating", TransitConfig.TIER_GATING.get());
      data.put("shipTier", shipTier);
      data.put("unlockedTargets", unlocked);
      return data;
   }

   public TransitService.Route route(ServerLevel source) {
      ResourceLocation sourceId = source.dimension().location();
      // Fall back to direct routes if orbital staging is enabled while navigation UI is disabled
      if (TransitConfig.ORBITAL_STAGING.get() && TransitConfig.NAVIGATION.get()) {
         if (NavigationTargets.isOrbit(sourceId) || !NavigationTargets.allowed(sourceId)) {
            return null;
         }

         ResourceLocation orbitId = NavigationTargets.counterpart(sourceId);
         if (orbitId == null) {
            return null;
         }

         ResourceKey<Level> targetKey = NavigationTargets.key(orbitId);
         ServerLevel destination = source.getServer().getLevel(targetKey);
         if (destination == null) {
            if (this.warnedMissing.add(targetKey)) {
               LOGGER.warn("Astra Transit orbit {} is missing; leaving travelers in their current dimension.", orbitId);
            }
            return null;
         }

         return new TransitService.Route(destination, this.navigationThreshold(source), TransitConfig.ORBIT_ARRIVAL.get());
      }

      ResourceKey<Level> target;
      double trigger;
      double arrival;
      if (source.dimension().equals(Level.OVERWORLD)) {
         target = MOON;
         trigger = TransitConfig.OVERWORLD_TRIGGER.get();
         arrival = TransitConfig.MOON_ARRIVAL.get();
      } else if (source.dimension().equals(MOON)) {
         target = Level.OVERWORLD;
         trigger = TransitConfig.MOON_TRIGGER.get();
         arrival = TransitConfig.OVERWORLD_ARRIVAL.get();
      } else {
         if (!NavigationTargets.allowed(sourceId)) {
            return null;
         }

         target = Level.OVERWORLD;
         trigger = TransitConfig.OTHER_TRIGGER.get();
         arrival = TransitConfig.OVERWORLD_ARRIVAL.get();
      }

      ServerLevel destination = source.getServer().getLevel(target);
      if (destination == null) {
         if (this.warnedMissing.add(target)) {
            LOGGER.warn("Astra Transit destination {} is missing; leaving travelers in their current dimension.", target.location());
         }

         return null;
      } else {
         return new TransitService.Route(destination, trigger, arrival);
      }
   }

   public TransitService.Route reentryRoute(ServerLevel source) {
      if (!TransitConfig.ORBITAL_STAGING.get()) {
         return null;
      }

      ResourceLocation sourceId = source.dimension().location();
      if (!NavigationTargets.isOrbit(sourceId)) {
         return null;
      }

      ResourceLocation surfaceId = NavigationTargets.counterpart(sourceId);
      if (surfaceId == null) {
         return null;
      }

      ResourceKey<Level> targetKey = NavigationTargets.key(surfaceId);
      ServerLevel destination = source.getServer().getLevel(targetKey);
      if (destination == null) {
         return null;
      }

      return new TransitService.Route(destination, TransitConfig.ORBIT_REENTRY.get(), this.navigationArrival(destination));
   }

   double navigationThreshold(ServerLevel source) {
      return source.dimension().equals(Level.OVERWORLD)
         ? TransitConfig.OVERWORLD_TRIGGER.get()
         : (source.dimension().equals(MOON) ? TransitConfig.MOON_TRIGGER.get() : TransitConfig.OTHER_TRIGGER.get());
   }

   double navigationArrival(ServerLevel destination) {
      if (NavigationTargets.isOrbit(destination.dimension().location())) {
         return TransitConfig.ORBIT_ARRIVAL.get();
      }
      return destination.dimension().equals(Level.OVERWORLD)
         ? TransitConfig.OVERWORLD_ARRIVAL.get()
         : (destination.dimension().equals(MOON) ? TransitConfig.MOON_ARRIVAL.get() : TransitConfig.OTHER_ARRIVAL.get());
   }

   void notifySeamless(Collection<UUID> players, ServerLevel source) {
      if (!TransitConfig.SEAMLESS_TRANSITIONS.get() || players.isEmpty()) {
         return;
      }
      NavigationPackets.Seamless packet = new NavigationPackets.Seamless(25);
      for (UUID id : players) {
         ServerPlayer player = source.getServer().getPlayerList().getPlayer(id);
         if (player != null && player.connection.hasChannel(NavigationPackets.Seamless.TYPE)) {
            player.connection.send(packet);
         }
      }
   }

   private final ArrayList<ServerLevel> tickLevels = new ArrayList<>();
   private final ArrayList<ServerLevel> tickReentryLevels = new ArrayList<>();
   private final Map<ServerLevel, TransitService.Route> tickRoutes = new HashMap<>();
   private final Map<ServerLevel, TransitService.Route> tickReentryRoutes = new HashMap<>();
   private final ArrayList<Entity> tickCandidates = new ArrayList<>();
   private final ArrayList<Entity> tickReentryCandidates = new ArrayList<>();

   private void tick(Post event) {
      MinecraftServer server = event.getServer();
      this.ascent.tick(server, this, this.ships);
      this.navigation.tick(server);
      if (TransitConfig.ENABLED.get()) {
         long now = server.getTickCount();
         if (now % 200L == 0L) {
            this.cooldowns.values().removeIf(expiry -> expiry <= now);
         }

         this.tickLevels.clear();
         this.tickReentryLevels.clear();
         this.tickRoutes.clear();
         this.tickReentryRoutes.clear();
         this.tickCandidates.clear();
         this.tickReentryCandidates.clear();
         ArrayList<ServerLevel> levels = this.tickLevels;
         ArrayList<ServerLevel> reentryLevels = this.tickReentryLevels;
         Map<ServerLevel, TransitService.Route> routes = this.tickRoutes;
         Map<ServerLevel, TransitService.Route> reentryRoutes = this.tickReentryRoutes;
         ArrayList<Entity> candidates = this.tickCandidates;
         ArrayList<Entity> reentryCandidates = this.tickReentryCandidates;
         boolean moveEntities = TransitConfig.ENTITIES.get();

         for (ServerLevel level : server.getAllLevels()) {
            TransitService.Route route = this.route(level);
            if (route != null) {
               levels.add(level);
               routes.put(level, route);
               if (moveEntities) {
                  double triggerY = route.triggerY();
                  for (Entity entity : level.getAllEntities()) {
                     if (!entity.isRemoved() && Double.isFinite(entity.getY()) && entity.getY() >= triggerY) {
                        candidates.add(entity);
                     }
                  }
               }
            }

            TransitService.Route reentry = this.reentryRoute(level);
            if (reentry != null) {
               reentryLevels.add(level);
               reentryRoutes.put(level, reentry);
               if (moveEntities) {
                  double reentryY = reentry.triggerY();
                  for (Entity entity : level.getAllEntities()) {
                     if (!entity.isRemoved() && Double.isFinite(entity.getY())) {
                        if (entity.getY() <= reentryY) {
                           reentryCandidates.add(entity);
                        } else if (entity instanceof ServerPlayer sp
                              && !sp.isPassenger()
                              && !sp.getAbilities().flying
                              && sp.isShiftKeyDown()
                              && !this.ships.usesShipPhysics(sp)
                              && !(sp instanceof dev.devce.rocketnautics.api.FreeMotionEntity fme && fme.is6DOFEnabled())) {
                           // H-17: Guaranteed zero-g orbit descent fallback when crouching without a ship/jetpack
                           Vec3 v = sp.getDeltaMovement();
                           if (v.y > -0.35) {
                              sp.setDeltaMovement(v.x, Math.max(-0.35, v.y - 0.06), v.z);
                              sp.hurtMarked = true;
                           }
                        }
                     }
                  }
               }
            }
         }

         if (TransitConfig.SHIPS.get()) {
            this.ships.tick(levels, now);
            if (!reentryLevels.isEmpty()) {
               this.ships.tickReentry(reentryLevels, now);
            }
         }

         for (Entity entity : candidates) {
            if (!entity.isRemoved() && entity.level() instanceof ServerLevel source && !this.onCooldown(entity.getUUID(), now)) {
               TransitService.Route route = routes.get(source);
               if (route != null
                  && Double.isFinite(entity.getY())
                  && entity.getY() >= route.triggerY()
                  && !this.ships.handleEntity(entity, route, now)) {
                  Entity root = entity.getRootVehicle();
                  if (!this.navigation.controls(root)
                     && !this.onCooldown(root.getUUID(), now)
                     && TransitTiers.canNonShipTravel(source.dimension().location(), route.destination().dimension().location())) {
                     Vec3 target = root.position().add(0.0, route.arrivalY() - entity.getY(), 0.0);
                     this.transferEntity(root, route.destination(), target, now, false);
                  }
               }
            }
         }

         for (Entity entity : reentryCandidates) {
            if (!entity.isRemoved() && entity.level() instanceof ServerLevel source && !this.onCooldown(entity.getUUID(), now)) {
               TransitService.Route reentry = reentryRoutes.get(source);
               if (reentry != null
                  && Double.isFinite(entity.getY())
                  && entity.getY() <= reentry.triggerY()
                  && !this.ships.usesShipPhysics(entity)) {
                  Entity root = entity.getRootVehicle();
                  if (!this.onCooldown(root.getUUID(), now)
                     && TransitTiers.canNonShipTravel(source.dimension().location(), reentry.destination().dimension().location())) {
                     Vec3 target = root.position().add(0.0, reentry.arrivalY() - entity.getY(), 0.0);
                     this.transferEntity(root, reentry.destination(), target, now, false);
                  }
               }
            }
         }
      }
   }

   public boolean onCooldown(UUID id, long now) {
      return this.cooldowns.getOrDefault(id, Long.MIN_VALUE) > now;
   }

   public void mark(UUID id, long now) {
      this.cooldowns.put(id, now + (long)TransitConfig.COOLDOWN.get());
   }

   public boolean transferEntity(Entity root, ServerLevel destination, Vec3 target, long now, boolean aboard) {
      if (root.level() instanceof ServerLevel source && !root.isRemoved()) {
         List<Entity> members = root.getSelfAndPassengers().toList();
         if (members.stream().anyMatch(e -> !e.canChangeDimensions(source, destination))) {
            return false;
         }

         if (Double.isFinite(target.x) && Double.isFinite(target.y) && Double.isFinite(target.z)) {
            BlockPos targetPos = BlockPos.containing(target);
            if (!destination.getWorldBorder().isWithinBounds(targetPos)) {
               return false;
            }

            Vec3 departure = root.position();
            List<UUID> players = members.stream().filter(e -> e instanceof ServerPlayer).map(Entity::getUUID).toList();
            Vec3 translation = target.subtract(root.position());
            boolean arrivingInOrbit = !aboard && NavigationTargets.isOrbit(destination.dimension().location());
            Map<UUID, TransitService.EntityState> states = new HashMap<>();

            for (Entity e : members) {
               Vec3 vel = e.getDeltaMovement();
               if (arrivingInOrbit && vel.y > 0.0) {
                  // Prevent non-ship entities from retaining upward velocity and drifting away in zero-g orbit
                  vel = new Vec3(vel.x * 0.25, 0.0, vel.z * 0.25);
               }
               states.put(e.getUUID(), new TransitService.EntityState(e.position().add(translation), vel, e.getYRot(), e.getXRot()));
            }

            if (!aboard) {
               this.notifySeamless(players, source);
            }

            destination.getChunk(targetPos);
            destination.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(targetPos), 3, targetPos);
            Vec3 arrivalVel = arrivingInOrbit
               ? new Vec3(root.getDeltaMovement().x * 0.25, 0.0, root.getDeltaMovement().z * 0.25)
               : root.getDeltaMovement();
            DimensionTransition transition = new DimensionTransition(destination, target, arrivalVel, root.getYRot(), root.getXRot(), movedEntity -> {
               TransitService.EntityState state = states.get(movedEntity.getUUID());
               if (state != null) {
                  movedEntity.moveTo(state.position.x, state.position.y, state.position.z, state.yaw, state.pitch);
                  movedEntity.setDeltaMovement(state.velocity);
                  movedEntity.fallDistance = 0.0F;
                  movedEntity.hurtMarked = true;
               }

               this.mark(movedEntity.getUUID(), now);
            });
            Entity moved = aboard ? this.ships.allowTransfer(root, () -> root.changeDimension(transition)) : root.changeDimension(transition);
            boolean success = moved != null && moved.level() == destination;
            if (success) {
               moved.getSelfAndPassengers().forEach(e -> this.mark(e.getUUID(), now));

               if (!aboard) {
                  this.effects.completed(source, destination, departure, target, players, false);
               }
            }

            return success;
         }

         return false;
      }

      return false;
   }

   private static record EntityState(Vec3 position, Vec3 velocity, float yaw, float pitch) {
   }

   public static record Route(ServerLevel destination, double triggerY, double arrivalY) {
   }
}
