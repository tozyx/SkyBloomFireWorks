package com.tozyx.skybloom.client.guide;

import com.mojang.math.Axis;
import com.tozyx.skybloom.client.launch.BoxCaps;
import com.tozyx.skybloom.launch.LauncherEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;

/** Static illustration in the article's coordinate space. */
final class GuideBlock {
    private record View(float pitch,float yaw,float centerY,float zoom) {}
    private final BlockState state;
    private final LauncherEntity tube;
    private final View view;
    final int size;

    GuideBlock(BlockItem item,String key,int size) {
        this.size=size;
        state=item.getBlock().defaultBlockState();
        tube=key.equals("adjustable_launch_tube") ? new LauncherEntity(BlockPos.ZERO,state) : null;
        view=switch (key) {
            case "firework_table" -> new View(30,45,.84f,.40f);
            case "firework_box" -> new View(32,-35,.375f,.54f);
            case "launch_tube" -> new View(22,35,.54f,.75f);
            case "adjustable_launch_tube" -> new View(20,35,.5f,.72f);
            case "firework_waterfall" -> new View(-22,-26,.5f,.77f);
            case "volcano_fountain" -> new View(25,35,.25f,1.05f);
            case "firecracker" -> new View(12,25,.5f,.9f);
            default -> new View(25,45,.5f,.55f);
        };
    }

    void draw(GuiGraphics g,int x,int y) {
        var mc=Minecraft.getInstance();
        var pose=g.pose();
        float scale=size*view.zoom();
        g.flush();
        pose.pushPose();
        try {
            pose.translate(x+size*.5,y+size*.5,100);
            pose.scale(scale,-scale,scale);
            pose.mulPose(Axis.XP.rotationDegrees(view.pitch()));
            pose.mulPose(Axis.YP.rotationDegrees(view.yaw()));
            pose.translate(-.5,-view.centerY(),-.5);
            if (tube!=null && mc.getBlockEntityRenderDispatcher().getRenderer(tube) instanceof BoxCaps caps) {
                caps.preview(tube,-30,25,false,pose,g.bufferSource());
            } else {
                mc.getBlockRenderer().renderSingleBlock(state,pose,g.bufferSource(),
                    LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            }
            g.flush();
        } finally {
            pose.popPose();
        }
    }
}
