package dev.devce.rocketnautics.compat.transit;

import com.breakinblocks.aeroportals.api.PortalDestination;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.portal.TransferTravelScope;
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
import org.joml.Vector3d;

final class AeroTransfer {
   private final TransitService transit;
   private final ShipArrivalHold arrivalHold = new ShipArrivalHold();

   AeroTransfer(TransitService transit) {
      this.transit = transit;
   }

   public Entity allowTransfer(Entity entity, Supplier<Entity> action) {
      return (Entity)TransferTravelScope.allow(entity, action);
   }

   public boolean held(ServerSubLevel ship) {
      return this.arrivalHold.active(ship);
   }

   public List<ServerSubLevel> group(ServerSubLevel ship) {
      return List.copyOf(PortalTeleport.transferGroup(ship.getLevel(), ship));
   }

   public int shipTier(ServerSubLevel ship) {
      return this.shipTier(this.group(ship));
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
      if (!Double.isFinite(arrivalOriginY)) {
         return false;
      }

      ServerLevel source = sub.getLevel();
      Vector3d p = sub.logicalPose().position();
      if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) {
         return false;
      }

      Vec3 original = new Vec3(p.x(), p.y(), p.z());
      Vec3 target = new Vec3(p.x(), arrivalOriginY, p.z());
      List<ServerSubLevel> group = PortalTeleport.transferGroup(source, sub);
      if (group.stream().anyMatch(s -> s.isRemoved() || this.held(s) || this.transit.onCooldown(s.getUniqueId(), now))) {
         return false;
      }

      if (TransitConfig.TIER_GATING.get()
         && !TransitTiers.canTravelTo(source.dimension().location(), route.destination().dimension().location(), this.shipTier(group))) {
         return false;
      }

      for (ServerSubLevel member : group) {
         Vector3d memberPos = member.logicalPose().position();
         if (!route.destination().getWorldBorder().isWithinBounds(BlockPos.containing(memberPos.x(), arrivalOriginY, memberPos.z()))) {
            return false;
         }
      }

      Map<UUID, AeroTransfer.ExtraRider> extra = new LinkedHashMap<>();
      Set<UUID> players = new LinkedHashSet<>();
      Set<UUID> shipIds = new HashSet<>();
      Set<UUID> cooldownIds = new HashSet<>();
      group.forEach(s -> shipIds.add(s.getUniqueId()));

      for (ServerSubLevel member : group) {
         member.updateBoundingBox();

         for (Entity entity : source.getEntities((Entity)null, member.boundingBox().toMojang().inflate(1.0))) {
            cooldownIds.add(entity.getUUID());
            if (entity instanceof Player) {
               players.add(entity.getUUID());
            }

            if (!(entity instanceof Player) && EntitySubLevelUtil.shouldKick(entity)) {
               Entity root = entity.getRootVehicle();
               extra.putIfAbsent(root.getUUID(), new AeroTransfer.ExtraRider(root.getUUID(), root.position()));
            }
         }

         cooldownIds.add(member.getUniqueId());
      }

      for (ServerPlayer player : source.players()) {
         SubLevel containing = Sable.HELPER.getContaining(player);
         SubLevel tracking = Sable.HELPER.getTrackingOrVehicleSubLevel(player);
         if (containing != null && shipIds.contains(containing.getUniqueId()) || tracking != null && shipIds.contains(tracking.getUniqueId())) {
            players.add(player.getUUID());
            cooldownIds.add(player.getUUID());
         }
      }

      boolean wasPressurized = TransitCompat.isShipPressurized(group);
      this.transit.notifySeamless(players, source);

      boolean moved = PortalTeleport.dispatchResult(source, sub, PortalDestination.of(route.destination(), target, false, "rocketnautics"));
      if (!moved) {
         return false;
      }

      for (UUID id : cooldownIds) {
         this.transit.mark(id, now);
      }

      ServerSubLevelContainer destinationShips = SubLevelContainer.getContainer(route.destination());
      if (destinationShips != null) {
         ArrayList<ServerSubLevel> arrived = new ArrayList<>();

         for (ServerSubLevel member : group) {
            if (destinationShips.getSubLevel(member.getUniqueId()) instanceof ServerSubLevel ship) {
               arrived.add(ship);
            }
         }

         this.arrivalHold.arrive(arrived, now);
         if (wasPressurized) {
            TransitCompat.grantTransitOxygenGrace(arrived, now);
         }
      }

      Vec3 translation = target.subtract(original);

      for (AeroTransfer.ExtraRider rider : extra.values()) {
         Entity entity = source.getEntity(rider.id);
         if (entity != null && !entity.isRemoved()) {
            this.transit.transferEntity(entity, route.destination(), rider.position.add(translation), now, true);
         }
      }

      this.transit.effects.completed(source, route.destination(), original, target, players, true);
      TransitService.LOGGER
         .info(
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

   private static record ExtraRider(UUID id, Vec3 position) {
   }
}
