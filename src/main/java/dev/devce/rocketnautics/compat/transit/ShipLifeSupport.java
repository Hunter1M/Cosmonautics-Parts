package dev.devce.rocketnautics.compat.transit;

import dev.devce.rocketnautics.RocketNautics;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import earth.terrarium.adastra.api.events.AdAstraEvents;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Bridges Ad Astra's OxygenDistributorBlockEntity, OxygenApi, and TemperatureApi
 * onto Sable ServerSubLevel ships so sealed ships have internal oxygen and climate control.
 * Only loaded when Ad Astra is installed.
 */
public final class ShipLifeSupport {
   private static final long TRANSIT_GRACE_TICKS = 6000L; // 300 seconds so Ad Astra Oxygen Distributors can re-flood-fill after dimension transit or if loading into the game in a sable ship
   private static final long SNAPSHOT_CACHE_TICKS = 20L;
   private static final long HELMET_AIR_PERIOD_TICKS = 20L;
   private static final int MAX_TRACKED_SHIPS = 1024;
   private static final int MAX_PURGE_BLOCKS = 6500;
   private static final Map<UUID, Long> TRANSIT_GRACE_UNTIL = new ConcurrentHashMap<>();
   private static final Map<UUID, Long> LOGIN_GRACE_UNTIL = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> PREVIOUSLY_SEALED = new ConcurrentHashMap<>();
   private static final Map<UUID, CachedSnapshot> SNAPSHOT_CACHE = new ConcurrentHashMap<>();
   private static final Map<UUID, Long> LAST_HELMET_DRAIN_TICK = new ConcurrentHashMap<>();
   private static final Set<UUID> SCRUBBED_OFFLINE_SHIPS = ConcurrentHashMap.newKeySet();
   private static boolean initialized = false;

   private record CachedSnapshot(long tick, Snapshot snapshot) {}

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
      NeoForge.EVENT_BUS.addListener(ShipLifeSupport::onBlockBreak);
      NeoForge.EVENT_BUS.addListener(ShipLifeSupport::onPlayerLoggedIn);
      NeoForge.EVENT_BUS.addListener(ShipLifeSupport::onPlayerRespawn);
      NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> clear());

      RocketNautics.LOGGER.info("[Cosmonautics] Ad Astra ship life-support bridge enabled (sealed Sable ship oxygen & climate).");
   }

   public static void clear() {
      TRANSIT_GRACE_UNTIL.clear();
      LOGIN_GRACE_UNTIL.clear();
      PREVIOUSLY_SEALED.clear();
      SNAPSHOT_CACHE.clear();
      LAST_HELMET_DRAIN_TICK.clear();
      SCRUBBED_OFFLINE_SHIPS.clear();
      DOCKED_SEAL_CACHE.clear();
   }

   /**
    * Grants load-in protection when a player enters the world inside a Sable ship in a hostile
    * Ad Astra dimension. The ship's Oxygen Distributor re-runs its flood fill after reload (its
    * distributed block set is not saved), and Sable may not have assigned the player's tracking
    * sub-level yet on the first few ticks, so both the nearby ship and the player get the same
    * grace window used after dimension transit.
    */
   private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
         grantLoadInGrace(player, level);
      }
   }

   private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
         grantLoadInGrace(player, level);
      }
   }

   private static void grantLoadInGrace(ServerPlayer player, ServerLevel level) {
      if (OxygenApi.API.hasOxygen(level)) {
         return;
      }
      var server = level.getServer();
      if (server == null) {
         return;
      }
      List<ServerSubLevel> nearby = findNearbyShips(level, player);
      ServerSubLevel containing = resolveShip(player);
      if (nearby.isEmpty() && containing == null) {
         // M-116: Do not grant unconditional space immunity to players logging in outside any ship
         LOGIN_GRACE_UNTIL.remove(player.getUUID());
         return;
      }
      long now = server.getTickCount();
      LOGIN_GRACE_UNTIL.put(player.getUUID(), now + TRANSIT_GRACE_TICKS);
      if (!nearby.isEmpty()) {
         grantTransitGrace(nearby, now);
      }
      if (containing != null) {
         TRANSIT_GRACE_UNTIL.put(containing.getUniqueId(), now + TRANSIT_GRACE_TICKS);
      }
   }

   private static List<ServerSubLevel> findNearbyShips(ServerLevel level, Entity entity) {
      SubLevelContainer container = SubLevelContainer.getContainer(level);
      if (container == null) {
         return List.of();
      }
      BoundingBox3d bounds = new BoundingBox3d(entity.getBoundingBox().inflate(2.0));
      List<ServerSubLevel> ships = new ArrayList<>();
      for (SubLevel sub : container.getAllSubLevels()) {
         if (sub instanceof ServerSubLevel ship && !ship.isRemoved() && ship.boundingBox().intersects(bounds)) {
            ships.add(ship);
         }
      }
      return ships;
   }

   private static boolean hasLoginGrace(Entity entity, ServerLevel level) {
      if (!(entity instanceof ServerPlayer) || OxygenApi.API.hasOxygen(level)) {
         return false;
      }
      Long until = LOGIN_GRACE_UNTIL.get(entity.getUUID());
      if (until == null) {
         return false;
      }
      long now = level.getServer().getTickCount();
      if (now >= until) {
         LOGIN_GRACE_UNTIL.remove(entity.getUUID(), until);
         return false;
      }
      // Revoke login grace if the player leaves their ship into open space (M-116)
      if (resolveShip(entity) == null && findNearbyShips(level, entity).isEmpty()) {
         LOGIN_GRACE_UNTIL.remove(entity.getUUID(), until);
         return false;
      }
      return true;
   }

   /**
    * Ad Astra's OxygenDistributorBlockEntity does not serialize LastDistributedBlocks in saveAdditional(),
    * so breaking a distributor after a reload/warp can leave permanent ghost oxygen in PlanetHandler.
    * Scrub any connected oxygen pocket around a broken distributor immediately.
    */
   private static void onBlockBreak(BlockEvent.BreakEvent event) {
      if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
         return;
      }
      if (OxygenApi.API.hasOxygen(serverLevel)) {
         return;
      }
      BlockPos pos = event.getPos();
      BlockEntity be = serverLevel.getBlockEntity(pos);
      if (be instanceof OxygenDistributorBlockEntity) {
         purgeConnectedOxygen(serverLevel, pos);
         SubLevel sub = Sable.HELPER.getContaining(serverLevel, pos);
         if (sub instanceof ServerSubLevel ship) {
            SNAPSHOT_CACHE.remove(ship.getUniqueId());
            SCRUBBED_OFFLINE_SHIPS.remove(ship.getUniqueId());
         }
      }
   }

   /**
    * Bounded BFS traversing only blocks currently flagged hasOxygen==true in PlanetHandler,
    * removing orphaned oxygen & temperature entries without touching unrelated world blocks.
    */
   private static void purgeConnectedOxygen(ServerLevel level, BlockPos seed) {
      if (OxygenApi.API.hasOxygen(level)) {
         return;
      }
      Set<BlockPos> toClear = new HashSet<>();
      Deque<BlockPos> queue = new ArrayDeque<>();

      // Seed from center and its 6 neighbors (the distributor block itself may not be flagged oxygenated)
      for (int i = -1; i < Direction.values().length; i++) {
         BlockPos start = i < 0 ? seed.immutable() : seed.relative(Direction.values()[i]).immutable();
         if (OxygenApi.API.hasOxygen(level, start) && toClear.add(start)) {
            queue.addLast(start);
         }
      }

      while (!queue.isEmpty() && toClear.size() < MAX_PURGE_BLOCKS) {
         BlockPos cur = queue.pollFirst();
         for (Direction dir : Direction.values()) {
            BlockPos next = cur.relative(dir);
            if (toClear.contains(next)) continue;
            if (OxygenApi.API.hasOxygen(level, next)) {
               BlockPos imm = next.immutable();
               toClear.add(imm);
               queue.addLast(imm);
               if (toClear.size() >= MAX_PURGE_BLOCKS) break;
            }
         }
      }

      if (!toClear.isEmpty()) {
         OxygenApi.API.removeOxygen(level, toClear);
         TemperatureApi.API.removeTemperature(level, toClear);
      }
   }

   private static void pruneStaleEntries(long now) {
      TRANSIT_GRACE_UNTIL.values().removeIf(until -> now >= until);
      LOGIN_GRACE_UNTIL.values().removeIf(until -> now >= until);
      SNAPSHOT_CACHE.values().removeIf(entry -> now - entry.tick() > 200L);
      LAST_HELMET_DRAIN_TICK.values().removeIf(tick -> now - tick > 1200L);
      if (PREVIOUSLY_SEALED.size() > MAX_TRACKED_SHIPS) {
         PREVIOUSLY_SEALED.keySet().removeIf(id -> !SNAPSHOT_CACHE.containsKey(id) && !TRANSIT_GRACE_UNTIL.containsKey(id));
      }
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
            if (snap.sealed()) {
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

   private static boolean hasSpaceHelmetAir(Entity entity, ServerLevel serverLevel) {
      if (!(entity instanceof net.minecraft.world.entity.player.Player player)) {
         return false;
      }
      if (!(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getItem() instanceof dev.devce.rocketnautics.content.items.SpaceHelmetItem)) {
         return false;
      }
      var backtanks = com.simibubi.create.content.equipment.armor.BacktankUtil.getAllWithAir(player);
      if (backtanks.isEmpty()) {
         return false;
      }
      if (!player.hasInfiniteMaterials() && !OxygenApi.API.hasOxygen(serverLevel)) {
         var server = serverLevel.getServer();
         long now = server != null ? server.getTickCount() : serverLevel.getGameTime();
         Long last = LAST_HELMET_DRAIN_TICK.get(player.getUUID());
         if (last == null || now - last >= HELMET_AIR_PERIOD_TICKS) {
            LAST_HELMET_DRAIN_TICK.put(player.getUUID(), now);
            com.simibubi.create.content.equipment.armor.BacktankUtil.consumeAir(player, backtanks.getFirst(), 1);
         }
      }
      return true;
   }

   private static boolean hasShipOxygen(Entity entity) {
      if (!(entity.level() instanceof ServerLevel serverLevel)) {
         return false;
      }
      // Player load-in protection covers the initial ticks before Sable has assigned the
      // player's tracking sub-level and while Oxygen Distributors re-run their flood fill.
      if (hasLoginGrace(entity, serverLevel)) {
         return true;
      }
      // Check sealed ship cabin oxygen BEFORE consuming space-helmet backtank air
      ServerSubLevel ship = resolveShip(entity);
      if (ship != null) {
         if (hasTransitGrace(ship)) {
            return true;
         }
         BlockPos plotEye = toPlotEyePos(ship, entity);
         Snapshot snap = inspectShip(ship, plotEye);
         if (snap.sealed()) {
            if (OxygenApi.API.hasOxygen(serverLevel, plotEye)
                    || OxygenApi.API.hasOxygen(serverLevel, plotEye.below())
                    || isInPressurizedAirlockDoorway(serverLevel, plotEye)) {
               return true;
            }
         } else {
            // If this ship has no active Oxygen Distributor of its own, check whether it is docked to a
            // pressurized partner ship AND the player's current cabin is sealed.
            if (hasDockedPartnerOxygen(serverLevel, ship, plotEye)) {
               return true;
            }
            if (snap.status() == CabinStatusRules.Status.OFFLINE && !OxygenApi.API.hasOxygen(serverLevel)) {
               // Scrub any orphaned ghost oxygen left behind by a previously broken/reloaded distributor
               if (SCRUBBED_OFFLINE_SHIPS.add(ship.getUniqueId())) {
                  scrubOfflineShipOxygen(serverLevel, ship);
               }
               if (OxygenApi.API.hasOxygen(serverLevel, plotEye) || OxygenApi.API.hasOxygen(serverLevel, plotEye.below())) {
                  purgeConnectedOxygen(serverLevel, plotEye);
               }
            }
         }
      }
      return hasSpaceHelmetAir(entity, serverLevel);
   }

   private record DockedSealKey(UUID shipId, int cx, int cy, int cz) {}
   private record CachedPartnerSeal(long tick, boolean sealed) {}
   private static final long DOCKED_SEAL_CACHE_TICKS = 60L;
   private static final java.util.Map<DockedSealKey, CachedPartnerSeal> DOCKED_SEAL_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

   private static boolean hasDockedPartnerOxygen(ServerLevel serverLevel, ServerSubLevel ship, BlockPos plotEye) {
      java.util.List<ServerSubLevel> partners = dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity
              .getDockedPartnerSubLevels(serverLevel, ship);
      if (partners.isEmpty()) {
         UUID sid = ship.getUniqueId();
         DOCKED_SEAL_CACHE.keySet().removeIf(k -> k.shipId().equals(sid));
         return false;
      }
      boolean partnerPressurized = false;
      for (ServerSubLevel partner : partners) {
         if (inspectShip(partner, null).sealed()) {
            partnerPressurized = true;
            break;
         }
      }
      if (!partnerPressurized) {
         return false;
      }
      long now = serverLevel.getGameTime();
      DockedSealKey cacheKey = new DockedSealKey(ship.getUniqueId(), plotEye.getX() >> 2, plotEye.getY() >> 2, plotEye.getZ() >> 2);
      CachedPartnerSeal cached = DOCKED_SEAL_CACHE.get(cacheKey);
      if (cached != null && now - cached.tick() >= 0L && now - cached.tick() < DOCKED_SEAL_CACHE_TICKS) {
         return cached.sealed();
      }
      // Verify the player's cabin on this docked ship is actually enclosed/sealed
      dev.devce.rocketnautics.content.items.CabinLeakChecker.Result res =
              dev.devce.rocketnautics.content.items.CabinLeakChecker.check(
                      new dev.devce.rocketnautics.content.items.CabinLeakChecker.Coord(plotEye.getX(), plotEye.getY(), plotEye.getZ()),
                      c -> dev.devce.rocketnautics.content.items.SealDetectorItem.isAirtightBlock(
                              serverLevel, new BlockPos(c.x(), c.y(), c.z())),
                      2048,
                      24
              );
      if (DOCKED_SEAL_CACHE.size() > 512) {
         DOCKED_SEAL_CACHE.entrySet().removeIf(e -> now - e.getValue().tick() >= DOCKED_SEAL_CACHE_TICKS * 2L);
         if (DOCKED_SEAL_CACHE.size() > 512) DOCKED_SEAL_CACHE.clear();
      }
      DOCKED_SEAL_CACHE.put(cacheKey, new CachedPartnerSeal(now, res.sealed()));
      return res.sealed();
   }

   private static void scrubOfflineShipOxygen(ServerLevel level, ServerSubLevel ship) {
      ServerLevelPlot plot = ship.getPlot();
      if (plot == null || OxygenApi.API.hasOxygen(level)) return;
      for (PlotChunkHolder holder : plot.getLoadedChunks()) {
         LevelChunk chunk = holder.getChunk();
         if (chunk == null) continue;
         for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (!be.isRemoved()) {
               purgeConnectedOxygen(level, be.getBlockPos());
            }
         }
      }
   }

   private static boolean isShipClimateProtected(ServerLevel level, LivingEntity entity) {
      if (entity instanceof net.minecraft.world.entity.player.Player player
         && player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getItem() instanceof dev.devce.rocketnautics.content.items.SpaceHelmetItem
         && !com.simibubi.create.content.equipment.armor.BacktankUtil.getAllWithAir(player).isEmpty()) {
         return true;
      }
      if (hasLoginGrace(entity, level)) {
         return true;
      }
      ServerSubLevel ship = resolveShip(entity);
      if (ship == null) {
         return false;
      }
      if (hasTransitGrace(ship)) {
         return true;
      }

      BlockPos plotEye = toPlotEyePos(ship, entity);
      Snapshot snap = inspectShip(ship, plotEye);
      if (snap.sealed()) {
         if (OxygenApi.API.hasOxygen(level, plotEye)
                 || OxygenApi.API.hasOxygen(level, plotEye.below())
                 || isInPressurizedAirlockDoorway(level, plotEye)) {
            return true;
         }
         return TemperatureApi.API.isLiveable(level, plotEye);
      }
      if (hasDockedPartnerOxygen(level, ship, plotEye)) {
         return true;
      }
      return false;
   }

   /**
    * DockingSealBlock and ForcefieldBlock are tagged {@code #ad_astra:blocks_flood_fill} so Ad Astra's
    * Oxygen Distributor stops right before them, leaving the doorway cell itself (and the 0.1-block
    * seam just past a DockingSealBlock while crossing between docked sublevels) unflagged by OxygenApi.
    * Treat that doorway cell as pressurized when the ship itself is sealed and oxygen is right next to it.
    */
   private static boolean isInPressurizedAirlockDoorway(ServerLevel level, BlockPos plotEye) {
      BlockPos feet = plotEye.below();
      if (isAirlockBlock(level, plotEye) || isAirlockBlock(level, feet)) {
         return true;
      }
      // Also cover the 0.1-block physical seam directly outside a DockingSealBlock before Sable switches tracking sublevels
      for (Direction dir : Direction.values()) {
         if (isDockingSeal(level, plotEye.relative(dir)) || isDockingSeal(level, feet.relative(dir))) {
            return true;
         }
      }
      return false;
   }

   private static boolean isAirlockBlock(ServerLevel level, BlockPos pos) {
      if (!level.isLoaded(pos)) return false;
      var block = level.getBlockState(pos).getBlock();
      return block instanceof dev.devce.rocketnautics.content.blocks.docking.DockingSealBlock
              || block instanceof dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldBlock;
   }

   private static boolean isDockingSeal(ServerLevel level, BlockPos pos) {
      return level.isLoaded(pos)
              && level.getBlockState(pos).getBlock() instanceof dev.devce.rocketnautics.content.blocks.docking.DockingSealBlock;
   }

   public static Snapshot inspectShip(@Nullable ServerSubLevel ship, @Nullable BlockPos localCheckPos) {
      if (!initialized || ship == null || ship.isRemoved()) {
         return Snapshot.inactive();
      }

      ServerLevelPlot plot = ship.getPlot();
      if (plot == null) {
         return Snapshot.inactive();
      }

      UUID shipId = ship.getUniqueId();
      ServerLevel level = ship.getLevel();
      long now = level.getServer().getTickCount();
      if ((now & 255L) == 0L) {
         pruneStaleEntries(now);
      }

      CachedSnapshot cached = SNAPSHOT_CACHE.get(shipId);
      Snapshot base;
      if (cached != null && now - cached.tick() >= 0L && now - cached.tick() < SNAPSHOT_CACHE_TICKS) {
         base = cached.snapshot();
      } else {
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

         boolean wasSealed = PREVIOUSLY_SEALED.getOrDefault(shipId, false);
         CabinStatusRules.Status status = CabinStatusRules.evaluate(distributorCount, totalDistributed, totalLimit, wasSealed, anyPowered);

         if (status == CabinStatusRules.Status.SEALED) {
            PREVIOUSLY_SEALED.put(shipId, true);
            SCRUBBED_OFFLINE_SHIPS.remove(shipId);
         } else if (status == CabinStatusRules.Status.OFFLINE) {
            PREVIOUSLY_SEALED.remove(shipId);
         } else if (totalDistributed > 0) {
            SCRUBBED_OFFLINE_SHIPS.remove(shipId);
         }

         boolean baseCabinOxygen = status == CabinStatusRules.Status.SEALED;
         base = new Snapshot(true, status, baseCabinOxygen, distributorCount, totalDistributed, totalLimit, totalFluid, totalEnergy);
         SNAPSHOT_CACHE.put(shipId, new CachedSnapshot(now, base));
      }

      boolean cabinOxygen = hasTransitGrace(ship);
      if (!cabinOxygen && base.sealed()) {
         if (localCheckPos != null) {
            cabinOxygen = OxygenApi.API.hasOxygen(level, localCheckPos) || OxygenApi.API.hasOxygen(level, localCheckPos.above());
         } else {
            cabinOxygen = true;
         }
      }

      if (cabinOxygen == base.cabinOxygen()) {
         return base;
      }
      return new Snapshot(
         base.active(),
         base.status(),
         cabinOxygen,
         base.distributorCount(),
         base.distributedBlocks(),
         base.blockLimit(),
         base.fluidPerTick(),
         base.energyPerTick()
      );
   }

   private ShipLifeSupport() {
   }
}
