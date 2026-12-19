package dev.devce.rocketnautics.compat.transit.client;

public final class StarMapMath {
   public static double[] direction(double yaw, double pitch) {
      double a = Math.toRadians(yaw);
      double b = Math.toRadians(pitch);
      double c = Math.cos(b);
      return new double[]{Math.sin(a) * c, Math.sin(b), Math.cos(a) * c};
   }

   public static StarMapMath.Point project(double[] v, double yaw, double pitch, int width, int height, double fov) {
      double a = Math.toRadians(yaw);
      double b = Math.toRadians(pitch);
      double x = v[0] * Math.cos(a) - v[2] * Math.sin(a);
      double y = -v[0] * Math.sin(b) * Math.sin(a) + v[1] * Math.cos(b) - v[2] * Math.sin(b) * Math.cos(a);
      double z = v[0] * Math.cos(b) * Math.sin(a) + v[1] * Math.sin(b) + v[2] * Math.cos(b) * Math.cos(a);
      if (z <= 0.05) {
         return null;
      } else {
         double f = (double)height / (2.0 * Math.tan(Math.toRadians(fov / 2.0)));
         return new StarMapMath.Point((double)width / 2.0 + x * f / z, (double)height / 2.0 - y * f / z, z);
      }
   }

   public static boolean aimed(StarMapMath.Point p, double radius, int width, int height) {
      return p == null ? false : Math.hypot(p.x - (double)width / 2.0, p.y - (double)height / 2.0) <= radius;
   }

   public static double wrap(double yaw) {
      return (yaw % 360.0 + 540.0) % 360.0 - 180.0;
   }

   public static double pitch(double pitch) {
      return Math.clamp(pitch, -85.0, 85.0);
   }

   private StarMapMath() {
   }

   public static final class Camera {
      private final double sa;
      private final double ca;
      private final double sb;
      private final double cb;
      private final double focal;
      private final int width;
      private final int height;

      public Camera(double yaw, double pitch, int width, int height, double fov) {
         double a = Math.toRadians(yaw);
         double b = Math.toRadians(pitch);
         this.sa = Math.sin(a);
         this.ca = Math.cos(a);
         this.sb = Math.sin(b);
         this.cb = Math.cos(b);
         this.width = width;
         this.height = height;
         this.focal = (double)height / (2.0 * Math.tan(Math.toRadians(fov / 2.0)));
      }

      public StarMapMath.Point project(double[] v) {
         double x = v[0] * this.ca - v[2] * this.sa;
         double y = -v[0] * this.sb * this.sa + v[1] * this.cb - v[2] * this.sb * this.ca;
         double z = v[0] * this.cb * this.sa + v[1] * this.sb + v[2] * this.cb * this.ca;
         return z <= 0.05 ? null : new StarMapMath.Point((double)this.width / 2.0 + x * this.focal / z, (double)this.height / 2.0 - y * this.focal / z, z);
      }
   }

   public static record Point(double x, double y, double depth) {
   }
}
