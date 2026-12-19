package dev.devce.rocketnautics.compat.transit.client;

import dev.devce.rocketnautics.compat.transit.NavigationTargets;

public final class PlanetRotation {
   public static final long REVOLUTION_MILLIS = 120000L;
   private final double[] phases = new double[NavigationTargets.BODIES.size()];
   private long previousTime = Long.MIN_VALUE;
   private int previousFocus = -1;

   public void advance(int focused, long now) {
      if (focused >= 0 && focused < this.phases.length && focused == this.previousFocus && this.previousTime != Long.MIN_VALUE && now >= this.previousTime) {
         long elapsed = Math.min(1000L, now - this.previousTime);
         this.phases[focused] = (this.phases[focused] + (double)elapsed / 120000.0) % 1.0;
      }

      this.previousTime = now;
      this.previousFocus = focused;
   }

   public float phase(int body) {
      return body >= 0 && body < this.phases.length ? (float)this.phases[body] : 0.0F;
   }
}
