package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.AscentPayload;
import dev.devce.rocketnautics.compat.transit.TransitService;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig.Type;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class FlightAtmosphere {
   private static final ModConfigSpec SPEC;
   private static final BooleanValue SKY;
   private static final BooleanValue SOUND;
   private static final BooleanValue MOON_HORIZON;
   private static final DoubleValue VOLUME;
   private static final List<FlightAtmosphere.Dot> STARS = createStars();
   private static float strength;
   private static float previousStrength;
   private static ResourceLocation lastDimension;
   private static FlightAtmosphere.OrbitHum hum;

   static void initialize(IEventBus bus, ModContainer container) {
      container.registerConfig(Type.CLIENT, SPEC, "cosmonautics-atmosphere-client.toml");
      NeoForge.EVENT_BUS.addListener(FlightAtmosphere::tick);
      NeoForge.EVENT_BUS.addListener(FlightAtmosphere::renderSky);
   }

   static void receive(AscentPayload p) {
      if (p.valid()) {
         if (!p.dimension().equals(lastDimension)) {
            previousStrength = 0.0F;
            strength = 0.0F;
         }

         lastDimension = p.dimension();
      }
   }

   private static void tick(Post event) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         reset();
      } else if (!mc.isPaused()) {
         AscentPayload p = AscentHud.current();
         float target = p == null ? 0.0F : (float)p.progress();
         target = target * target * (3.0F - 2.0F * target);
         previousStrength = strength;
         strength = strength + (target - strength) * 0.12F;
         if (strength < 0.001F) {
            strength = 0.0F;
         }

         if (hum == null && SOUND.get() && VOLUME.get() > 0.0 && strength > 0.025F) {
            hum = new FlightAtmosphere.OrbitHum();
            mc.getSoundManager().play(hum);
         }

         if (hum != null && hum.isStopped()) {
            hum = null;
         }
      }
   }

   private static void renderSky(RenderLevelStageEvent event) {
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc.level;
      if (event.getStage() == Stage.AFTER_SKY
         && SKY.get()
         && strength > 0.001F
         && level != null
         && darkensSky(level.dimension().location())
         && event.getCamera().getFluidInCamera() == FogType.NONE) {
         float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
         float fade = previousStrength + (strength - previousStrength) * partial;
         Matrix4f matrix = new Matrix4f(event.getModelViewMatrix());
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShader(GameRenderer::getPositionColorShader);
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

         try {
            BufferBuilder veil = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            float opacity = Math.clamp(fade / 0.84F, 0.0F, 1.0F);
            opacity = opacity * opacity * (3.0F - 2.0F * opacity);
            int alpha = Math.round(opacity * 255.0F);

            for (int lat = 0; lat < 8; lat++) {
               for (int lon = 0; lon < 24; lon++) {
                  skyVertex(veil, matrix, lat, lon, alpha);
                  skyVertex(veil, matrix, lat + 1, lon, alpha);
                  skyVertex(veil, matrix, lat + 1, lon + 1, alpha);
                  skyVertex(veil, matrix, lat, lon + 1, alpha);
               }
            }

            BufferUploader.drawWithShader(veil.buildOrThrow());

            matrix.rotateY((float)Math.toRadians(-90.0)).rotateX(level.getTimeOfDay(partial) * (float) (Math.PI * 2));
            BufferBuilder b = Tesselator.getInstance().begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            for (FlightAtmosphere.Dot star : STARS) {
               star.draw(b, matrix, fade);
            }

            BufferUploader.drawWithShader(b.buildOrThrow());
         } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
         }
      }
   }

   private static boolean darkensSky(ResourceLocation dimension) {
      return dimension.equals(Level.OVERWORLD.location());
   }

   public static float moonBackdropFade(ClientLevel level, double altitude) {
      if (MOON_HORIZON.get() && level.dimension().equals(TransitService.MOON)) {
         double progress = Math.clamp((altitude - (double)level.getMaxBuildHeight()) / 128.0, 0.0, 1.0);
         return (float)(progress * progress * (3.0 - 2.0 * progress));
      } else {
         return 0.0F;
      }
   }

   private static void skyVertex(BufferBuilder b, Matrix4f m, int lat, int lon, int alpha) {
      double pitch = (-Math.PI / 2) + (double)lat * Math.PI / 8.0;
      double yaw = (double)lon * Math.PI * 2.0 / 24.0;
      b.addVertex(m, (float)(Math.cos(pitch) * Math.cos(yaw) * 100.0), (float)(Math.sin(pitch) * 100.0), (float)(Math.cos(pitch) * Math.sin(yaw) * 100.0))
         .setColor(0, 0, 0, alpha);
   }

   private static FlightAtmosphere.Dot dot(Vector3f direction, float size, int color, float opacity) {
      Vector3f normal = new Vector3f(direction).normalize();
      Vector3f right = new Vector3f(normal)
         .cross(Math.abs(normal.y) > 0.9F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F))
         .normalize()
         .mul(size);
      Vector3f up = new Vector3f(right).cross(normal).normalize().mul(size);
      return new FlightAtmosphere.Dot(normal.mul(100.0F), right, up, color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, opacity);
   }

   private static List<FlightAtmosphere.Dot> createStars() {
      Random random = new Random(83929268834892L);
      ArrayList<FlightAtmosphere.Dot> result = new ArrayList<>();

      for (int i = 0; i < 680; i++) {
         Vector3f direction = new Vector3f((float)random.nextGaussian(), (float)random.nextGaussian(), (float)random.nextGaussian());
         int color = i % 13 == 0 ? 13163250 : (i % 17 == 0 ? 15655110 : 14804718);
         result.add(dot(direction, 0.035F + random.nextFloat() * 0.085F, color, 0.35F + random.nextFloat() * 0.5F));
         if (i % 53 == 0) {
            result.add(dot(direction, 0.22F, color, 0.045F));
         }
      }

      for (int galaxy = 0; galaxy < 3; galaxy++) {
         Vector3f center = new Vector3f((float)Math.cos((double)galaxy * 2.1), 0.35F + (float)galaxy * 0.12F, (float)Math.sin((double)galaxy * 2.1))
            .normalize();
         Vector3f right = new Vector3f(center).cross(0.0F, 1.0F, 0.0F).normalize();
         Vector3f up = new Vector3f(right).cross(center).normalize();

         for (int ix = 0; ix < 95; ix++) {
            float r = (float)Math.sqrt(random.nextDouble()) * 0.047F;
            double angle = (double)(ix % 2) * Math.PI + (double)(r * 120.0F) + random.nextGaussian() * 0.24;
            Vector3f dir = new Vector3f(center).fma((float)Math.cos(angle) * r, right).fma((float)Math.sin(angle) * r * 0.42F, up);
            result.add(dot(dir, 0.025F + random.nextFloat() * 0.045F, 11384523, 0.04F + (1.0F - r / 0.047F) * 0.1F));
         }
      }

      return List.copyOf(result);
   }

   static void reset() {
      previousStrength = 0.0F;
      strength = 0.0F;
      lastDimension = null;
      if (hum != null) {
         hum.end();
         Minecraft.getInstance().getSoundManager().stop(hum);
         hum = null;
      }
   }

   private FlightAtmosphere() {
   }

   static {
      Builder b = new Builder();
      SKY = b.comment(
            "Darken the Overworld sky gradually and reveal an original star field with faint distant galaxies during ascent. Ad Astra planets and orbit dimensions keep their own sky and fog rendering."
         )
         .define("space_sky", true);
      MOON_HORIZON = b.comment(
            "Above the Moon's build height, blend its sky backdrop into black to remove Ad Astra's horizontal grey/black seam. Does not change stars, block lighting, terrain or orbit skies."
         )
         .define("moon_horizon_fix", true);
      SOUND = b.comment("Play a very quiet, fading Minecraft ambient rumble during ascent. Respects the Ambient sound slider.").define("ambient_sound", true);
      VOLUME = b.defineInRange("ambient_volume", 0.045, 0.0, 0.25);
      SPEC = b.build();
   }

   private static record Dot(Vector3f center, Vector3f right, Vector3f up, int red, int green, int blue, float opacity) {
      void draw(BufferBuilder b, Matrix4f m, float fade) {
         int a = Math.max(1, (int)(255.0F * this.opacity * fade));
         this.vertex(b, m, -1, -1, a);
         this.vertex(b, m, 1, -1, a);
         this.vertex(b, m, 1, 1, a);
         this.vertex(b, m, -1, 1, a);
      }

      void vertex(BufferBuilder b, Matrix4f m, int x, int y, int a) {
         b.addVertex(
               m,
               this.center.x + this.right.x * (float)x + this.up.x * (float)y,
               this.center.y + this.right.y * (float)x + this.up.y * (float)y,
               this.center.z + this.right.z * (float)x + this.up.z * (float)y
            )
            .setColor(this.red, this.green, this.blue, a);
      }
   }

   private static final class OrbitHum extends AbstractTickableSoundInstance {
      OrbitHum() {
         super((SoundEvent)SoundEvents.AMBIENT_SOUL_SAND_VALLEY_LOOP.value(), SoundSource.AMBIENT, RandomSource.create());
         this.looping = true;
         this.relative = true;
         this.attenuation = Attenuation.NONE;
         this.volume = 0.001F;
         this.pitch = 0.65F;
      }

      public boolean canStartSilent() {
         return true;
      }

      public void tick() {
         float target = FlightAtmosphere.SOUND.get() ? (float)((double)FlightAtmosphere.strength * (Double)FlightAtmosphere.VOLUME.get()) : 0.0F;
         this.volume = this.volume + (target - this.volume) * 0.1F;
         if (this.volume < 0.001F && (FlightAtmosphere.strength < 0.01F || !(Boolean)FlightAtmosphere.SOUND.get())) {
            this.stop();
         }
      }

      void end() {
         this.stop();
      }
   }
}
