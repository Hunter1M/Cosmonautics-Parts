package dev.devce.rocketnautics.compat.transit;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class NavigationPackets {
   public static final UUID NONE = new UUID(0L, 0L);
   private static Consumer<NavigationPackets.View> viewReceiver = p -> {
   };
   private static Consumer<NavigationPackets.Result> resultReceiver = p -> {
   };
   private static Consumer<NavigationPackets.Seamless> seamlessReceiver = p -> {
   };

   public static void client(Consumer<NavigationPackets.View> view, Consumer<NavigationPackets.Result> result) {
      viewReceiver = view;
      resultReceiver = result;
   }

   public static void clientSeamless(Consumer<NavigationPackets.Seamless> seamless) {
      seamlessReceiver = seamless;
   }

   static void register(RegisterPayloadHandlersEvent event, NavigationService service) {
      PayloadRegistrar r = event.registrar("navigation-1").optional();
      r.playToClient(NavigationPackets.View.TYPE, NavigationPackets.View.CODEC, (p, c) -> viewReceiver.accept(p));
      r.playToClient(NavigationPackets.Result.TYPE, NavigationPackets.Result.CODEC, (p, c) -> resultReceiver.accept(p));
      r.playToClient(NavigationPackets.Seamless.TYPE, NavigationPackets.Seamless.CODEC, (p, c) -> seamlessReceiver.accept(p));
      r.playToServer(NavigationPackets.Select.TYPE, NavigationPackets.Select.CODEC, (p, c) -> {
         if (c.player() instanceof ServerPlayer player) {
            service.select(player, p);
         }
      });
      r.playToServer(NavigationPackets.Activity.TYPE, NavigationPackets.Activity.CODEC, (p, c) -> {
         if (c.player() instanceof ServerPlayer player) {
            service.activity(player, p);
         }
      });
   }

   private NavigationPackets() {
   }

   public static record Seamless(int durationTicks) implements CustomPacketPayload {
      public static final Type<NavigationPackets.Seamless> TYPE = new Type(ResourceLocation.parse("rocketnautics:seamless_transition"));
      public static final StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Seamless> CODEC = new StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Seamless>() {
         public NavigationPackets.Seamless decode(RegistryFriendlyByteBuf b) {
            return new NavigationPackets.Seamless(b.readVarInt());
         }

         public void encode(RegistryFriendlyByteBuf b, NavigationPackets.Seamless p) {
            b.writeVarInt(p.durationTicks);
         }
      };

      public Type<NavigationPackets.Seamless> type() {
         return TYPE;
      }
   }

   public static record Activity(UUID token, boolean open) implements CustomPacketPayload {
      public static final Type<NavigationPackets.Activity> TYPE = new Type(ResourceLocation.parse("rocketnautics:navigation_activity"));
      public static final StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Activity> CODEC = new StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Activity>() {
         public NavigationPackets.Activity decode(RegistryFriendlyByteBuf b) {
            return new NavigationPackets.Activity(b.readUUID(), b.readBoolean());
         }

         public void encode(RegistryFriendlyByteBuf b, NavigationPackets.Activity p) {
            b.writeUUID(p.token);
            b.writeBoolean(p.open);
         }
      };

      public Type<NavigationPackets.Activity> type() {
         return TYPE;
      }
   }

   public static record Result(boolean success, String message) implements CustomPacketPayload {
      public static final Type<NavigationPackets.Result> TYPE = new Type(ResourceLocation.parse("rocketnautics:navigation_result"));
      public static final StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Result> CODEC = new StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Result>() {
         public NavigationPackets.Result decode(RegistryFriendlyByteBuf b) {
            return new NavigationPackets.Result(b.readBoolean(), b.readUtf(200));
         }

         public void encode(RegistryFriendlyByteBuf b, NavigationPackets.Result p) {
            b.writeBoolean(p.success);
            b.writeUtf(p.message, 200);
         }
      };

      public Type<NavigationPackets.Result> type() {
         return TYPE;
      }
   }

   public static record Select(UUID token, ResourceLocation destination, boolean request) implements CustomPacketPayload {
      public static final Type<NavigationPackets.Select> TYPE = new Type(ResourceLocation.parse("rocketnautics:navigation_select"));
      public static final StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Select> CODEC = new StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.Select>() {
         public NavigationPackets.Select decode(RegistryFriendlyByteBuf b) {
            return new NavigationPackets.Select(b.readUUID(), b.readResourceLocation(), b.readBoolean());
         }

         public void encode(RegistryFriendlyByteBuf b, NavigationPackets.Select p) {
            b.writeUUID(p.token);
            b.writeResourceLocation(p.destination);
            b.writeBoolean(p.request);
         }
      };

      public Type<NavigationPackets.Select> type() {
         return TYPE;
      }
   }

   public static record View(
      UUID token, ResourceLocation source, double altitude, double threshold, boolean enabled, boolean ready, boolean open, List<ResourceLocation> targets
   ) implements CustomPacketPayload {
      public static final Type<NavigationPackets.View> TYPE = new Type(ResourceLocation.parse("rocketnautics:navigation_view"));
      public static final StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.View> CODEC = new StreamCodec<RegistryFriendlyByteBuf, NavigationPackets.View>() {
         public NavigationPackets.View decode(RegistryFriendlyByteBuf b) {
            UUID token = b.readUUID();
            ResourceLocation source = b.readResourceLocation();
            double altitude = b.readDouble();
            double threshold = b.readDouble();
            boolean enabled = b.readBoolean();
            boolean ready = b.readBoolean();
            boolean open = b.readBoolean();
            int size = b.readVarInt();
            if (size >= 0 && size <= 12) {
               ArrayList<ResourceLocation> targets = new ArrayList<>(size);

               for (int i = 0; i < size; i++) {
                  targets.add(b.readResourceLocation());
               }

               return new NavigationPackets.View(token, source, altitude, threshold, enabled, ready, open, targets);
            } else {
               throw new IllegalArgumentException("Invalid navigation target count");
            }
         }

         public void encode(RegistryFriendlyByteBuf b, NavigationPackets.View p) {
            b.writeUUID(p.token);
            b.writeResourceLocation(p.source);
            b.writeDouble(p.altitude);
            b.writeDouble(p.threshold);
            b.writeBoolean(p.enabled);
            b.writeBoolean(p.ready);
            b.writeBoolean(p.open);
            b.writeVarInt(p.targets.size());
            p.targets.forEach(b::writeResourceLocation);
         }
      };

      public View(
         UUID token, ResourceLocation source, double altitude, double threshold, boolean enabled, boolean ready, boolean open, List<ResourceLocation> targets
      ) {
         targets = List.copyOf(targets);
         this.token = token;
         this.source = source;
         this.altitude = altitude;
         this.threshold = threshold;
         this.enabled = enabled;
         this.ready = ready;
         this.open = open;
         this.targets = targets;
      }

      public Type<NavigationPackets.View> type() {
         return TYPE;
      }
   }
}
