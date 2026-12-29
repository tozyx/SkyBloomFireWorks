package com.tozyx.skybloom.client.guide;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.mixin.ContainerScreenAccessor;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Poll the configured binding only in screens, where vanilla movement input is suspended. */
public final class GuideInput {
    private GuideInput() {}
    private static final GuideHold hold=new GuideHold();
    private static final ConcurrentHashMap<String,Lookup> viewers=new ConcurrentHashMap<>();
    private static Screen owner;
    private static ItemStack target=ItemStack.EMPTY;
    private static boolean released=true;
    public static final KeyMapping LOOKUP=new KeyMapping("key.skybloom.guide",GLFW.GLFW_KEY_W,KeyMapping.CATEGORY_INVENTORY);
    private static Supplier<InputConstants.Key> binding=()->InputConstants.UNKNOWN;

    public static void binding(Supplier<InputConstants.Key> provider) { binding=provider; }

    public interface Lookup {
        // null when a viewer owns keyboard focus, EMPTY when there is no hovered stack.
        ItemStack find(Screen screen,int x,int y);
    }
    public static void register(String id,Lookup lookup) { viewers.put(id,lookup); }
    public static void unregister(String id) { viewers.remove(id); }

    private static boolean pressed(long window) {
        var key=binding.get();
        if (key==InputConstants.UNKNOWN) return false;
        if (key.getType()==InputConstants.Type.MOUSE)
            return GLFW.glfwGetMouseButton(window,key.getValue())==GLFW.GLFW_PRESS;
        return key.getType()==InputConstants.Type.KEYSYM && InputConstants.isKeyDown(window,key.getValue());
    }

    static boolean supported(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(SkyBloom.ID);
    }
    public static void tooltip(ItemStack stack,List<Component> lines) {
        if (!supported(stack) || LOOKUP.isUnbound()) return;
        var mc=Minecraft.getInstance();
        if (!mc.isSameThread() || mc.screen==null || mc.screen instanceof GuideScreen) return;
        var line=Component.translatable("guide.skybloom.hold",LOOKUP.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.GRAY))
            .withStyle(ChatFormatting.DARK_GRAY);
        if (owner==mc.screen && ItemStack.isSameItemSameComponents(stack,target)) {
            int width=Math.max(1,mc.font.width(line)/Math.max(1,mc.font.width("|")));
            int progress=(int)(width*hold.visible(mc.getTimer().getGameTimeDeltaPartialTick(false)));
            line=Component.literal("|".repeat(progress)).withStyle(ChatFormatting.GOLD)
                .append(Component.literal("|".repeat(width-progress)).withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Math.min(1,lines.size()),line);
    }

    public static void home() {
        var mc=Minecraft.getInstance();
        mc.tell(()->{ if (mc.player!=null) mc.setScreen(new GuideScreen(null,ItemStack.EMPTY)); });
    }

    private static void clear() { target=ItemStack.EMPTY; hold.reset(); owner=null; }

    public static void tick() {
        var mc=Minecraft.getInstance();
        var screen=mc.screen;
        if (screen==null || mc.player==null || !mc.isWindowActive()) {
            if (owner!=null) clear();
            released=false;
            return;
        }
        boolean down=pressed(mc.getWindow().getWindow());
        if (!down) {
            released=true;
            if (owner==null) return;
        }
        if (!released || screen instanceof GuideScreen || !mc.player.containerMenu.getCarried().isEmpty()
                || (screen.getFocused() instanceof EditBox box && box.canConsumeInput())) {
            clear();
            return;
        }
        int x=(int)(mc.mouseHandler.xpos()*screen.width/mc.getWindow().getScreenWidth());
        int y=(int)(mc.mouseHandler.ypos()*screen.height/mc.getWindow().getScreenHeight());
        ItemStack stack=ItemStack.EMPTY;
        for (var entry:viewers.entrySet()) {
            try {
                var found=entry.getValue().find(screen,x,y);
                if (found==null) { clear(); return; }
                if (!found.isEmpty()) { stack=found; break; }
            } catch (RuntimeException | LinkageError failure) {
                viewers.remove(entry.getKey(),entry.getValue());
                LogUtils.getLogger().warn("Guide lookup unavailable for {}",entry.getKey(),failure);
            }
        }
        if (stack.isEmpty() && screen instanceof ContainerScreenAccessor container) {
            var slot=container.skybloom$hoveredSlot();
            if (slot!=null) stack=slot.getItem();
        }
        if (!supported(stack)) { clear(); return; }
        if (screen!=owner || !ItemStack.isSameItemSameComponents(stack,target)) {
            clear();
            if (!down) return;
            target=stack.copy();
            owner=screen;
        }
        if (hold.tick(down)) {
            var guide=new GuideScreen(screen,target);
            clear();
            released=false;
            mc.setScreen(guide);
        } else if (!down && hold.empty()) clear();
    }
}
