package com.tozyx.skybloom.client.launch;

import com.tozyx.skybloom.launch.FiringOrder;
import com.tozyx.skybloom.launch.LauncherItem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

public final class LauncherTooltip implements ClientTooltipComponent {
    private final NonNullList<ItemStack> slots=NonNullList.withSize(FiringOrder.SLOTS,ItemStack.EMPTY);

    public LauncherTooltip(LauncherItem.Grid grid) { grid.slots().copyInto(slots); }
    @Override public int getHeight() { return FiringOrder.SIDE*18+3; }
    @Override public int getWidth(Font font) { return FiringOrder.SIDE*18; }

    @Override public void renderImage(Font font,int x,int y,GuiGraphics g) {
        for (int i=0;i<slots.size();i++) {
            int a=x+i%FiringOrder.SIDE*18,b=y+i/FiringOrder.SIDE*18;
            g.fill(a,b,a+17,b+17,0x504b4255);
            if (!slots.get(i).isEmpty()) g.renderItem(slots.get(i),a,b);
        }
    }
}
