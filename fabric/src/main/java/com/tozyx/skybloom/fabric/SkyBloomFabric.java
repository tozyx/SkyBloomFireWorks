package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.crafting.TableMenu;
import com.tozyx.skybloom.crafting.FireworkTable;
import com.tozyx.skybloom.gameplay.GameplayCommands;
import com.tozyx.skybloom.gameplay.GameplayConfig;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.gameplay.Progress;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.GuideBook;
import com.tozyx.skybloom.item.SparklerItem;
import com.tozyx.skybloom.launch.FirecrackerBlock;
import com.tozyx.skybloom.launch.SprayBlock;
import com.tozyx.skybloom.engine.ContinuousSpray;
import com.tozyx.skybloom.item.FirecrackerItem;
import com.tozyx.skybloom.item.SaltItem;

import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.launch.ShellFlights;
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
import java.util.ArrayList;

public final class SkyBloomFabric implements ModInitializer {
    private static <T extends net.minecraft.world.level.block.Block> T registerBlock(String name,T launcher,ArrayList<Item> items) {
        var id = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,name);
        var block = Registry.register(BuiltInRegistries.BLOCK,id,launcher);
        items.add(Registry.register(BuiltInRegistries.ITEM,id,block instanceof LauncherBlock device ? new LauncherItem(device) : new BlockItem(block,new Item.Properties())));
        return block;
    }

    public static final Item SPARKLER = Registry.register(
            BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, "sparkler"),
            new SparklerItem()
    );

    @Override
    public void onInitialize() {
        SkyBloom.init();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server ->
            GameplayConfig.start(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()));
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(
            (dispatcher,context,selection) -> GameplayCommands.register(dispatcher));
        PayloadTypeRegistry.playS2C().register(GameplayView.TYPE,GameplayView.CODEC);
        GameplayView.send = (player,view) -> ServerPlayNetworking.send(player,view);
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> Progress.login(handler.player));
        var tubeMenu = Registry.register(BuiltInRegistries.MENU,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"launch_tube"),
            new MenuType<LauncherMenu>((id,inv)->new LauncherMenu(id,inv,null,1),FeatureFlags.VANILLA_SET));
        var boxMenu = Registry.register(BuiltInRegistries.MENU,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"firework_box"),
            new MenuType<LauncherMenu>((id,inv)->new LauncherMenu(id,inv,null,LauncherMenu.BOX_SLOTS),FeatureFlags.VANILLA_SET));
        LauncherMenu.tube=()->tubeMenu;
        LauncherMenu.box=()->boxMenu;
        var tableId = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"firework_table");
        var menu = Registry.register(BuiltInRegistries.MENU,tableId,
            new MenuType<TableMenu>(TableMenu::new,FeatureFlags.VANILLA_SET));
        TableMenu.type = () -> menu;
        var table = Registry.register(BuiltInRegistries.BLOCK,tableId,new FireworkTable());
        var items = new ArrayList<Item>();
        registerBlock(ContinuousSpray.VOLCANO.id(),new SprayBlock(false),items);
        registerBlock(ContinuousSpray.WATERFALL.id(),new SprayBlock(true),items);
        var crackerId=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"firecracker");
        var cracker=Registry.register(BuiltInRegistries.BLOCK,crackerId,new FirecrackerBlock());
        items.add(Registry.register(BuiltInRegistries.ITEM,crackerId,new FirecrackerItem(cracker)));
        items.add(SPARKLER);
        items.add(Registry.register(BuiltInRegistries.ITEM,GuideBook.ID,new GuideBook()));
        items.add(Registry.register(BuiltInRegistries.ITEM,tableId,new BlockItem(table,new Item.Properties())));
        items.add(Registry.register(BuiltInRegistries.ITEM,SaltItem.ID,new SaltItem()));
        for (String material : SkyBloom.MATERIALS)
            items.add(Registry.register(BuiltInRegistries.ITEM,ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,material),
                new Item(new Item.Properties())));
        for (String id : BloomItem.TYPES) {
            Registry.register(BuiltInRegistries.ITEM,
                ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, id), new BloomItem(id));
        }
        Registry.register(BuiltInRegistries.ITEM,CustomShell.ID,new CustomShell());
        var tube = registerBlock("launch_tube",new LauncherBlock(false),items);
        var adjustable = registerBlock("adjustable_launch_tube",LauncherBlock.adjustableTube(),items);
        var box = registerBlock("firework_box",new LauncherBlock(true),items);
        var creativeTube = registerBlock("creative_launch_tube",LauncherBlock.creative(false),items);
        var creativeAdjustable = registerBlock("creative_adjustable_launch_tube",LauncherBlock.creativeAdjustableTube(),items);
        var creativeBox = registerBlock("creative_firework_box",LauncherBlock.creative(true),items);
        var type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"launcher"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                .create(LauncherEntity::new,tube,adjustable,box,creativeTube,creativeAdjustable,creativeBox).build());
        LauncherEntity.type = ()->type;
        PayloadTypeRegistry.playC2S().register(LauncherMenu.Rename.TYPE,LauncherMenu.Rename.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(LauncherMenu.Rename.TYPE,
            (request,context)->context.server().execute(()->request.apply(context.player())));
        PayloadTypeRegistry.playC2S().register(CustomShell.Craft.TYPE,CustomShell.Craft.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CustomShell.Craft.TYPE,
            (request,context)->context.server().execute(()->request.apply(context.player())));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
            ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, "main"),
            FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.skybloom.main"))
                .icon(SPARKLER::getDefaultInstance)
                .displayItems((params, output) -> items.forEach(output::accept))
                .build());
        PayloadTypeRegistry.playS2C().register(BloomItem.Launch.TYPE, BloomItem.Launch.CODEC);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register(ShellFlights::tick);
        PayloadTypeRegistry.playS2C().register(ShellFlights.Impact.TYPE,ShellFlights.Impact.CODEC);
        ShellFlights.sender=(world,pad,impact)->{
            for (var player:PlayerLookup.around(world,pad,256))
                if (ServerPlayNetworking.canSend(player,ShellFlights.Impact.TYPE))
                    ServerPlayNetworking.send(player,impact);
        };
        BloomItem.broadcast = (world, launch) -> {
            for (var player : PlayerLookup.around(world, launch.pad(), 256)) {
                if (ServerPlayNetworking.canSend(player, BloomItem.Launch.TYPE))
                    ServerPlayNetworking.send(player, launch);
            }
        };
    }
}
