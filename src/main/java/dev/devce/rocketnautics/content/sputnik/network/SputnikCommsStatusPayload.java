package dev.devce.rocketnautics.content.sputnik.network;

import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record SputnikCommsStatusPayload(int sputnikId, List<ChannelEntry> channels) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 128;

    public record ChannelEntry(int channel, int senderSputnikId, double data) {}

    public static final Type<SputnikCommsStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "sputnik_comms_status"));

    public static final StreamCodec<FriendlyByteBuf, SputnikCommsStatusPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.sputnikId());
                int count = Math.min(payload.channels().size(), MAX_ENTRIES);
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    ChannelEntry e = payload.channels().get(i);
                    buf.writeVarInt(e.channel());
                    buf.writeVarInt(e.senderSputnikId());
                    buf.writeDouble(Double.isFinite(e.data()) ? e.data() : 0.0);
                }
            },
            buf -> {
                int spId = buf.readVarInt();
                int count = Math.clamp(buf.readVarInt(), 0, MAX_ENTRIES);
                List<ChannelEntry> list = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int ch = buf.readVarInt();
                    int sender = buf.readVarInt();
                    double data = buf.readDouble();
                    list.add(new ChannelEntry(ch, sender, Double.isFinite(data) ? data : 0.0));
                }
                return new SputnikCommsStatusPayload(spId, list);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
