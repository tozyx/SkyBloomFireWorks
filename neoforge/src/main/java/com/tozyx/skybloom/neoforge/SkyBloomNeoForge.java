package com.tozyx.skybloom.neoforge;

import com.tozyx.skybloom.BloomItem;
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
        var items = DeferredRegister.createItems(SkyBloom.ID);
        for (String id : BloomItem.TYPES) items.register(id, () -> new BloomItem(id));
        items.register(bus);
        var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SkyBloom.ID);
        tabs.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skybloom.main"))
            .icon(() -> Items.FIREWORK_ROCKET.getDefaultInstance())
            .displayItems((params, output) -> items.getEntries().forEach(entry -> output.accept(entry.get())))
            .build());
        tabs.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            event.registrar("2").playToClient(BloomItem.Launch.TYPE, BloomItem.Launch.CODEC,
                (launch, context) -> context.enqueueWork(() -> receive.accept(launch))));
        BloomItem.broadcast = (world, launch) -> {
            var pos = launch.pad();
            PacketDistributor.sendToPlayersNear(world, null, pos.x, pos.y, pos.z, 256, launch);
        };
    }
}
