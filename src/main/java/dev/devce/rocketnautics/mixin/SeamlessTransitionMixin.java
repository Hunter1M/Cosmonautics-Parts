package dev.devce.rocketnautics.mixin;

import dev.devce.rocketnautics.compat.transit.client.SeamlessTransitionClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class SeamlessTransitionMixin {
   @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
   private void rocketnautics$suppressReceivingLevelScreen(@Nullable Screen screen, CallbackInfo ci) {
      if (screen instanceof ReceivingLevelScreen && SeamlessTransitionClient.shouldSuppressLoadingScreen()) {
         ci.cancel();
      }
   }
}
