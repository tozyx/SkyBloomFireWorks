package com.tozyx.skybloom.item;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.network.DesignWire;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class BloomItem extends Item {
    public static final List<String> TYPES = List.of("willow", "peony", "saturn", "senrin", "crossette", "designer");
    public static BiConsumer<ServerLevel, Launch> broadcast;
    public static Runnable openEditor;
    private final String preset;

    public BloomItem(String preset) {
        super(new Properties().stacksTo(preset.equals("designer") ? 1 : 64));
        this.preset = preset;
    }

    public record Launch(String preset, Vec3 pad, float yaw, long seed, int tilt, String design) implements CustomPacketPayload {
        public Launch(String preset,Vec3 pad,float yaw,long seed) {
            this(preset,pad,yaw,seed,0,"");
        }
        public Launch {
            if (tilt<0 || tilt>45 || !Float.isFinite(yaw)) throw new IllegalArgumentException();
        }
        public static final Type<Launch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID, "launch_v4"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Launch> CODEC = StreamCodec.of(
            (buf, event) -> {
                buf.writeUtf(event.preset, 32);
                buf.writeByte(event.tilt);
                DesignWire.write(buf,event.design);
                buf.writeDouble(event.pad.x).writeDouble(event.pad.y).writeDouble(event.pad.z).writeFloat(event.yaw).writeLong(event.seed);
            },
            buf -> {
                String id = buf.readUtf(32);
                int tilt = buf.readUnsignedByte();
                String design = DesignWire.read(buf);
                return new Launch(id, new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(), buf.readLong(),tilt,design);
            });

        @Override public Type<Launch> type() { return TYPE; }
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Vec3 pad = context.getClickLocation().relative(context.getClickedFace(), .1);
        return activate(context.getLevel(), context.getPlayer(), context.getItemInHand(), pad);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Vec3 pad = player.position().add(Vec3.directionFromRotation(0, player.getYRot())).add(0, .2, 0);
        return new InteractionResultHolder<>(activate(level, player, stack, pad), stack);
    }

    private InteractionResult activate(Level level, Player player, ItemStack stack, Vec3 pad) {
        if (player == null) return InteractionResult.PASS;
        if (preset.equals("designer")) {
            if (level.isClientSide) openEditor.run();
        } else if (level instanceof ServerLevel server) {
            broadcast.accept(server, new Launch(preset, pad, player.getYRot(), server.random.nextLong()));
            stack.consume(1, player);
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
