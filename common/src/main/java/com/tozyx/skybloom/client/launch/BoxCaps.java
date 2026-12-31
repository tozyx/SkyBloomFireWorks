package com.tozyx.skybloom.client.launch;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tozyx.skybloom.SkyBloom;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import com.tozyx.skybloom.launch.LaunchCue;
import com.tozyx.skybloom.launch.LauncherEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.Blocks;

public final class BoxCaps implements BlockEntityRenderer<LauncherEntity> {
    public static final ResourceLocation EMPTY=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"block/tube_barrel");
    public static final ResourceLocation LOADED=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"block/tube_barrel_loaded");
    public static final ResourceLocation CREATIVE_EMPTY=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"block/creative_tube_barrel");
    public static final ResourceLocation CREATIVE_LOADED=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"block/creative_tube_barrel_loaded");
    private final Function<ResourceLocation,BakedModel> lookup;
    private final BlockRenderDispatcher blocks;

    public BoxCaps(BlockEntityRendererProvider.Context context,Function<ResourceLocation,BakedModel> lookup) {
        this.lookup=lookup;
        blocks=context.getBlockRenderDispatcher();
    }

    public BakedModel barrelModel(LauncherEntity entity,boolean loaded) {
        if (entity.creative()) return lookup.apply(loaded?CREATIVE_LOADED:CREATIVE_EMPTY);
        return lookup.apply(loaded?LOADED:EMPTY);
    }

    public void preview(LauncherEntity entity,int yaw,int tilt,boolean loaded,PoseStack pose,MultiBufferSource buffers) {
        int light=net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
        int overlay=net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        blocks.renderSingleBlock(entity.getBlockState(),pose,buffers,light,overlay);
        barrel(entity,yaw,tilt,loaded,pose,buffers,light,overlay);
    }

    private void barrel(LauncherEntity entity,int yaw,int tilt,boolean loaded,PoseStack pose,
                        MultiBufferSource buffers,int light,int overlay) {
        pose.pushPose();
        try {
            pose.translate(.5,LauncherEntity.PIVOT,.5);
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.mulPose(Axis.XP.rotationDegrees(tilt));
            pose.translate(-.5,-LauncherEntity.PIVOT,-.5);
            var model=barrelModel(entity,loaded);
            blocks.getModelRenderer().renderModel(pose.last(),buffers.getBuffer(RenderType.solid()),
                entity.getBlockState(),model,1,1,1,light,overlay);
        } finally {
            pose.popPose();
        }
    }

    @Override public void render(LauncherEntity entity,float partial,PoseStack pose,
                                 MultiBufferSource buffers,int light,int overlay) {
        if (entity.isAdjustable()) {
            barrel(entity,entity.yaw(),entity.tilt(),entity.loaded(),pose,buffers,light,overlay);
            return;
        }
        for (int mask=entity.cappedHoles();mask!=0;mask&=mask-1) {
            int slot=Integer.numberOfTrailingZeros(mask);
            pose.pushPose();
            var offset=LaunchCue.boxOffset(slot);
            // The cap spans two texels, so its lower corner is one texel before the center.
            pose.translate(.5+offset.x-1.0/32,.746,.5+offset.z-1.0/32);
            pose.scale(.0625f,.016f,.0625f);
            blocks.renderSingleBlock(Blocks.YELLOW_CONCRETE.defaultBlockState(),pose,buffers,light,overlay);
            pose.popPose();
        }
    }
}
