package dev.devce.rocketnautics.content.sputnik.comms;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages inter-satellite wireless communication channels across active Sputnik satellites.
 */
public final class SputnikCommsManager {

    private static final int MAX_CHANNELS = 1024;
    private static final long HEARTBEAT_TTL_TICKS = 2L;
    private static final long PRUNE_TTL_TICKS = HEARTBEAT_TTL_TICKS;
    private static final String DEFAULT_DIM = "minecraft:overworld";
    private static int sendCounter = 0;

    public record ChannelKey(String dimension, int channel) {}

    public static class CommsPacket {
        public final int senderSputnikId;
        public final int channel;
        public final double data;
        public final long gameTime;

        public CommsPacket(int senderSputnikId, int channel, double data, long gameTime) {
            this.senderSputnikId = senderSputnikId;
            this.channel = channel;
            this.data = data;
            this.gameTime = gameTime;
        }
    }

    // (dimension, channel) -> (senderSputnikId -> latest CommsPacket)
    private static final Map<ChannelKey, Map<Integer, CommsPacket>> CHANNEL_PACKETS = new ConcurrentHashMap<>();

    private SputnikCommsManager() {}

    public static void send(int senderSputnikId, int channel, double data, long gameTime) {
        send(DEFAULT_DIM, senderSputnikId, channel, data, gameTime);
    }

    /**
     * Broadcasts a packet on a given dimension-scoped channel from a specific satellite.
     */
    public static void send(String dimension, int senderSputnikId, int channel, double data, long gameTime) {
        if (senderSputnikId <= 0 || channel <= 0 || !Double.isFinite(data)) return;
        String dim = dimension != null ? dimension : DEFAULT_DIM;
        ChannelKey key = new ChannelKey(dim, channel);
        if ((++sendCounter & 0x3F) == 0 || (!CHANNEL_PACKETS.containsKey(key) && CHANNEL_PACKETS.size() >= MAX_CHANNELS)) {
            pruneExpired(gameTime);
            if (!CHANNEL_PACKETS.containsKey(key) && CHANNEL_PACKETS.size() >= MAX_CHANNELS) {
                return;
            }
        }
        CHANNEL_PACKETS.computeIfAbsent(key, k -> new ConcurrentHashMap<>())
                .put(senderSputnikId, new CommsPacket(senderSputnikId, channel, data, gameTime));
    }

    public static CommsPacket receive(int mySputnikId, int channel, long currentGameTime) {
        return receive(DEFAULT_DIM, mySputnikId, channel, currentGameTime);
    }

    /**
     * Receives the latest packet on a channel from another satellite (filtering out caller's own packets).
     * Requires heartbeat (packet must be within {@link #HEARTBEAT_TTL_TICKS} ticks).
     */
    public static CommsPacket receive(String dimension, int mySputnikId, int channel, long currentGameTime) {
        if (channel <= 0) return null;
        String dim = dimension != null ? dimension : DEFAULT_DIM;
        ChannelKey key = new ChannelKey(dim, channel);
        Map<Integer, CommsPacket> senders = CHANNEL_PACKETS.get(key);
        if (senders == null || senders.isEmpty()) return null;

        CommsPacket best = null;
        for (Map.Entry<Integer, CommsPacket> entry : senders.entrySet()) {
            CommsPacket packet = entry.getValue();
            if (currentGameTime > 0 && packet.gameTime > 0 && (currentGameTime - packet.gameTime) > HEARTBEAT_TTL_TICKS) {
                senders.remove(entry.getKey(), packet);
                continue;
            }
            if (mySputnikId > 0 && packet.senderSputnikId == mySputnikId) {
                continue;
            }
            if (best == null || packet.gameTime >= best.gameTime) {
                best = packet;
            }
        }

        if (senders.isEmpty()) {
            CHANNEL_PACKETS.remove(key, senders);
        }
        return best;
    }

    public static CommsPacket peek(String dimension, int channel, long currentGameTime) {
        if (channel <= 0) return null;
        Map<Integer, CommsPacket> senders = CHANNEL_PACKETS.get(new ChannelKey(dimension != null ? dimension : DEFAULT_DIM, channel));
        if (senders == null || senders.isEmpty()) return null;
        CommsPacket best = null;
        for (CommsPacket p : senders.values()) {
            if (currentGameTime > 0 && p.gameTime > 0 && (currentGameTime - p.gameTime) > HEARTBEAT_TTL_TICKS) {
                continue;
            }
            if (best == null || p.gameTime >= best.gameTime) {
                best = p;
            }
        }
        return best;
    }

    public static void pruneExpired(long currentGameTime) {
        if (currentGameTime <= 0) return;
        CHANNEL_PACKETS.entrySet().removeIf(entry -> {
            Map<Integer, CommsPacket> senders = entry.getValue();
            senders.values().removeIf(p -> p.gameTime > 0 && (currentGameTime - p.gameTime) > PRUNE_TTL_TICKS);
            return senders.isEmpty();
        });
    }

    /**
     * Returns a bounded snapshot of active (non-expired) channel packets in the given dimension.
     * Used to sync comms status to clients editing a Sputnik without exposing the server map to the render thread.
     */
    public static java.util.List<CommsPacket> snapshotDimension(String dimension, long currentGameTime, int maxEntries) {
        String dim = dimension != null ? dimension : DEFAULT_DIM;
        int cap = Math.max(0, maxEntries);
        java.util.List<CommsPacket> result = new java.util.ArrayList<>();
        if (cap == 0) return result;
        for (Map.Entry<ChannelKey, Map<Integer, CommsPacket>> entry : CHANNEL_PACKETS.entrySet()) {
            if (!dim.equals(entry.getKey().dimension())) continue;
            CommsPacket best = null;
            for (CommsPacket p : entry.getValue().values()) {
                if (currentGameTime > 0 && p.gameTime > 0 && (currentGameTime - p.gameTime) > HEARTBEAT_TTL_TICKS) {
                    continue;
                }
                if (best == null || p.gameTime >= best.gameTime) {
                    best = p;
                }
            }
            if (best != null) {
                result.add(best);
                if (result.size() >= cap) break;
            }
        }
        return result;
    }

    /**
     * Clears all packets transmitted by a satellite when it is destroyed or removed.
     */
    public static void onSputnikRemoved(int sputnikId) {
        if (sputnikId <= 0) return;
        CHANNEL_PACKETS.entrySet().removeIf(entry -> {
            Map<Integer, CommsPacket> senders = entry.getValue();
            senders.remove(sputnikId);
            return senders.isEmpty();
        });
    }

    public static void clear() {
        CHANNEL_PACKETS.clear();
    }
}
