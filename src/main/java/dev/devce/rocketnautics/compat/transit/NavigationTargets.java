package dev.devce.rocketnautics.compat.transit;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public final class NavigationTargets {
   public static final List<NavigationTargets.Body> BODIES = List.of(
      new NavigationTargets.Body("earth", "Earth", 5017028, -65.0, -12.0, 23),
      new NavigationTargets.Body("moon", "Moon", 10856884, 0.0, 2.0, 16),
      new NavigationTargets.Body("mars", "Mars", 12807499, 49.0, -8.0, 19),
      new NavigationTargets.Body("venus", "Venus", 13148775, 118.0, 17.0, 21),
      new NavigationTargets.Body("mercury", "Mercury", 9273463, -143.0, 10.0, 13),
      new NavigationTargets.Body("glacio", "Glacio", 9817303, -104.0, 32.0, 20)
   );

   public static NavigationTargets.Body body(ResourceLocation dimension) {
      return BODIES.stream().filter(b -> b.surface().equals(dimension) || b.orbit().equals(dimension)).findFirst().orElse(null);
   }

   public static boolean allowed(ResourceLocation dimension) {
      return body(dimension) != null;
   }

   public static boolean isOrbit(ResourceLocation dimension) {
      NavigationTargets.Body b = body(dimension);
      return b != null && b.orbit().equals(dimension);
   }

   public static ResourceLocation counterpart(ResourceLocation dimension) {
      NavigationTargets.Body b = body(dimension);
      if (b == null) {
         return null;
      }
      return b.orbit().equals(dimension) ? b.surface() : b.orbit();
   }

   public static boolean selectable(ResourceLocation dimension) {
      NavigationTargets.Body b = body(dimension);
      return b != null && (b.surface().equals(dimension) || b.hasOrbitChoice() && b.orbit().equals(dimension));
   }

   public static ResourceKey<Level> key(ResourceLocation dimension) {
      return ResourceKey.create(Registries.DIMENSION, dimension);
   }

   public static String name(ResourceLocation dimension) {
      NavigationTargets.Body body = body(dimension);
      return body == null ? dimension.toString() : body.name() + (body.orbit().equals(dimension) ? " Orbit" : " surface");
   }

   private NavigationTargets() {
   }

   public static record Body(String id, String name, int color, double yaw, double pitch, int radius) {
      public ResourceLocation surface() {
         return ResourceLocation.parse(this.id.equals("earth") ? "minecraft:overworld" : "ad_astra:" + this.id);
      }

      public ResourceLocation orbit() {
         return ResourceLocation.parse("ad_astra:" + this.id + "_orbit");
      }

      public boolean hasOrbitChoice() {
         return true;
      }

      public ResourceLocation destination(boolean orbital) {
         return orbital && this.hasOrbitChoice() ? this.orbit() : this.surface();
      }
   }
}
