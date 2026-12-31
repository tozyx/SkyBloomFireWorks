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
import com.tozyx.skybloom.client.launch.BoxCaps;
import com.tozyx.skybloom.client.render.SparklerRenderer;
import com.tozyx.skybloom.client.render.ExtraModels;
import com.tozyx.skybloom.client.render.FountainModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import com.tozyx.skybloom.launch.LauncherEntity;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.crafting.TableMenu;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.client.recipes.RecipeCatalog;
import com.tozyx.skybloom.item.GuideBook;
import com.tozyx.skybloom.client.guide.GuideInput;
import com.tozyx.skybloom.launch.LauncherMenu;
import com.tozyx.skybloom.launch.LauncherItem;
import com.tozyx.skybloom.client.launch.LauncherTooltip;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import com.mojang.blaze3d.platform.InputConstants;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = SkyBloom.ID, value = Dist.CLIENT)
public final class SkyBloomNeoForgeClient {
    @SubscribeEvent
    public static void creativeShells(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) {
        if (RecipeCatalog.MAIN_TAB.equals(event.getTabKey())) RecipeCatalog.creativeShells(event::accept);
    }

    @SubscribeEvent
    public static void guideKey(RegisterKeyMappingsEvent event) {
        var key=GuideInput.LOOKUP;
        key.setKeyConflictContext(KeyConflictContext.GUI);
        event.register(key);
        GuideInput.binding(()->key.isActiveAndMatches(key.getKey())?key.getKey():InputConstants.UNKNOWN);
    }

    @SubscribeEvent
    public static void tooltipFactories(net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(LauncherItem.Grid.class,LauncherTooltip::new);
    }

    @SubscribeEvent
    public static void itemColors(RegisterColorHandlersEvent.Item event) {
        event.register(CustomShell::tint,BuiltInRegistries.ITEM.get(CustomShell.ID));
    }

    @SubscribeEvent
    public static void fountainModel(net.neoforged.neoforge.client.event.ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll(FountainModel::bake);
    }

    @SubscribeEvent
    public static void additionalModels(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event) {
        event.register(new ModelResourceLocation(SparklerRenderer.ICON,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(SparklerRenderer.WIRE,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(SparklerRenderer.COATING,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(ExtraModels.CRACKER,ModelResourceLocation.STANDALONE_VARIANT));
        ExtraModels.models(id->net.minecraft.client.Minecraft.getInstance().getModelManager().getModel(
            new ModelResourceLocation(id,ModelResourceLocation.STANDALONE_VARIANT)));
        event.register(new ModelResourceLocation(BoxCaps.EMPTY,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(BoxCaps.LOADED,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(BoxCaps.CREATIVE_EMPTY,ModelResourceLocation.STANDALONE_VARIANT));
        event.register(new ModelResourceLocation(BoxCaps.CREATIVE_LOADED,ModelResourceLocation.STANDALONE_VARIANT));
    }

    @SubscribeEvent
    public static void boxCaps(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(LauncherEntity.type.get(),context->new BoxCaps(context,
            id->net.minecraft.client.Minecraft.getInstance().getModelManager().getModel(
                new ModelResourceLocation(id,ModelResourceLocation.STANDALONE_VARIANT))));
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent event) {
        event.register(TableMenu.type.get(),DesignerScreen::new);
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
        LauncherItem.shift=net.minecraft.client.gui.screens.Screen::hasShiftDown;
        LauncherMenu.sendRename = PacketDistributor::sendToServer;
        GuideBook.open = GuideInput::home;
        SkyBloomNeoForge.receive = Preview::receive;
        SkyBloomNeoForge.impactReceiver = Preview::impact;
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        DesignLibrary.initialize();
        ClientCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void tooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        GuideInput.tooltip(event.getItemStack(),event.getToolTip());
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        Preview.shutdown();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        GuideInput.tick();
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

