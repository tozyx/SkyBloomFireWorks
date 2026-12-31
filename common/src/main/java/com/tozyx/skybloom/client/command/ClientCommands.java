package com.tozyx.skybloom.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.config.PerformanceScreen;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.engine.Burst;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;

/** Both loaders supply their own source type. All actions run on the local client. */
public final class ClientCommands {
    private ClientCommands() {}

    public static <S> void register(CommandDispatcher<S> dispatcher) {
        dispatcher.register(LiteralArgumentBuilder.<S>literal(SkyBloom.ID)
            .then(LiteralArgumentBuilder.<S>literal("settings").executes(ctx -> PerformanceScreen.open()))
            .then(ClientCommands.<S>debug()));
    }

    private static <S> LiteralArgumentBuilder<S> debug() {
        return LiteralArgumentBuilder.<S>literal("debug")
            .requires(source -> {
                var player=Minecraft.getInstance().player;
                return player!=null && player.hasPermissions(SkyBloom.OP_LEVEL);
            })
            .then(LiteralArgumentBuilder.<S>literal("clear").executes(ctx -> Preview.clear()))
            .then(LiteralArgumentBuilder.<S>literal("fire")
                .executes(ctx -> DesignLibrary.list())
                .then(RequiredArgumentBuilder.<S,String>argument("id",StringArgumentType.greedyString())
                    .suggests((ctx,builder) -> SharedSuggestionProvider.suggest(DesignLibrary.ids(),builder))
                    .executes(ctx -> DesignLibrary.fire(StringArgumentType.getString(ctx,"id")))))
            .then(LiteralArgumentBuilder.<S>literal("salvo")
                .executes(ctx -> Preview.salvo(5))
                .then(RequiredArgumentBuilder.<S,Integer>argument("count",IntegerArgumentType.integer(1,16))
                    .executes(ctx -> Preview.salvo(IntegerArgumentType.getInteger(ctx,"count")))))
            .then(LiteralArgumentBuilder.<S>literal("hud").executes(ctx -> Preview.toggleHud()))
            .then(LiteralArgumentBuilder.<S>literal("seed")
                .then(LiteralArgumentBuilder.<S>literal("random").executes(ctx -> Preview.seedMode(false)))
                .then(LiteralArgumentBuilder.<S>literal("fixed").executes(ctx -> Preview.seedMode(true))))
            .then(LiteralArgumentBuilder.<S>literal("sparks")
                .executes(ctx -> Preview.stress(16384))
                .then(RequiredArgumentBuilder.<S,Integer>argument("count",IntegerArgumentType.integer(1,Burst.MAX_SPARKS))
                    .executes(ctx -> Preview.stress(IntegerArgumentType.getInteger(ctx,"count")))));
    }
}
