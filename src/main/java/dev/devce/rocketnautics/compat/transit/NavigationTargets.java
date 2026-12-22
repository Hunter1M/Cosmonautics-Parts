package dev.devce.rocketnautics.compat.transit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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

   private static volatile Map<ResourceLocation, NavigationTargets.Body> byDimension;
   private static volatile Map<ResourceLocation, ResourceKey<Level>> keyCache;

   private static void ensureCaches() {
      if (byDimension == null) {
         synchronized (NavigationTargets.class) {
            if (byDimension == null) {
               Map<ResourceLocation, NavigationTargets.Body> byDim = new HashMap<>();
               Map<ResourceLocation, ResourceKey<Level>> keys = new HashMap<>();
               for (NavigationTargets.Body b : BODIES) {
                  ResourceLocation surf = b.surface();
                  ResourceLocation orb = b.orbit();
                  byDim.put(surf, b);
                  byDim.put(orb, b);
                  keys.put(surf, ResourceKey.create(Registries.DIMENSION, surf));
                  keys.put(orb, ResourceKey.create(Registries.DIMENSION, orb));
               }
               keyCache = Map.copyOf(keys);
               byDimension = Map.copyOf(byDim);
            }
         }
      }
   }

   public static NavigationTargets.Body body(ResourceLocation dimension) {
      if (dimension == null) {
         return null;
      }
      ensureCaches();
      return byDimension.get(dimension);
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
      ensureCaches();
      ResourceKey<Level> cached = keyCache.get(dimension);
      return cached != null ? cached : ResourceKey.create(Registries.DIMENSION, dimension);
   }

   public static String name(ResourceLocation dimension) {
      NavigationTargets.Body body = body(dimension);
      return body == null ? String.valueOf(dimension) : body.name() + (body.orbit().equals(dimension) ? " Orbit" : " Surface");
   }

   private NavigationTargets() {
   }

   public static final record Body(String id, String name, int color, double yaw, double pitch, int radius) {
      private static final Map<String, ResourceLocation> SURFACES = new ConcurrentHashMap<>();
      private static final Map<String, ResourceLocation> ORBITS = new ConcurrentHashMap<>();

      public ResourceLocation surface() {
         return SURFACES.computeIfAbsent(this.id, id -> ResourceLocation.parse(id.equals("earth") ? "minecraft:overworld" : "ad_astra:" + id));
      }

      public ResourceLocation orbit() {
         return ORBITS.computeIfAbsent(this.id, id -> ResourceLocation.parse("ad_astra:" + id + "_orbit"));
      }

      public boolean hasOrbitChoice() {
         return true;
      }

      public ResourceLocation destination(boolean orbital) {
         return orbital && this.hasOrbitChoice() ? this.orbit() : this.surface();
      }
   }
}
