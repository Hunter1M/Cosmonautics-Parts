package dev.devce.rocketnautics.content.blocks.railgun;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * Cross-dimension orbital cargo buffer stored in Overworld SavedData.
 * Orbital Cargo Railguns in SEND mode launch item stacks into channels 1..16,
 * and Cargo Railguns in RECEIVE mode deliver them across dimensions safely
 * even if the receiving chunk is temporarily unloaded.
 */
public class OrbitalCargoRegistry extends SavedData {

    private static final String DATA_NAME = "rocketnautics_orbital_cargo";
    public static final int MIN_CHANNEL = 1;
    public static final int MAX_CHANNEL = 16;
    public static final int MAX_QUEUE_PER_CHANNEL = 27;
    public static final long ENDPOINT_TTL_TICKS = 100L;

    public record ChannelLinkStatus(int senders, int receivers) {
        public int totalDevices() {
            return senders + receivers;
        }

        public boolean isConnected() {
            return totalDevices() >= 2;
        }

        public boolean hasPartner(boolean isSender) {
            return isSender ? receivers > 0 : senders > 0;
        }
    }

    private record EndpointKey(ResourceLocation dimension, BlockPos pos) {}
    private record EndpointEntry(int channel, boolean sendMode, long lastSeenTick) {}

    private static final Map<EndpointKey, EndpointEntry> ACTIVE_ENDPOINTS = new ConcurrentHashMap<>();

    private final Map<Integer, Deque<ItemStack>> queues = new HashMap<>();

    public static void recordHeartbeat(ServerLevel level, BlockPos pos, int channel, boolean sendMode, long gameTime) {
        if (level == null || pos == null) return;
        ACTIVE_ENDPOINTS.put(
                new EndpointKey(level.dimension().location(), pos.immutable()),
                new EndpointEntry(clampChannel(channel), sendMode, gameTime)
        );
    }

    public static void unregisterEndpoint(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        ACTIVE_ENDPOINTS.remove(new EndpointKey(level.dimension().location(), pos.immutable()));
    }

    public static ChannelLinkStatus getChannelStatus(int channel, long gameTime) {
        int ch = clampChannel(channel);
        int senders = 0;
        int receivers = 0;
        var it = ACTIVE_ENDPOINTS.entrySet().iterator();
        while (it.hasNext()) {
            EndpointEntry e = it.next().getValue();
            if (gameTime - e.lastSeenTick() > ENDPOINT_TTL_TICKS) {
                it.remove();
                continue;
            }
            if (e.channel() == ch) {
                if (e.sendMode()) senders++;
                else receivers++;
            }
        }
        return new ChannelLinkStatus(senders, receivers);
    }

    public static void clearEndpoints() {
        ACTIVE_ENDPOINTS.clear();
    }

    public static OrbitalCargoRegistry get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(OrbitalCargoRegistry::new, OrbitalCargoRegistry::load),
                DATA_NAME
        );
    }

    public static int clampChannel(int ch) {
        return Math.clamp(ch, MIN_CHANNEL, MAX_CHANNEL);
    }

    public boolean enqueue(int channel, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        int ch = clampChannel(channel);
        Deque<ItemStack> q = queues.computeIfAbsent(ch, k -> new ArrayDeque<>());
        if (q.size() >= MAX_QUEUE_PER_CHANNEL) return false;
        q.addLast(stack.copy());
        setDirty();
        return true;
    }

    public ItemStack peek(int channel) {
        Deque<ItemStack> q = queues.get(clampChannel(channel));
        if (q == null || q.isEmpty()) return ItemStack.EMPTY;
        return q.peekFirst();
    }

    public ItemStack poll(int channel) {
        Deque<ItemStack> q = queues.get(clampChannel(channel));
        if (q == null || q.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = q.pollFirst();
        if (q.isEmpty()) {
            queues.remove(clampChannel(channel));
        }
        setDirty();
        return out != null ? out : ItemStack.EMPTY;
    }

    public int getQueuedCount(int channel) {
        Deque<ItemStack> q = queues.get(clampChannel(channel));
        return q == null ? 0 : q.size();
    }

    public boolean hasSpace(int channel) {
        return getQueuedCount(channel) < MAX_QUEUE_PER_CHANNEL;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag channelsList = new ListTag();
        for (Map.Entry<Integer, Deque<ItemStack>> entry : queues.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            CompoundTag chTag = new CompoundTag();
            chTag.putInt("Ch", entry.getKey());
            ListTag itemsTag = new ListTag();
            for (ItemStack stack : entry.getValue()) {
                if (!stack.isEmpty()) {
                    Tag encoded = stack.saveOptional(registries);
                    if (encoded instanceof CompoundTag ct) {
                        itemsTag.add(ct);
                    }
                }
            }
            chTag.put("Items", itemsTag);
            channelsList.add(chTag);
        }
        tag.put("Channels", channelsList);
        return tag;
    }

    public static OrbitalCargoRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        OrbitalCargoRegistry reg = new OrbitalCargoRegistry();
        ListTag channelsList = tag.getList("Channels", Tag.TAG_COMPOUND);
        for (int i = 0; i < channelsList.size(); i++) {
            CompoundTag chTag = channelsList.getCompound(i);
            int rawCh = chTag.getInt("Ch");
            if (rawCh < MIN_CHANNEL || rawCh > MAX_CHANNEL) {
                dev.devce.rocketnautics.RocketNautics.LOGGER.warn(
                        "Skipping out-of-range orbital cargo channel {} while loading SavedData", rawCh);
                continue;
            }
            ListTag itemsTag = chTag.getList("Items", Tag.TAG_COMPOUND);
            Deque<ItemStack> q = reg.queues.computeIfAbsent(rawCh, k -> new ArrayDeque<>());
            for (int j = 0; j < itemsTag.size() && q.size() < MAX_QUEUE_PER_CHANNEL; j++) {
                ItemStack stack = ItemStack.parseOptional(registries, itemsTag.getCompound(j));
                if (!stack.isEmpty()) {
                    q.addLast(stack);
                }
            }
            if (q.isEmpty()) {
                reg.queues.remove(rawCh);
            }
        }
        return reg;
    }
}
