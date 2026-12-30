package com.tozyx.skybloom.item;

import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Redirect side clicks to the chosen end, leaving placement and consumption to BlockItem. */
public final class FirecrackerItem extends BlockItem {
    public FirecrackerItem(Block block) {
        super(block,new Properties());
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player=context.getPlayer();
        var level=context.getLevel();
        var pos=context.getClickedPos();
        if (player==null || context.isSecondaryUseActive() || context.getClickedFace().getAxis().isVertical()
                || !level.getBlockState(pos).is(getBlock())) return super.useOn(context);

        var direction=context.getClickLocation().y-pos.getY()>=.5 ? Direction.UP : Direction.DOWN;
        var end=pos;
        while (true) {
            var next=end.relative(direction);
            if (level.isOutsideBuildHeight(next) || !player.canInteractWithBlock(next,0)
                    || !level.getWorldBorder().isWithinBounds(next)) return InteractionResult.FAIL;
            if (!level.getBlockState(next).is(getBlock())) {
                if (!level.mayInteract(player,next) || !player.mayUseItemAt(next,direction,context.getItemInHand()))
                    return InteractionResult.FAIL;
                var face=Vec3.atCenterOf(end).add(0,direction.getStepY()*.5,0);
                var hit=new BlockHitResult(face,direction,end,false);
                return super.useOn(new UseOnContext(player,context.getHand(),hit));
            }
            end=next;
        }
    }
}
