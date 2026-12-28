package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.client.render.Preview;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void skybloom$hud(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        Preview.drawDiagnostics(graphics);
    }
}
