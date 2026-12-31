package com.tozyx.skybloom.launch;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;

public final class LauncherItem extends BlockItem {
    static final String OPEN_BOX="OpenBox";
    static boolean isOpenCopy(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains(OPEN_BOX);
    }

    public static BooleanSupplier shift=()->false;
    public record Grid(ItemContainerContents slots) implements TooltipComponent {}
    private final LauncherBlock launcher;

    public LauncherItem(LauncherBlock block) {
        super(block,new Item.Properties());
        launcher=block;
    }

    @Override public net.minecraft.world.InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext context) {
        if (launcher.creative && (context.getPlayer()==null || !context.getPlayer().isCreative()))
            return net.minecraft.world.InteractionResult.FAIL;
        return super.place(context);
    }

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var slots=stack.get(DataComponents.CONTAINER);
        if (launcher.box && slots!=null && shift.getAsBoolean()) return Optional.of(new Grid(slots));
        return Optional.empty();
    }

    private static Component line(String key,Object... args) {
        return Component.translatable("tooltip.skybloom.launcher."+key,args).withStyle(ChatFormatting.GRAY);
    }

    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
        super.appendHoverText(stack,context,lines,flag);
        if (launcher.creative) lines.add(line("creative").copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        var contents=stack.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY);
        // A tube has exactly one slot. Ctrl-picked stacks already in a player's inventory
        // may still carry vanilla block entity data instead of a container component.
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        ItemStack first=ItemStack.EMPTY;
        int count=0;
        if (launcher.box) {
            for (var shell:contents.nonEmptyItems()) count++;
        } else {
            first=contents.copyOne();
            count=first.isEmpty() ? 0 : 1;
            var blockData=stack.get(DataComponents.BLOCK_ENTITY_DATA);
            if (count==0 && blockData!=null) {
                tag=blockData.copyTag();
                var slot=tag.getCompound("Slot0");
                if (com.tozyx.skybloom.item.CustomShell.ID.toString().equals(slot.getString("id"))) {
                    count=1;
                    if (context.registries()!=null) first=ItemStack.parseOptional(context.registries(),slot);
                }
            }
        }
        boolean open=launcher.box && isOpenCopy(stack);
        if (launcher.box && count==0 && !open) {
            lines.add(line("paper"));
            return;
        }
        if (launcher.box) lines.add(Component.translatable(open ? "gui.skybloom.launcher.open" : "gui.skybloom.launcher.sealed")
            .withStyle(open ? ChatFormatting.YELLOW : ChatFormatting.GOLD));
        lines.add(line("loaded",count,launcher.box ? FiringOrder.SLOTS : 1));
        if (launcher.box) {
            var order=FiringOrder.from(tag.getInt("Order"));
            lines.add(line("order",Component.translatable("gui.skybloom."+order.label)));
            int interval=tag.getInt("Interval");
            int beats=order==FiringOrder.RANDOM ? count : FiringOrder.SLOTS;
            lines.add(line("timing",seconds(interval),seconds(interval*Math.max(0,beats-1))));
            if (!open) lines.add(line("shears"));
            if (count>0 && !shift.getAsBoolean()) lines.add(line("details"));
        } else {
            if (!first.isEmpty()) lines.add(first.getHoverName().copy().withStyle(ChatFormatting.YELLOW));
            if (launcher.adjustable) lines.add(line("angle",tag.getInt("Tilt"),tag.getInt("Yaw")));
        }
    }

    private static String seconds(int ticks) {
        return java.math.BigDecimal.valueOf(ticks*5L,2).stripTrailingZeros().toPlainString();
    }
}
