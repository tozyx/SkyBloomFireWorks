package com.tozyx.skybloom.gameplay;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.tozyx.skybloom.SkyBloom;
import java.util.Arrays;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static net.minecraft.commands.Commands.*;

public final class GameplayCommands {
    private GameplayCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal(SkyBloom.ID)
            .then(literal("stats")
                .executes(ctx -> stats(ctx.getSource(),ctx.getSource().getPlayerOrException()))
                .then(argument("player",EntityArgument.player()).requires(s -> s.hasPermission(2))
                    .executes(ctx -> stats(ctx.getSource(),EntityArgument.getPlayer(ctx,"player")))))
            .then(literal("research")
                .then(literal("list")
                    .executes(ctx -> list(ctx.getSource(),ctx.getSource().getPlayerOrException()))
                    .then(argument("player",EntityArgument.player()).requires(s -> s.hasPermission(2))
                        .executes(ctx -> list(ctx.getSource(),EntityArgument.getPlayer(ctx,"player")))))
                .then(change("grant",true)).then(change("revoke",false))
                .then(literal("reset").requires(s -> s.hasPermission(2))
                    .then(argument("player",EntityArgument.player()).executes(ctx ->
                        update(ctx.getSource(),EntityArgument.getPlayer(ctx,"player"),"all",false)))))
            .then(literal("gameplay").requires(s -> s.hasPermission(2))
                .then(literal("reload").executes(ctx -> reload(ctx.getSource())))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String action, boolean grant) {
        return literal(action).requires(s -> s.hasPermission(2))
            .then(argument("player",EntityArgument.player())
                .then(argument("id",StringArgumentType.word())
                    .suggests((ctx,builder) -> SharedSuggestionProvider.suggest(
                        Stream.concat(Stream.of("all"),Arrays.stream(Research.values()).map(Research::id)),builder))
                    .executes(ctx -> update(ctx.getSource(),EntityArgument.getPlayer(ctx,"player"),
                        StringArgumentType.getString(ctx,"id"),grant))));
    }

    private static int update(CommandSourceStack src, ServerPlayer player, String id, boolean grant) {
        int mask = id.equals("all") ? Research.ALL : 0;
        for (var entry : Research.values()) if (entry.id().equals(id)) mask=entry.bit();
        if (mask == 0) {
            src.sendFailure(Component.translatable("message.skybloom.unknown",id));
            return 0;
        }
        Progress.change(player,mask,grant);
        return list(src,player);
    }

    private static int list(CommandSourceStack src, ServerPlayer player) {
        int grants = Progress.grants(player);
        int count = Progress.count(player);
        var rules = GameplayConfig.get().rankRequirements;
        int rank = rules.rank(count);
        int earned = Research.earned(rank);
        src.sendSuccess(() -> Component.translatable("message.skybloom.grants",player.getName(),
            Component.translatable(GameplayConfig.get().research() ? "message.skybloom.gated" : "message.skybloom.open"),
            RankRules.label(rank), count, rank==4 ? Component.translatable("rank.skybloom.max") :
                Component.translatable("rank.skybloom.remaining",rules.threshold(rank+1)-count),
            earned==0 ? Component.translatable("rank.skybloom.basic") : Research.names(earned),
            grants==0 ? Component.literal("—") : Research.names(grants)),false);
        return 1;
    }

    private static int stats(CommandSourceStack src, ServerPlayer player) {
        src.sendSuccess(() -> Progress.of(player).summary(player.getGameProfile().getName()),false);
        return 1;
    }

    private static int reload(CommandSourceStack src) {
        if (!GameplayConfig.reload()) {
            src.sendFailure(Component.translatable("message.skybloom.config_error"));
            return 0;
        }
        for (var player : src.getServer().getPlayerList().getPlayers()) Progress.login(player);
        src.sendSuccess(() -> Component.translatable("message.skybloom.reloaded",GameplayConfig.get().mode),true);
        return 1;
    }
}
