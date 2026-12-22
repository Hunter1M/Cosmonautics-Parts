package dev.devce.rocketnautics.content.blocks.microwave;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * Cross-dimension orbital microwave power buffer stored on the Overworld SavedData.
 * Orbital Microwave Transmitters beam solar FE into channels 1..16, and planetary
 * Microwave Receivers draw FE from the matching channel.
 */
public class OrbitalPowerRegistry extends SavedData {

    private static final String DATA_NAME = "rocketnautics_orbital_power";
    public static final long MAX_CHANNEL_BUFFER = 1_000_000L;
    public static final int MIN_CHANNEL = 1;
    public static final int MAX_CHANNEL = 16;
    public static final long ENDPOINT_TTL_TICKS = 100L;

    public record ChannelLinkStatus(int transmitters, int receivers) {
        public int totalDevices() {
            return transmitters + receivers;
        }

        public boolean isConnected() {
            return totalDevices() >= 2;
        }

        public boolean hasPartner(boolean isTransmitter) {
            return isTransmitter ? receivers > 0 : transmitters > 0;
        }
    }

    private record EndpointKey(ResourceLocation dimension, BlockPos pos) {}
    private record EndpointEntry(int channel, boolean isTransmitter, long lastSeenTick) {}

    private static final Map<EndpointKey, EndpointEntry> ACTIVE_ENDPOINTS = new ConcurrentHashMap<>();

    private final Map<Integer, Long> channelEnergy = new HashMap<>();

    public static void recordHeartbeat(ServerLevel level, BlockPos pos, int channel, boolean isTransmitter, long gameTime) {
        if (level == null || pos == null) return;
        ACTIVE_ENDPOINTS.put(
                new EndpointKey(level.dimension().location(), pos.immutable()),
                new EndpointEntry(clampChannel(channel), isTransmitter, gameTime)
        );
    }

    public static void unregisterEndpoint(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        ACTIVE_ENDPOINTS.remove(new EndpointKey(level.dimension().location(), pos.immutable()));
    }

    public static ChannelLinkStatus getChannelStatus(int channel, long gameTime) {
        int ch = clampChannel(channel);
        int tx = 0;
        int rx = 0;
        var it = ACTIVE_ENDPOINTS.entrySet().iterator();
        while (it.hasNext()) {
            EndpointEntry e = it.next().getValue();
            if (gameTime - e.lastSeenTick() > ENDPOINT_TTL_TICKS) {
                it.remove();
                continue;
            }
            if (e.channel() == ch) {
                if (e.isTransmitter()) tx++;
                else rx++;
            }
        }
        return new ChannelLinkStatus(tx, rx);
    }

    public static void clearEndpoints() {
        ACTIVE_ENDPOINTS.clear();
    }

    public static OrbitalPowerRegistry get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(
                new Factory<>(OrbitalPowerRegistry::new, OrbitalPowerRegistry::load),
                DATA_NAME
        );
    }

    public static int clampChannel(int ch) {
        return Math.clamp(ch, MIN_CHANNEL, MAX_CHANNEL);
    }

    public long deposit(int channel, long amount) {
        if (amount <= 0) return 0;
        int ch = clampChannel(channel);
        long cur = channelEnergy.getOrDefault(ch, 0L);
        long space = Math.max(0L, MAX_CHANNEL_BUFFER - cur);
        long accepted = Math.min(amount, space);
        if (accepted > 0) {
            channelEnergy.put(ch, cur + accepted);
            setDirty();
        }
        return accepted;
    }

    public long withdraw(int channel, long amount) {
        if (amount <= 0) return 0;
        int ch = clampChannel(channel);
        long cur = channelEnergy.getOrDefault(ch, 0L);
        long taken = Math.min(amount, cur);
        if (taken > 0) {
            channelEnergy.put(ch, cur - taken);
            setDirty();
        }
        return taken;
    }

    public long getStored(int channel) {
        return channelEnergy.getOrDefault(clampChannel(channel), 0L);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<Integer, Long> e : channelEnergy.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putInt("Ch", e.getKey());
            item.putLong("Fe", e.getValue());
            list.add(item);
        }
        tag.put("Channels", list);
        return tag;
    }

    public static OrbitalPowerRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        OrbitalPowerRegistry reg = new OrbitalPowerRegistry();
        ListTag list = tag.getList("Channels", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            int rawCh = item.getInt("Ch");
            if (rawCh < MIN_CHANNEL || rawCh > MAX_CHANNEL) {
                dev.devce.rocketnautics.RocketNautics.LOGGER.warn(
                        "Skipping out-of-range orbital power channel {} while loading SavedData", rawCh);
                continue;
            }
            long fe = Math.max(0L, Math.min(MAX_CHANNEL_BUFFER, item.getLong("Fe")));
            reg.channelEnergy.merge(rawCh, fe, (a, b) -> Math.min(MAX_CHANNEL_BUFFER, a + b));
        }
        return reg;
    }
}
