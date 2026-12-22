package dev.devce.rocketnautics.content.blocks.laser_drill;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager;
import dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldBlock;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Orbital Laser Drill.
 * Operates in orbital dimensions (or high altitude when enabled / standalone),
 * firing an energy beam downward to mine planet-specific ores using FE.
 */
public class OrbitalLaserDrillBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, net.minecraft.world.MenuProvider {

    public static final int ENERGY_CAPACITY = 256_000;
    public static final int ENERGY_MAX_RECEIVE = 8_000;
    private static final int CLEARANCE_CHECK_DEPTH = 24;

    public final CustomEnergyStorage energyStorage =
            new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);

    public final ItemStackHandler outputInventory = new ItemStackHandler(9) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private final IItemHandler extractOnlyOutput = new IItemHandler() {
        @Override
        public int getSlots() { return outputInventory.getSlots(); }
        @Override
        public ItemStack getStackInSlot(int slot) { return outputInventory.getStackInSlot(slot); }
        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) { return outputInventory.extractItem(slot, amount, simulate); }
        @Override
        public int getSlotLimit(int slot) { return outputInventory.getSlotLimit(slot); }
        @Override
        public boolean isItemValid(int slot, ItemStack stack) { return false; }
    };

    private boolean enabled = true;
    private boolean voidStone = true;
    private boolean chunkLoaderEnabled = false;
    private boolean chunkLoaderActive = false;
    private boolean chunkLoaderSable = false;
    private boolean drilling = false;
    private String statusText = "STANDBY";
    private String planetDisplayName = "Earth";
    private String lastOreName = "";
    private int progress = 0;
    private int totalMined = 0;
    private int soundCooldown = 0;
    private int autoPushTicker = 0;
    private int clearanceTicker = 20;
    private boolean beamClear = true;
    private ItemStack pendingOutput = ItemStack.EMPTY;
    private int lastSyncedEnergy = -1;
    private int lastSyncedProgress = -1;
    private boolean lastSyncedDrilling = false;
    private String lastSyncedStatus = "";
    private int progressSyncTicker = 0;

    private final Random random = new Random();
    @Nullable
    private String cachedTableDim = null;
    @Nullable
    private OrbitalLaserOreTables.PlanetTable cachedTable = null;
    private final List<OrbitalLaserOreTables.WeightedDrop> resolvedOres = new ArrayList<>();

    public OrbitalLaserDrillBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public boolean isDrilling() {
        return drilling;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isVoidStone() {
        return voidStone;
    }

    public boolean toggleEnabled() {
        enabled = !enabled;
        if (!enabled) {
            drilling = false;
            statusText = "STANDBY";
        }
        setChanged();
        sendData();
        return enabled;
    }

    public boolean toggleVoidStone() {
        voidStone = !voidStone;
        setChanged();
        sendData();
        return voidStone;
    }

    public void setEnabled(boolean value) {
        if (this.enabled != value) {
            this.enabled = value;
            if (!value) {
                drilling = false;
                statusText = "STANDBY";
            }
            setChanged();
            sendData();
        }
    }

    public void setVoidStone(boolean value) {
        if (this.voidStone != value) {
            this.voidStone = value;
            setChanged();
            sendData();
        }
    }

    public int getProgress() {
        return progress;
    }

    public int getTotalMined() {
        return totalMined;
    }

    public String getStatusText() {
        return statusText;
    }

    public String getPlanetDisplayName() {
        return planetDisplayName;
    }

    public String getLastOreName() {
        return lastOreName;
    }

    public boolean isChunkLoaderEnabled() {
        return chunkLoaderEnabled;
    }

    public boolean isChunkLoaderActive() {
        return chunkLoaderActive;
    }

    public boolean isChunkLoaderSable() {
        return chunkLoaderSable;
    }

    public ItemStack takePendingOutputForDrop() {
        ItemStack out = pendingOutput.copy();
        pendingOutput = ItemStack.EMPTY;
        return out;
    }

    public boolean toggleChunkLoader() {
        chunkLoaderEnabled = !chunkLoaderEnabled;
        if (level instanceof ServerLevel sl) {
            if (!chunkLoaderEnabled) {
                OrbitalChunkLoaderManager.release(sl, worldPosition);
                chunkLoaderActive = false;
            } else {
                int upkeep = RocketConfig.SERVER.orbitalChunkLoaderEnergyPerTick.get();
                boolean hasPower = upkeep <= 0 || energyStorage.getEnergyStored() >= upkeep;
                chunkLoaderActive = hasPower && OrbitalChunkLoaderManager.update(sl, worldPosition, true);
                chunkLoaderSable = chunkLoaderActive && OrbitalChunkLoaderManager.isSableSubLevel(sl, worldPosition);
            }
        }
        setChanged();
        sendData();
        return chunkLoaderEnabled;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.rocketnautics.orbital_laser_drill");
    }

    @Nullable
    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int containerId, net.minecraft.world.entity.player.Inventory playerInv, net.minecraft.world.entity.player.Player player) {
        return new OrbitalLaserDrillMenu(containerId, playerInv, worldPosition);
    }

    @Override
    public void destroy() {
        super.destroy();
        if (level instanceof ServerLevel sl) {
            OrbitalChunkLoaderManager.release(sl, worldPosition);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;

        ensureTableLoaded();

        // Chunk loader upkeep & ticket management (zero-overhead fast path when disabled)
        if (level instanceof ServerLevel sl && (chunkLoaderEnabled || chunkLoaderActive)) {
            boolean wantLoad = chunkLoaderEnabled && RocketConfig.SERVER.allowOrbitalChunkLoading.get();
            if (wantLoad) {
                int upkeep = RocketConfig.SERVER.orbitalChunkLoaderEnergyPerTick.get();
                if (upkeep > 0) {
                    if (energyStorage.getEnergyStored() >= upkeep) {
                        energyStorage.extractEnergyInternal(upkeep);
                    } else {
                        wantLoad = false;
                    }
                }
            }
            var st = OrbitalChunkLoaderManager.updateStatus(sl, worldPosition, wantLoad);
            boolean nowLoaded = st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_WORLD
                    || st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_SABLE;
            boolean nowSable = st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_SABLE;
            if (nowLoaded != chunkLoaderActive || nowSable != chunkLoaderSable) {
                chunkLoaderActive = nowLoaded;
                chunkLoaderSable = nowSable;
                sendData();
            }
        }

        // Periodically auto-push buffered ores into adjacent inventories (chests, Cargo Railguns, Create vaults)
        if (++autoPushTicker >= 10) {
            autoPushTicker = 0;
            pushOutputsToNeighbors();
        }

        // Periodically verify clear line of sight beneath the laser aperture (and always at operation start)
        if (progress == 0 || ++clearanceTicker >= 20) {
            clearanceTicker = 0;
            beamClear = checkDownwardClearance();
        }

        boolean redstonePaused = level.hasNeighborSignal(worldPosition);
        int fePerTick = RocketConfig.SERVER.orbitalLaserEnergyPerTick.get();
        int ticksPerOp = RocketConfig.SERVER.orbitalLaserTicksPerOperation.get();

        if (!enabled || redstonePaused) {
            updateState(false, redstonePaused ? "REDSTONE PAUSED" : "STANDBY");
            return;
        }

        if (!isValidOrbitOrAltitude()) {
            updateState(false, "NEEDS ORBIT");
            return;
        }

        if (!beamClear) {
            updateState(false, "BEAM OBSTRUCTED");
            return;
        }

        if (!pendingOutput.isEmpty()) {
            int before = pendingOutput.getCount();
            pendingOutput = insertIntoNeighborsOrSelf(pendingOutput);
            int inserted = before - pendingOutput.getCount();
            if (inserted > 0) {
                totalMined += inserted;
                setChanged();
                sendData();
            }
            if (!pendingOutput.isEmpty()) {
                updateState(false, "OUTPUT FULL");
                return;
            }
        }

        if (!hasOutputSpace()) {
            updateState(false, "OUTPUT FULL");
            return;
        }

        if (energyStorage.getEnergyStored() < fePerTick) {
            updateState(false, "LOW POWER");
            return;
        }

        // Consume FE and advance drilling cycle
        energyStorage.extractEnergyInternal(fePerTick);
        progress++;
        updateState(true, "DRILLING");

        if (soundCooldown > 0) {
            soundCooldown--;
        } else {
            Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
            level.playSound(null, worldCenter.x, worldCenter.y, worldCenter.z, RocketSounds.LASER_DRILL.get(), SoundSource.BLOCKS, 0.35f, 1.0f);
            soundCooldown = 60;
        }

        if (level instanceof ServerLevel sl && (level.getGameTime() % 4 == 0)) {
            Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    worldCenter.x, worldCenter.y - 1.32, worldCenter.z,
                    2, 0.08, 0.05, 0.08, 0.02);
        }

        if (progress >= ticksPerOp) {
            progress = 0;
            produceMinedItem();
        }
    }

    private void updateState(boolean nowDrilling, String nowStatus) {
        this.drilling = nowDrilling;
        this.statusText = nowStatus;
        boolean periodicProgress = nowDrilling && (++progressSyncTicker >= 20 || progress != lastSyncedProgress && progress == 0);
        boolean changed = (nowDrilling != lastSyncedDrilling)
                || !nowStatus.equals(lastSyncedStatus)
                || Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 2000
                || periodicProgress;
        if (changed) {
            progressSyncTicker = 0;
            lastSyncedDrilling = nowDrilling;
            lastSyncedStatus = nowStatus;
            lastSyncedEnergy = energyStorage.getEnergyStored();
            lastSyncedProgress = progress;
            setChanged();
            sendData();
        }
    }

    private boolean isValidOrbitOrAltitude() {
        if (level == null) return false;
        if (TransitCompat.isSpace(level)) return true;
        if (RocketConfig.SERVER.orbitalLaserAllowHighAltitude.get()) {
            double worldY = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition)).y;
            return worldY >= RocketConfig.SERVER.orbitalLaserMinAltitude.get();
        }
        return false;
    }

    private boolean checkDownwardClearance() {
        if (level == null) return false;
        int minY = Math.max(level.getMinBuildHeight(), worldPosition.getY() - CLEARANCE_CHECK_DEPTH);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = worldPosition.getY() - 1; y >= minY; y--) {
            cursor.set(worldPosition.getX(), y, worldPosition.getZ());
            BlockState st = level.getBlockState(cursor);
            if (!st.isAir() && !(st.getBlock() instanceof ForcefieldBlock) && st.canOcclude()) {
                return false;
            }
        }
        return true;
    }

    private void ensureTableLoaded() {
        if (level == null) return;
        String dimKey = level.dimension().location().toString();
        if (dimKey.equals(cachedTableDim) && cachedTable != null) return;

        cachedTableDim = dimKey;
        cachedTable = OrbitalLaserOreTables.getTableForDimension(dimKey);
        planetDisplayName = cachedTable.displayName();
        resolvedOres.clear();
        for (OrbitalLaserOreTables.WeightedDrop drop : cachedTable.ores()) {
            String resolvedId = resolveFirstPresentId(drop.candidateIds());
            if (resolvedId != null) {
                resolvedOres.add(new OrbitalLaserOreTables.WeightedDrop(resolvedId, drop.weight(), drop.count()));
            }
        }
    }

    @Nullable
    private static String resolveFirstPresentId(List<String> candidateIds) {
        if (candidateIds == null) return null;
        for (String id : candidateIds) {
            if (resolveItem(id) != Items.AIR) {
                return id;
            }
        }
        return null;
    }

    private static Item resolveItem(String itemId) {
        ResourceLocation rl = ResourceLocation.tryParse(itemId);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return Items.AIR;
        return BuiltInRegistries.ITEM.get(rl);
    }

    private void produceMinedItem() {
        if (cachedTable == null) return;
        ItemStack result = ItemStack.EMPTY;

        if (voidStone || random.nextDouble() < RocketConfig.SERVER.orbitalLaserOreChance.get()) {
            OrbitalLaserOreTables.WeightedDrop pick = OrbitalLaserOreTables.rollWeighted(resolvedOres, random);
            if (pick != null) {
                Item item = resolveItem(pick.primaryId());
                if (item != Items.AIR) {
                    result = new ItemStack(item, Math.max(1, pick.count()));
                }
            }
        } else {
            String stoneId = resolveFirstPresentId(cachedTable.stoneCandidateIds());
            Item stone = stoneId != null ? resolveItem(stoneId) : Items.COBBLESTONE;
            result = new ItemStack(stone != Items.AIR ? stone : Items.COBBLESTONE, 1);
        }

        if (result.isEmpty()) return;

        ItemStack remainder = insertIntoNeighborsOrSelf(result);
        int inserted = result.getCount() - remainder.getCount();
        if (inserted > 0) {
            totalMined += inserted;
            lastOreName = result.getHoverName().getString();
            setChanged();
            sendData();
        }
        if (!remainder.isEmpty()) {
            // Retain any overflow safely in pendingOutput instead of silently voiding mined ore
            pendingOutput = remainder.copy();
            lastOreName = result.getHoverName().getString();
            setChanged();
        }
    }

    private ItemStack insertIntoNeighborsOrSelf(ItemStack stack) {
        ItemStack rem = stack.copy();
        if (level != null) {
            for (Direction dir : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, worldPosition.relative(dir), dir.getOpposite());
                if (handler != null) {
                    rem = ItemHandlerHelper.insertItemStacked(handler, rem, false);
                    if (rem.isEmpty()) return ItemStack.EMPTY;
                }
            }
        }
        return ItemHandlerHelper.insertItemStacked(outputInventory, rem, false);
    }

    private void pushOutputsToNeighbors() {
        if (level == null) return;
        for (int slot = 0; slot < outputInventory.getSlots(); slot++) {
            ItemStack inSlot = outputInventory.getStackInSlot(slot);
            if (inSlot.isEmpty()) continue;
            for (Direction dir : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, worldPosition.relative(dir), dir.getOpposite());
                if (handler == null) continue;
                ItemStack extracted = outputInventory.extractItem(slot, inSlot.getCount(), true);
                if (extracted.isEmpty()) break;
                ItemStack rem = ItemHandlerHelper.insertItemStacked(handler, extracted, false);
                int moved = extracted.getCount() - rem.getCount();
                if (moved > 0) {
                    outputInventory.extractItem(slot, moved, false);
                    inSlot = outputInventory.getStackInSlot(slot);
                    if (inSlot.isEmpty()) break;
                }
            }
        }
    }

    private boolean hasOutputSpace() {
        if (!pendingOutput.isEmpty()) return false;
        for (int i = 0; i < outputInventory.getSlots(); i++) {
            ItemStack s = outputInventory.getStackInSlot(i);
            if (s.isEmpty() || s.getCount() < Math.min(s.getMaxStackSize(), outputInventory.getSlotLimit(i))) {
                return true;
            }
        }
        // If all internal slots are full, check whether an adjacent inventory has any empty slot
        if (level != null) {
            for (Direction dir : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, worldPosition.relative(dir), dir.getOpposite());
                if (handler == null) continue;
                for (int slot = 0; slot < handler.getSlots(); slot++) {
                    if (handler.getStackInSlot(slot).isEmpty() && handler.getSlotLimit(slot) > 0) return true;
                }
            }
        }
        return false;
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public IItemHandler getItemHandler(@Nullable Direction side) {
        return extractOnlyOutput;
    }

    @Override
    protected AABB createRenderBoundingBox() {
        return new AABB(
                worldPosition.getX() - 1, worldPosition.getY() - 160, worldPosition.getZ() - 1,
                worldPosition.getX() + 2, worldPosition.getY() + 2, worldPosition.getZ() + 2
        );
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("VoidStone", voidStone);
        tag.putBoolean("ChunkLoader", chunkLoaderEnabled);
        tag.putBoolean("ChunkLoaderActive", chunkLoaderActive);
        tag.putBoolean("ChunkLoaderSable", chunkLoaderSable);
        tag.putBoolean("Drilling", drilling);
        tag.putString("Status", statusText);
        tag.putString("Planet", planetDisplayName);
        tag.putString("LastOre", lastOreName);
        tag.putInt("Progress", progress);
        tag.putInt("TotalMined", totalMined);
        if (!clientPacket) {
            tag.put("Output", outputInventory.serializeNBT(registries));
            if (!pendingOutput.isEmpty()) {
                tag.put("PendingOutput", pendingOutput.saveOptional(registries));
            }
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        if (tag.contains("Enabled")) enabled = tag.getBoolean("Enabled");
        if (tag.contains("VoidStone")) voidStone = tag.getBoolean("VoidStone");
        chunkLoaderEnabled = tag.getBoolean("ChunkLoader");
        chunkLoaderActive = tag.getBoolean("ChunkLoaderActive");
        chunkLoaderSable = tag.getBoolean("ChunkLoaderSable");
        drilling = tag.getBoolean("Drilling");
        if (tag.contains("Status")) statusText = tag.getString("Status");
        if (tag.contains("Planet")) planetDisplayName = tag.getString("Planet");
        if (tag.contains("LastOre")) lastOreName = tag.getString("LastOre");
        progress = tag.getInt("Progress");
        totalMined = tag.getInt("TotalMined");
        if (!clientPacket) {
            if (tag.contains("Output")) {
                outputInventory.deserializeNBT(registries, tag.getCompound("Output"));
            }
            pendingOutput = tag.contains("PendingOutput")
                    ? ItemStack.parseOptional(registries, tag.getCompound("PendingOutput"))
                    : ItemStack.EMPTY;
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.orbital_laser_drill").withStyle(ChatFormatting.GOLD)));

        ChatFormatting statusColor = drilling ? ChatFormatting.GREEN
                : ("STANDBY".equals(statusText) || "REDSTONE PAUSED".equals(statusText) ? ChatFormatting.YELLOW : ChatFormatting.RED);
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(statusText).withStyle(statusColor)));

        tooltip.add(Component.literal("  Target Planet: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(planetDisplayName).withStyle(ChatFormatting.AQUA)));

        tooltip.add(Component.literal("  Filter: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(voidStone ? "Pure Ores" : "Ores + Stone").withStyle(ChatFormatting.WHITE)));

        tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE")
                        .withStyle(ChatFormatting.GREEN)));

        if (!lastOreName.isEmpty()) {
            tooltip.add(Component.literal("  Last Extracted: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(lastOreName + " (" + totalMined + " total)").withStyle(ChatFormatting.YELLOW)));
        }
        if (chunkLoaderEnabled) {
            tooltip.add(Component.literal("  Chunk Loader: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(chunkLoaderActive
                            ? (chunkLoaderSable ? "ACTIVE (Sable Vessel)" : "ACTIVE (Chunk)")
                            : "LOW POWER / DISABLED")
                            .withStyle(chunkLoaderActive ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        }
        tooltip.add(Component.literal("  Right-click to open control panel")
                .withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
