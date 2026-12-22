package dev.devce.rocketnautics.network;

import dev.devce.rocketnautics.RocketNautics;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Unified C2S control packet for orbital machine GUIs
 * (Cargo Railgun, Orbital Laser Drill, Microwave Transmitter/Receiver, Area Gravity Controller).
 */
public record OrbitalMachineActionPayload(BlockPos pos, int action, int value) implements CustomPacketPayload {

    public static final int ACTION_SET_CHANNEL = 1;
    public static final int ACTION_TOGGLE_MODE = 2;
    public static final int ACTION_TOGGLE_ENABLED = 3;
    public static final int ACTION_TOGGLE_CHUNK_LOADER = 4;
    public static final int ACTION_LAUNCH_NOW = 5;
    public static final int ACTION_SET_GRAVITY_CENTI = 6;
    public static final int ACTION_SET_RADIUS = 7;

    public static final CustomPacketPayload.Type<OrbitalMachineActionPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(RocketNautics.MODID, "orbital_machine_action"));

    public static final StreamCodec<ByteBuf, OrbitalMachineActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OrbitalMachineActionPayload::pos,
            ByteBufCodecs.VAR_INT, OrbitalMachineActionPayload::action,
            ByteBufCodecs.VAR_INT, OrbitalMachineActionPayload::value,
            OrbitalMachineActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
