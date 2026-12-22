package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.AscentPayload;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import java.util.Locale;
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
            int length = Math.max(40, Math.min(112, height / 2 - 65));
            int x = Math.clamp((long)(10 + X_OFFSET.get()), 2, width - 118);
            int bottom = Math.clamp((long)(height - 55 + Y_OFFSET.get()), length + 26, height - 26);
            int top = bottom - length;
            boolean inOrbit = NavigationTargets.isOrbit(p.dimension());
            boolean toMoon = p.dimension().equals(Level.OVERWORLD.location());
            NavigationTargets.Body origin = NavigationTargets.body(p.dimension());
            double progress = Math.clamp(p.progress(), 0.0, 1.0);
            int marker = bottom - (int)Math.round((double)length * progress);
            int accent = progress >= 0.85 ? 0xFFFFD35B : (toMoon ? 0xFF7EC8FF : 0xFF74DAC5);
            int accentDeep = progress >= 0.85 ? 0xFF8A6520 : (toMoon ? 0xFF2B4E7A : 0xFF285C5A);

            // Chamfered aerospace instrument bezel
            int left = x;
            int right = x + 21;
            int frameTop = top - 4;
            int frameBottom = bottom + 5;
            g.fill(left + 1, frameTop, right - 1, frameBottom, 0xCC070D17);
            g.fill(left, frameTop + 1, right, frameBottom - 1, 0xCC070D17);

            // Outer metallic trim (chamfered corners)
            int border = 0xFF4F647E;
            int highlight = 0xFF8BA4C4;
            g.fill(left + 1, frameTop, right - 1, frameTop + 1, highlight);
            g.fill(left + 1, frameBottom - 1, right - 1, frameBottom, border);
            g.fill(left, frameTop + 1, left + 1, frameBottom - 1, border);
            g.fill(right - 1, frameTop + 1, right, frameBottom - 1, border);
            // Inner dark recess
            g.fill(left + 1, frameTop + 1, right - 1, frameTop + 2, 0xFF1A2535);
            g.fill(left + 1, frameBottom - 2, right - 1, frameBottom - 1, 0xFF1A2535);

            // Central recessed altitude track
            int trackLeft = x + 8;
            int trackRight = x + 13;
            g.fill(trackLeft - 1, top - 1, trackRight + 1, bottom + 2, 0xFF131C28);
            g.fill(trackLeft, top, trackRight, bottom + 1, 0xFF1C2938);

            // Glowing progress fill with bright leading edge
            if (marker < bottom + 1) {
               g.fillGradient(trackLeft, marker, trackRight, bottom + 1, accent, accentDeep);
               g.fill(trackLeft, marker, trackRight, Math.min(bottom + 1, marker + 2), 0xFFEAF6FF);
            }

            // Major & minor graduation ticks (8 subdivisions)
            for (int i = 0; i <= 8; i++) {
               int y = bottom - i * length / 8;
               boolean major = (i % 2) == 0;
               boolean passed = y >= marker;
               int tickColor = passed ? (major ? accent : 0xFF6B84A3) : (major ? 0xFF7B90AC : 0xFF3E4E63);
               int tickLen = major ? 4 : 2;
               g.fill(left + 2, y, left + 2 + tickLen, y + 1, tickColor);
               g.fill(right - 2 - tickLen, y, right - 2, y + 1, tickColor);
            }

            // Pixel-art spacecraft marker pointing upward
            boolean climbing = mc.player.getRootVehicle().getDeltaMovement().y > 0.08;
            drawRocketMarker(g, x + 10, marker, accent, climbing);

            // Top icon: orbital beacon ring (ascending to orbit) or target cube
            if (!inOrbit) {
               drawOrbitIcon(g, x + 10, top - 14, progress >= 0.85 ? 0xFFFFD35B : 0xFF9AC8FF);
            } else {
               drawMiniCubePlanet(g, x + 10, top - 14, origin != null ? origin : NavigationTargets.BODIES.get(0));
            }

            // Bottom icon: crisp isometric mini-cube of the origin planet
            drawMiniCubePlanet(g, x + 10, bottom + 15, origin != null ? origin : NavigationTargets.BODIES.get(0));

            int textX = right + 6;
            boolean navEnabled = NavigationClient.hasActiveSession();
            boolean toOrbit = !inOrbit && origin != null && navEnabled;
            Component header;
            if (toOrbit) {
               header = Component.literal(origin.name().toUpperCase(Locale.ROOT) + " ORBIT");
            } else if (navEnabled) {
               header = Component.translatable("hud.rocketnautics.navigation");
            } else {
               header = Component.translatable(toMoon ? "hud.rocketnautics.moon" : "hud.rocketnautics.overworld");
            }
            g.drawString(mc.font, header, textX, top - 18, 0xFFEAF2FF);

            int remaining = (int)Math.ceil(Math.max(0.0, p.triggerY() - p.altitude()));
            String remKey = toOrbit ? "hud.rocketnautics.remaining_orbit" : "hud.rocketnautics.remaining";
            g.drawString(mc.font, Component.translatable(remKey, remaining), textX, top - 7, 0xFF92A8CE);

            int pctY = Math.clamp((long)(marker - 4), top + 8, bottom - 7);
            // Small pointer chevron connecting gauge to percentage readout
            g.fill(right + 1, marker, right + 4, marker + 1, accent);
            g.drawString(mc.font, Math.min(100, (int)Math.floor(progress * 100.0)) + "%", textX, pctY, accent);

            g.drawString(mc.font, "Y " + (int)Math.floor(p.altitude()) + " / " + (int)Math.ceil(p.triggerY()), textX, bottom + 11, 0xFFC3D0E3);
         }
      }
   }

   private static void drawRocketMarker(GuiGraphics g, int cx, int cy, int accent, boolean climbing) {
      int outline = 0xFF0A1018;
      int body = 0xFFEBF3FF;
      int bodyShade = 0xFFB8C7DC;
      int fin = accent;

      // Dark silhouette outline for readability over the track
      g.fill(cx - 1, cy - 6, cx + 2, cy + 5, outline);
      g.fill(cx - 2, cy - 4, cx + 3, cy + 4, outline);
      g.fill(cx - 4, cy + 1, cx + 5, cy + 5, outline);

      // Nose cone
      g.fill(cx, cy - 5, cx + 1, cy - 4, body);
      g.fill(cx - 1, cy - 4, cx + 2, cy - 3, body);

      // Fuselage + right-side shading
      g.fill(cx - 1, cy - 3, cx + 1, cy + 4, body);
      g.fill(cx + 1, cy - 3, cx + 2, cy + 4, bodyShade);

      // Cockpit porthole
      g.fill(cx, cy - 2, cx + 1, cy - 1, accent);

      // Swept side fins
      g.fill(cx - 3, cy + 2, cx - 1, cy + 4, fin);
      g.fill(cx + 2, cy + 2, cx + 4, cy + 4, fin);
      g.fill(cx - 2, cy + 1, cx - 1, cy + 2, fin);
      g.fill(cx + 2, cy + 1, cx + 3, cy + 2, fin);

      // Subtle animated engine plume when ascending
      if (climbing) {
         boolean pulse = ((Util.getMillis() / 90L) & 1L) == 0L;
         g.fill(cx, cy + 5, cx + 1, cy + (pulse ? 7 : 6), 0xFFFFD35B);
         if (pulse) {
            g.fill(cx, cy + 7, cx + 1, cy + 8, 0xFFFF7A3B);
         }
      }
   }

   private static void drawOrbitIcon(GuiGraphics g, int cx, int cy, int ringColor) {
      int dimRing = (ringColor & 0x00FFFFFF) | 0x78000000;
      // Tilted pixel-art orbital ellipse
      int[][] pts = new int[][]{
         {-6, 1}, {-5, 0}, {-4, -1}, {-2, -2}, {0, -2}, {2, -2}, {4, -1}, {5, -1}, {6, 0},
         {5, 1}, {4, 2}, {2, 3}, {0, 3}, {-2, 3}, {-4, 2}, {-5, 2}
      };
      for (int i = 0; i < pts.length; i++) {
         int px = cx + pts[i][0];
         int py = cy + pts[i][1];
         g.fill(px, py, px + 1, py + 1, i < 8 ? dimRing : ringColor);
      }

      // Subtle central star / waypoint diamond
      g.fill(cx, cy - 1, cx + 1, cy + 2, 0xFFDCEBFF);
      g.fill(cx - 1, cy, cx + 2, cy + 1, 0xFFDCEBFF);
      g.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);

      // Orbiting satellite dot stepping around the ellipse
      int step = (int)((Util.getMillis() / 160L) % pts.length);
      int sx = cx + pts[step][0];
      int sy = cy + pts[step][1];
      g.fill(sx - 1, sy - 1, sx + 2, sy + 2, 0x66FFD35B);
      g.fill(sx, sy, sx + 1, sy + 1, 0xFFFFF4C2);
   }

   private static void drawMiniCubePlanet(GuiGraphics g, int cx, int cy, NavigationTargets.Body body) {
      boolean earth = body.id().equals("earth");
      boolean moon = body.id().equals("moon");
      boolean glacio = body.id().equals("glacio");
      int base = body.color();
      int topColor = earth ? 0xFF63A8E0 : shadeArgb(base, 1.16);
      int leftColor = earth ? 0xFF4C8DC4 : shadeArgb(base, 0.94);
      int rightColor = earth ? 0xFF366A99 : shadeArgb(base, 0.68);
      int outline = 0xFF0A1018;

      // Crisp 11x12 isometric pixel-art Minecraft cube
      // Dark outline border
      for (int row = -6; row <= 6; row++) {
         int halfW = Math.abs(row) <= 2 ? 6 : 6 - (Math.abs(row) - 2);
         if (halfW > 0) {
            g.fill(cx - halfW, cy + row, cx + halfW + 1, cy + row + 1, outline);
         }
      }

      // Top diamond face (rows -5 to -1)
      for (int dy = -5; dy <= -1; dy++) {
         int halfW = 4 - Math.abs(dy + 3);
         for (int dx = -halfW; dx <= halfW; dx++) {
            int c = topColor;
            if (earth && ((dx == 0 && dy == -3) || (dx == 1 && dy == -3))) {
               c = 0xFFD7E3EC; // Polar ice cap
            } else if (earth && (dx <= -2 && dy >= -3)) {
               c = 0xFF74AF68; // Green continent
            } else if (moon && ((dx == -1 && dy == -3) || (dx == 2 && dy == -2))) {
               c = shadeArgb(base, 0.78);
            } else if (glacio && (dy <= -3)) {
               c = 0xFFE3F2FF;
            }
            g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, c);
         }
      }

      // Left lit face (dx: -5..-1) and Right shaded face (dx: 0..5)
      for (int dx = -5; dx <= 5; dx++) {
         int colTop = dx < 0 ? -2 + (dx + 5) / 2 : -2 + (5 - dx) / 2;
         int colBot = dx < 0 ? 2 + (dx + 5) / 2 : 2 + (5 - dx) / 2;
         for (int dy = colTop; dy <= colBot; dy++) {
            boolean right = dx >= 0;
            int c = right ? rightColor : leftColor;
            if (earth) {
               if (!right && ((dx >= -4 && dx <= -2 && dy >= 0 && dy <= 2) || (dx == -1 && dy == 1))) {
                  c = 0xFF6BA660;
               } else if (right && ((dx >= 1 && dx <= 3 && dy >= 0 && dy <= 2))) {
                  c = 0xFF4F8248;
               }
            } else if (moon) {
               if ((!right && dx == -3 && dy == 1) || (right && dx == 2 && dy == 2)) {
                  c = shadeArgb(base, right ? 0.50 : 0.70);
               }
            } else if (glacio && dy == colTop) {
               c = right ? 0xFFB8D4EB : 0xFFD9ECFF;
            }
            g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, c);
         }
      }
   }

   private static int shadeArgb(int rgb, double factor) {
      int r = Math.clamp((int)Math.round((double)((rgb >> 16) & 0xFF) * factor), 0, 255);
      int g = Math.clamp((int)Math.round((double)((rgb >> 8) & 0xFF) * factor), 0, 255);
      int b = Math.clamp((int)Math.round((double)(rgb & 0xFF) * factor), 0, 255);
      return 0xFF000000 | (r << 16) | (g << 8) | b;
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
            root.hurtMarked = true;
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
