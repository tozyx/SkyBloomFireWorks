package com.tozyx.skybloom.item;

import com.tozyx.skybloom.SkyBloom;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class GuideBook extends Item {
    public static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"guide_book");
    public static Runnable open;

    public GuideBook() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        if (level.isClientSide) open.run();
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
}
