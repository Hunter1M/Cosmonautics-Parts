package dev.devce.rocketnautics.compat.transit;

import dev.egg.dimensionalsable.SubLevelWarper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class AeroTransfer {
   private static final long TIER_CACHE_TICKS = 20L;
   private final TransitService transit;
   private final ShipArrivalHold arrivalHold = new ShipArrivalHold();
   private final Map<UUID, Long> tierBlockedUntil = new java.util.HashMap<>();
   private final Map<UUID, CachedTier> tierCache = new java.util.HashMap<>();

   private record CachedTier(long tick, int tier) {}

   void clear() {
      this.tierBlockedUntil.clear();
      this.tierCache.clear();
   }

   AeroTransfer(TransitService transit) {
      this.transit = transit;
   }

   public Entity allowTransfer(Entity entity, Supplier<Entity> action) {
      return action.get();
   }

   public boolean held(ServerSubLevel ship) {
      return this.arrivalHold.active(ship);
   }

   public List<ServerSubLevel> group(ServerSubLevel ship) {
      return List.copyOf(SubLevelWarper.getSubLevelGroup(ship));
   }

   public int shipTier(ServerSubLevel ship) {
      if (ship == null || ship.isRemoved()) return 0;
      long now = ship.getLevel().getServer() != null ? ship.getLevel().getServer().getTickCount() : 0L;
      CachedTier cached = this.tierCache.get(ship.getUniqueId());
      if (cached != null && now - cached.tick >= 0L && now - cached.tick < TIER_CACHE_TICKS) {
         return cached.tier;
      }
      int tier = this.shipTier(this.group(ship));
      if (this.tierCache.size() > 256) {
         this.tierCache.clear();
      }
      this.tierCache.put(ship.getUniqueId(), new CachedTier(now, tier));
      return tier;
   }

   public int shipTier(List<ServerSubLevel> group) {
      int best = 0;

      for (ServerSubLevel member : group) {
         if (!member.isRemoved()) {
            ServerLevelPlot plot = member.getPlot();
            if (plot != null) {
               for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                  LevelChunk chunk = holder.getChunk();
                  if (chunk != null) {
                     for (LevelChunkSection section : chunk.getSections()) {
                        if (section != null && !section.hasOnlyAir()) {
                           if (best < 4 && section.maybeHas(state -> state.is(TransitBlocks.TIER_4_TAG))) {
                              return 4;
                           }

                           if (best < 3 && section.maybeHas(state -> state.is(TransitBlocks.TIER_3_TAG))) {
                              best = 3;
                           } else if (best < 2 && section.maybeHas(state -> state.is(TransitBlocks.TIER_2_TAG))) {
                              best = 2;
                           } else if (best < 1 && section.maybeHas(state -> state.is(TransitBlocks.TIER_1_TAG))) {
                              best = 1;
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   public boolean move(ServerSubLevel sub, TransitService.Route route, long now) {
      return this.move(sub, route, now, route.arrivalY());
   }

   public boolean move(ServerSubLevel sub, TransitService.Route route, long now, double arrivalOriginY) {
      return this.move(sub, route, now, arrivalOriginY, -1);
   }

   public boolean move(ServerSubLevel sub, TransitService.Route route, long now, double arrivalOriginY, int tierOverride) {
      if (!Double.isFinite(arrivalOriginY)) {
         return false;
      }

      ServerLevel source = sub.getLevel();
      Vector3d p = sub.logicalPose().position();
      if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) {
         return false;
      }

      Vec3 original = new Vec3(p.x(), p.y(), p.z());
      double targetX = p.x();
      double targetZ = p.z();
      if (TransitConfig.LANDING_PAD_SNAP.get() && !TransitCompat.isSpace(route.destination())) {
         BlockPos nearestPad = dev.devce.rocketnautics.content.blocks.landing_pad.LandingPadRegistry
               .get(route.destination())
               .findNearest(p.x(), p.z(), 256.0);
         if (nearestPad != null) {
            targetX = nearestPad.getX() + 0.5;
            targetZ = nearestPad.getZ() + 0.5;
         }
      }
      Vec3 target = new Vec3(targetX, arrivalOriginY, targetZ);
      List<ServerSubLevel> group = SubLevelWarper.getSubLevelGroup(sub);
      if (group.stream().anyMatch(s -> s.isRemoved() || this.held(s) || this.transit.onCooldown(s.getUniqueId(), now))) {
         return false;
      }

      if (TransitConfig.TIER_GATING.get()) {
         var srcId = source.dimension().location();
         var dstId = route.destination().dimension().location();
         var counterpart = NavigationTargets.counterpart(srcId);
         boolean localOrbitAscent = counterpart != null && counterpart.equals(dstId);
         if (!localOrbitAscent) {
            if (this.tierBlockedUntil.size() > 64) {
               this.tierBlockedUntil.values().removeIf(expiry -> expiry <= now);
            }
            int effectiveTier = tierOverride >= 0 ? tierOverride : this.shipTier(sub);
            if (tierOverride < 0) {
               Long blockedExpiry = this.tierBlockedUntil.get(sub.getUniqueId());
               if (blockedExpiry != null && blockedExpiry > now) {
                  return false;
               }
            }
            if (!TransitTiers.canTravelTo(srcId, dstId, effectiveTier)) {
               if (tierOverride < 0) {
                  this.tierBlockedUntil.put(sub.getUniqueId(), now + 20L);
               }
               return false;
            }
            this.tierBlockedUntil.remove(sub.getUniqueId());
         }
      }

      double deltaX = targetX - p.x();
      double deltaZ = targetZ - p.z();
      for (ServerSubLevel member : group) {
         Vector3d memberPos = member.logicalPose().position();
         if (!route.destination().getWorldBorder().isWithinBounds(BlockPos.containing(memberPos.x() + deltaX, arrivalOriginY, memberPos.z() + deltaZ))) {
            return false;
         }
      }

      Map<UUID, AeroTransfer.ExtraRider> extra = new LinkedHashMap<>();
      Map<UUID, AeroTransfer.AboardPlayer> aboardPlayers = new LinkedHashMap<>();
      Set<UUID> players = new LinkedHashSet<>();
      Set<UUID> shipIds = new HashSet<>();
      Map<UUID, ServerSubLevel> membersById = new LinkedHashMap<>();
      for (ServerSubLevel s : group) {
         shipIds.add(s.getUniqueId());
         membersById.put(s.getUniqueId(), s);
      }

      for (ServerSubLevel member : group) {
         member.updateBoundingBox();

         for (Entity entity : source.getEntities((Entity)null, member.boundingBox().toMojang().inflate(1.5))) {
            if (entity instanceof ServerPlayer sp) {
               SubLevel containing = Sable.HELPER.getContaining(sp);
               SubLevel vehicleSub = sp.isPassenger() && sp.getVehicle() != null ? Sable.HELPER.getContaining(sp.getVehicle()) : null;
               SubLevel tracking = Sable.HELPER.getTrackingOrVehicleSubLevel(sp);
               boolean onShip = (containing != null && shipIds.contains(containing.getUniqueId()))
                  || (vehicleSub != null && shipIds.contains(vehicleSub.getUniqueId()))
                  || (tracking != null && shipIds.contains(tracking.getUniqueId()))
                  || member.boundingBox().toMojang().inflate(0.5).contains(sp.position());
               if (onShip) {
                  players.add(sp.getUUID());
                  recordAboardPlayer(aboardPlayers, sp, member, vehicleSub instanceof ServerSubLevel vs ? vs : member);
               }
            }

            if (!(entity instanceof Player) && EntitySubLevelUtil.shouldKick(entity)) {
               Entity root = entity.getRootVehicle();
               extra.putIfAbsent(root.getUUID(), new AeroTransfer.ExtraRider(root.getUUID(), root.position()));
               root.getSelfAndPassengers().forEach(m -> {
                  if (m instanceof ServerPlayer sp) {
                     players.add(sp.getUUID());
                     recordAboardPlayer(aboardPlayers, sp, member, member);
                  }
               });
            }
         }
      }

      for (ServerPlayer player : source.players()) {
         SubLevel containing = Sable.HELPER.getContaining(player);
         SubLevel vehicleSub = player.isPassenger() && player.getVehicle() != null ? Sable.HELPER.getContaining(player.getVehicle()) : null;
         SubLevel tracking = Sable.HELPER.getTrackingOrVehicleSubLevel(player);
         ServerSubLevel matched = null;
         if (vehicleSub instanceof ServerSubLevel vs && shipIds.contains(vs.getUniqueId())) matched = vs;
         else if (containing instanceof ServerSubLevel cs && shipIds.contains(cs.getUniqueId())) matched = cs;
         else if (tracking instanceof ServerSubLevel ts && shipIds.contains(ts.getUniqueId())) matched = ts;
         if (matched != null) {
            players.add(player.getUUID());
            recordAboardPlayer(aboardPlayers, player, matched, matched);
         }
      }

      boolean wasPressurized = TransitCompat.isShipPressurized(group);

      // H-52 (Critical): Preflight every group member's destination plot slot & UUID BEFORE calling
      // Dimensional Sable's SubLevelWarper.warpConnectedSubLevels (which ignores null fullyLoad returns
      // and still removes the source sublevel, deleting the ship if a destination slot is occupied).
      ServerSubLevelContainer sourceShips = SubLevelContainer.getContainer(source);
      ServerSubLevelContainer destinationShips = SubLevelContainer.getContainer(route.destination());
      if (sourceShips == null || destinationShips == null) {
         TransitService.LOGGER.warn("Astra Transit aborted warp: missing SubLevelContainer (src={}, dst={}).",
               source.dimension().location(), route.destination().dimension().location());
         return false;
      }
      var srcOrigin = sourceShips.getOrigin();
      int destSideLength = 1 << destinationShips.getLogSideLength();
      Set<Long> claimedDestSlots = new HashSet<>();
      for (ServerSubLevel member : group) {
         ServerLevelPlot plot = member.getPlot();
         if (plot == null) {
            TransitService.LOGGER.warn("Astra Transit aborted warp: ship {} has null plot.", member.getUniqueId());
            return false;
         }
         int relPlotX = plot.plotPos.x - srcOrigin.x;
         int relPlotZ = plot.plotPos.z - srcOrigin.y;
         long slotKey = (((long) relPlotX) << 32) | (relPlotZ & 0xFFFFFFFFL);
         boolean inPlotBounds = relPlotX >= 0 && relPlotX < destSideLength && relPlotZ >= 0 && relPlotZ < destSideLength;
         boolean duplicateInGroup = !claimedDestSlots.add(slotKey);
         boolean slotHasSubLevel = inPlotBounds && destinationShips.getSubLevel(relPlotX, relPlotZ) != null;
         boolean uuidOccupied = destinationShips.getSubLevel(member.getUniqueId()) != null;
         boolean occupancyBitSet = inPlotBounds && destinationShips.getOccupancy().get(destinationShips.getIndex(relPlotX, relPlotZ));
         if (duplicateInGroup || !inPlotBounds || slotHasSubLevel || uuidOccupied || occupancyBitSet) {
            TransitService.LOGGER.warn(
                  "Astra Transit aborted warp of ship {} to {}: destination plot slot ({}, {}) unavailable (dup={}, inBounds={}, slotSub={}, uuid={}, occ={}).",
                  member.getUniqueId(), route.destination().dimension().location(), relPlotX, relPlotZ,
                  duplicateInGroup, inPlotBounds, slotHasSubLevel, uuidOccupied, occupancyBitSet);
            for (UUID playerId : players) {
               ServerPlayer sp = source.getServer().getPlayerList().getPlayer(playerId);
               if (sp != null) {
                  sp.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("[Astra Transit] Destination ship plot slot is occupied; warp aborted safely to protect your vessel.")
                              .withStyle(net.minecraft.ChatFormatting.RED),
                        true);
               }
            }
            return false;
         }
      }

      // H-54: Ticket-prime the destination arrival chunk before warping and measure warp timing
      BlockPos arrivalBlockPos = BlockPos.containing(target);
      route.destination().getChunkSource().addRegionTicket(
            net.minecraft.server.level.TicketType.PORTAL,
            new net.minecraft.world.level.ChunkPos(arrivalBlockPos),
            2,
            arrivalBlockPos);
      long warpStartNs = System.nanoTime();

      // A docked ship-to-ship pair is moved as a group through Sable connection dependencies.
      // Docks that cannot travel with the group (world-anchored station ports, or any partner
      // missing from the group) are released cleanly before the warp.
      dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity.releaseDocksLeavingGroup(source, group);

      int warped = SubLevelWarper.warpConnectedSubLevels(
         sub, group, route.destination(), new Vector3d(target.x, target.y, target.z), new Quaterniond()
      );
      long warpElapsedMs = (System.nanoTime() - warpStartNs) / 1_000_000L;
      if (warpElapsedMs > 250L) {
         TransitService.LOGGER.warn("Astra Transit warp of {} sub-level(s) from {} to {} took {} ms.",
               group.size(), source.dimension().location(), route.destination().dimension().location(), warpElapsedMs);
      }
      if (warped <= 0) {
         return false;
      }

      Vec3 translation = target.subtract(original);
      Set<UUID> movedExtraIds = new HashSet<>();

      for (AeroTransfer.ExtraRider rider : extra.values()) {
         Entity entity = source.getEntity(rider.id);
         if (entity != null && !entity.isRemoved()) {
            boolean moved = this.transit.transferEntity(entity, route.destination(), rider.position.add(translation), now, true);
            if (moved) {
               movedExtraIds.add(rider.id);
            } else {
               TransitService.LOGGER.debug("Astra Transit failed to move extra rider {} with ship {}.", rider.id, sub.getUniqueId());
            }
         }
      }

      // Recover any aboard player missed by SubLevelWarper, and re-seat / stabilize arrived players
      Map<UUID, ServerSubLevel> arrivedById = new LinkedHashMap<>();
      ArrayList<ServerSubLevel> arrived = new ArrayList<>();
      for (ServerSubLevel member : group) {
         if (destinationShips.getSubLevel(member.getUniqueId()) instanceof ServerSubLevel ship) {
            arrived.add(ship);
            arrivedById.put(ship.getUniqueId(), ship);
         } else {
            TransitService.LOGGER.error("Astra Transit verification mismatch: ship {} did not appear in destination {} after warp!",
                  member.getUniqueId(), route.destination().dimension().location());
         }
      }

      Set<UUID> warpedPlayers = new LinkedHashSet<>();
      for (UUID playerId : players) {
         ServerPlayer sp = source.getServer().getPlayerList().getPlayer(playerId);
         if (sp == null || sp.isRemoved()) continue;

         AboardPlayer info = aboardPlayers.get(playerId);
         ServerSubLevel arrivedShip = info != null ? arrivedById.get(info.shipId) : (arrived.isEmpty() ? null : arrived.getFirst());
         Vec3 arrivedWorldPos = (info != null && arrivedShip != null)
               ? arrivedShip.logicalPose().transformPosition(info.localPos)
               : sp.position().add(translation);

         if (sp.level() == source) {
            // SubLevelWarper missed this aboard player — bring them to the arrived ship explicitly
            if (this.transit.transferEntity(sp, route.destination(), arrivedWorldPos, now, true)) {
               sp = source.getServer().getPlayerList().getPlayer(playerId);
            }
         }

         if (sp != null && sp.level() == route.destination()) {
            warpedPlayers.add(playerId);
            if (arrivedShip != null) {
               if (info != null && info.seatPlotPos != null && !sp.isPassenger()) {
                  // Re-seat player if dimension transition ejected them from their seat entity
                  ShipArrivalHold.tryReseatPlayer(sp, arrivedShip, info.seatPlotPos);
                  if (!sp.isPassenger()) {
                     this.arrivalHold.scheduleReseat(playerId, arrivedShip, info.seatPlotPos, now);
                  }
               }
               if (!sp.isPassenger()) {
                  arrivedShip.updateBoundingBox();
                  if (!arrivedShip.boundingBox().toMojang().inflate(1.5).contains(sp.position())) {
                     sp.teleportTo(route.destination(), arrivedWorldPos.x, arrivedWorldPos.y, arrivedWorldPos.z, sp.getYRot(), sp.getXRot());
                  }
                  sp.setDeltaMovement(Vec3.ZERO);
                  sp.fallDistance = 0.0F;
                  sp.hurtMarked = true;
               }
            }
         }
      }

      this.transit.notifySeamless(warpedPlayers, source);

      for (UUID shipId : shipIds) {
         this.transit.mark(shipId, now);
      }
      for (UUID playerId : warpedPlayers) {
         this.transit.mark(playerId, now);
      }
      for (UUID extraId : movedExtraIds) {
         this.transit.mark(extraId, now);
      }

      boolean arrivingInOrbit = NavigationTargets.isOrbit(route.destination().dimension().location());
      if (!arrived.isEmpty()) {
         this.arrivalHold.arrive(arrived, now);
         if (wasPressurized) {
            TransitCompat.grantTransitOxygenGrace(arrived, now);
         }
         if (arrivingInOrbit) {
            // H-17: Only clamp entities that actually warped with this ship, never unrelated bystanders
            for (UUID playerId : warpedPlayers) {
               ServerPlayer sp = source.getServer().getPlayerList().getPlayer(playerId);
               if (sp != null && sp.level() == route.destination()) {
                  clampOrbitArrivalVelocity(sp);
               }
            }
            for (UUID extraId : movedExtraIds) {
               Entity e = route.destination().getEntity(extraId);
               if (e != null && !e.isRemoved()) {
                  e.getSelfAndPassengers().forEach(AeroTransfer::clampOrbitArrivalVelocity);
               }
            }
         }
      }

      this.transit.effects.completed(source, route.destination(), original, target, warpedPlayers, true);
      TransitService.LOGGER
         .debug(
            "Astra Transit moved ship {} from {} to {} at ({}, {}, {}).",
            sub.getUniqueId(),
            source.dimension().location(),
            route.destination().dimension().location(),
            target.x,
            target.y,
            target.z
         );
      return true;
   }

   private static void clampOrbitArrivalVelocity(Entity e) {
      Vec3 v = e.getDeltaMovement();
      if (v.y > 0.0) {
         e.setDeltaMovement(v.x * 0.25, 0.0, v.z * 0.25);
         e.fallDistance = 0.0F;
         e.hurtMarked = true;
      }
   }

   private static void recordAboardPlayer(Map<UUID, AboardPlayer> map, ServerPlayer sp, ServerSubLevel fallbackShip, ServerSubLevel seatShip) {
      if (map.containsKey(sp.getUUID())) return;
      ServerSubLevel ship = seatShip != null ? seatShip : fallbackShip;
      Vec3 localPos = ship.logicalPose().transformPositionInverse(sp.position());
      BlockPos seatPlotPos = null;
      if (sp.isPassenger() && sp.getVehicle() instanceof com.simibubi.create.content.contraptions.actors.seat.SeatEntity seat) {
         seatPlotPos = seat.blockPosition().immutable();
      }
      map.put(sp.getUUID(), new AboardPlayer(ship.getUniqueId(), localPos, seatPlotPos));
   }

   private static record AboardPlayer(UUID shipId, Vec3 localPos, BlockPos seatPlotPos) {
   }

   private static record ExtraRider(UUID id, Vec3 position) {
   }
}
