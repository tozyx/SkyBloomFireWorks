package com.tozyx.skybloom.neoforge;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.command.ClientCommands;
import com.tozyx.skybloom.client.config.ClientDiagnostics;
import com.tozyx.skybloom.client.config.PerformanceScreen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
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
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = SkyBloom.ID, value = Dist.CLIENT)
public final class SkyBloomNeoForgeClient {
    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent event) {
        event.register(LauncherMenu.tube.get(),LauncherScreen::new);
        event.register(LauncherMenu.box.get(),LauncherScreen::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        IConfigScreenFactory factory = (container, parent) -> PerformanceScreen.create(parent);
        ModList.get().getModContainerById(SkyBloom.ID).orElseThrow()
            .registerExtensionPoint(IConfigScreenFactory.class, factory);
        ClientDiagnostics.initialize(!FMLEnvironment.production);
        CustomShell.send = PacketDistributor::sendToServer;
        BloomItem.openEditor = DesignerScreen::open;
        SkyBloomNeoForge.receive = Preview::receive;
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        DesignLibrary.initialize();
        ClientCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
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

