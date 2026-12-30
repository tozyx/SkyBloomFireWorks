package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.client.render.Preview;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
    @Shadow private Component overlayMessageString;
    @Shadow private int overlayMessageTime;

    // The vanilla action bar draws a single line. Leave all unrelated messages alone.
    @Inject(method = "renderOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void skybloom$loadingHint(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (overlayMessageTime<=0 || overlayMessageString==null
                || !(overlayMessageString.getContents() instanceof TranslatableContents message)
                || !"message.skybloom.loaded".equals(message.getKey())) return;
        ci.cancel();
        var mc=Minecraft.getInstance();
        if (mc.options.hideGui) return;
        float remaining=overlayMessageTime-delta.getGameTimeDeltaPartialTick(false);
        int alpha=Math.clamp((int)(remaining*255/20),0,255);
        if (alpha<=8) return;
        var lines=mc.font.split(overlayMessageString,graphics.guiWidth()-16);
        int step=mc.font.lineHeight+2;
        int y=graphics.guiHeight()-72-(lines.size()-1)*step;
        for (var line:lines) {
            graphics.drawString(mc.font,line,(graphics.guiWidth()-mc.font.width(line))/2,y,
                (alpha<<24)|0xffffff,true);
            y+=step;
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void skybloom$hud(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        Preview.drawDiagnostics(graphics);
    }
}
