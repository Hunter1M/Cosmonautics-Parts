package dev.devce.rocketnautics.compat.transit.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import java.util.Arrays;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

public final class NavigationSprites {
   private static final int BODY_COUNT = NavigationTargets.BODIES.size();
   // 3x2 atlas of 16x16 square Minecraft-style faces (one per cube face, zero UV stretching)
   private static final int FACE_SIZE = 16;
   private static final int ATLAS_COLS = 3;
   private static final int ATLAS_ROWS = 2;
   private static final int ATLAS_WIDTH = FACE_SIZE * ATLAS_COLS;
   private static final int ATLAS_HEIGHT = FACE_SIZE * ATLAS_ROWS;
   private static final ResourceLocation[] MAPS = new ResourceLocation[BODY_COUNT];
   private static final Vector3f LIGHT_DIR = new Vector3f(-0.48F, -0.58F, 0.66F).normalize();
   private static final int RING_SEGMENTS = 48;
   private static final Matrix3f SCRATCH_CUBE_ROT = new Matrix3f();
   private static final Matrix3f SCRATCH_RING_ROT = new Matrix3f();
   private static final Vector3f SCRATCH_NORMAL = new Vector3f();
   private static final Vector3f SCRATCH_VERT = new Vector3f();
   private static final Vector3f SCRATCH_P0 = new Vector3f();
   private static final Vector3f SCRATCH_P1 = new Vector3f();
   private static final Vector3f SCRATCH_DOT = new Vector3f();

   private static final double[][] CONTINENTS = new double[][]{
      {
         -168.0, 70.0, -145.0, 72.0, -125.0, 58.0, -112.0, 52.0, -98.0, 51.0, -82.0, 58.0, -58.0, 52.0,
         -62.0, 46.0, -79.0, 25.0, -89.0, 18.0, -105.0, 22.0, -117.0, 32.0, -128.0, 49.0, -150.0, 60.0
      },
      {-89.0, 21.0, -82.0, 23.0, -77.0, 9.0, -81.0, 7.0, -87.0, 16.0},
      {-81.0, 12.0, -68.0, 11.0, -52.0, 5.0, -35.0, -8.0, -40.0, -23.0, -53.0, -33.0, -65.0, -55.0, -74.0, -49.0, -71.0, -28.0, -80.0, -9.0},
      {-17.0, 36.0, 10.0, 37.0, 35.0, 30.0, 50.0, 12.0, 43.0, -9.0, 30.0, -35.0, 17.0, -34.0, 8.0, -6.0, -5.0, 5.0, -17.0, 15.0},
      {
         -10.0, 36.0, -10.0, 56.0, 10.0, 71.0, 60.0, 74.0, 110.0, 70.0, 155.0, 55.0, 140.0, 35.0, 115.0, 22.0,
         105.0, 1.0, 78.0, 9.0, 66.0, 25.0, 45.0, 37.0, 27.0, 42.0, 24.0, 60.0, 10.0, 55.0, 3.0, 44.0
      },
      {-54.0, 59.0, -45.0, 60.0, -20.0, 76.0, -40.0, 84.0, -66.0, 77.0},
      {-9.0, 50.0, 1.0, 50.0, 0.0, 59.0, -6.0, 58.0},
      {112.0, -11.0, 132.0, -10.0, 153.0, -24.0, 146.0, -39.0, 115.0, -34.0},
      {44.0, -13.0, 51.0, -15.0, 49.0, -26.0, 44.0, -24.0}
   };

   // 6 cube faces: vertices [top-left, bottom-left, bottom-right, top-right], outward normal, atlas cell (col, row)
   // GUI coordinates: +X right, +Y down, +Z toward viewer (-Y is North Pole / Top, +Y is South Pole / Bottom)
   private static final CubeFace[] CUBE_FACES = new CubeFace[]{
      new CubeFace(new float[][]{{-1, -1, 1}, {-1, 1, 1}, {1, 1, 1}, {1, -1, 1}}, new Vector3f(0, 0, 1), 0, 0),
      new CubeFace(new float[][]{{1, -1, -1}, {1, 1, -1}, {-1, 1, -1}, {-1, -1, -1}}, new Vector3f(0, 0, -1), 1, 0),
      new CubeFace(new float[][]{{1, -1, 1}, {1, 1, 1}, {1, 1, -1}, {1, -1, -1}}, new Vector3f(1, 0, 0), 2, 0),
      new CubeFace(new float[][]{{-1, -1, -1}, {-1, 1, -1}, {-1, 1, 1}, {-1, -1, 1}}, new Vector3f(-1, 0, 0), 0, 1),
      new CubeFace(new float[][]{{-1, -1, -1}, {-1, -1, 1}, {1, -1, 1}, {1, -1, -1}}, new Vector3f(0, -1, 0), 1, 1),
      new CubeFace(new float[][]{{-1, 1, 1}, {-1, 1, -1}, {1, 1, -1}, {1, 1, 1}}, new Vector3f(0, 1, 0), 2, 1)
   };

   public static void initialize(IEventBus bus) {
      net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
         (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) -> clearTextures()
      );
   }

   public static void clearTextures() {
      var tm = Minecraft.getInstance().getTextureManager();
      for (int i = 0; i < MAPS.length; i++) {
         if (MAPS[i] != null) {
            tm.release(MAPS[i]);
            MAPS[i] = null;
         }
      }
   }

   public static float orbitRingRadius(int planetRadius) {
      return (float)planetRadius * 1.62F;
   }

   public static void draw(GuiGraphics g, NavigationTargets.Body body, int cx, int cy, int radius, boolean selected, boolean orbitSelected, float phase) {
      int index = NavigationTargets.BODIES.indexOf(body);
      if (index < 0 || index >= MAPS.length) {
         return;
      }

      ensureMap(body, index);
      g.flush();

      long now = Util.getMillis();
      float idleSpin = (float)((double)(now % 36000L) / 36000.0 * Math.PI * 2.0) + (float)index * 1.15F;
      float spin = idleSpin + phase * (float)(Math.PI * 2.0);
      float orbitDotAngle = (float)((double)(now % 8000L) / 8000.0 * Math.PI * 2.0) + (float)index * 1.37F;

      // Tilt slightly downward so we view the top and two front sides like a Minecraft block
      Matrix3f cubeRot = SCRATCH_CUBE_ROT.identity()
         .rotateZ(-0.18F)
         .rotateX(-0.36F)
         .rotateY(spin);

      Matrix3f ringRot = SCRATCH_RING_ROT.identity()
         .rotateZ(-0.22F + (float)(index % 3 - 1) * 0.07F)
         .rotateX(1.18F);

      float ringRadius = orbitRingRadius(radius);
      float cubeHalf = (float)radius * 0.76F;
      Matrix4f guiMatrix = g.pose().last().pose();

      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.disableCull();

      // 1. Back half of orbital ring (behind the cube)
      if (body.hasOrbitChoice()) {
         drawOrbitalRing(guiMatrix, cx, cy, ringRadius, ringRot, orbitDotAngle, selected && orbitSelected, selected, false);
      }

      // 2. 3D Cubic Planet (with golden outline if Surface is selected)
      drawCube(guiMatrix, index, cx, cy, cubeHalf, cubeRot, selected && !orbitSelected);

      // 3. Front half of orbital ring (in front of the cube)
      if (body.hasOrbitChoice()) {
         drawOrbitalRing(guiMatrix, cx, cy, ringRadius, ringRot, orbitDotAngle, selected && orbitSelected, selected, true);
      }

      RenderSystem.enableCull();
      RenderSystem.disableBlend();
   }

   private static final FaceDraw[] SCRATCH_VISIBLE = new FaceDraw[6];
   private static final float[][][] SCRATCH_PTS = new float[6][4][3];

   private static void drawCube(Matrix4f guiMatrix, int index, float cx, float cy, float halfSize, Matrix3f rot, boolean highlightCube) {
      FaceDraw[] visible = SCRATCH_VISIBLE;
      int count = 0;

      for (CubeFace face : CUBE_FACES) {
         Vector3f normal = SCRATCH_NORMAL.set(face.normal).mul(rot);
         if (normal.z <= 0.0F) {
            continue;
         }

         float[][] pts = SCRATCH_PTS[count];
         float avgZ = 0.0F;
         for (int i = 0; i < 4; i++) {
            Vector3f v = SCRATCH_VERT.set(face.verts[i][0] * halfSize, face.verts[i][1] * halfSize, face.verts[i][2] * halfSize).mul(rot);
            pts[i][0] = cx + v.x;
            pts[i][1] = cy + v.y;
            pts[i][2] = v.z;
            avgZ += v.z;
         }
         float light = 0.42F + 0.58F * Math.max(0.0F, normal.dot(LIGHT_DIR));
         visible[count++] = new FaceDraw(face, pts, avgZ * 0.25F, light);
      }

      if (count == 0) {
         return;
      }

      // Insertion sort for <= 6 elements (zero lambda/comparator allocation)
      for (int i = 1; i < count; i++) {
         FaceDraw key = visible[i];
         int j = i - 1;
         while (j >= 0 && visible[j].avgZ > key.avgZ) {
            visible[j + 1] = visible[j];
            j--;
         }
         visible[j + 1] = key;
      }

      if (highlightCube) {
         float outlineScale = 1.09F;
         RenderSystem.setShader(GameRenderer::getPositionColorShader);
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         BufferBuilder outline = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
         for (int i = 0; i < count; i++) {
            FaceDraw f = visible[i];
            for (int v = 0; v < 4; v++) {
               float ox = cx + (f.pts[v][0] - cx) * outlineScale;
               float oy = cy + (f.pts[v][1] - cy) * outlineScale;
               outline.addVertex(guiMatrix, ox, oy, 0.0F).setColor(255, 211, 91, 255);
            }
         }
         BufferUploader.drawWithShader(outline.buildOrThrow());
      }

      RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
      RenderSystem.setShaderTexture(0, MAPS[index]);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

      // Tiny inset to prevent sampling neighboring atlas cells at seams
      float padU = 0.001F;
      float padV = 0.001F;
      for (int i = 0; i < count; i++) {
         FaceDraw f = visible[i];
         float u0 = (float)f.face.atlasCol / (float)ATLAS_COLS + padU;
         float u1 = (float)(f.face.atlasCol + 1) / (float)ATLAS_COLS - padU;
         float v0 = (float)f.face.atlasRow / (float)ATLAS_ROWS + padV;
         float v1 = (float)(f.face.atlasRow + 1) / (float)ATLAS_ROWS - padV;
         int shade = Math.clamp(Math.round(f.light * 255.0F), 75, 255);
         b.addVertex(guiMatrix, f.pts[0][0], f.pts[0][1], 0.0F).setUv(u0, v0).setColor(shade, shade, shade, 255);
         b.addVertex(guiMatrix, f.pts[1][0], f.pts[1][1], 0.0F).setUv(u0, v1).setColor(shade, shade, shade, 255);
         b.addVertex(guiMatrix, f.pts[2][0], f.pts[2][1], 0.0F).setUv(u1, v1).setColor(shade, shade, shade, 255);
         b.addVertex(guiMatrix, f.pts[3][0], f.pts[3][1], 0.0F).setUv(u1, v0).setColor(shade, shade, shade, 255);
      }

      BufferUploader.drawWithShader(b.buildOrThrow());
   }

   private static void drawOrbitalRing(
      Matrix4f guiMatrix,
      float cx,
      float cy,
      float ringRadius,
      Matrix3f ringRot,
      float dotAngle,
      boolean orbitHighlighted,
      boolean bodyFocused,
      boolean frontHalf
   ) {
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

      float halfThickness = orbitHighlighted ? 1.35F : (bodyFocused ? 0.95F : 0.75F);
      int r = orbitHighlighted ? 255 : (bodyFocused ? 148 : 112);
      int g = orbitHighlighted ? 211 : (bodyFocused ? 186 : 138);
      int b = orbitHighlighted ? 91 : (bodyFocused ? 232 : 178);
      int baseAlpha = orbitHighlighted ? 235 : (bodyFocused ? 160 : 105);

      BufferBuilder buf = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      boolean hasQuads = false;

      Vector3f p0 = SCRATCH_P0;
      Vector3f p1 = SCRATCH_P1;

      for (int i = 0; i < RING_SEGMENTS; i++) {
         double a0 = (Math.PI * 2.0) * (double)i / (double)RING_SEGMENTS;
         double a1 = (Math.PI * 2.0) * (double)(i + 1) / (double)RING_SEGMENTS;

         p0.set((float)Math.cos(a0) * ringRadius, (float)Math.sin(a0) * ringRadius, 0.0F).mul(ringRot);
         p1.set((float)Math.cos(a1) * ringRadius, (float)Math.sin(a1) * ringRadius, 0.0F).mul(ringRot);

         float midZ = (p0.z + p1.z) * 0.5F;
         if (frontHalf ? midZ <= 0.0F : midZ > 0.0F) {
            continue;
         }

         float dx = p1.x - p0.x;
         float dy = p1.y - p0.y;
         float len = (float)Math.hypot(dx, dy);
         if (len < 0.001F) {
            continue;
         }

         float nx = -dy / len * halfThickness;
         float ny = dx / len * halfThickness;
         int segAlpha = frontHalf ? baseAlpha : Math.max(45, (int)(baseAlpha * 0.55F));

         buf.addVertex(guiMatrix, cx + p0.x - nx, cy + p0.y - ny, 0.0F).setColor(r, g, b, segAlpha);
         buf.addVertex(guiMatrix, cx + p0.x + nx, cy + p0.y + ny, 0.0F).setColor(r, g, b, segAlpha);
         buf.addVertex(guiMatrix, cx + p1.x + nx, cy + p1.y + ny, 0.0F).setColor(r, g, b, segAlpha);
         buf.addVertex(guiMatrix, cx + p1.x - nx, cy + p1.y - ny, 0.0F).setColor(r, g, b, segAlpha);
         hasQuads = true;
      }

      // Orbiting satellite marker dot along the ring
      Vector3f dot = SCRATCH_DOT.set((float)Math.cos(dotAngle) * ringRadius, (float)Math.sin(dotAngle) * ringRadius, 0.0F).mul(ringRot);
      if (frontHalf ? dot.z > 0.0F : dot.z <= 0.0F) {
         float dotSize = orbitHighlighted ? 2.6F : 1.7F;
         int dr = orbitHighlighted ? 255 : 210;
         int dg = orbitHighlighted ? 242 : 230;
         int db = orbitHighlighted ? 175 : 255;
         int da = frontHalf ? 255 : 150;
         float dx = cx + dot.x;
         float dy = cy + dot.y;
         buf.addVertex(guiMatrix, dx - dotSize, dy - dotSize, 0.0F).setColor(dr, dg, db, da);
         buf.addVertex(guiMatrix, dx - dotSize, dy + dotSize, 0.0F).setColor(dr, dg, db, da);
         buf.addVertex(guiMatrix, dx + dotSize, dy + dotSize, 0.0F).setColor(dr, dg, db, da);
         buf.addVertex(guiMatrix, dx + dotSize, dy - dotSize, 0.0F).setColor(dr, dg, db, da);
         hasQuads = true;
      }

      if (hasQuads) {
         BufferUploader.drawWithShader(buf.buildOrThrow());
      } else {
         buf.build();
      }
   }

   private static void ensureMap(NavigationTargets.Body body, int index) {
      if (MAPS[index] == null) {
         NativeImage image = new NativeImage(ATLAS_WIDTH, ATLAS_HEIGHT, false);

         for (CubeFace face : CUBE_FACES) {
            int ox = face.atlasCol * FACE_SIZE;
            int oy = face.atlasRow * FACE_SIZE;
            float[] vTL = face.verts[0];
            float[] vBL = face.verts[1];
            float[] vBR = face.verts[2];
            float[] vTR = face.verts[3];

            for (int py = 0; py < FACE_SIZE; py++) {
               double tv = ((double)py + 0.5) / (double)FACE_SIZE;
               for (int px = 0; px < FACE_SIZE; px++) {
                  double tu = ((double)px + 0.5) / (double)FACE_SIZE;

                  // Bilinear interpolation of the exact 3D cube point for this texel
                  double cx = (1.0 - tv) * ((1.0 - tu) * vTL[0] + tu * vTR[0]) + tv * ((1.0 - tu) * vBL[0] + tu * vBR[0]);
                  double cy = (1.0 - tv) * ((1.0 - tu) * vTL[1] + tu * vTR[1]) + tv * ((1.0 - tu) * vBL[1] + tu * vBR[1]);
                  double cz = (1.0 - tv) * ((1.0 - tu) * vTL[2] + tu * vTR[2]) + tv * ((1.0 - tu) * vBL[2] + tu * vBR[2]);
                  double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
                  double sx = cx / len;
                  double sy = cy / len;
                  double sz = cz / len;

                  int color;
                  if (body.id().equals("earth")) {
                     double longitude = Math.atan2(sx, sz);
                     double latitude = Math.asin(Math.clamp(sy, -1.0, 1.0));
                     color = earth(longitude, latitude);
                  } else {
                     color = terrain3d(body, sx, sy, sz);
                  }
                  image.setPixelRGBA(ox + px, oy + py, abgr(0xFF000000 | color));
               }
            }
         }

         DynamicTexture texture = new DynamicTexture(image);
         texture.setFilter(false, false);
         ResourceLocation id = ResourceLocation.parse("rocketnautics:dynamic/navigation_cube_" + body.id());
         Minecraft.getInstance().getTextureManager().register(id, texture);
         texture.bind();
         RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         MAPS[index] = id;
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

      if (Math.abs(latitude) >= 75.0 || (land && latitude > 65.0)) {
         return 0xCCD8E1;
      }
      return land ? 0x74AF68 : 0x4C8DC4;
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

   private static int terrain3d(NavigationTargets.Body body, double sx, double sy, double sz) {
      double n1 = Math.sin(sx * 7.5 + sz * 5.2 + Math.cos(sy * 6.8)) * Math.cos(sy * 8.4 + sx * 3.7 - sz * 4.9);
      double n2 = Math.sin(sx * 14.0 - sy * 11.0 + sz * 13.0) * 0.35;
      double terrain = n1 + n2;
      if (body.id().equals("glacio")) {
         if (Math.abs(sy) > 0.82 || terrain > 0.12) {
            return 0xD1E4F8;
         }
         return terrain < -0.55 ? shade(body.color(), 0.72) : body.color();
      } else if (body.id().equals("venus")) {
         double bands = Math.sin(sy * 16.0 + Math.sin(sx * 4.0 + sz * 4.0) * 1.4);
         if (bands > 0.25) {
            return 0xE0C18D;
         }
         return bands < -0.45 ? shade(body.color(), 0.78) : body.color();
      } else if (body.id().equals("mars")) {
         if (Math.abs(sy) > 0.88) {
            return 0xE6D8CC;
         }
         return terrain > 0.45 ? shade(body.color(), 0.68) : (terrain < -0.55 ? shade(body.color(), 1.12) : body.color());
      } else {
         // Moon & Mercury: crisp 3D crater blotches on all 6 faces
         return terrain > 0.48 ? shade(body.color(), 0.64) : (terrain < -0.62 ? shade(body.color(), 1.14) : body.color());
      }
   }

   private static int shade(int c, double amount) {
      int r = Math.clamp((int)((double)(c >> 16 & 0xFF) * amount), 0, 255);
      int g = Math.clamp((int)((double)(c >> 8 & 0xFF) * amount), 0, 255);
      int b = Math.clamp((int)((double)(c & 0xFF) * amount), 0, 255);
      return r << 16 | g << 8 | b;
   }

   private static int abgr(int argb) {
      return argb & 0xFF00FF00 | (argb >> 16) & 0xFF | (argb & 0xFF) << 16;
   }

   private NavigationSprites() {
   }

   private record CubeFace(float[][] verts, Vector3f normal, int atlasCol, int atlasRow) {
   }

   private record FaceDraw(CubeFace face, float[][] pts, float avgZ, float light) {
   }
}
