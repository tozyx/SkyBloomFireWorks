package com.tozyx.skybloom.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public final class SparklerItem extends Item {
    public static final int BURN=com.tozyx.skybloom.engine.SparklerSpray.BURN;
    private static final String START="skybloom_sparkler";

    public SparklerItem() { super(new Properties().stacksTo(1)); }

    public static long start(ItemStack stack) {
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return data!=null && data.contains(START)?data.copyTag().getLong(START):-1;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level world,Player player,InteractionHand hand) {
        var stack=player.getItemInHand(hand);
        if (!world.isClientSide && start(stack)<0) {
            CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putLong(START,world.getGameTime()));
            world.playSound(null,player.blockPosition(),SoundEvents.FLINTANDSTEEL_USE,SoundSource.PLAYERS,.5f,1.5f);
        }
        return InteractionResultHolder.sidedSuccess(stack,world.isClientSide);
    }

    @Override public void inventoryTick(ItemStack stack,Level world,Entity owner,int slot,boolean selected) {
        if (world.isClientSide) return;
        long start=start(stack);
        if (start<0) return;
        long age=world.getGameTime()-start;
        if (age>=BURN || age<0) {
            CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.remove(START));
            if (!(owner instanceof Player p && p.isCreative())) stack.shrink(1);
        } else if (age%12==4 && owner instanceof Player p && (selected || p.getOffhandItem()==stack)) {
            world.playSound(null,p.blockPosition(),SoundEvents.FIRE_EXTINGUISH,SoundSource.PLAYERS,.035f,1.95f);
        }
    }
}
