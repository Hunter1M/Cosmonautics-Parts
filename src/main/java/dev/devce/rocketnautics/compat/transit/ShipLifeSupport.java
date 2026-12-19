package dev.devce.rocketnautics.compat.transit;

import dev.devce.rocketnautics.RocketNautics;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import earth.terrarium.adastra.api.events.AdAstraEvents;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Bridges Ad Astra's OxygenDistributorBlockEntity, OxygenApi, and TemperatureApi
 * onto Sable ServerSubLevel ships so sealed ships have internal oxygen and climate control.
 * Only loaded when Ad Astra is installed.
 */
public final class ShipLifeSupport {
   private static final long TRANSIT_GRACE_TICKS = 60L;
   private static final Map<UUID, Long> TRANSIT_GRACE_UNTIL = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> PREVIOUSLY_SEALED = new ConcurrentHashMap<>();
   private static boolean initialized = false;

   public record Snapshot(
      boolean active,
      CabinStatusRules.Status status,
      boolean cabinOxygen,
      int distributorCount,
      int distributedBlocks,
      int blockLimit,
      float fluidPerTick,
      long energyPerTick
   ) {
      public boolean sealed() {
         return this.status == CabinStatusRules.Status.SEALED;
      }

      public boolean hullBreach() {
         return this.status == CabinStatusRules.Status.BREACH;
      }

      public Map<String, Object> toLuaMap() {
         Map<String, Object> map = new LinkedHashMap<>();
         map.put("active", this.active);
         map.put("status", this.status.name());
         map.put("sealed", this.sealed());
         map.put("hullBreach", this.hullBreach());
         map.put("cabinOxygen", this.cabinOxygen);
         map.put("distributorCount", this.distributorCount);
         map.put("distributedBlocks", this.distributedBlocks);
         map.put("blockLimit", this.blockLimit);
         map.put("fluidPerTick", (double) this.fluidPerTick);
         map.put("energyPerTick", (double) this.energyPerTick);
         return map;
      }

      public static Snapshot inactive() {
         return new Snapshot(false, CabinStatusRules.Status.OFFLINE, false, 0, 0, 0, 0.0f, 0L);
      }
   }

   public static void init() {
      if (initialized) {
         return;
      }
      initialized = true;

      AdAstraEvents.EntityOxygenEvent.register((entity, hasOxygen) -> hasOxygen || hasShipOxygen(entity));
      AdAstraEvents.TemperatureTickEvent.register((level, entity) -> !isShipClimateProtected(level, entity));
      AdAstraEvents.AcidRainTickEvent.register((level, entity) -> !isShipClimateProtected(level, entity));
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> clear());

      RocketNautics.LOGGER.info("[Cosmonautics] Ad Astra ship life-support bridge enabled (sealed Sable ship oxygen & climate).");
   }

   public static void clear() {
      TRANSIT_GRACE_UNTIL.clear();
      PREVIOUSLY_SEALED.clear();
   }

   public static void grantTransitGrace(Collection<ServerSubLevel> ships, long now) {
      long until = now + TRANSIT_GRACE_TICKS;
      for (ServerSubLevel ship : ships) {
         if (ship != null && !ship.isRemoved()) {
            TRANSIT_GRACE_UNTIL.put(ship.getUniqueId(), until);
         }
      }
   }

   public static boolean isGroupPressurized(Collection<ServerSubLevel> group) {
      for (ServerSubLevel ship : group) {
         if (ship != null && !ship.isRemoved()) {
            Snapshot snap = inspectShip(ship, null);
            if (snap.sealed() || snap.distributedBlocks() > 0) {
               return true;
            }
         }
      }
      return false;
   }

   private static boolean hasTransitGrace(ServerSubLevel ship) {
      Long until = TRANSIT_GRACE_UNTIL.get(ship.getUniqueId());
      if (until == null) {
         return false;
      }
      long now = ship.getLevel().getServer().getTickCount();
      if (now >= until) {
         TRANSIT_GRACE_UNTIL.remove(ship.getUniqueId(), until);
         return false;
      }
      return true;
   }

   @Nullable
   private static ServerSubLevel resolveShip(Entity entity) {
      SubLevel sub = Sable.HELPER.getContaining(entity);
      if (sub == null) {
         sub = Sable.HELPER.getTrackingOrVehicleSubLevel(entity);
      }
      if (sub == null) {
         SubLevel last = Sable.HELPER.getLastTrackingSubLevel(entity);
         if (last != null && !last.isRemoved() && last.boundingBox().toMojang().inflate(0.5).intersects(entity.getBoundingBox())) {
            sub = last;
         }
      }
      if (sub instanceof ServerSubLevel ship && !ship.isRemoved()) {
         return ship;
      }
      return null;
   }

   private static BlockPos toPlotEyePos(ServerSubLevel ship, Entity entity) {
      Vec3 worldEye = new Vec3(entity.getX(), entity.getEyeY(), entity.getZ());
      Vec3 localEye = ship.logicalPose().transformPositionInverse(worldEye);
      return BlockPos.containing(localEye);
   }

   private static boolean hasShipOxygen(Entity entity) {
      if (!(entity.level() instanceof ServerLevel serverLevel)) {
         return false;
      }
      ServerSubLevel ship = resolveShip(entity);
      if (ship == null) {
         return false;
      }
      if (hasTransitGrace(ship)) {
         return true;
      }

      BlockPos plotEye = toPlotEyePos(ship, entity);
      return OxygenApi.API.hasOxygen(serverLevel, plotEye) || OxygenApi.API.hasOxygen(serverLevel, plotEye.below());
   }

   private static boolean isShipClimateProtected(ServerLevel level, LivingEntity entity) {
      ServerSubLevel ship = resolveShip(entity);
      if (ship == null) {
         return false;
      }
      if (hasTransitGrace(ship)) {
         return true;
      }

      BlockPos plotEye = toPlotEyePos(ship, entity);
      if (OxygenApi.API.hasOxygen(level, plotEye) || OxygenApi.API.hasOxygen(level, plotEye.below())) {
         return true;
      }
      return TemperatureApi.API.isLiveable(level, plotEye);
   }

   public static Snapshot inspectShip(@Nullable ServerSubLevel ship, @Nullable BlockPos localCheckPos) {
      if (!initialized || ship == null || ship.isRemoved()) {
         return Snapshot.inactive();
      }

      ServerLevelPlot plot = ship.getPlot();
      if (plot == null) {
         return Snapshot.inactive();
      }

      int distributorCount = 0;
      int totalDistributed = 0;
      int totalLimit = 0;
      float totalFluid = 0.0f;
      long totalEnergy = 0L;
      boolean anyPowered = false;

      for (PlotChunkHolder holder : plot.getLoadedChunks()) {
         LevelChunk chunk = holder.getChunk();
         if (chunk == null) continue;

         for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof OxygenDistributorBlockEntity dist && !dist.isRemoved()) {
               distributorCount++;
               totalDistributed += dist.distributedBlocksCount();
               totalLimit += dist.distributedBlocksLimit();
               totalFluid += dist.fluidPerTick();
               totalEnergy += dist.energyPerTick();
               var energy = dist.getEnergy(null);
               if (energy != null && energy.getStoredAmount() > 0L) {
                  anyPowered = true;
               }
            }
         }
      }

      UUID shipId = ship.getUniqueId();
      boolean wasSealed = PREVIOUSLY_SEALED.getOrDefault(shipId, false);
      CabinStatusRules.Status status = CabinStatusRules.evaluate(distributorCount, totalDistributed, totalLimit, wasSealed, anyPowered);

      if (status == CabinStatusRules.Status.SEALED) {
         PREVIOUSLY_SEALED.put(shipId, true);
      } else if (status == CabinStatusRules.Status.OFFLINE) {
         PREVIOUSLY_SEALED.remove(shipId);
      }

      boolean cabinOxygen = hasTransitGrace(ship);
      if (!cabinOxygen && localCheckPos != null) {
         ServerLevel level = ship.getLevel();
         cabinOxygen = OxygenApi.API.hasOxygen(level, localCheckPos) || OxygenApi.API.hasOxygen(level, localCheckPos.above());
      } else if (!cabinOxygen) {
         cabinOxygen = totalDistributed > 0;
      }

      return new Snapshot(true, status, cabinOxygen, distributorCount, totalDistributed, totalLimit, totalFluid, totalEnergy);
   }

   private ShipLifeSupport() {
   }
}
