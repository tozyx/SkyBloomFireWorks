package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.client.command.ClientCommands;
import com.tozyx.skybloom.client.config.ClientDiagnostics;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.client.editor.DesignerScreen;
import com.tozyx.skybloom.client.launch.LauncherScreen;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.launch.LauncherMenu;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class SkyBloomFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientDiagnostics.initialize(net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment());
        CustomShell.send = net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking::send;
        net.minecraft.client.gui.screens.MenuScreens.register(LauncherMenu.tube.get(),LauncherScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(LauncherMenu.box.get(),LauncherScreen::new);
        BloomItem.openEditor = DesignerScreen::open;
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            BloomItem.Launch.TYPE, (launch, context) -> context.client().execute(() -> Preview.receive(launch)));
        DesignLibrary.initialize();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> ClientCommands.register(dispatcher));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Preview.shutdown());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Preview.tick());
        WorldRenderEvents.LAST.register(ctx ->
            Preview.illuminate(ctx.positionMatrix(), ctx.projectionMatrix(), ctx.camera(), ctx.tickCounter().getGameTimeDeltaPartialTick(false)));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx ->
            Preview.render(ctx.positionMatrix(), ctx.projectionMatrix(), ctx.camera(), ctx.tickCounter().getGameTimeDeltaPartialTick(false)));
    }
}

