package com.tozyx.skybloom.neoforge;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.command.ClientCommands;
import com.tozyx.skybloom.client.config.ClientDiagnostics;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.client.editor.DesignerScreen;
import com.tozyx.skybloom.client.launch.LauncherScreen;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.launch.LauncherMenu;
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
        public static void screens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
            event.register(LauncherMenu.tube.get(),LauncherScreen::new);
            event.register(LauncherMenu.box.get(),LauncherScreen::new);
        }

        @SubscribeEvent
        public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
            ClientDiagnostics.initialize(!net.neoforged.fml.loading.FMLEnvironment.production);
            CustomShell.send = net.neoforged.neoforge.network.PacketDistributor::sendToServer;
            BloomItem.openEditor = DesignerScreen::open;
            SkyBloomNeoForge.receive = Preview::receive;
        }
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        DesignLibrary.initialize();
        ClientCommands.register(event.getDispatcher());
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

