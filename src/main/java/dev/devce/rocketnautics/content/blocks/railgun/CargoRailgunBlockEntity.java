package dev.devce.rocketnautics.content.blocks.railgun;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager;
import dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Orbital Cargo Railgun / Mass Driver.
 * In SEND mode, launches buffered item stacks into cross-dimension channel 1..16 using FE.
 * In RECEIVE mode, catches stacks from the matching channel and outputs them to adjacent inventories.
 */
public class CargoRailgunBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, net.minecraft.world.MenuProvider {

    public static final int ENERGY_CAPACITY = 128_000;
    public static final int ENERGY_MAX_RECEIVE = 4_000;
    private static final int LAUNCH_COOLDOWN_TICKS = 40;
    private static final int BATCH_IDLE_FLUSH_TICKS = 100;

    public final CustomEnergyStorage energyStorage =
            new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);

    public final ItemStackHandler inventory = new ItemStackHandler(9) {
        @Override
        protected void onContentsChanged(int slot) {
            if (level != null && !level.isClientSide) {
                lastInventoryChangeTick = level.getGameTime();
            }
            setChanged();
        }
    };

    private final IItemHandler modeAwareItemHandler = new IItemHandler() {
        @Override
        public int getSlots() { return inventory.getSlots(); }
        @Override
        public ItemStack getStackInSlot(int slot) { return inventory.getStackInSlot(slot); }
        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return sendMode ? inventory.insertItem(slot, stack, simulate) : stack;
        }
        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return inventory.extractItem(slot, amount, simulate);
        }
        @Override
        public int getSlotLimit(int slot) { return inventory.getSlotLimit(slot); }
        @Override
        public boolean isItemValid(int slot, ItemStack stack) { return sendMode && inventory.isItemValid(slot, stack); }
    };

    private int channel = 1;
    private boolean sendMode = true;
    private boolean chunkLoaderEnabled = false;
    private boolean chunkLoaderActive = false;
    private boolean chunkLoaderSable = false;
    private int cooldown = 0;
    private long lastInventoryChangeTick = 0L;
    private int cachedChannelQueue = 0;
    private int linkedSenders = 0;
    private int linkedReceivers = 0;
    private int totalTransferred = 0;
    private int lastSyncedEnergy = -1;
    private int lastSyncedQueue = -1;
    private int lastSyncedLinks = -1;
    private int syncTicker = 0;

    public CargoRailgunBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public int getChannel() {
        return channel;
    }

    public boolean isSendMode() {
        return sendMode;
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

    public int getLinkedSenders() {
        return linkedSenders;
    }

    public int getLinkedReceivers() {
        return linkedReceivers;
    }

    public int getCachedChannelQueue() {
        return cachedChannelQueue;
    }

    public int getTotalTransferred() {
        return totalTransferred;
    }

    public boolean isChannelConnected() {
        return (linkedSenders + linkedReceivers) >= 2;
    }

    public boolean hasMatchingPartner() {
        return sendMode ? linkedReceivers > 0 : linkedSenders > 0;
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

    public boolean launchNow() {
        if (!(level instanceof ServerLevel sl) || sl.getServer() == null || !sendMode) return false;
        if (cooldown > 0 || level.hasNeighborSignal(worldPosition)) return false;
        OrbitalCargoRegistry reg = OrbitalCargoRegistry.get(sl.getServer());
        if (!reg.hasSpace(channel)) return false;
        int launchCost = RocketConfig.SERVER.cargoRailgunEnergyPerLaunch.get();
        if (energyStorage.getEnergyStored() < launchCost) return false;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty() && reg.enqueue(channel, stack)) {
                inventory.setStackInSlot(i, ItemStack.EMPTY);
                energyStorage.extractEnergyInternal(launchCost);
                cooldown = LAUNCH_COOLDOWN_TICKS;
                totalTransferred += stack.getCount();
                cachedChannelQueue = reg.getQueuedCount(channel);
                playLaunchEffects(sl);
                setChanged();
                sendData();
                return true;
            }
        }
        return false;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.rocketnautics.cargo_railgun");
    }

    @Nullable
    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int containerId, net.minecraft.world.entity.player.Inventory playerInv, net.minecraft.world.entity.player.Player player) {
        return new CargoRailgunMenu(containerId, playerInv, worldPosition);
    }

    @Override
    public void destroy() {
        super.destroy();
        if (level instanceof ServerLevel sl) {
            OrbitalChunkLoaderManager.release(sl, worldPosition);
            OrbitalCargoRegistry.unregisterEndpoint(sl, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel sl) {
            OrbitalCargoRegistry.unregisterEndpoint(sl, worldPosition);
        }
    }

    public int cycleChannel() {
        channel = (channel % OrbitalCargoRegistry.MAX_CHANNEL) + 1;
        refreshQueueCount();
        setChanged();
        sendData();
        return channel;
    }

    public void setChannel(int ch) {
        int clamped = OrbitalCargoRegistry.clampChannel(ch);
        if (this.channel != clamped) {
            this.channel = clamped;
            refreshQueueCount();
            setChanged();
            sendData();
        }
    }

    public boolean toggleSendMode() {
        sendMode = !sendMode;
        setChanged();
        sendData();
        return sendMode;
    }

    public void setSendMode(boolean send) {
        if (this.sendMode != send) {
            this.sendMode = send;
            setChanged();
            sendData();
        }
    }

    private void refreshQueueCount() {
        if (level instanceof ServerLevel sl && sl.getServer() != null) {
            cachedChannelQueue = OrbitalCargoRegistry.get(sl.getServer()).getQueuedCount(channel);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl) || sl.getServer() == null) {
            return;
        }

        if (cooldown > 0) {
            cooldown--;
        }

        OrbitalCargoRegistry reg = OrbitalCargoRegistry.get(sl.getServer());
        long serverTick = sl.getServer().getTickCount();
        OrbitalCargoRegistry.recordHeartbeat(sl, worldPosition, channel, sendMode, serverTick);
        OrbitalCargoRegistry.ChannelLinkStatus linkStatus = OrbitalCargoRegistry.getChannelStatus(channel, serverTick);
        linkedSenders = linkStatus.senders();
        linkedReceivers = linkStatus.receivers();
        cachedChannelQueue = reg.getQueuedCount(channel);

        // Chunk loader upkeep & ticket management (zero-overhead fast path when disabled)
        if (chunkLoaderEnabled || chunkLoaderActive) {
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

        boolean redstonePaused = level.hasNeighborSignal(worldPosition);

        if (sendMode) {
            if (!redstonePaused && cooldown <= 0 && reg.hasSpace(channel)) {
                int launchCost = RocketConfig.SERVER.cargoRailgunEnergyPerLaunch.get();
                if (energyStorage.getEnergyStored() >= launchCost) {
                    int launchSlot = findBestSlotToLaunch();
                    if (launchSlot >= 0) {
                        ItemStack stack = inventory.getStackInSlot(launchSlot);
                        if (reg.enqueue(channel, stack)) {
                            inventory.setStackInSlot(launchSlot, ItemStack.EMPTY);
                            energyStorage.extractEnergyInternal(launchCost);
                            cooldown = LAUNCH_COOLDOWN_TICKS;
                            totalTransferred += stack.getCount();
                            cachedChannelQueue = reg.getQueuedCount(channel);
                            playLaunchEffects(sl);
                            setChanged();
                            sendData();
                        }
                    }
                }
            }
        } else {
            // RECEIVE mode: pull from channel into local buffer and push to adjacent inventories
            if (!redstonePaused && cooldown <= 0) {
                ItemStack next = reg.peek(channel);
                if (!next.isEmpty() && canAcceptFully(next)) {
                    ItemStack delivered = reg.poll(channel);
                    if (!delivered.isEmpty()) {
                        ItemStack rem = insertIntoNeighborsOrSelf(delivered);
                        if (!rem.isEmpty()) {
                            ItemHandlerHelper.insertItemStacked(inventory, rem, false);
                        }
                        cooldown = 10;
                        totalTransferred += delivered.getCount();
                        cachedChannelQueue = reg.getQueuedCount(channel);
                        Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(sl, Vec3.atCenterOf(worldPosition));
                        Vec3 worldDir = getWorldFacingVector(sl, worldCenter);
                        Vec3 muzzle = worldCenter.add(worldDir.scale(0.65));
                        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                                muzzle.x, muzzle.y, muzzle.z,
                                8, 0.2, 0.2, 0.2, 0.05);
                        setChanged();
                        sendData();
                    }
                }
            }
            if ((level.getGameTime() % 10) == 0) {
                pushOutputsToNeighbors();
            }
        }

        int linkHash = (linkedSenders << 16) ^ linkedReceivers;
        if (Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 1000
                || cachedChannelQueue != lastSyncedQueue
                || linkHash != lastSyncedLinks
                || ++syncTicker >= 20) {
            syncTicker = 0;
            lastSyncedEnergy = energyStorage.getEnergyStored();
            lastSyncedQueue = cachedChannelQueue;
            lastSyncedLinks = linkHash;
            sendData();
        }
    }

    private int findBestSlotToLaunch() {
        // Launch immediately if a full stack is ready or >= 6/9 slots are occupied;
        // otherwise wait briefly after the last insert so trickle inputs (like Orbital Laser Drill)
        // batch into efficient stacks before spending launch FE.
        int nonEmptyCount = 0;
        int largestPartial = -1;
        int largestPartialSize = 0;
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack s = inventory.getStackInSlot(i);
            if (s.isEmpty()) continue;
            nonEmptyCount++;
            if (s.getCount() >= s.getMaxStackSize()) return i;
            if (s.getCount() > largestPartialSize) {
                largestPartialSize = s.getCount();
                largestPartial = i;
            }
        }
        if (largestPartial < 0) return -1;
        if (nonEmptyCount >= 6) return largestPartial;
        long now = level != null ? level.getGameTime() : 0L;
        if (now - lastInventoryChangeTick >= BATCH_IDLE_FLUSH_TICKS) {
            return largestPartial;
        }
        return -1;
    }

    private boolean canAcceptFully(ItemStack stack) {
        ItemStack rem = stack.copy();
        if (level != null) {
            java.util.IdentityHashMap<Object, Boolean> seenHandlers = new java.util.IdentityHashMap<>();
            for (Direction dir : Direction.values()) {
                BlockPos neighborPos = worldPosition.relative(dir);
                var nbe = level.getBlockEntity(neighborPos);
                if (nbe instanceof CargoRailgunBlockEntity || nbe instanceof OrbitalLaserDrillBlockEntity) continue;
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, neighborPos, dir.getOpposite());
                if (handler == null || seenHandlers.put(handler, Boolean.TRUE) != null) continue;
                rem = ItemHandlerHelper.insertItemStacked(handler, rem, true);
                if (rem.isEmpty()) return true;
            }
        }
        rem = ItemHandlerHelper.insertItemStacked(inventory, rem, true);
        return rem.isEmpty();
    }

    private ItemStack insertIntoNeighborsOrSelf(ItemStack stack) {
        ItemStack rem = stack.copy();
        if (level != null) {
            for (Direction dir : Direction.values()) {
                BlockPos neighborPos = worldPosition.relative(dir);
                var nbe = level.getBlockEntity(neighborPos);
                if (nbe instanceof CargoRailgunBlockEntity || nbe instanceof OrbitalLaserDrillBlockEntity) continue;
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, neighborPos, dir.getOpposite());
                if (handler != null) {
                    rem = ItemHandlerHelper.insertItemStacked(handler, rem, false);
                    if (rem.isEmpty()) return ItemStack.EMPTY;
                }
            }
        }
        return ItemHandlerHelper.insertItemStacked(inventory, rem, false);
    }

    private void pushOutputsToNeighbors() {
        if (level == null) return;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack inSlot = inventory.getStackInSlot(slot);
            if (inSlot.isEmpty()) continue;
            for (Direction dir : Direction.values()) {
                BlockPos neighborPos = worldPosition.relative(dir);
                var nbe = level.getBlockEntity(neighborPos);
                if (nbe instanceof CargoRailgunBlockEntity || nbe instanceof OrbitalLaserDrillBlockEntity) continue;
                IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, neighborPos, dir.getOpposite());
                if (handler == null) continue;
                ItemStack extracted = inventory.extractItem(slot, inSlot.getCount(), true);
                if (extracted.isEmpty()) break;
                ItemStack rem = ItemHandlerHelper.insertItemStacked(handler, extracted, false);
                int moved = extracted.getCount() - rem.getCount();
                if (moved > 0) {
                    inventory.extractItem(slot, moved, false);
                    inSlot = inventory.getStackInSlot(slot);
                    if (inSlot.isEmpty()) break;
                }
            }
        }
    }

    private Vec3 getWorldFacingVector(ServerLevel sl, Vec3 worldCenter) {
        Direction facing = getBlockState().hasProperty(CargoRailgunBlock.FACING)
                ? getBlockState().getValue(CargoRailgunBlock.FACING)
                : Direction.UP;
        Vec3 localTip = Vec3.atCenterOf(worldPosition).add(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 worldTip = Sable.HELPER.projectOutOfSubLevel(sl, localTip);
        Vec3 dir = worldTip.subtract(worldCenter);
        return dir.lengthSqr() > 1e-6 ? dir.normalize() : new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
    }

    private void playLaunchEffects(ServerLevel sl) {
        Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(sl, Vec3.atCenterOf(worldPosition));
        Vec3 worldDir = getWorldFacingVector(sl, worldCenter);
        sl.playSound(null, worldCenter.x, worldCenter.y, worldCenter.z, RocketSounds.RAILGUN_FIRE.get(), SoundSource.BLOCKS, 0.85f, 1.0f);
        for (int i = 0; i < 6; i++) {
            Vec3 p = worldCenter.add(worldDir.scale(0.6 + i * 0.45));
            sl.sendParticles(ParticleTypes.FLAME,
                    p.x, p.y, p.z,
                    3, 0.08, 0.08, 0.08, 0.06);
        }
        Vec3 boom = worldCenter.add(worldDir.scale(0.9));
        sl.sendParticles(ParticleTypes.SONIC_BOOM,
                boom.x, boom.y, boom.z,
                1, 0, 0, 0, 0);
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public IItemHandler getItemHandler(@Nullable Direction side) {
        return modeAwareItemHandler;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putInt("Channel", channel);
        tag.putBoolean("SendMode", sendMode);
        tag.putBoolean("ChunkLoader", chunkLoaderEnabled);
        tag.putBoolean("ChunkLoaderActive", chunkLoaderActive);
        tag.putBoolean("ChunkLoaderSable", chunkLoaderSable);
        tag.putInt("Cooldown", cooldown);
        tag.putInt("Queue", cachedChannelQueue);
        tag.putInt("LinkedSenders", linkedSenders);
        tag.putInt("LinkedReceivers", linkedReceivers);
        tag.putInt("Total", totalTransferred);
        if (!clientPacket) {
            tag.put("Inv", inventory.serializeNBT(registries));
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        if (tag.contains("Channel")) channel = OrbitalCargoRegistry.clampChannel(tag.getInt("Channel"));
        if (tag.contains("SendMode")) sendMode = tag.getBoolean("SendMode");
        chunkLoaderEnabled = tag.getBoolean("ChunkLoader");
        chunkLoaderActive = tag.getBoolean("ChunkLoaderActive");
        chunkLoaderSable = tag.getBoolean("ChunkLoaderSable");
        cooldown = tag.getInt("Cooldown");
        cachedChannelQueue = tag.getInt("Queue");
        linkedSenders = tag.getInt("LinkedSenders");
        linkedReceivers = tag.getInt("LinkedReceivers");
        totalTransferred = tag.getInt("Total");
        if (!clientPacket && tag.contains("Inv")) {
            inventory.deserializeNBT(registries, tag.getCompound("Inv"));
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.cargo_railgun").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Mode: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(sendMode ? "SEND (Orbital Launch)" : "RECEIVE (Cargo Catch)")
                        .withStyle(sendMode ? ChatFormatting.GOLD : ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Channel: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("#" + channel + " (" + cachedChannelQueue + "/" + OrbitalCargoRegistry.MAX_QUEUE_PER_CHANNEL + " stacks queued)")
                        .withStyle(ChatFormatting.YELLOW)));
        boolean connected = isChannelConnected();
        boolean paired = hasMatchingPartner();
        tooltip.add(Component.literal("  Link: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(connected
                        ? (paired ? "CONNECTED" : "LINKED") + " (" + linkedSenders + " SEND, " + linkedReceivers + " RECV)"
                        : "NO PARTNER ON CH #" + channel)
                        .withStyle(paired ? ChatFormatting.GREEN : (connected ? ChatFormatting.AQUA : ChatFormatting.RED))));
        if (chunkLoaderEnabled) {
            tooltip.add(Component.literal("  Chunk Loader: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(chunkLoaderActive
                            ? (chunkLoaderSable ? "ACTIVE (Sable Vessel)" : "ACTIVE (Chunk)")
                            : "LOW POWER / DISABLED")
                            .withStyle(chunkLoaderActive ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        }
        if (sendMode) {
            tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE")
                            .withStyle(ChatFormatting.GREEN)));
        }
        tooltip.add(Component.literal("  Right-click to open control panel")
                .withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
