package dev.devce.rocketnautics.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.compat.transit.client.FlightAtmosphere;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
   targets = {"earth.terrarium.adastra.client.dimension.ModSkyRenderer"},
   remap = false
)
public abstract class MoonSkyBackdropMixin {
   @Inject(
      method = {"setSkyColor"},
      at = {@At("RETURN")},
      require = 0,
      remap = false
   )
   private void rocketnautics$moonBackdrop(ClientLevel level, Camera camera, float partial, CallbackInfo ci) {
      if (!TransitCompat.isActive()) {
         return;
      }

      float fade = FlightAtmosphere.moonBackdropFade(level, camera.getPosition().y);
      if (fade > 0.0F) {
         float[] color = RenderSystem.getShaderColor();
         RenderSystem.setShaderColor(color[0] * (1.0F - fade), color[1] * (1.0F - fade), color[2] * (1.0F - fade), color[3]);
      }
   }
}
