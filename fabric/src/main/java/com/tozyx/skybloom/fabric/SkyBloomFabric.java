package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.BloomItem;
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
    @Override
    public void onInitialize() {
        SkyBloom.init();
        var items = new ArrayList<BloomItem>();
        for (String id : BloomItem.TYPES) {
            var item = Registry.register(BuiltInRegistries.ITEM,
                ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, id), new BloomItem(id));
            items.add(item);
        }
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
