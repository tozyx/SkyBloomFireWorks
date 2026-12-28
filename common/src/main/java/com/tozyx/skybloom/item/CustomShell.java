package com.tozyx.skybloom.item;

import com.tozyx.skybloom.SkyBloom;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;

public final class CustomShell extends Item {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"custom_shell");
    public static Consumer<Craft> send;
    public CustomShell() { super(new Properties().stacksTo(64)); }

    public static boolean valid(ItemStack stack) {
        if (!(stack.getItem() instanceof CustomShell)) return false;
        try { ShellData.design(read(stack)); return true; }
        catch (RuntimeException invalid) { return false; }
    }

    public static String read(ItemStack stack) {
        if (!(stack.getItem() instanceof CustomShell)) return "";
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getString("design");
    }

    public record Craft(String json,int count) implements CustomPacketPayload {
        public Craft {
            if (count<1 || count>64) throw new IllegalArgumentException("Craft count must be 1–64");
        }
        public static final Type<Craft> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"craft_shell_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Craft> CODEC = StreamCodec.of(
            (buf,event)->{
                buf.writeUtf(event.json,ShellData.LIMIT);
                buf.writeByte(event.count);
            }, buf->new Craft(buf.readUtf(ShellData.LIMIT),buf.readUnsignedByte()));
        @Override public Type<Craft> type() { return TYPE; }

        public void apply(ServerPlayer player) {
            if (player.isSpectator() || !player.isAlive() || player.level().isClientSide) return;
            var item = BuiltInRegistries.ITEM.get(ID);
            if (player.getCooldowns().isOnCooldown(item)) return;
            player.getCooldowns().addCooldown(item,5);
            var inv = player.getInventory();
            ShellData shell;
            try {
                shell = ShellData.parse(json);
            } catch (RuntimeException invalid) {
                player.displayClientMessage(Component.translatable("message.skybloom.invalid"),false);
                return;
            }
            var tag = new CompoundTag();
            tag.putString("design",shell.json());
            var result = new ItemStack(item,count);
            result.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
            result.set(DataComponents.CUSTOM_NAME,Component.literal(shell.name()));
            // Plan the entire exchange before touching any stack. A consumed stack can free a slot.
            int need=player.isCreative()?0:count;
            int room=0;
            int[] consume=new int[inv.items.size()];
            // Prefer freeing a slot, even if an earlier, larger stack could cover the request.
            for (int i=0;need>0 && i<consume.length;i++) {
                var stack=inv.items.get(i);
                if (stack.is(Items.FIREWORK_ROCKET) && stack.getCount()<=need) {
                    consume[i]=stack.getCount();
                    need-=consume[i];
                    break;
                }
            }
            for (int i=0;i<consume.length;i++) {
                var stack=inv.items.get(i);
                if (need>0 && consume[i]==0 && stack.is(Items.FIREWORK_ROCKET)) {
                    consume[i]=Math.min(stack.getCount(),need);
                    need-=consume[i];
                }
                if (stack.isEmpty() || consume[i]==stack.getCount()) room+=result.getMaxStackSize();
                else if (ItemStack.isSameItemSameComponents(result,stack))
                    room+=Math.max(0,stack.getMaxStackSize()-stack.getCount());
            }
            if (need>0 || room<count) {
                player.displayClientMessage(Component.translatable(need>0?"message.skybloom.rocket":
                    "message.skybloom.full",count),false);
                return;
            }
            for (int i=0;i<consume.length;i++) if (consume[i]>0) inv.removeItem(i,consume[i]);
            inv.placeItemBackInInventory(result);
            inv.setChanged();
            player.displayClientMessage(Component.translatable("message.skybloom.made",count),false);
        }
    }
}
