package dev.devce.rocketnautics.content.sputnik.network;

import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SputnikCommsRequestPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<SputnikCommsRequestPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "sputnik_comms_request"));

    public static final StreamCodec<FriendlyByteBuf, SputnikCommsRequestPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            SputnikCommsRequestPayload::pos,
            SputnikCommsRequestPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
