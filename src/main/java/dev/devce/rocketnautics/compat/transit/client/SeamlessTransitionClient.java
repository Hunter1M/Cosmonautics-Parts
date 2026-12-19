package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.NavigationPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class SeamlessTransitionClient {
   private static final int MAX_FADE_TICKS = 16;
   private static int suppressTicks = 0;
   private static int fadeTicks = 0;
   private static int savedRenderDistance = -1;

   public static void initialize(IEventBus modBus) {
      NavigationPackets.clientSeamless(SeamlessTransitionClient::onSeamlessPacket);
      modBus.addListener(SeamlessTransitionClient::registerOverlay);
      NeoForge.EVENT_BUS.addListener(SeamlessTransitionClient::onClientTick);
      NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> reset());
   }

   public static boolean shouldSuppressLoadingScreen() {
      return suppressTicks > 0;
   }

   private static void onSeamlessPacket(NavigationPackets.Seamless packet) {
      int duration = Math.clamp(packet.durationTicks(), 10, 80);
      suppressTicks = Math.max(suppressTicks, duration);
      fadeTicks = MAX_FADE_TICKS;

      Minecraft mc = Minecraft.getInstance();
      int currentDist = mc.options.renderDistance().get();
      if (savedRenderDistance < 0 && currentDist > 2) {
         savedRenderDistance = currentDist;
         mc.options.renderDistance().set(2);
      }
   }

   private static void onClientTick(ClientTickEvent.Post event) {
      if (fadeTicks > 0) {
         fadeTicks--;
      }

      if (suppressTicks > 0) {
         suppressTicks--;
         if (suppressTicks == 0) {
            restoreRenderDistance();
         }
      }
   }

   private static void registerOverlay(RegisterGuiLayersEvent event) {
      event.registerAboveAll(ResourceLocation.parse("rocketnautics:seamless_fade"), (graphics, delta) -> renderFade(graphics));
   }

   private static void renderFade(GuiGraphics g) {
      if (fadeTicks <= 0) {
         return;
      }

      float t = (float) fadeTicks / (float) MAX_FADE_TICKS;
      float eased = t * t * (3.0f - 2.0f * t);
      int alpha = Math.clamp(Math.round(eased * 235.0f), 0, 255);
      if (alpha > 0) {
         int color = (alpha << 24) | 0x02050C;
         g.fill(0, 0, g.guiWidth(), g.guiHeight(), color);
      }
   }

   private static void restoreRenderDistance() {
      if (savedRenderDistance >= 2) {
         Minecraft.getInstance().options.renderDistance().set(savedRenderDistance);
         savedRenderDistance = -1;
      }
   }

   private static void reset() {
      suppressTicks = 0;
      fadeTicks = 0;
      restoreRenderDistance();
   }

   private SeamlessTransitionClient() {
   }
}
