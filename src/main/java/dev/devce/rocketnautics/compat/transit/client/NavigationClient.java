package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.NavigationPackets;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class NavigationClient {
   private static final KeyMapping OPEN = new KeyMapping("key.rocketnautics.navigation", GLFW.GLFW_KEY_N, "key.categories.rocketnautics");
   private static NavigationPackets.View state;
   private static long received;
   private static boolean pending;

   public static void initialize(IEventBus bus) {
      bus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN));
      NavigationPackets.client(NavigationClient::receive, NavigationClient::result);
      NeoForge.EVENT_BUS.addListener(NavigationClient::tick);
      NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
         state = null;
         pending = false;
         received = 0L;
      });
   }

   public static boolean enabled() {
      Minecraft mc = Minecraft.getInstance();
      return state != null
         && state.enabled()
         && mc.level != null
         && mc.level.dimension().location().equals(state.source())
         && Util.getMillis() - received < 3000L;
   }

   public static boolean hasActiveSession() {
      return enabled() && state.ready() && !NavigationPackets.NONE.equals(state.token());
   }

   public static NavigationPackets.View currentView() {
      return enabled() ? state : null;
   }

   static void activity(NavigationPackets.View view, boolean open) {
      ClientPacketListener connection = Minecraft.getInstance().getConnection();
      if (connection != null && connection.getConnection().isConnected() && connection.hasChannel(NavigationPackets.Activity.TYPE)) {
         PacketDistributor.sendToServer(new NavigationPackets.Activity(view.token(), open));
      }
   }

   private static void receive(NavigationPackets.View view) {
      state = view;
      received = Util.getMillis();
      boolean validSession = view.ready() && view.enabled() && !NavigationPackets.NONE.equals(view.token());
      if (view.open() && validSession) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.screen instanceof NavigationScreen) {
            pending = false;
            mc.setScreen(new NavigationScreen(view));
         } else {
            pending = true;
         }
      }

      if (!validSession && Minecraft.getInstance().screen instanceof NavigationScreen s) {
         s.onClose();
      }
   }

   private static void result(NavigationPackets.Result result) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.screen instanceof NavigationScreen s) {
         if (result.success()) {
            s.onClose();
         } else {
            s.failure(result.message());
         }
      } else if (!result.success()) {
         mc.getSoundManager().play(SimpleSoundInstance.forUI(RocketSounds.CANNOT_DO_THAT.get(), 1.0F, 0.85F));
      }

      if (result.success()) {
         pending = false;
         state = null;
         received = 0L;
      }

      if (mc.player != null) {
         mc.player.displayClientMessage(Component.literal(result.message()), true);
      }
   }

   private static void tick(Post e) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null && mc.level != null) {
         while (OPEN.consumeClick()) {
            if (mc.screen == null && mc.getConnection() != null && mc.getConnection().hasChannel(NavigationPackets.Select.TYPE)) {
               PacketDistributor.sendToServer(
                  new NavigationPackets.Select(NavigationPackets.NONE, ResourceLocation.withDefaultNamespace("overworld"), true)
               );
            }
         }

         if (mc.screen instanceof NavigationScreen s && !hasActiveSession()) {
            s.onClose();
         }

         if (pending && mc.screen == null && mc.getOverlay() == null) {
            pending = false;
            if (hasActiveSession()) {
               mc.setScreen(new NavigationScreen(state));
            } else if (mc.getConnection() != null && mc.getConnection().hasChannel(NavigationPackets.Select.TYPE)) {
               // View expired while another screen was open — request a fresh session automatically
               PacketDistributor.sendToServer(
                  new NavigationPackets.Select(NavigationPackets.NONE, ResourceLocation.withDefaultNamespace("overworld"), true)
               );
            }
         }
      }
   }

   private NavigationClient() {
   }
}
