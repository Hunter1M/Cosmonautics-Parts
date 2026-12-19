package dev.devce.rocketnautics.compat.transit.client;

final class NavigationInputGate {
   private static final long OPENING_GRACE_MILLIS = 250L;
   private final long openedAt;
   private boolean ready;
   private boolean mouseReleased;
   private boolean enterReleased;

   NavigationInputGate(long now) {
      this.openedAt = now;
   }

   void sample(boolean mouseDown, boolean enterDown, long now) {
      if (!this.ready && now - this.openedAt >= 250L && !mouseDown && !enterDown) {
         this.ready = true;
         this.mouseReleased = this.enterReleased = true;
      }
   }

   boolean mousePress() {
      if (this.ready && this.mouseReleased) {
         this.mouseReleased = false;
         return true;
      } else {
         return false;
      }
   }

   boolean enterPress() {
      if (this.ready && this.enterReleased) {
         this.enterReleased = false;
         return true;
      } else {
         return false;
      }
   }

   void mouseRelease() {
      if (this.ready) {
         this.mouseReleased = true;
      }
   }

   void enterRelease() {
      if (this.ready) {
         this.enterReleased = true;
      }
   }
}
