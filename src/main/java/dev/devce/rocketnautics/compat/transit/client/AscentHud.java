package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.AscentPayload;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig.Type;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class AscentHud {
   private static final ModConfigSpec SPEC;
   private static final BooleanValue ENABLED;
   private static final IntValue X_OFFSET;
   private static final IntValue Y_OFFSET;
   private static AscentPayload state;
   private static long receivedAt;

   public static void initialize(IEventBus modBus, ModContainer container) {
      container.registerConfig(Type.CLIENT, SPEC, "cosmonautics-transit-client.toml");
      AscentPayload.setReceiver(p -> {
         state = p;
         receivedAt = Util.getMillis();
         FlightAtmosphere.receive(p);
      });
      FlightAtmosphere.initialize(modBus, container);
      NavigationClient.initialize(modBus);
      NavigationSprites.initialize(modBus);
      SeamlessTransitionClient.initialize(modBus);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, AscentHud::limitMovement);
      modBus.addListener(AscentHud::register);
      NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
         state = null;
         receivedAt = 0L;
         FlightAtmosphere.reset();
      });
   }

   private static void register(RegisterGuiLayersEvent event) {
      event.registerAboveAll(ResourceLocation.parse("rocketnautics:ascent_meter"), (graphics, delta) -> render(graphics));
   }

   private static void render(GuiGraphics g) {
      Minecraft mc = Minecraft.getInstance();
      AscentPayload p = state;
      if (ENABLED.get()
         && !mc.options.hideGui
         && mc.screen == null
         && mc.player != null
         && !mc.player.isSpectator()
         && mc.level != null
         && p != null
         && p.valid()
         && Util.getMillis() - receivedAt <= 2500L
         && mc.level.dimension().location().equals(p.dimension())) {
         int height = g.guiHeight();
         int width = g.guiWidth();
         if (height >= 160 && width >= 130) {
            int length = Math.max(32, Math.min(112, height / 2 - 65));
            int x = Math.clamp((long)(8 + X_OFFSET.get()), 2, width - 110);
            int bottom = Math.clamp((long)(height - 55 + Y_OFFSET.get()), length + 24, height - 24);
            int top = bottom - length;
            boolean toMoon = p.dimension().equals(Level.OVERWORLD.location());
            NavigationTargets.Body origin = NavigationTargets.body(p.dimension());
            double progress = p.progress();
            int marker = bottom - (int)Math.round((double)length * progress);
            int accent = toMoon ? 0xFFB7ACFF : 0xFF74DAC5;
            g.fill(x, top - 3, x + 19, bottom + 4, 0xB00A141F);
            g.fill(x, top - 3, x + 1, bottom + 4, 0xFF71849C);
            g.fill(x + 18, top - 3, x + 19, bottom + 4, 0xFF71849C);
            g.fill(x + 1, top - 3, x + 18, top - 2, 0xFF71849C);
            g.fill(x + 1, bottom + 3, x + 18, bottom + 4, 0xFF71849C);
            g.fill(x + 7, top, x + 12, bottom + 1, 0xFF222D37);
            g.fillGradient(x + 7, marker, x + 12, bottom + 1, accent, 0xFF405A79);

            for (int i = 0; i <= 4; i++) {
               int y = bottom - i * length / 4;
               g.fill(x + 2, y, x + 5, y + 1, 0xFF92A1B7);
               g.fill(x + 14, y, x + 17, y + 1, 0xFF92A1B7);
            }

            g.fill(x + 8, marker - 5, x + 11, marker + 6, 0xFF11181D);
            g.fill(x + 4, marker - 1, x + 15, marker + 2, 0xFF11181D);
            g.fill(x + 9, marker - 4, x + 10, marker + 5, 0xFFF4F9FF);
            g.fill(x + 5, marker, x + 14, marker + 1, 0xFFF4F9FF);
            g.fill(x + 8, marker - 1, x + 11, marker + 2, accent);
            planet(g, x + 9, top - 13, toMoon ? NavigationTargets.BODIES.get(1) : NavigationTargets.BODIES.get(0));
            planet(g, x + 9, bottom + 14, origin != null ? origin : NavigationTargets.BODIES.get(0));
            int textX = x + 25;
            Component header = NavigationClient.enabled()
               ? Component.translatable("hud.rocketnautics.navigation")
               : (origin != null && !NavigationTargets.isOrbit(p.dimension())
                  ? Component.literal(origin.name().toUpperCase(java.util.Locale.ROOT) + " ORBIT")
                  : Component.translatable(toMoon ? "hud.rocketnautics.moon" : "hud.rocketnautics.overworld"));
            g.drawString(
               mc.font,
               header,
               textX,
               top - 17,
               0xFFE3EAF7
            );
            g.drawString(
               mc.font,
               Component.translatable("hud.rocketnautics.remaining", (int)Math.ceil(Math.max(0.0, p.triggerY() - p.altitude()))),
               textX,
               top - 6,
               0xFF9AAAD4
            );
            g.drawString(mc.font, Math.min(100, (int)Math.floor(progress * 100.0)) + "%", textX, Math.clamp((long)(marker - 4), top + 10, bottom - 6), accent);
            g.drawString(mc.font, "Y " + (int)Math.floor(p.altitude()) + " / " + (int)Math.ceil(p.triggerY()), textX, bottom + 10, 0xFFC3D0E3);
         }
      }
   }

   public static AscentPayload current() {
      Minecraft mc = Minecraft.getInstance();
      return state != null
            && state.valid()
            && mc.level != null
            && mc.player != null
            && !mc.player.isSpectator()
            && mc.level.dimension().location().equals(state.dimension())
            && Util.getMillis() - receivedAt <= 2500L
         ? state
         : null;
   }

   private static void limitMovement(Post event) {
      Minecraft mc = Minecraft.getInstance();
      AscentPayload p = state;
      if (p != null
         && mc.player != null
         && mc.level != null
         && !mc.player.isSpectator()
         && !mc.isPaused()
         && mc.level.dimension().location().equals(p.dimension())
         && Util.getMillis() - receivedAt <= 2500L
         && Double.isFinite(p.altitude())
         && Double.isFinite(p.slowdownY())
         && Double.isFinite(p.ascentSpeed())
         && p.ascentSpeed() > 0.0) {
         Entity root = mc.player.getRootVehicle();
         Vec3 v = root.getDeltaMovement();
         if (v.y > p.ascentSpeed() / 20.0 && p.altitude() + v.y >= p.slowdownY()) {
            root.setDeltaMovement(v.x, p.ascentSpeed() / 20.0, v.z);
         }
      }
   }

   private static void planet(GuiGraphics g, int cx, int cy, NavigationTargets.Body body) {
      boolean earth = body.id().equals("earth");
      boolean moon = body.id().equals("moon");
      int base = 0xFF000000 | body.color();
      int shaded = 0xFF000000
         | ((int)(((body.color() >> 16) & 0xFF) * 0.72) << 16)
         | ((int)(((body.color() >> 8) & 0xFF) * 0.72) << 8)
         | (int)((body.color() & 0xFF) * 0.72);
      int highlight = 0xFF000000
         | (Math.min(255, (int)(((body.color() >> 16) & 0xFF) * 1.25)) << 16)
         | (Math.min(255, (int)(((body.color() >> 8) & 0xFF) * 1.25)) << 8)
         | Math.min(255, (int)((body.color() & 0xFF) * 1.25));

      for (int dy = -5; dy <= 5; dy++) {
         for (int dx = -5; dx <= 5; dx++) {
            if (dx * dx + dy * dy <= 29) {
               int color;
               if (moon) {
                  color = dx >= -1 && (dx <= 1 || dy >= 0) ? 0xFFCCD3E1 : 0xFF80899E;
               } else if (earth) {
                  color = (dx != -2 || dy >= 2) && (dx < 0 || dx > 2 || dy < 0) && (dy != -3 || dx <= 0) ? 0xFF5690CC : 0xFF74C79B;
               } else {
                  color = dx >= -1 && (dx <= 1 || dy >= 0) ? base : shaded;
               }

               if (dx == -4 && dy == 0) {
                  color = moon ? 0xFFEEF1FA : (earth ? 0xFFB1E3F5 : highlight);
               }

               g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
            }
         }
      }
   }

   private AscentHud() {
   }

   static {
      Builder b = new Builder();
      ENABLED = b.comment("Show the ascent meter when the server offers Astra Transit HUD data.").define("ascent_meter", true);
      X_OFFSET = b.comment("Move the meter right by this many GUI pixels.").defineInRange("horizontal_offset", 0, -10000, 10000);
      Y_OFFSET = b.comment("Move the meter down by this many GUI pixels.").defineInRange("vertical_offset", 0, -10000, 10000);
      SPEC = b.build();
   }
}
