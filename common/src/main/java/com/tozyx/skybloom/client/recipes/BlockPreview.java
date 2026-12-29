package com.tozyx.skybloom.client.recipes;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;

public final class BlockPreview {
    private BlockPreview() {}

    public static void render(GuiGraphics graphics,ItemStack stack,int x,int y) {
        if (!(stack.getItem() instanceof BlockItem item)) return;
        var state=item.getBlock().defaultBlockState();
        if (stack.is(Items.CAULDRON)) {
            state=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
        }
        boolean fire=state.getBlock() instanceof CampfireBlock;
        if (fire) state=state.setValue(CampfireBlock.LIT,true);

        var pose=graphics.pose();
        pose.pushPose();
        try {
            // Align the top of the seven-pixel campfire base with the cauldron floor.
            pose.translate(x+8,fire?y:y+8,100);
            pose.scale(16,-16,16);
            pose.mulPose(Axis.XP.rotationDegrees(25));
            pose.mulPose(Axis.YP.rotationDegrees(45));
            pose.translate(-0.5,-0.5,-0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state,pose,
                graphics.bufferSource(),LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            graphics.flush();
        } finally {
            pose.popPose();
        }
    }
}
