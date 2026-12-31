package com.tozyx.skybloom.item;

import com.tozyx.skybloom.gameplay.RankRules;
import com.tozyx.skybloom.gameplay.GameplayConfig;
import com.tozyx.skybloom.gameplay.Research;
import com.tozyx.skybloom.gameplay.Progress;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.crafting.ShellCost;
import com.tozyx.skybloom.crafting.FlameColor;
import com.tozyx.skybloom.engine.ShellDesign;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import com.tozyx.skybloom.crafting.TableMenu;
import java.util.Map;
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

    public static int tint(ItemStack stack, int layer) {
        return layer == 1 ? 0xff000000 | DyedItemColor.getOrDefault(stack,0xc02e26) : -1;
    }

    public static ItemStack icon(ShellDesign.Casing casing,ShellDesign.Paper paper,int rgb) {
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ID));
        int model=paper.model(casing);
        if (model != 0)
            stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(model));
        stack.set(DataComponents.DYED_COLOR,new DyedItemColor(rgb,false));
        return stack;
    }

    public static ItemStack create(ShellDesign design,ShellData data,int count) {
        var result = icon(design.casing(),design.paper(),FlameColor.bandRgb(design));
        result.setCount(count);
        var tag = new CompoundTag();
        tag.putString("design",data.json());
        result.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        result.set(DataComponents.CUSTOM_NAME,Component.literal(data.name()));
        return result;
    }

    @Override public void onCraftedBy(ItemStack stack, net.minecraft.world.level.Level level,
                                      net.minecraft.world.entity.player.Player player) {
        super.onCraftedBy(stack,level,player);
        // Vanilla workbench recipes each produce one batch. Table batches are recorded separately.
        if (player instanceof ServerPlayer server && valid(stack))
            Progress.crafted(server,ShellData.design(read(stack)),ShellCost.BATCH_SIZE);
    }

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
            if (!ShellCost.validQuantity(count)) throw new IllegalArgumentException("Craft count must be a multiple of 4 from 4 to 64");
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
            var config = GameplayConfig.get();
            if (!(player.containerMenu instanceof TableMenu menu) || !menu.stillValid(player)) {
                player.displayClientMessage(Component.translatable("message.skybloom.table"),false);
                return;
            }
            var item = BuiltInRegistries.ITEM.get(ID);
            if (player.getCooldowns().isOnCooldown(item)) return;
            player.getCooldowns().addCooldown(item,5);
            var inv = player.getInventory();
            ShellData shell;
            ShellDesign design;
            Map<Item,Integer> materials;
            try {
                var entry=ShellData.get(json);
                shell=entry.data;
                design=entry.design;
                if (!player.isCreative() && config.research()) {
                    int missing=Research.required(design) & ~Progress.unlocked(player);
                    if (missing!=0) {
                        player.displayClientMessage(Component.translatable("message.skybloom.locked",RankRules.label(Research.minimumRank(missing)),Research.names(missing)),false);
                        return;
                    }
                }
                materials = player.isCreative() || config.cost()==0 ? Map.of() :
                    new ShellCost(design,config.cost()).required(count);
            } catch (RuntimeException invalid) {
                player.displayClientMessage(Component.translatable("message.skybloom.invalid"),false);
                return;
            }
            var result = create(design,shell,count);
            // Plan the entire exchange before touching any stack. A consumed stack can free a slot.
            int[] consume = new int[inv.items.size()];
            for (var entry : materials.entrySet()) {
                int need = entry.getValue();
                // Empty smaller stacks first so a full inventory can still receive the result.
                while (need > 0) {
                    int slot = -1;
                    for (int i = 0; i < consume.length; i++) {
                        var stack = inv.items.get(i);
                        if (consume[i] == 0 && ShellCost.matches(stack,entry.getKey()) &&
                            (slot < 0 || stack.getCount() < inv.items.get(slot).getCount())) slot = i;
                    }
                    if (slot < 0) {
                        player.displayClientMessage(Component.translatable("message.skybloom.missing",
                            entry.getKey().getDescription(),need),false);
                        return;
                    }
                    consume[slot] = Math.min(need,inv.items.get(slot).getCount());
                    need -= consume[slot];
                }
            }
            int room = 0;
            for (int i = 0; i < consume.length; i++) {
                var stack = inv.items.get(i);
                if (stack.isEmpty() || consume[i] == stack.getCount()) room += result.getMaxStackSize();
                else if (ItemStack.isSameItemSameComponents(result,stack))
                    room += Math.max(0,stack.getMaxStackSize()-stack.getCount());
            }
            if (room < count) {
                player.displayClientMessage(Component.translatable("message.skybloom.full",count),false);
                return;
            }
            for (int i=0;i<consume.length;i++) if (consume[i]>0) inv.removeItem(i,consume[i]);
            inv.placeItemBackInInventory(result);
            inv.setChanged();
            player.awardStat(net.minecraft.stats.Stats.ITEM_CRAFTED.get(item),count);
            Progress.crafted(player,design,count);
            player.displayClientMessage(Component.translatable("message.skybloom.made",count),false);
        }
    }
}
