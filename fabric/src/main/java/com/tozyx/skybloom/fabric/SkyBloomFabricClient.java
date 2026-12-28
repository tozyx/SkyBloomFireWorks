package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.BloomItem;
import com.tozyx.skybloom.client.Preview;
import com.tozyx.skybloom.client.DesignLibrary;
import com.tozyx.skybloom.client.DesignerScreen;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.SharedSuggestionProvider;
import com.tozyx.skybloom.engine.Burst;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class SkyBloomFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        com.tozyx.skybloom.client.ClientDiagnostics.initialize(net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment());
        BloomItem.openEditor = DesignerScreen::open;
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            BloomItem.Launch.TYPE, (launch, context) -> context.client().execute(() -> Preview.receive(launch)));
        DesignLibrary.installExamples();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
            dispatcher.register(ClientCommandManager.literal("skybloom")
                .then(ClientCommandManager.literal("settings").executes(ctx -> com.tozyx.skybloom.client.PerformanceScreen.open()))
                .then(ClientCommandManager.literal("editor").executes(ctx -> DesignerScreen.open()))
                .then(ClientCommandManager.literal("salvo")
                    .executes(ctx -> Preview.salvo(5))
                    .then(ClientCommandManager.argument("count", IntegerArgumentType.integer(1, 16))
                        .executes(ctx -> Preview.salvo(IntegerArgumentType.getInteger(ctx, "count")))))
                .then(ClientCommandManager.literal("seed")
                    .then(ClientCommandManager.literal("random").executes(ctx -> Preview.seedMode(false)))
                    .then(ClientCommandManager.literal("fixed").executes(ctx -> Preview.seedMode(true))))
                .then(ClientCommandManager.literal("debug").executes(ctx -> Preview.debug()))
                .then(ClientCommandManager.literal("clear").executes(ctx -> Preview.clear()))
                .then(ClientCommandManager.literal("list").executes(ctx -> DesignLibrary.list()))
                .then(ClientCommandManager.literal("fire")
                    .then(ClientCommandManager.argument("id", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(DesignLibrary.ids(), builder))
                        .executes(ctx -> DesignLibrary.fire(StringArgumentType.getString(ctx, "id")))))
                .then(ClientCommandManager.literal("willow").executes(ctx -> Preview.willow()))
                .then(ClientCommandManager.literal("preview")
                .executes(ctx -> Preview.launch(16384))
                .then(ClientCommandManager.argument("count", IntegerArgumentType.integer(1, Burst.MAX_SPARKS))
                    .executes(ctx -> Preview.launch(IntegerArgumentType.getInteger(ctx, "count")))))));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Preview.shutdown());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> Preview.tick());
        WorldRenderEvents.LAST.register(ctx ->
            Preview.illuminate(ctx.positionMatrix(), ctx.projectionMatrix(), ctx.camera(), ctx.tickCounter().getGameTimeDeltaPartialTick(false)));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx ->
            Preview.render(ctx.positionMatrix(), ctx.projectionMatrix(), ctx.camera(), ctx.tickCounter().getGameTimeDeltaPartialTick(false)));
    }
}

