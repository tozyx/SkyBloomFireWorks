package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.item.CustomShell;

import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.launch.*;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.tozyx.skybloom.SkyBloom;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import java.util.ArrayList;

public final class SkyBloomFabric implements ModInitializer {
    private static LauncherBlock registerLauncher(String name,LauncherBlock launcher,ArrayList<Item> items) {
        var id = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,name);
        var block = Registry.register(BuiltInRegistries.BLOCK,id,launcher);
        items.add(Registry.register(BuiltInRegistries.ITEM,id,new BlockItem(block,new Item.Properties())));
        return block;
    }

    @Override
    public void onInitialize() {
        SkyBloom.init();
        var tubeMenu = Registry.register(BuiltInRegistries.MENU,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"launch_tube"),
            new MenuType<LauncherMenu>((id,inv)->new LauncherMenu(id,inv,null,1),FeatureFlags.VANILLA_SET));
        var boxMenu = Registry.register(BuiltInRegistries.MENU,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"firework_box"),
            new MenuType<LauncherMenu>((id,inv)->new LauncherMenu(id,inv,null,9),FeatureFlags.VANILLA_SET));
        LauncherMenu.tube=()->tubeMenu;
        LauncherMenu.box=()->boxMenu;
        var items = new ArrayList<Item>();
        for (String id : BloomItem.TYPES) {
            var item = Registry.register(BuiltInRegistries.ITEM,
                ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, id), new BloomItem(id));
            if (id.equals("designer")) items.add(item);
        }
        Registry.register(BuiltInRegistries.ITEM,CustomShell.ID,new CustomShell());
        var tube = registerLauncher("launch_tube",new LauncherBlock(false),items);
        var adjustable = registerLauncher("adjustable_launch_tube",LauncherBlock.adjustableTube(),items);
        var box = registerLauncher("firework_box",new LauncherBlock(true),items);
        var type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"launcher"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                .create(LauncherEntity::new,tube,adjustable,box).build());
        LauncherEntity.type = ()->type;
        PayloadTypeRegistry.playC2S().register(CustomShell.Craft.TYPE,CustomShell.Craft.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CustomShell.Craft.TYPE,
            (request,context)->context.server().execute(()->request.apply(context.player())));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
            ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, "main"),
            FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.skybloom.main"))
                .icon(() -> Items.FIREWORK_ROCKET.getDefaultInstance())
                .displayItems((params, output) -> items.forEach(output::accept))
                .build());
        PayloadTypeRegistry.playS2C().register(BloomItem.Launch.TYPE, BloomItem.Launch.CODEC);
        BloomItem.broadcast = (world, launch) -> {
            for (var player : PlayerLookup.around(world, launch.pad(), 256)) {
                if (ServerPlayNetworking.canSend(player, BloomItem.Launch.TYPE))
                    ServerPlayNetworking.send(player, launch);
            }
        };
    }
}
