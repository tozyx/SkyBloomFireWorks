package com.tozyx.skybloom.neoforge;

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
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.tozyx.skybloom.SkyBloom;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.item.CreativeModeTab;

@Mod(SkyBloom.ID)
public final class SkyBloomNeoForge {
    static java.util.function.Consumer<BloomItem.Launch> receive;
    static java.util.function.Consumer<ShellFlights.Impact> impactReceiver;

    public SkyBloomNeoForge(IEventBus bus) {
        SkyBloom.init();
        var events = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        events.addListener((net.neoforged.neoforge.event.server.ServerStartingEvent event) ->
            GameplayConfig.start(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get()));
        events.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) ->
            GameplayCommands.register(event.getDispatcher()));
        GameplayView.send = PacketDistributor::sendToPlayer;
        events.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) Progress.login(player);
        });
        var menus=DeferredRegister.create(Registries.MENU,SkyBloom.ID);
        LauncherMenu.tube=menus.register("launch_tube",()->new MenuType<LauncherMenu>(
            (id,inv)->new LauncherMenu(id,inv,null,1),FeatureFlags.VANILLA_SET));
        LauncherMenu.box=menus.register("firework_box",()->new MenuType<LauncherMenu>(
            (id,inv)->new LauncherMenu(id,inv,null,LauncherMenu.BOX_SLOTS),FeatureFlags.VANILLA_SET));
        TableMenu.type=menus.register("firework_table",()->new MenuType<TableMenu>(TableMenu::new,FeatureFlags.VANILLA_SET));
        menus.register(bus);
        var items = DeferredRegister.createItems(SkyBloom.ID);
        for (String id : BloomItem.TYPES) items.register(id, () -> new BloomItem(id));
        var blocks = DeferredRegister.createBlocks(SkyBloom.ID);
        var tube = blocks.register("launch_tube",()->new LauncherBlock(false));
        var adjustable = blocks.register("adjustable_launch_tube", LauncherBlock::adjustableTube);
        var box = blocks.register("firework_box",()->new LauncherBlock(true));
        var creativeTube = blocks.register("creative_launch_tube",()->LauncherBlock.creative(false));
        var creativeAdjustable = blocks.register("creative_adjustable_launch_tube",LauncherBlock::creativeAdjustableTube);
        var creativeBox = blocks.register("creative_firework_box",()->LauncherBlock.creative(true));
        var table = blocks.register("firework_table", FireworkTable::new);
        items.register("firework_table",()->new BlockItem(table.get(),new Item.Properties()));
        for (String material:SkyBloom.MATERIALS)
            items.register(material,()->new Item(new Item.Properties()));
        items.register("salt", SaltItem::new);
        var volcano=blocks.register(ContinuousSpray.VOLCANO.id(),()->new SprayBlock(false));
        var waterfall=blocks.register(ContinuousSpray.WATERFALL.id(),()->new SprayBlock(true));
        items.register(ContinuousSpray.VOLCANO.id(),()->new BlockItem(volcano.get(),new Item.Properties()));
        items.register(ContinuousSpray.WATERFALL.id(),()->new BlockItem(waterfall.get(),new Item.Properties()));
        var cracker=blocks.register("firecracker",FirecrackerBlock::new);
        items.register("firecracker",()->new FirecrackerItem(cracker.get()));
        var sparkler=items.register("sparkler",SparklerItem::new);
        blocks.register(bus);
        var entities = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,SkyBloom.ID);
        LauncherEntity.type = entities.register("launcher",()->BlockEntityType.Builder.of(
            LauncherEntity::new,tube.get(),adjustable.get(),box.get(),creativeTube.get(),creativeAdjustable.get(),creativeBox.get()).build(null));
        entities.register(bus);
        items.register("guide_book",GuideBook::new);
        items.register("custom_shell", CustomShell::new);
        items.register("launch_tube",()->new LauncherItem(tube.get()));
        items.register("adjustable_launch_tube",()->new LauncherItem(adjustable.get()));
        items.register("firework_box",()->new LauncherItem(box.get()));
        items.register("creative_launch_tube",()->new LauncherItem(creativeTube.get()));
        items.register("creative_adjustable_launch_tube",()->new LauncherItem(creativeAdjustable.get()));
        items.register("creative_firework_box",()->new LauncherItem(creativeBox.get()));
        items.register(bus);
        var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SkyBloom.ID);
        var visibleItems=new java.util.HashSet<>(SkyBloom.MATERIALS);
        visibleItems.addAll(java.util.List.of("guide_book","firework_table","salt","firecracker",
            "sparkler",ContinuousSpray.VOLCANO.id(),ContinuousSpray.WATERFALL.id(),"launch_tube","adjustable_launch_tube","firework_box",
            "creative_launch_tube","creative_adjustable_launch_tube","creative_firework_box"));
        tabs.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skybloom.main"))
            .icon(() -> sparkler.get().getDefaultInstance())
            .displayItems((params, output) -> items.getEntries().stream()
                .filter(entry->visibleItems.contains(entry.getId().getPath()))
                .forEach(entry -> output.accept(entry.get())))
            .build());
        tabs.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            event.registrar("8")
            .playToClient(GameplayView.TYPE,GameplayView.CODEC,
                (view,context) -> context.enqueueWork(() -> { GameplayView.client=view; }))
            .playToServer(LauncherMenu.Rename.TYPE,LauncherMenu.Rename.CODEC,
                (request,context)->context.enqueueWork(()->request.apply(context.player())))
            .playToServer(CustomShell.Craft.TYPE,CustomShell.Craft.CODEC,
                (request,context)->context.enqueueWork(()->request.apply((net.minecraft.server.level.ServerPlayer)context.player())))
            .playToClient(ShellFlights.Impact.TYPE,ShellFlights.Impact.CODEC,
                (impact,context)->context.enqueueWork(()->impactReceiver.accept(impact)))
            .playToClient(BloomItem.Launch.TYPE, BloomItem.Launch.CODEC,
                (launch, context) -> context.enqueueWork(() -> receive.accept(launch))));
        events.addListener((net.neoforged.neoforge.event.tick.LevelTickEvent.Post event)->{
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) ShellFlights.tick(level);
        });
        ShellFlights.sender=(world,pad,impact)->
            PacketDistributor.sendToPlayersNear(world,null,pad.x,pad.y,pad.z,256,impact);
        BloomItem.broadcast = (world, launch) -> {
            var pos = launch.pad();
            PacketDistributor.sendToPlayersNear(world, null, pos.x, pos.y, pos.z, 256, launch);
        };
    }
}
