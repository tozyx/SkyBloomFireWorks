package com.tozyx.skybloom.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tozyx.skybloom.client.render.SparklerRenderer;
import com.tozyx.skybloom.item.SparklerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
abstract class SparklerRenderMixin {
    // The GUI sprite is independent of the wire and coating UVs used in both hands.
    @ModifyVariable(method="render",at=@At("HEAD"),argsOnly=true)
    private BakedModel skybloom$inventoryIcon(BakedModel original,ItemStack stack,ItemDisplayContext context) {
        return context==ItemDisplayContext.GUI && stack.getItem() instanceof SparklerItem
            ? SparklerRenderer.inventoryIcon(original) : original;
    }

    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void skybloom$sparkler(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,
            MultiBufferSource buffers,int light,int overlay,BakedModel model,CallbackInfo ci) {
        if (!(stack.getItem() instanceof SparklerItem)) return;
        boolean first=context.firstPerson();
        if (!first && context!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                && context!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return;
        var mc=Minecraft.getInstance();
        long start=SparklerItem.start(stack);
        if (start<0 || mc.level==null) return;
        float age=mc.level.getGameTime()-start+mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (age<0 || age>=SparklerItem.BURN) return;
        if (SparklerRenderer.render(stack,context,left,pose,buffers,light,overlay,model,start,age))
            ci.cancel();
    }
}
