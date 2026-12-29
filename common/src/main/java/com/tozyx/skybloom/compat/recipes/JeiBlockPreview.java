package com.tozyx.skybloom.compat.recipes;

import com.tozyx.skybloom.client.recipes.BlockPreview;

import java.util.List;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Keep JEI's ingredient cycling, lookup and tooltips on the actual workstation models. */
final class JeiBlockPreview implements IIngredientRenderer<ItemStack> {
    private static final JeiBlockPreview INSTANCE=new JeiBlockPreview();

    static void add(IRecipeLayoutBuilder builder,int x,int y,List<ItemStack> alternatives) {
        builder.addSlot(RecipeIngredientRole.CATALYST,x,y)
            .setCustomRenderer(VanillaTypes.ITEM_STACK,INSTANCE).addItemStacks(alternatives);
    }

    @Override public void render(GuiGraphics graphics,ItemStack stack) {
        BlockPreview.render(graphics,stack,0,0);
    }

    @Override public void getTooltip(ITooltipBuilder tooltip,ItemStack stack,TooltipFlag flag) {
        tooltip.addAll(lines(stack,flag));
    }

    // JEI 19 still declares this overload abstract.
    @SuppressWarnings("removal")
    @Override public List<Component> getTooltip(ItemStack stack,TooltipFlag flag) {
        return lines(stack,flag);
    }

    private static List<Component> lines(ItemStack stack,TooltipFlag flag) {
        var mc=Minecraft.getInstance();
        return stack.getTooltipLines(Item.TooltipContext.of(mc.level),mc.player,flag);
    }
}
