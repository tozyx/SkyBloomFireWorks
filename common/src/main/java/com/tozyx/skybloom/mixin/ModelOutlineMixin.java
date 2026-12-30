package com.tozyx.skybloom.mixin;

import com.mojang.blaze3d.vertex.*;
import com.tozyx.skybloom.client.selection.ModelSelection;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class ModelOutlineMixin {
    @Inject(method="renderHitOutline",at=@At("HEAD"),cancellable=true)
    private void skybloom$outline(PoseStack pose,VertexConsumer out,Entity camera,double x,double y,double z,
                                   BlockPos pos,BlockState state,CallbackInfo ci) {
        if (ModelSelection.draw(pose,out,x,y,z,pos,state)) ci.cancel();
    }
}
