package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.client.render.SparklerRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void skybloom$beforeWorld(CallbackInfo ci) {
        SparklerRenderer.beginFrame();
        Preview.beginFrame();
    }

    // Iris resolves its composite before LevelRenderer returns. Hand rendering clears depth next.
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void skybloom$afterWorld(CallbackInfo ci) {
        Preview.finishWorld();
        SparklerRenderer.finishWorld();
    }

    @Inject(method="renderLevel",at=@At("RETURN"))
    private void skybloom$finishHands(CallbackInfo ci) {
        SparklerRenderer.finishHands();
    }
}
