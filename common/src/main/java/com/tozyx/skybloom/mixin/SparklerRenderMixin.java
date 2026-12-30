package com.tozyx.skybloom.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tozyx.skybloom.engine.SparklerSpray;
import com.tozyx.skybloom.item.SparklerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
abstract class SparklerRenderMixin {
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
        ci.cancel();
        pose.pushPose();
        try {
            model.getTransforms().getTransform(context).apply(left,pose);
            float length=SparklerSpray.length(age);
            pose.translate(0,-5/16f,0);
            pose.pushPose();
            try {
                pose.scale(1,length,1);
                pose.translate(-.5,-3/16f,-.5);
                mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                    buffers.getBuffer(Sheets.cutoutBlockSheet()),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),model,1,1,1,light,overlay);
            } finally {
                pose.popPose();
            }
            pose.translate(0,.75f*length,0);
            var matrix=pose.last().pose();
            var point=new Vector3f();
            float scale=matrix.getScale(point).x;
            var out=buffers.getBuffer(RenderType.lightning());
            SparklerSpray.sample(age,(int)start+(left?137:0),first?16:10,(x,y,z,ex,ey,ez,size,rgb,energy)->{
                matrix.transformPosition(x,y,z,point);
                int color=((int)(energy*255)<<24)|rgb;
                float s=size*scale;
                out.addVertex(point.x-s,point.y-s,point.z).setColor(color);
                out.addVertex(point.x+s,point.y-s,point.z).setColor(color);
                out.addVertex(point.x+s,point.y+s,point.z).setColor(color);
                out.addVertex(point.x-s,point.y+s,point.z).setColor(color);
            });
        } finally {
            pose.popPose();
        }
    }
}
