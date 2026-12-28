package com.tozyx.skybloom.neoforge;

import com.tozyx.skybloom.BloomItem;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.Preview;
import com.tozyx.skybloom.client.DesignLibrary;
import com.tozyx.skybloom.client.DesignerScreen;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.SharedSuggestionProvider;
import com.tozyx.skybloom.engine.Burst;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = SkyBloom.ID, value = Dist.CLIENT)
public final class SkyBloomNeoForgeClient {
    @EventBusSubscriber(modid = SkyBloom.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
            com.tozyx.skybloom.client.ClientDiagnostics.initialize(!net.neoforged.fml.loading.FMLEnvironment.production);
            BloomItem.openEditor = DesignerScreen::open;
            SkyBloomNeoForge.receive = Preview::receive;
        }
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        DesignLibrary.installExamples();
        event.getDispatcher().register(Commands.literal("skybloom")
                .then(Commands.literal("settings").executes(ctx -> com.tozyx.skybloom.client.PerformanceScreen.open()))
                .then(Commands.literal("editor").executes(ctx -> DesignerScreen.open()))
                .then(Commands.literal("salvo")
                    .executes(ctx -> Preview.salvo(5))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
                        .executes(ctx -> Preview.salvo(IntegerArgumentType.getInteger(ctx, "count")))))
                .then(Commands.literal("seed")
                    .then(Commands.literal("random").executes(ctx -> Preview.seedMode(false)))
                    .then(Commands.literal("fixed").executes(ctx -> Preview.seedMode(true))))
                .then(Commands.literal("debug").executes(ctx -> Preview.debug()))
                .then(Commands.literal("clear").executes(ctx -> Preview.clear()))
                .then(Commands.literal("list").executes(ctx -> DesignLibrary.list()))
                .then(Commands.literal("fire")
                    .then(Commands.argument("id", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(DesignLibrary.ids(), builder))
                        .executes(ctx -> DesignLibrary.fire(StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("willow").executes(ctx -> Preview.willow()))
            .then(Commands.literal("preview")
                .executes(ctx -> Preview.launch(16384))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, Burst.MAX_SPARKS))
                    .executes(ctx -> Preview.launch(IntegerArgumentType.getInteger(ctx, "count"))))));
    }

    @SubscribeEvent
    public static void shutdown(net.neoforged.neoforge.event.GameShuttingDownEvent event) {
        Preview.shutdown();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Preview.tick();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            Preview.illuminate(event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            Preview.render(event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }
}

