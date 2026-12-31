package com.tozyx.skybloom.fabric;

import com.tozyx.skybloom.client.command.ClientCommands;
import com.tozyx.skybloom.client.config.ClientDiagnostics;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.client.editor.DesignerScreen;
import com.tozyx.skybloom.client.launch.LauncherScreen;
import com.tozyx.skybloom.client.launch.BoxCaps;
import com.tozyx.skybloom.client.render.SparklerRenderer;
import com.tozyx.skybloom.client.render.ExtraModels;
import com.tozyx.skybloom.client.render.FountainModel;
import com.tozyx.skybloom.launch.LauncherEntity;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.launch.ShellFlights;
import com.tozyx.skybloom.crafting.TableMenu;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.client.recipes.RecipeCatalog;
import com.tozyx.skybloom.item.GuideBook;
import com.tozyx.skybloom.client.guide.GuideInput;
import com.tozyx.skybloom.launch.LauncherMenu;
import com.tozyx.skybloom.launch.LauncherItem;
import com.tozyx.skybloom.client.launch.LauncherTooltip;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public final class SkyBloomFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(RecipeCatalog.MAIN_TAB)
            .register(entries->RecipeCatalog.creativeShells(entries::accept));
        net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin.register(
            context->{
                context.modifyModelAfterBake().register((model,ctx)->FountainModel.bake(ctx.topLevelId(),model));
                context.addModels(BoxCaps.EMPTY,BoxCaps.LOADED,BoxCaps.CREATIVE_EMPTY,BoxCaps.CREATIVE_LOADED,
                    SparklerRenderer.ICON,SparklerRenderer.WIRE,SparklerRenderer.COATING,ExtraModels.CRACKER);
            });
        ExtraModels.models(id->((net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager)
            net.minecraft.client.Minecraft.getInstance().getModelManager()).getModel(id));
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(LauncherEntity.type.get(),
            context->new BoxCaps(context,id->((net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager)
                net.minecraft.client.Minecraft.getInstance().getModelManager()).getModel(id)));
        ClientDiagnostics.initialize(net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment());
        ColorProviderRegistry.ITEM.register(CustomShell::tint,BuiltInRegistries.ITEM.get(CustomShell.ID));
        CustomShell.send = net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking::send;
        net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback.EVENT.register(
            data->data instanceof LauncherItem.Grid grid ? new LauncherTooltip(grid) : null);
        LauncherItem.shift=net.minecraft.client.gui.screens.Screen::hasShiftDown;
        LauncherMenu.sendRename = net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking::send;
        net.minecraft.client.gui.screens.MenuScreens.register(TableMenu.type.get(),DesignerScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(LauncherMenu.tube.get(),LauncherScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(LauncherMenu.box.get(),LauncherScreen::new);
        KeyBindingHelper.registerKeyBinding(GuideInput.LOOKUP);
        GuideInput.binding(()->KeyBindingHelper.getBoundKeyOf(GuideInput.LOOKUP));
        net.minecraft.client.KeyMapping.resetMapping();
        GuideBook.open = GuideInput::home;
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register(
            (stack,context,flag,lines)->GuideInput.tooltip(stack,lines));
        ClientTickEvents.END_CLIENT_TICK.register(client->GuideInput.tick());
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            GameplayView.TYPE, (view,context) -> context.client().execute(() -> GameplayView.client=view));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            BloomItem.Launch.TYPE, (launch, context) -> context.client().execute(() -> Preview.receive(launch)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            ShellFlights.Impact.TYPE,(impact,context)->context.client().execute(()->Preview.impact(impact)));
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

