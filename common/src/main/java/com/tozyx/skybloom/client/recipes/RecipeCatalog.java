package com.tozyx.skybloom.client.recipes;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import com.tozyx.skybloom.crafting.ShellCost;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.SaltItem;
import com.tozyx.skybloom.item.ShellData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;

/** Build fresh stacks for each viewer. Never cache results across server recipe or tag reloads. */
public final class RecipeCatalog {
    private RecipeCatalog() {}
    private static final List<String> STARTERS=List.of("red_peony","orange_fan","yellow_palm","green_cross",
        "cyan_cross","blue_ring","purple_ring","white_peony");

    public static final ResourceKey<CreativeModeTab> MAIN_TAB=ResourceKey.create(
        Registries.CREATIVE_MODE_TAB,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"main"));

    public static void creativeShells(Consumer<ItemStack> accept) {
        var seen=ItemStackLinkedSet.createTypeAndComponentsSet();
        for (String key:BundledFireworks.IDS) {
            try {
                var design=DesignLibrary.localized(key);
                var shell=CustomShell.create(design,ShellData.of(design),1);
                if (seen.add(shell)) accept.accept(shell);
            } catch (IOException | IllegalArgumentException e) {
                LogUtils.getLogger().warn("Cannot display bundled firework {}",key,e);
            }
        }
        starters((key,stack)->{
            var shell=stack.copyWithCount(1);
            if (seen.add(shell)) accept.accept(shell);
        });
    }

    public record Display(List<List<ItemStack>> inputs,ItemStack output) {}

    public static void starters(BiConsumer<String,ItemStack> accept) {
        var connection=Minecraft.getInstance().getConnection();
        if (connection==null) return;
        for (String key:STARTERS) {
            var id=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,key);
            connection.getRecipeManager().byKey(id)
                .map(holder->holder.value().getResultItem(connection.registryAccess()))
                .filter(stack->stack.getItem() instanceof CustomShell)
                .ifPresent(stack->accept.accept(key,stack));
        }
    }

    public static Display shell(ShellDesign design,double price) {
        var cost=new ShellCost(design,price).required(ShellCost.BATCH_SIZE);
        var inputs=new ArrayList<List<ItemStack>>(cost.size());
        cost.forEach((item,count)->inputs.add(ShellCost.alternatives(item,count)));
        return new Display(List.copyOf(inputs),CustomShell.create(design,ShellData.of(design),ShellCost.BATCH_SIZE));
    }

    public static Display boiling(int yieldCount) {
        return new Display(List.of(List.of(new ItemStack(Items.WATER_BUCKET)),
            List.of(new ItemStack(Items.CAMPFIRE),new ItemStack(Items.SOUL_CAMPFIRE))),
            new ItemStack(BuiltInRegistries.ITEM.get(SaltItem.ID),yieldCount));
    }
}
