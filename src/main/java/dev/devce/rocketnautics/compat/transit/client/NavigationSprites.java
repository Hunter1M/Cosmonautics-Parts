package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.TransitService;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

public final class NavigationSprites {
   private static final int CELL = 128;
   private static final int RADIUS = 56;
   private static final int BODY_COUNT = NavigationTargets.BODIES.size();
   private static final int WIDTH = CELL * BODY_COUNT;
   private static final int HEIGHT = 256;
   private static final ResourceLocation ID = ResourceLocation.parse("rocketnautics:dynamic/navigation_planets");
   private static DynamicTexture atlas;
   private static final int MAP_WIDTH = 128;
   private static final int MAP_HEIGHT = 64;
   private static final ResourceLocation[] MAPS = new ResourceLocation[BODY_COUNT];
   private static ShaderInstance planetShader;
   private static Uniform spinUniform;
   private static Uniform highlightUniform;
   private static final double[][] CONTINENTS = new double[][]{
      {
            -168.0,
            70.0,
            -145.0,
            72.0,
            -125.0,
            58.0,
            -112.0,
            52.0,
            -98.0,
            51.0,
            -82.0,
            58.0,
            -58.0,
            52.0,
            -62.0,
            46.0,
            -79.0,
            25.0,
            -89.0,
            18.0,
            -105.0,
            22.0,
            -117.0,
            32.0,
            -128.0,
            49.0,
            -150.0,
            60.0
      },
      {-89.0, 21.0, -82.0, 23.0, -77.0, 9.0, -81.0, 7.0, -87.0, 16.0},
      {-81.0, 12.0, -68.0, 11.0, -52.0, 5.0, -35.0, -8.0, -40.0, -23.0, -53.0, -33.0, -65.0, -55.0, -74.0, -49.0, -71.0, -28.0, -80.0, -9.0},
      {-17.0, 36.0, 10.0, 37.0, 35.0, 30.0, 50.0, 12.0, 43.0, -9.0, 30.0, -35.0, 17.0, -34.0, 8.0, -6.0, -5.0, 5.0, -17.0, 15.0},
      {
            -10.0,
            36.0,
            -10.0,
            56.0,
            10.0,
            71.0,
            60.0,
            74.0,
            110.0,
            70.0,
            155.0,
            55.0,
            140.0,
            35.0,
            115.0,
            22.0,
            105.0,
            1.0,
            78.0,
            9.0,
            66.0,
            25.0,
            45.0,
            37.0,
            27.0,
            42.0,
            24.0,
            60.0,
            10.0,
            55.0,
            3.0,
            44.0
      },
      {-54.0, 59.0, -45.0, 60.0, -20.0, 76.0, -40.0, 84.0, -66.0, 77.0},
      {-9.0, 50.0, 1.0, 50.0, 0.0, 59.0, -6.0, 58.0},
      {112.0, -11.0, 132.0, -10.0, 153.0, -24.0, 146.0, -39.0, 115.0, -34.0},
      {44.0, -13.0, 51.0, -15.0, 49.0, -26.0, 44.0, -24.0}
   };

   public static void initialize(IEventBus bus) {
      bus.addListener(NavigationSprites::registerShader);
   }

   private static void registerShader(RegisterShadersEvent event) {
      planetShader = null;
      spinUniform = null;
      highlightUniform = null;

      try {
         event.registerShader(
            new ShaderInstance(event.getResourceProvider(), ResourceLocation.parse("rocketnautics:navigation_planet"), DefaultVertexFormat.POSITION_TEX),
            loaded -> {
               planetShader = loaded;
               spinUniform = loaded.getUniform("Spin");
               highlightUniform = loaded.getUniform("Highlight");
            }
         );
      } catch (IOException e) {
         TransitService.LOGGER.warn("Astra Transit's planet shader could not load; using static navigation sprites.", e);
      }
   }

   public static void draw(GuiGraphics g, NavigationTargets.Body body, int cx, int cy, int radius, boolean selected, float phase) {
      if (planetShader != null && spinUniform != null && highlightUniform != null) {
         drawSphere(g, body, cx, cy, radius, selected, phase);
      } else {
         drawStatic(g, body, cx, cy, radius, selected);
      }
   }

   private static void drawSphere(GuiGraphics g, NavigationTargets.Body body, int cx, int cy, int radius, boolean selected, float phase) {
      int index = NavigationTargets.BODIES.indexOf(body);
      if (index < 0 || index >= MAPS.length) {
         return;
      }

      ensureMap(body, index);
      g.flush();
      RenderSystem.setShader(() -> planetShader);
      RenderSystem.setShaderTexture(0, MAPS[index]);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      spinUniform.set(phase);
      highlightUniform.set(selected ? 1.0F : 0.0F);
      float r = (float)radius * 1.08F;
      BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
      Matrix4f matrix = g.pose().last().pose();
      b.addVertex(matrix, (float)cx - r, (float)cy - r, 0.0F).setUv(0.0F, 0.0F);
      b.addVertex(matrix, (float)cx - r, (float)cy + r, 0.0F).setUv(0.0F, 1.0F);
      b.addVertex(matrix, (float)cx + r, (float)cy + r, 0.0F).setUv(1.0F, 1.0F);
      b.addVertex(matrix, (float)cx + r, (float)cy - r, 0.0F).setUv(1.0F, 0.0F);
      BufferUploader.drawWithShader(b.buildOrThrow());
   }

   private static void ensureMap(NavigationTargets.Body body, int index) {
      if (MAPS[index] == null) {
         NativeImage image = new NativeImage(128, 64, false);

         for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 128; x++) {
               double longitude = (((double)(x / 2 * 2) + 1.0) / 128.0 - 0.5) * Math.PI * 2.0;
               double latitude = (((double)(y / 2 * 2) + 1.0) / 64.0 - 0.5) * Math.PI;
               double dx = Math.sin(longitude) * Math.cos(latitude);
               double dy = Math.sin(latitude);
               int color = body.id().equals("earth") ? earth(longitude, latitude) : terrain(body, dx, dy);
               image.setPixelRGBA(x, y, abgr(0xFF000000 | color));
            }
         }

         DynamicTexture texture = new DynamicTexture(image);
         texture.setFilter(false, false);
         ResourceLocation id = ResourceLocation.parse("rocketnautics:dynamic/navigation_surface_" + body.id());
         Minecraft.getInstance().getTextureManager().register(id, texture);
         texture.bind();
         RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
         RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         MAPS[index] = id;
      }
   }

   private static void drawStatic(GuiGraphics g, NavigationTargets.Body body, int cx, int cy, int radius, boolean selected) {
      int index = NavigationTargets.BODIES.indexOf(body);
      if (index < 0 || index >= BODY_COUNT) {
         return;
      }

      ensure();
      int size = (int)Math.ceil((double)(radius * CELL) / (double)RADIUS);
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      g.blit(ID, cx - size / 2, cy - size / 2, size, size, (float)(index * CELL), selected ? (float)CELL : 0.0F, CELL, CELL, WIDTH, HEIGHT);
      RenderSystem.disableBlend();
   }

   private static void ensure() {
      if (atlas == null) {
         NativeImage image = new NativeImage(WIDTH, HEIGHT, true);

         for (int i = 0; i < NavigationTargets.BODIES.size(); i++) {
            NavigationTargets.Body body = NavigationTargets.BODIES.get(i);

            for (int y = 0; y < 128; y++) {
               for (int x = 0; x < 128; x++) {
                  double dx = ((double)x - 63.5) / 56.0;
                  double dy = ((double)y - 63.5) / 56.0;
                  double distance = dx * dx + dy * dy;
                  int color = 0;
                  if (distance <= 1.0) {
                     double z = Math.sqrt(1.0 - distance);
                     int base = body.id().equals("earth") ? earth(Math.atan2(dx, z), Math.asin(dy)) : terrain(body, dx, dy);
                     double light = 0.18 + 0.82 * Math.max(0.0, -0.55 * dx - 0.35 * dy + 0.72 * z);
                     color = 0xFF000000 | shade(base, light);
                  }

                  image.setPixelRGBA(i * 128 + x, y, abgr(color));
                  int selected = color;
                  if (distance > 1.02 && distance < 1.1) {
                     selected = -11429;
                  }

                  image.setPixelRGBA(i * 128 + x, y + 128, abgr(selected));
               }
            }
         }

         atlas = new DynamicTexture(image);
         atlas.setFilter(false, false);
         Minecraft.getInstance().getTextureManager().register(ID, atlas);
      }
   }

   private static int earth(double longitudeRadians, double latitudeRadians) {
      double latitude = -Math.toDegrees(latitudeRadians);
      double longitude = Math.toDegrees(longitudeRadians) - 25.0;
      longitude = (longitude + 540.0) % 360.0 - 180.0;
      latitude = (double)(Math.round(latitude / 5.0) * 5L);
      longitude = (double)(Math.round(longitude / 5.0) * 5L);
      boolean land = false;

      for (double[] polygon : CONTINENTS) {
         if (inside(polygon, longitude, latitude)) {
            land = true;
            break;
         }
      }

      if (!(Math.abs(latitude) >= 75.0) && (!land || !(latitude > 65.0))) {
         return land ? 7646584 : 5017028;
      } else {
         return 13423585;
      }
   }

   private static boolean inside(double[] polygon, double x, double y) {
      boolean result = false;
      int i = 0;

      for (int j = polygon.length - 2; i < polygon.length; i += 2) {
         if (polygon[i + 1] > y != polygon[j + 1] > y && x < (polygon[j] - polygon[i]) * (y - polygon[i + 1]) / (polygon[j + 1] - polygon[i + 1]) + polygon[i]) {
            result = !result;
         }

         j = i;
      }

      return result;
   }

   private static int terrain(NavigationTargets.Body body, double x, double y) {
      double terrain = Math.sin(x * 9.0 + Math.cos(y * 8.0)) * Math.cos(y * 11.0 + x * 3.0);
      if (body.id().equals("glacio") && terrain > 0.1) {
         return 13755880;
      } else if (body.id().equals("venus") && Math.sin(y * 20.0 + x * 4.0) > 0.2) {
         return 14729613;
      } else {
         return terrain > 0.6 ? shade(body.color(), 0.64) : body.color();
      }
   }

   private static int shade(int c, double amount) {
      return (int)((double)(c >> 16 & 0xFF) * amount) << 16 | (int)((double)(c >> 8 & 0xFF) * amount) << 8 | (int)((double)(c & 0xFF) * amount);
   }

   private static int abgr(int argb) {
      return argb & -16711936 | argb >> 16 & 0xFF | (argb & 0xFF) << 16;
   }

   private NavigationSprites() {
   }
}
