package com.tozyx.skybloom.item;

import com.tozyx.skybloom.SkyBloom;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public final class SaltItem extends Item {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"salt");

    public SaltItem() { super(new Properties()); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines,
                                          TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.skybloom.salt").withStyle(ChatFormatting.GRAY));
    }
}
