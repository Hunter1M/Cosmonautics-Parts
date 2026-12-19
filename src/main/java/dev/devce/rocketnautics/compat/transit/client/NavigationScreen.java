package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.NavigationPackets;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public final class NavigationScreen extends Screen {
   private static final List<NavigationScreen.Star> STARS = stars();
   private static final double[][] BODY_DIRECTIONS = NavigationTargets.BODIES
      .stream()
      .map(b -> StarMapMath.direction(b.yaw(), b.pitch()))
      .toArray(double[][]::new);
   private final NavigationPackets.View session;
   private final PlanetRotation rotation = new PlanetRotation();
   private final String sourceName;
   private final float[] starX = new float[STARS.size()];
   private final float[] starY = new float[STARS.size()];
   private final int[] starIndex = new int[STARS.size()];
   private final StarMapMath.Point[] bodyPoints = new StarMapMath.Point[NavigationTargets.BODIES.size()];
   private final int[] bodyRadii = new int[NavigationTargets.BODIES.size()];
   private int visibleStars;
   private int cachedWidth = -1;
   private int cachedHeight;
   private double cachedYaw = Double.NaN;
   private double cachedPitch;
   private double cachedFov;
   private double yaw;
   private double pitch = 2.0;
   private double fov = 78.0;
   private double lastX = Double.NaN;
   private double lastY;
   private boolean orbital;
   private boolean waiting;
   private long sentAt;
   private NavigationInputGate input;
   private int activityTicks;
   private String error = "";

   public NavigationScreen(NavigationPackets.View session) {
      super(Component.translatable("navigation.rocketnautics.title"));
      this.session = session;
      this.sourceName = NavigationTargets.name(session.source());
      NavigationTargets.Body initial = NavigationTargets.BODIES.get(1);
      if (!session.targets().contains(initial.surface())) {
         initial = NavigationTargets.BODIES
            .stream()
            .filter(b -> session.targets().contains(b.surface()) || b.hasOrbitChoice() && session.targets().contains(b.orbit()))
            .findFirst()
            .orElse(initial);
      }

      this.yaw = initial.yaw();
      this.pitch = initial.pitch();
      boolean startedInOrbit = NavigationTargets.isOrbit(session.source());
      boolean hasSurface = session.targets().contains(initial.surface());
      boolean hasOrbit = initial.hasOrbitChoice() && session.targets().contains(initial.orbit());
      this.orbital = hasOrbit && (!hasSurface || startedInOrbit);
   }

   protected void init() {
      this.lastX = Double.NaN;
      if (this.input == null) {
         this.input = new NavigationInputGate(Util.getMillis());
      }

      this.activityTicks = 0;
      NavigationClient.activity(this.session, true);
      GLFW.glfwSetInputMode(this.minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
   }

   public void removed() {
      NavigationClient.activity(this.session, false);
      GLFW.glfwSetInputMode(this.minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void mouseMoved(double x, double y) {
      if (Double.isFinite(this.lastX)) {
         double sensitivity = 0.18 + (Double)this.minecraft.options.sensitivity().get() * 0.35;
         this.yaw = StarMapMath.wrap(this.yaw + (x - this.lastX) * sensitivity);
         this.pitch = StarMapMath.pitch(this.pitch - (y - this.lastY) * sensitivity);
      }

      this.lastX = x;
      this.lastY = y;
   }

   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      this.fov = Math.clamp(this.fov - vertical * 4.0, 50.0, 100.0);
      return true;
   }

   public boolean keyPressed(int key, int scan, int mods) {
      switch (key) {
         case GLFW.GLFW_KEY_SPACE:
            return true;
         case GLFW.GLFW_KEY_A:
         case GLFW.GLFW_KEY_LEFT:
            this.yaw = StarMapMath.wrap(this.yaw - 5.0);
            return true;
         case GLFW.GLFW_KEY_D:
         case GLFW.GLFW_KEY_RIGHT:
            this.yaw = StarMapMath.wrap(this.yaw + 5.0);
            return true;
         case GLFW.GLFW_KEY_O:
         case GLFW.GLFW_KEY_TAB:
            this.toggleOrbit();
            return true;
         case GLFW.GLFW_KEY_S:
         case GLFW.GLFW_KEY_DOWN:
            this.pitch = StarMapMath.pitch(this.pitch - 5.0);
            return true;
         case GLFW.GLFW_KEY_W:
         case GLFW.GLFW_KEY_UP:
            this.pitch = StarMapMath.pitch(this.pitch + 5.0);
            return true;
         case GLFW.GLFW_KEY_ENTER:
         case GLFW.GLFW_KEY_KP_ENTER:
            if (this.input != null && this.input.enterPress()) {
               this.select();
            }

            return true;
         default:
            return super.keyPressed(key, scan, mods);
      }
   }

   public boolean mouseClicked(double x, double y, int button) {
      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         if (this.input != null && this.input.mousePress()) {
            this.select();
         }

         return true;
      } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
         this.toggleOrbit();
         return true;
      } else {
         return false;
      }
   }

   public boolean mouseReleased(double x, double y, int button) {
      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.input != null) {
         this.input.mouseRelease();
         return true;
      } else {
         return super.mouseReleased(x, y, button);
      }
   }

   public boolean keyReleased(int key, int scan, int mods) {
      if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && this.input != null) {
         this.input.enterRelease();
         return true;
      } else {
         return super.keyReleased(key, scan, mods);
      }
   }

   private void toggleOrbit() {
      NavigationTargets.Body body = this.focused();
      if (body != null && body.hasOrbitChoice()) {
         this.orbital = !this.orbital;
         this.error = "";
      }
   }

   private void project() {
      if (this.cachedWidth != this.width
         || this.cachedHeight != this.height
         || this.cachedYaw != this.yaw
         || this.cachedPitch != this.pitch
         || this.cachedFov != this.fov) {
         this.cachedWidth = this.width;
         this.cachedHeight = this.height;
         this.cachedYaw = this.yaw;
         this.cachedPitch = this.pitch;
         this.cachedFov = this.fov;
         StarMapMath.Camera camera = new StarMapMath.Camera(this.yaw, this.pitch, this.width, this.height, this.fov);
         this.visibleStars = 0;

         for (int i = 0; i < STARS.size(); i++) {
            StarMapMath.Point p = camera.project(STARS.get(i).direction);
            if (p != null && p.x() >= 0.0 && p.x() <= (double)this.width && p.y() >= 0.0 && p.y() <= (double)this.height) {
               this.starX[this.visibleStars] = (float)((int)p.x());
               this.starY[this.visibleStars] = (float)((int)p.y());
               this.starIndex[this.visibleStars++] = i;
            }
         }

         for (int i = 0; i < this.bodyPoints.length; i++) {
            StarMapMath.Point p = camera.project(BODY_DIRECTIONS[i]);
            this.bodyPoints[i] = p;
            this.bodyRadii[i] = p == null ? 0 : (int)Math.round(this.radius(NavigationTargets.BODIES.get(i), p));
         }
      }
   }

   private double radius(NavigationTargets.Body body, StarMapMath.Point p) {
      return Math.max(6.0, (double)body.radius() * Math.max(0.5, (double)this.height / 320.0) / Math.max(0.5, p.depth()));
   }

   public NavigationTargets.Body focused() {
      this.project();
      NavigationTargets.Body best = null;
      double score = Double.MAX_VALUE;

      for (int i = 0; i < this.bodyPoints.length; i++) {
         NavigationTargets.Body body = NavigationTargets.BODIES.get(i);
         StarMapMath.Point p = this.bodyPoints[i];
         if (p != null && StarMapMath.aimed(p, (double)(this.bodyRadii[i] + 3), this.width, this.height)) {
            double distance = Math.hypot(p.x() - (double)this.width / 2.0, p.y() - (double)this.height / 2.0);
            if (distance < score) {
               best = body;
               score = distance;
            }
         }
      }

      return best;
   }

   private void select() {
      if (!this.waiting) {
         NavigationTargets.Body body = this.focused();
         if (body != null) {
            ResourceLocation target = body.destination(this.orbital);
            if (target.equals(this.session.source())) {
               this.error = Component.translatable("navigation.rocketnautics.current_dimension").getString();
            } else {
               this.waiting = true;
               this.sentAt = Util.getMillis();
               this.error = "";
               PacketDistributor.sendToServer(new NavigationPackets.Select(this.session.token(), target, false));
            }
         }
      }
   }

   public void failure(String message) {
      this.waiting = false;
      this.error = message;
   }

   public void tick() {
      if (++this.activityTicks % 20 == 0) {
         NavigationClient.activity(this.session, true);
      }

      if (this.input != null) {
         long window = this.minecraft.getWindow().getWindow();
         boolean enterDown = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_ENTER) == GLFW.GLFW_PRESS
            || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_KP_ENTER) == GLFW.GLFW_PRESS;
         this.input.sample(GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS, enterDown, Util.getMillis());
      }

      if (this.waiting && Util.getMillis() - this.sentAt > 6000L) {
         this.failure(Component.translatable("navigation.rocketnautics.timeout").getString());
      }
   }

   public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
      this.project();
      g.fillGradient(0, 0, this.width, this.height, 0xFF02050C, 0xFF080F20);
      this.drawStars(g);
      NavigationTargets.Body focus = this.focused();
      this.rotation.advance(focus == null ? -1 : NavigationTargets.BODIES.indexOf(focus), Util.getMillis());

      for (int i = 0; i < this.bodyPoints.length; i++) {
         NavigationTargets.Body body = NavigationTargets.BODIES.get(i);
         StarMapMath.Point p = this.bodyPoints[i];
         if (p != null) {
            int r = this.bodyRadii[i];
            int x = (int)Math.round(p.x());
            int y = (int)Math.round(p.y());
            if (x + r >= 0 && x - r <= this.width && y + r >= 0 && y - r <= this.height) {
               NavigationSprites.draw(g, body, x, y, r, body == focus, this.rotation.phase(i));
               if (body == focus || this.width >= 350) {
                  String label = body.name();
                  g.drawCenteredString(this.font, label, x, y + r + 7, body == focus ? 0xFFFFD35B : 0xFF8793A9);
               }
            }
         }
      }

      int cx = this.width / 2;
      int cy = this.height / 2;
      int color = focus == null ? 0xFFB5C0D3 : 0xFFFFD35B;
      g.fill(cx - 5, cy, cx - 2, cy + 1, color);
      g.fill(cx + 3, cy, cx + 6, cy + 1, color);
      g.fill(cx, cy - 5, cx + 1, cy - 2, color);
      g.fill(cx, cy + 3, cx + 1, cy + 6, color);
      g.fillGradient(0, 0, this.width, Math.min(62, this.height / 4), 0xDC02050C, 0x0002050C);
      if (this.height >= 230) {
         g.drawCenteredString(this.font, Component.translatable("navigation.rocketnautics.header", this.sourceName), cx, 15, 0xFF6FB89D);
      }

      int footer = Math.max(55, this.height - 74);
      g.fillGradient(0, footer - 16, this.width, this.height, 0x0002050C, 0xFA02050C);
      String line = focus == null ? "" : NavigationTargets.name(focus.destination(this.orbital));
      boolean available = focus != null && this.session.targets().contains(focus.destination(this.orbital));
      if (this.waiting || !line.isEmpty()) {
         Component status = this.waiting ? Component.translatable("navigation.rocketnautics.aligning") : Component.literal(line);
         g.drawCenteredString(this.font, status, cx, footer, available ? 0xFFFFD35B : 0xFFD4DEEF);
      }

      boolean earth = focus != null && focus.hasOrbitChoice();
      if (earth) {
         Component mode = Component.translatable(this.orbital ? "navigation.rocketnautics.mode.orbit" : "navigation.rocketnautics.mode.surface");
         g.drawCenteredString(this.font, Component.translatable("navigation.rocketnautics.toggle_mode", mode), cx, footer + 16, 0xFFB4C4DE);
      }

      if (!this.error.isEmpty()) {
         List<FormattedCharSequence> lines = this.font.split(Component.literal(this.error), Math.max(80, this.width - 30));
         int lineHeight = this.font.lineHeight + 1;
         int startY = footer - 14 - (lines.size() - 1) * lineHeight;
         for (int i = 0; i < lines.size(); i++) {
            g.drawCenteredString(this.font, lines.get(i), cx, startY + i * lineHeight, 0xFFE89A80);
         }
      }

      if (this.height >= 200) {
         g.drawCenteredString(
            this.font,
            Component.translatable(this.width < 400 ? "navigation.rocketnautics.controls.compact" : "navigation.rocketnautics.controls"),
            cx,
            this.height - 20,
            0xFF7C8DA9
         );
      }
   }

   private void drawStars(GuiGraphics g) {
      if (this.visibleStars != 0) {
         g.flush();
         RenderSystem.setShader(GameRenderer::getPositionColorShader);
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
         Matrix4f matrix = g.pose().last().pose();

         for (int i = 0; i < this.visibleStars; i++) {
            NavigationScreen.Star star = STARS.get(this.starIndex[i]);
            float x = this.starX[i];
            float y = this.starY[i];
            float size = (float)star.size;
            b.addVertex(matrix, x, y, 0.0F).setColor(star.color);
            b.addVertex(matrix, x, y + size, 0.0F).setColor(star.color);
            b.addVertex(matrix, x + size, y + size, 0.0F).setColor(star.color);
            b.addVertex(matrix, x + size, y, 0.0F).setColor(star.color);
         }

         BufferUploader.drawWithShader(b.buildOrThrow());
      }
   }

   private static List<NavigationScreen.Star> stars() {
      Random random = new Random(83929268834892L);
      ArrayList<NavigationScreen.Star> result = new ArrayList<>();

      for (int i = 0; i < 1800; i++) {
         double yaw = random.nextDouble() * 360.0;
         double pitch = Math.toDegrees(Math.asin(random.nextDouble() * 2.0 - 1.0));
         int light = 85 + random.nextInt(125);
         int color = 0xFF000000 | light << 16 | Math.min(255, light + 10) << 8 | Math.min(255, light + 25);
         result.add(new NavigationScreen.Star(StarMapMath.direction(yaw, pitch), color, random.nextInt(40) == 0 ? 2 : 1));
      }

      return List.copyOf(result);
   }

   private static record Star(double[] direction, int color, int size) {
   }
}
