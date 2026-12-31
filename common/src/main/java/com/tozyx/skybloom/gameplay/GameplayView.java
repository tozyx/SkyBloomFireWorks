package com.tozyx.skybloom.gameplay;

import com.tozyx.skybloom.SkyBloom;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public record GameplayView(double price, int unlocked, boolean salt,
                           int completed, RankRules ranks, boolean gated, int boilTicks, int saltYield, int coastYield) implements CustomPacketPayload {
    public static final Type<GameplayView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"gameplay_recipes"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GameplayView> CODEC = StreamCodec.of(
        (buf,view) -> {
            buf.writeBoolean(true); // Keep the original table flag on the wire for older clients.
            buf.writeDouble(view.price);
            buf.writeVarInt(view.unlocked);
            buf.writeBoolean(view.salt);
            buf.writeByte(view.completed);
            buf.writeByte(view.ranks.artisan());
            buf.writeByte(view.ranks.designer());
            buf.writeByte(view.ranks.master());
            buf.writeBoolean(view.gated);
            buf.writeVarInt(view.boilTicks);
            buf.writeByte(view.saltYield);
            buf.writeByte(view.coastYield);
        },
        buf -> {
            buf.readBoolean(); // Legacy table flag.
            return new GameplayView(buf.readDouble(),buf.readVarInt(),buf.readBoolean(),
                buf.readUnsignedByte(),new RankRules(buf.readUnsignedByte(),buf.readUnsignedByte(),
                buf.readUnsignedByte()),buf.readBoolean(),buf.readVarInt(),buf.readUnsignedByte(),buf.readUnsignedByte());
        });
    public static BiConsumer<ServerPlayer,GameplayView> send;
    public static GameplayView client = new GameplayView(1,Research.ALL,true,0,RankRules.DEFAULT,false,400,2,3);

    @Override public Type<GameplayView> type() { return TYPE; }
    public int rank() { return ranks.rank(completed); }

    public static void sync(ServerPlayer player) {
        var config = GameplayConfig.get();
        send.accept(player,new GameplayView(config.cost(),Progress.unlocked(player),
            config.enableSaltBoiling,Progress.count(player),config.rankRequirements,config.research(),
            config.saltBoilingTicks,config.saltYield,config.coastalSaltYield));
    }
}
