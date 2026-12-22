package dev.devce.rocketnautics.content.sputnik.network;

import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SputnikSaveResultPayload(BlockPos pos, int sputnikId, boolean success, String message) implements CustomPacketPayload {
    public static final Type<SputnikSaveResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "sputnik_save_result"));

    public static final StreamCodec<FriendlyByteBuf, SputnikSaveResultPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC,
            SputnikSaveResultPayload::pos,
            ByteBufCodecs.VAR_INT,
            SputnikSaveResultPayload::sputnikId,
            ByteBufCodecs.BOOL,
            SputnikSaveResultPayload::success,
            ByteBufCodecs.stringUtf8(256),
            SputnikSaveResultPayload::message,
            SputnikSaveResultPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
