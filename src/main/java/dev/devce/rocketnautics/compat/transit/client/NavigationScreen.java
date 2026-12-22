package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.NavigationPackets;
import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import dev.devce.rocketnautics.registry.RocketSounds;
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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public final class NavigationScreen extends Screen {
   private static final List<NavigationScreen.Star> STARS = stars();
   private static final List<NavigationScreen.NebulaPuff> NEBULAE = nebulae();
   private static final double[] SUN_DIRECTION = StarMapMath.direction(162.0, 24.0);
   private static final double[][] ECLIPTIC_RING = ringDirections(0.0, 72);
   private static final double[][][] MERIDIAN_ARCS = meridianDirections();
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
   private final float[] nebX = new float[NEBULAE.size()];
   private final float[] nebY = new float[NEBULAE.size()];
   private final float[] nebRadius = new float[NEBULAE.size()];
   private final int[] nebIndex = new int[NEBULAE.size()];
   private final StarMapMath.Point[] bodyPoints = new StarMapMath.Point[NavigationTargets.BODIES.size()];
   private final int[] bodyRadii = new int[NavigationTargets.BODIES.size()];
   private int visibleStars;
   private int visibleNebulae;
   private StarMapMath.Point sunPoint;
   private StarMapMath.Camera cachedCamera;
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
   private Boolean manualOrbitOverride;
   private NavigationTargets.Body lastFocusedBody;
   private static final long DRIVE_ENGAGE_HOLD_MS = 1300L;
   private boolean waiting;
   private long sentAt;
   private ResourceLocation pendingTarget;
   private long engageAt;
   private NavigationInputGate input;
   private int activityTicks;
   private String error = "";
   private int previousCursorMode = GLFW.GLFW_CURSOR_NORMAL;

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
      long window = this.minecraft.getWindow().getWindow();
      this.previousCursorMode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
      GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
   }

   public void removed() {
      this.pendingTarget = null;
      this.waiting = false;
      NavigationClient.activity(this.session, false);
      int restore = this.previousCursorMode == GLFW.GLFW_CURSOR_DISABLED ? GLFW.GLFW_CURSOR_NORMAL : this.previousCursorMode;
      GLFW.glfwSetInputMode(this.minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, restore);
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
      // M-74: Only zoom when scrolling over the main star-map viewport (exclude header/footer bars)
      if (y < 28.0 || y > this.height - 46.0) {
         return false;
      }
      this.fov = Math.clamp(this.fov - vertical * 4.0, 50.0, 100.0);
      return true;
   }

   public boolean keyPressed(int key, int scan, int mods) {
      switch (key) {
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
         return super.mouseClicked(x, y, button);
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
         boolean current = this.effectiveOrbital(body);
         this.orbital = !current;
         this.manualOrbitOverride = this.orbital;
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
         this.cachedCamera = camera;
         this.visibleStars = 0;

         for (int i = 0; i < STARS.size(); i++) {
            StarMapMath.Point p = camera.project(STARS.get(i).direction);
            if (p != null && p.x() >= -2.0 && p.x() <= (double)this.width + 2.0 && p.y() >= -2.0 && p.y() <= (double)this.height + 2.0) {
               this.starX[this.visibleStars] = (float)Math.floor(p.x());
               this.starY[this.visibleStars] = (float)Math.floor(p.y());
               this.starIndex[this.visibleStars++] = i;
            }
         }

         this.visibleNebulae = 0;
         float fovScale = (float)(Math.max(this.width, this.height) / Math.max(45.0, this.fov));
         for (int i = 0; i < NEBULAE.size(); i++) {
            NavigationScreen.NebulaPuff puff = NEBULAE.get(i);
            StarMapMath.Point p = camera.project(puff.direction);
            if (p != null) {
               float r = puff.radius * fovScale / (float)Math.max(0.45, p.depth());
               if (p.x() + r >= 0.0 && p.x() - r <= (double)this.width && p.y() + r >= 0.0 && p.y() - r <= (double)this.height) {
                  this.nebX[this.visibleNebulae] = (float)p.x();
                  this.nebY[this.visibleNebulae] = (float)p.y();
                  this.nebRadius[this.visibleNebulae] = r;
                  this.nebIndex[this.visibleNebulae++] = i;
               }
            }
         }

         this.sunPoint = camera.project(SUN_DIRECTION);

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
      AimTarget aim = this.aimTarget();
      return aim == null ? null : aim.body();
   }

   private AimTarget aimTarget() {
      this.project();
      NavigationTargets.Body best = null;
      boolean bestOrbit = false;
      double score = Double.MAX_VALUE;

      for (int i = 0; i < this.bodyPoints.length; i++) {
         NavigationTargets.Body body = NavigationTargets.BODIES.get(i);
         StarMapMath.Point p = this.bodyPoints[i];
         if (p != null) {
            double r = this.bodyRadii[i];
            double ringR = body.hasOrbitChoice() ? NavigationSprites.orbitRingRadius(this.bodyRadii[i]) + 5.0 : r + 3.0;
            double distance = Math.hypot(p.x() - (double)this.width / 2.0, p.y() - (double)this.height / 2.0);
            if (distance <= ringR && distance < score) {
               best = body;
               bestOrbit = body.hasOrbitChoice() && distance > r * 1.02;
               score = distance;
            }
         }
      }

      return best == null ? null : new AimTarget(best, bestOrbit);
   }

   private boolean effectiveOrbital(NavigationTargets.Body body) {
      if (body == null || !body.hasOrbitChoice()) {
         return false;
      }
      AimTarget aim = this.aimTarget();
      if (body != this.lastFocusedBody) {
         this.lastFocusedBody = body;
         this.manualOrbitOverride = null;
      }
      if (this.manualOrbitOverride != null) {
         return this.manualOrbitOverride;
      }
      return aim != null && aim.body() == body ? aim.orbit() : this.orbital;
   }

   private void playUiSound(net.minecraft.sounds.SoundEvent sound, float volume) {
      if (this.minecraft != null) {
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0F, volume));
      }
   }

   private void select() {
      if (!this.waiting) {
         NavigationTargets.Body body = this.focused();
         if (body != null) {
            ResourceLocation target = body.destination(this.effectiveOrbital(body));
            if (target.equals(this.session.source())) {
               this.error = Component.translatable("navigation.rocketnautics.current_dimension").getString();
               this.playUiSound(RocketSounds.CANNOT_DO_THAT.get(), 0.85F);
            } else if (this.session.targets().contains(target)) {
               this.waiting = true;
               this.pendingTarget = target;
               this.engageAt = Util.getMillis() + DRIVE_ENGAGE_HOLD_MS;
               this.sentAt = this.engageAt;
               this.error = "";
               this.playUiSound(RocketSounds.DRIVE_ACTIVE.get(), 0.85F);
            } else {
               this.waiting = true;
               this.pendingTarget = null;
               this.sentAt = Util.getMillis();
               this.error = "";
               PacketDistributor.sendToServer(new NavigationPackets.Select(this.session.token(), target, false));
            }
         }
      }
   }

   public void failure(String message) {
      // Ignore stale or unsolicited server failure packets when not actively awaiting a server response
      if (!this.waiting || this.pendingTarget != null) {
         return;
      }
      this.waiting = false;
      this.error = message;
      this.playUiSound(RocketSounds.CANNOT_DO_THAT.get(), 0.85F);
   }

   public void tick() {
      if (++this.activityTicks % 20 == 0) {
         NavigationClient.activity(this.session, true);
      }

      long now = Util.getMillis();
      if (this.pendingTarget != null && now >= this.engageAt) {
         ResourceLocation target = this.pendingTarget;
         this.pendingTarget = null;
         this.sentAt = now;
         PacketDistributor.sendToServer(new NavigationPackets.Select(this.session.token(), target, false));
      }

      if (this.input != null) {
         long window = this.minecraft.getWindow().getWindow();
         boolean enterDown = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_ENTER) == GLFW.GLFW_PRESS
            || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_KP_ENTER) == GLFW.GLFW_PRESS;
         this.input.sample(GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS, enterDown, now);
      }

      if (this.waiting && this.pendingTarget == null && now - this.sentAt > 6000L) {
         this.failure(Component.translatable("navigation.rocketnautics.timeout").getString());
      }
   }

   public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
      this.project();
      g.fillGradient(0, 0, this.width, this.height, 0xFF02040A, 0xFF060B18);
      this.drawNebulae(g);
      this.drawCelestialGrid(g);
      this.drawStars(g);
      this.drawSun(g);
      NavigationTargets.Body focus = this.focused();
      if (focus == null) {
         this.lastFocusedBody = null;
         this.manualOrbitOverride = null;
      }
      boolean focusOrbital = this.effectiveOrbital(focus);
      this.rotation.advance(focus == null ? -1 : NavigationTargets.BODIES.indexOf(focus), Util.getMillis());

      for (int i = 0; i < this.bodyPoints.length; i++) {
         NavigationTargets.Body body = NavigationTargets.BODIES.get(i);
         StarMapMath.Point p = this.bodyPoints[i];
         if (p != null) {
            int r = this.bodyRadii[i];
            int ringMargin = (int)Math.ceil(NavigationSprites.orbitRingRadius(r)) + 4;
            int x = (int)Math.round(p.x());
            int y = (int)Math.round(p.y());
            if (x + ringMargin >= 0 && x - ringMargin <= this.width && y + ringMargin >= 0 && y - ringMargin <= this.height) {
               NavigationSprites.draw(g, body, x, y, r, body == focus, body == focus && focusOrbital, this.rotation.phase(i));
               if (body == focus || this.width >= 350) {
                  String label = body.name();
                  g.drawCenteredString(this.font, label, x, y + r + 11, body == focus ? 0xFFFFD35B : 0xFF8793A9);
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
         String headerKey = NavigationTargets.isOrbit(this.session.source())
            ? "navigation.rocketnautics.header.orbit"
            : "navigation.rocketnautics.header";
         g.drawCenteredString(this.font, Component.translatable(headerKey, this.sourceName), cx, 15, 0xFF6FB89D);
      }

      int footer = Math.max(this.height >= 230 ? 36 : 16, this.height - 74);
      if (this.height < 200) {
         footer = Math.max(12, this.height - 46);
      }
      g.fillGradient(0, footer - 16, this.width, this.height, 0x0002050C, 0xFA02050C);
      String line = focus == null ? "" : NavigationTargets.name(focus.destination(focusOrbital));
      boolean available = focus != null && this.session.targets().contains(focus.destination(focusOrbital));
      if (this.waiting || !line.isEmpty()) {
         Component status = this.waiting ? Component.translatable("navigation.rocketnautics.aligning") : Component.literal(line);
         g.drawCenteredString(this.font, status, cx, footer, available ? 0xFFFFD35B : 0xFFD4DEEF);
      }

      boolean hasOrbit = focus != null && focus.hasOrbitChoice();
      if (hasOrbit && footer + 16 + this.font.lineHeight < this.height - 22) {
         Component mode = Component.translatable(focusOrbital ? "navigation.rocketnautics.mode.orbit" : "navigation.rocketnautics.mode.surface");
         g.drawCenteredString(this.font, Component.translatable("navigation.rocketnautics.toggle_mode", mode), cx, footer + 16, 0xFFB4C4DE);
      }

      if (!this.error.isEmpty()) {
         List<FormattedCharSequence> lines = this.font.split(Component.literal(this.error), Math.max(80, this.width - 30));
         int lineHeight = this.font.lineHeight + 1;
         int minTop = this.height >= 230 ? 32 : 8;
         int startY = Math.max(minTop, footer - 14 - (lines.size() - 1) * lineHeight);
         for (int i = 0; i < lines.size(); i++) {
            int drawY = startY + i * lineHeight;
            if (drawY + this.font.lineHeight >= footer) break;
            g.drawCenteredString(this.font, lines.get(i), cx, drawY, 0xFFE89A80);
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

   private void drawNebulae(GuiGraphics g) {
      if (this.visibleNebulae == 0) {
         return;
      }
      g.flush();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA, org.lwjgl.opengl.GL11.GL_ONE);
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      BufferBuilder b = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      Matrix4f matrix = g.pose().last().pose();
      final int sides = 12;

      for (int i = 0; i < this.visibleNebulae; i++) {
         NavigationScreen.NebulaPuff puff = NEBULAE.get(this.nebIndex[i]);
         float cx = this.nebX[i];
         float cy = this.nebY[i];
         float rx = this.nebRadius[i] * puff.aspect;
         float ry = this.nebRadius[i];

         for (int s = 0; s < sides; s++) {
            double a0 = (Math.PI * 2.0) * (double)s / (double)sides;
            double a1 = (Math.PI * 2.0) * (double)(s + 1) / (double)sides;
            float x0 = cx + (float)Math.cos(a0) * rx;
            float y0 = cy + (float)Math.sin(a0) * ry;
            float x1 = cx + (float)Math.cos(a1) * rx;
            float y1 = cy + (float)Math.sin(a1) * ry;
            b.addVertex(matrix, cx, cy, 0.0F).setColor(puff.r, puff.g, puff.b, puff.alpha);
            b.addVertex(matrix, x0, y0, 0.0F).setColor(puff.r, puff.g, puff.b, 0);
            b.addVertex(matrix, x1, y1, 0.0F).setColor(puff.r, puff.g, puff.b, 0);
         }
      }

      BufferUploader.drawWithShader(b.buildOrThrow());
      RenderSystem.defaultBlendFunc();
      RenderSystem.enableCull();
      RenderSystem.disableBlend();
   }

   private void drawCelestialGrid(GuiGraphics g) {
      if (this.cachedCamera == null) {
         return;
      }
      g.flush();
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      Matrix4f matrix = g.pose().last().pose();
      boolean hasQuads = false;

      hasQuads |= appendSkyCurve(b, matrix, this.cachedCamera, ECLIPTIC_RING, true, 0.55F, 118, 168, 224, 28);
      for (double[][] arc : MERIDIAN_ARCS) {
         hasQuads |= appendSkyCurve(b, matrix, this.cachedCamera, arc, false, 0.45F, 92, 132, 186, 16);
      }

      if (hasQuads) {
         BufferUploader.drawWithShader(b.buildOrThrow());
      } else {
         b.build();
      }
      RenderSystem.enableCull();
      RenderSystem.disableBlend();
   }

   private boolean appendSkyCurve(
      BufferBuilder b, Matrix4f matrix, StarMapMath.Camera camera, double[][] dirs, boolean closed, float halfWidth, int r, int gr, int bl, int a
   ) {
      boolean added = false;
      int segs = closed ? dirs.length : dirs.length - 1;
      for (int i = 0; i < segs; i++) {
         StarMapMath.Point p0 = camera.project(dirs[i]);
         StarMapMath.Point p1 = camera.project(dirs[(i + 1) % dirs.length]);
         if (p0 == null || p1 == null) {
            continue;
         }
         float x0 = (float)p0.x();
         float y0 = (float)p0.y();
         float x1 = (float)p1.x();
         float y1 = (float)p1.y();
         float dx = x1 - x0;
         float dy = y1 - y0;
         float len = (float)Math.hypot(dx, dy);
         if (len < 0.5F || len > Math.max(this.width, this.height) * 0.75F) {
            continue;
         }
         float nx = -dy / len * halfWidth;
         float ny = dx / len * halfWidth;
         b.addVertex(matrix, x0 - nx, y0 - ny, 0.0F).setColor(r, gr, bl, a);
         b.addVertex(matrix, x0 + nx, y0 + ny, 0.0F).setColor(r, gr, bl, a);
         b.addVertex(matrix, x1 + nx, y1 + ny, 0.0F).setColor(r, gr, bl, a);
         b.addVertex(matrix, x1 - nx, y1 - ny, 0.0F).setColor(r, gr, bl, a);
         added = true;
      }
      return added;
   }

   private void drawSun(GuiGraphics g) {
      if (this.sunPoint == null) {
         return;
      }
      float sx = (float)this.sunPoint.x();
      float sy = (float)this.sunPoint.y();
      float scale = (float)Math.max(0.6, (double)this.height / 320.0) / (float)Math.max(0.5, this.sunPoint.depth());
      float glowR = 54.0F * scale;
      if (sx + glowR < 0.0F || sx - glowR > (float)this.width || sy + glowR < 0.0F || sy - glowR > (float)this.height) {
         return;
      }

      g.flush();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA, org.lwjgl.opengl.GL11.GL_ONE);
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      Matrix4f matrix = g.pose().last().pose();

      // Soft radial corona
      BufferBuilder glow = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      final int sides = 20;
      float[] radii = new float[]{glowR, glowR * 0.45F};
      int[][] colors = new int[][]{{255, 188, 92, 68}, {255, 240, 190, 155}};
      for (int layer = 0; layer < radii.length; layer++) {
         float rad = radii[layer];
         int[] c = colors[layer];
         for (int s = 0; s < sides; s++) {
            double a0 = (Math.PI * 2.0) * (double)s / (double)sides;
            double a1 = (Math.PI * 2.0) * (double)(s + 1) / (double)sides;
            glow.addVertex(matrix, sx, sy, 0.0F).setColor(c[0], c[1], c[2], c[3]);
            glow.addVertex(matrix, sx + (float)Math.cos(a0) * rad, sy + (float)Math.sin(a0) * rad, 0.0F).setColor(c[0], c[1], c[2], 0);
            glow.addVertex(matrix, sx + (float)Math.cos(a1) * rad, sy + (float)Math.sin(a1) * rad, 0.0F).setColor(c[0], c[1], c[2], 0);
         }
      }
      BufferUploader.drawWithShader(glow.buildOrThrow());

      // Crisp Minecraft-style square sun core
      RenderSystem.defaultBlendFunc();
      float core = Math.max(3.5F, 6.0F * scale);
      BufferBuilder quad = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      quad.addVertex(matrix, sx - core, sy - core, 0.0F).setColor(255, 250, 224, 255);
      quad.addVertex(matrix, sx - core, sy + core, 0.0F).setColor(255, 250, 224, 255);
      quad.addVertex(matrix, sx + core, sy + core, 0.0F).setColor(255, 250, 224, 255);
      quad.addVertex(matrix, sx + core, sy - core, 0.0F).setColor(255, 250, 224, 255);
      BufferUploader.drawWithShader(quad.buildOrThrow());

      RenderSystem.enableCull();
      RenderSystem.disableBlend();
   }

   private void drawStars(GuiGraphics g) {
      if (this.visibleStars != 0) {
         g.flush();
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         RenderSystem.setShader(GameRenderer::getPositionColorShader);
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
         Matrix4f matrix = g.pose().last().pose();
         double t = (double)Util.getMillis() * 0.0022;

         for (int i = 0; i < this.visibleStars; i++) {
            NavigationScreen.Star star = STARS.get(this.starIndex[i]);
            float x = this.starX[i];
            float y = this.starY[i];
            float size = (float)star.size;
            double twinkle = 0.78 + 0.22 * Math.sin(t * star.twinkleSpeed + star.twinklePhase);
            int alpha = Math.clamp((int)Math.round((double)star.alpha * twinkle), 40, 255);
            int color = (alpha << 24) | (star.rgb & 0x00FFFFFF);
            b.addVertex(matrix, x, y, 0.0F).setColor(color);
            b.addVertex(matrix, x, y + size, 0.0F).setColor(color);
            b.addVertex(matrix, x + size, y + size, 0.0F).setColor(color);
            b.addVertex(matrix, x + size, y, 0.0F).setColor(color);

            if (star.flare) {
               int flareColor = ((alpha / 2) << 24) | (star.rgb & 0x00FFFFFF);
               float fx = x + size * 0.5F;
               float fy = y + size * 0.5F;
               float arm = size + 1.5F;
               b.addVertex(matrix, fx - arm, fy - 0.5F, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx - arm, fy + 0.5F, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx + arm, fy + 0.5F, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx + arm, fy - 0.5F, 0.0F).setColor(flareColor);

               b.addVertex(matrix, fx - 0.5F, fy - arm, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx - 0.5F, fy + arm, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx + 0.5F, fy + arm, 0.0F).setColor(flareColor);
               b.addVertex(matrix, fx + 0.5F, fy - arm, 0.0F).setColor(flareColor);
            }
         }

         BufferUploader.drawWithShader(b.buildOrThrow());
         RenderSystem.disableBlend();
      }
   }

   private static double[] galacticDirection(double lonDeg, double latDeg) {
      // Tilt the Milky Way galactic plane ~34 deg relative to the ecliptic
      double[] base = StarMapMath.direction(lonDeg, latDeg);
      double tilt = Math.toRadians(34.0);
      double cos = Math.cos(tilt);
      double sin = Math.sin(tilt);
      double x = base[0];
      double y = base[1] * cos - base[2] * sin;
      double z = base[1] * sin + base[2] * cos;
      return new double[]{x, y, z};
   }

   private static List<NavigationScreen.NebulaPuff> nebulae() {
      Random random = new Random(441928374651L);
      ArrayList<NavigationScreen.NebulaPuff> result = new ArrayList<>();

      // Tilted Milky Way galactic band wrapping 360 degrees
      for (int i = 0; i < 78; i++) {
         double lon = (double)i / 78.0 * 360.0 + (random.nextDouble() - 0.5) * 8.0;
         double lat = random.nextGaussian() * 7.5;
         double[] dir = galacticDirection(lon, lat);
         int palette = random.nextInt(4);
         int r;
         int g;
         int b;
         if (palette == 0) {
            r = 44; g = 74; b = 148;
         } else if (palette == 1) {
            r = 66; g = 52; b = 138;
         } else if (palette == 2) {
            r = 38; g = 92; b = 128;
         } else {
            r = 104; g = 68; b = 116;
         }
         float radius = 14.0F + random.nextFloat() * 14.0F;
         float aspect = 1.15F + random.nextFloat() * 0.65F;
         int alpha = 14 + random.nextInt(15);
         result.add(new NavigationScreen.NebulaPuff(dir, radius, aspect, r, g, b, alpha));
      }

      // Three distinct deep-space nebula pockets in different sky regions
      double[][] pockets = new double[][]{
         {-78.0, 22.0, 42, 128, 152},   // Teal-cyan lagoon nebula
         {48.0, -24.0, 124, 62, 146},   // Amethyst-violet nebula
         {-148.0, -14.0, 148, 86, 78}   // Warm rose-amber nebula
      };
      for (double[] pocket : pockets) {
         for (int i = 0; i < 12; i++) {
            double yaw = pocket[0] + random.nextGaussian() * 11.0;
            double pitch = Math.clamp(pocket[1] + random.nextGaussian() * 8.0, -82.0, 82.0);
            float radius = 12.0F + random.nextFloat() * 14.0F;
            float aspect = 1.0F + random.nextFloat() * 0.45F;
            int alpha = 14 + random.nextInt(16);
            result.add(new NavigationScreen.NebulaPuff(
               StarMapMath.direction(yaw, pitch), radius, aspect, (int)pocket[2], (int)pocket[3], (int)pocket[4], alpha
            ));
         }
      }

      return List.copyOf(result);
   }

   private static double[][] ringDirections(double pitchDeg, int segments) {
      double[][] dirs = new double[segments][];
      for (int i = 0; i < segments; i++) {
         dirs[i] = StarMapMath.direction((double)i * 360.0 / (double)segments, pitchDeg);
      }
      return dirs;
   }

   private static double[][][] meridianDirections() {
      int meridians = 6;
      int steps = 25;
      double[][][] arcs = new double[meridians][steps][];
      for (int m = 0; m < meridians; m++) {
         double yaw = (double)m * (360.0 / (double)meridians);
         for (int s = 0; s < steps; s++) {
            double pitch = -72.0 + (double)s * (144.0 / (double)(steps - 1));
            arcs[m][s] = StarMapMath.direction(yaw, pitch);
         }
      }
      return arcs;
   }

   private static List<NavigationScreen.Star> stars() {
      Random random = new Random(83929268834892L);
      ArrayList<NavigationScreen.Star> result = new ArrayList<>();
      int[] spectralTints = new int[]{
         0xEEF4FF, // White
         0xCFE2FF, // Blue-white
         0xA8CCFF, // Ice blue
         0xFFF2D4, // Pale gold
         0xFFD49E, // Warm amber
         0xFFCECE  // Pale rose
      };

      for (int i = 0; i < 2400; i++) {
         double[] dir;
         boolean galactic = i < 950;
         if (galactic) {
            double lon = random.nextDouble() * 360.0;
            double lat = Math.clamp(random.nextGaussian() * 10.5, -80.0, 80.0);
            dir = galacticDirection(lon, lat);
         } else {
            double yaw = random.nextDouble() * 360.0;
            double pitch = Math.toDegrees(Math.asin(random.nextDouble() * 2.0 - 1.0));
            dir = StarMapMath.direction(yaw, pitch);
         }

         int tint = spectralTints[random.nextInt(spectralTints.length)];
         float brightness = galactic ? (0.48F + random.nextFloat() * 0.52F) : (0.38F + random.nextFloat() * 0.62F);
         int r = Math.clamp((int)((float)(tint >> 16 & 0xFF) * brightness), 30, 255);
         int g = Math.clamp((int)((float)(tint >> 8 & 0xFF) * brightness), 30, 255);
         int b = Math.clamp((int)((float)(tint & 0xFF) * brightness), 30, 255);
         int rgb = (r << 16) | (g << 8) | b;
         int alpha = 135 + random.nextInt(120);
         int size = random.nextInt(38) == 0 ? 2 : 1;
         boolean flare = size == 2 && random.nextInt(4) == 0;
         float speed = 0.6F + random.nextFloat() * 1.8F;
         float phase = random.nextFloat() * (float)(Math.PI * 2.0);
         result.add(new NavigationScreen.Star(dir, rgb, alpha, size, flare, speed, phase));
      }

      return List.copyOf(result);
   }

   private static record Star(double[] direction, int rgb, int alpha, int size, boolean flare, float twinkleSpeed, float twinklePhase) {
   }

   private static record NebulaPuff(double[] direction, float radius, float aspect, int r, int g, int b, int alpha) {
   }

   private static record AimTarget(NavigationTargets.Body body, boolean orbit) {
   }
}
