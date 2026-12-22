package dev.devce.rocketnautics.compat.transit;

import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record AscentPayload(ResourceLocation dimension, boolean visible, double altitude, double startY, double triggerY, double slowdownY, double ascentSpeed)
   implements CustomPacketPayload {
   public static final Type<AscentPayload> TYPE = new Type(ResourceLocation.parse("rocketnautics:ascent"));
   public static final StreamCodec<RegistryFriendlyByteBuf, AscentPayload> CODEC = new StreamCodec<RegistryFriendlyByteBuf, AscentPayload>() {
      public AscentPayload decode(RegistryFriendlyByteBuf b) {
         return new AscentPayload(b.readResourceLocation(), b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble());
      }

      public void encode(RegistryFriendlyByteBuf b, AscentPayload p) {
         b.writeResourceLocation(p.dimension);
         b.writeBoolean(p.visible);
         b.writeDouble(p.altitude);
         b.writeDouble(p.startY);
         b.writeDouble(p.triggerY);
         b.writeDouble(p.slowdownY);
         b.writeDouble(p.ascentSpeed);
      }
   };
   private static Consumer<AscentPayload> receiver = ignored -> {
   };

   public static void setReceiver(Consumer<AscentPayload> handler) {
      receiver = handler;
   }

   static void register(RegisterPayloadHandlersEvent event) {
      event.registrar("1").optional().playToClient(TYPE, CODEC, (payload, context) -> receiver.accept(payload));
   }

   public Type<AscentPayload> type() {
      return TYPE;
   }

   public boolean valid() {
      return this.visible
         && this.dimension != null
         && Double.isFinite(this.altitude)
         && Double.isFinite(this.startY)
         && Double.isFinite(this.triggerY)
         && Double.isFinite(this.slowdownY)
         && Double.isFinite(this.ascentSpeed)
         && this.ascentSpeed >= 0.0
         && this.triggerY > this.startY
         && this.altitude > this.startY;
   }

   public double progress() {
      return this.valid() ? Math.clamp((this.altitude - this.startY) / (this.triggerY - this.startY), 0.0, 1.0) : 0.0;
   }
}
