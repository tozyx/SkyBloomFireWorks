package com.tozyx.skybloom.neoforge;

import com.tozyx.skybloom.item.CustomShell;

import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.launch.*;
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
import net.minecraft.world.item.Items;

@Mod(SkyBloom.ID)
public final class SkyBloomNeoForge {
    static java.util.function.Consumer<BloomItem.Launch> receive;

    public SkyBloomNeoForge(IEventBus bus) {
        SkyBloom.init();
        var menus=DeferredRegister.create(Registries.MENU,SkyBloom.ID);
        LauncherMenu.tube=menus.register("launch_tube",()->new MenuType<LauncherMenu>(
            (id,inv)->new LauncherMenu(id,inv,null,1),FeatureFlags.VANILLA_SET));
        LauncherMenu.box=menus.register("firework_box",()->new MenuType<LauncherMenu>(
            (id,inv)->new LauncherMenu(id,inv,null,9),FeatureFlags.VANILLA_SET));
        menus.register(bus);
        var items = DeferredRegister.createItems(SkyBloom.ID);
        for (String id : BloomItem.TYPES) items.register(id, () -> new BloomItem(id));
        var blocks = DeferredRegister.createBlocks(SkyBloom.ID);
        var tube = blocks.register("launch_tube",()->new LauncherBlock(false));
        var adjustable = blocks.register("adjustable_launch_tube",()->LauncherBlock.adjustableTube());
        var box = blocks.register("firework_box",()->new LauncherBlock(true));
        blocks.register(bus);
        var entities = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,SkyBloom.ID);
        LauncherEntity.type = entities.register("launcher",()->BlockEntityType.Builder.of(
            LauncherEntity::new,tube.get(),adjustable.get(),box.get()).build(null));
        entities.register(bus);
        items.register("custom_shell",()->new CustomShell());
        items.register("launch_tube",()->new BlockItem(tube.get(),new Item.Properties()));
        items.register("adjustable_launch_tube",()->new BlockItem(adjustable.get(),new Item.Properties()));
        items.register("firework_box",()->new BlockItem(box.get(),new Item.Properties()));
        items.register(bus);
        var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SkyBloom.ID);
        tabs.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skybloom.main"))
            .icon(() -> Items.FIREWORK_ROCKET.getDefaultInstance())
            .displayItems((params, output) -> items.getEntries().stream()
                .filter(entry->java.util.Set.of("designer","launch_tube","adjustable_launch_tube","firework_box").contains(entry.getId().getPath()))
                .forEach(entry -> output.accept(entry.get())))
            .build());
        tabs.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            event.registrar("5").playToServer(CustomShell.Craft.TYPE,CustomShell.Craft.CODEC,
                (request,context)->context.enqueueWork(()->request.apply((net.minecraft.server.level.ServerPlayer)context.player())))
            .playToClient(BloomItem.Launch.TYPE, BloomItem.Launch.CODEC,
                (launch, context) -> context.enqueueWork(() -> receive.accept(launch))));
        BloomItem.broadcast = (world, launch) -> {
            var pos = launch.pad();
            PacketDistributor.sendToPlayersNear(world, null, pos.x, pos.y, pos.z, 256, launch);
        };
    }
}
