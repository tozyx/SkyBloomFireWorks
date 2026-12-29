package com.tozyx.skybloom.compat.mixin;

import com.tozyx.skybloom.client.render.Preview;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.CompositeRenderer", remap = false)
abstract class IrisCompositeMixin {
    @Unique private boolean skybloom$scene;

    @ModifyArg(method = "renderAll", at = @At(value = "INVOKE",
        target = "Lnet/irisshaders/iris/gl/GLDebug;pushGroup(ILjava/lang/String;)V"),
        index = 1, require = 0)
    private String skybloom$pass(String name) {
        skybloom$scene = "composite1".equals(name);
        return name;
    }

    @Inject(method = "renderAll", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/irisshaders/iris/pathways/FullScreenQuadRenderer;renderQuad()V"), require = 0)
    private void skybloom$hdr(CallbackInfo ci) {
        if (skybloom$scene) Preview.compositeScene();
    }
}
