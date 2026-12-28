package com.tozyx.skybloom.client;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static com.tozyx.skybloom.client.PerformanceConfig.*;

public final class PerformanceScreen extends Screen {
    private PerformanceConfig draft = Preview.settings().copy();
    private final List<Runnable> labels = new ArrayList<>();
    private int x, y, w, col;
    private Button targetButton;
    private boolean error;

    private PerformanceScreen() { super(Component.literal("SkyBloom  ·  性能设置")); }

    public static int open() {
        var mc = Minecraft.getInstance();
        mc.tell(() -> { if (mc.level != null) mc.setScreen(new PerformanceScreen()); });
        return 1;
    }

    private static int next(int[] values, int value) {
        for (int i : values) if (i>value) return i;
        return values[0];
    }

    private void refresh() {
        labels.forEach(Runnable::run);
        targetButton.active = draft.adaptive;
    }

    private Button option(int side,int row,Supplier<String> text,Runnable action,String hint) {
        var b = addRenderableWidget(Button.builder(Component.literal(text.get()), ignored -> {
            action.run();
            refresh();
        }).bounds(x+side*(col+8),y+41+row*22,col,20)
          .tooltip(Tooltip.create(Component.literal(hint))).build());
        labels.add(() -> b.setMessage(Component.literal(text.get())));
        return b;
    }

    @Override protected void init() {
        labels.clear();
        w = Math.min(372,width-28);
        col = (w-8)/2;
        x = (width-w)/2;
        y = (height-228)/2;
        option(0,0,()->"画质预设  "+NAMES[draft.preset()],
            ()->draft.preset((draft.preset()+1)%4),"按低、中、高、极致切换。更换预设会重设预算和画面细节。");
        option(0,1,()->"同时燃放  "+draft.maxShells+" 枚",
            ()->draft.maxShells=next(SHELLS,draft.maxShells),"仅限制新发射，已在空中的烟花会继续播放。");
        option(0,2,()->"实例预算  "+String.format(java.util.Locale.ROOT,"%,d",draft.instances),
            ()->draft.instances=next(BUDGETS,draft.instances),"按火星、拖尾和烟雾的峰值预留。超限时跳过新烟花，极致档会增加显存占用。");
        option(0,3,()->"自适应  "+(draft.adaptive?"开启":"关闭"),
            ()->draft.adaptive=!draft.adaptive,"持续低帧时逐步减少次要细节，帧率恢复后再提高。保留主星轨迹。");
        targetButton=option(0,4,()->"目标帧率  "+draft.target+" FPS",
            ()->draft.target=next(TARGETS,draft.target),"建议设在静止帧率和游戏帧率上限以下。此项不会更改游戏限帧。");
        option(1,0,()->"金柳余烬  "+draft.embers+"%",
            ()->draft.embers=next(DENSITY,draft.embers),"调整金柳拖尾中的独立火星，不改变主体轨迹。");
        option(1,1,()->"烟雾密度  "+draft.smoke+"%",
            ()->draft.smoke=next(DENSITY,draft.smoke),"按固定顺序选取烟团，不改变烟花寿命。");
        option(1,2,()->"拖尾采样  "+new String[]{"完整","每 2 刻","每 3 刻"}[draft.trailStep-1],
            ()->draft.trailStep=draft.trailStep%3+1,"降低采样时连接保留的端点，减少拖尾段数量。");
        option(1,3,()->"水面倒影  "+new String[]{"关闭","半分辨率","完整"}[draft.reflection],
            ()->draft.reflection=(draft.reflection+1)%3,"仅适用于 Photon v1.4。半分辨率将镜像纹理宽高各减半。");
        option(1,4,()->"环境闪光  "+(draft.flash?"开启":"关闭"),
            ()->draft.flash=!draft.flash,"控制地面和云层受光，不改变主星亮度。");
        option(0,5,()->"预热模式  "+draft.warmup.label,
            ()->draft.warmup=draft.warmup.next(),"重启客户端后生效。轻量和智能等待帧率稳定，完整模式会提前模拟较高负载。");
        option(1,5,()->"Debug  "+(draft.diagnostics()?"开启":"关闭"),this::toggleDebug,
            "仅供开发者使用。开启后显示调试信息并写入大量性能日志。");
        int third=(w-12)/3;
        addRenderableWidget(Button.builder(Component.literal("恢复默认"),b->{
            boolean disabled = !draft.diagnostics();
            draft = new PerformanceConfig();
            if (disabled && draft.diagnostics()) draft.debug = false;
            refresh();
        }).bounds(x,y+200,third,20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"),b->onClose())
            .bounds(x+third+6,y+200,third,20).build());
        addRenderableWidget(Button.builder(Component.literal("保存并应用"),b->save())
            .bounds(x+2*third+12,y+200,w-2*third-12,20).build());
        refresh();
    }

    private void toggleDebug() {
        if (draft.diagnostics()) {
            draft.debug = false;
            return;
        }
        var mc = Minecraft.getInstance();
        mc.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) draft.debug = true;
            mc.setScreen(this);
        },Component.literal("警告 · 确认开启 Debug？").withStyle(net.minecraft.ChatFormatting.RED),
          Component.literal("仅供开发者使用。开启后会显示调试信息，并在 logs/skybloom/ 生成大量测试日志，长期使用会占用大量磁盘空间。确认后仍需保存并应用。"),
          Component.literal("确认开启"),Component.literal("取消")));
    }

    private void save() {
        try {
            Preview.applySettings(draft);
            onClose();
        } catch (IOException | RuntimeException ex) {
            error = true;
            LogUtils.getLogger().warn("Cannot save SkyBloom settings",ex);
        }
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-10,y-4,x+w+10,y+229,0xf0101624);
        g.fill(x-10,y-4,x+w+10,y-2,0xffffcf72);
        g.drawCenteredString(font,title,width/2,y+7,0xffffdf9a);
        g.drawString(font,"性能与预算",x+2,y+27,0xffabdbff);
        g.drawString(font,"画面细节",x+col+10,y+27,0xffabdbff);
        g.drawCenteredString(font,error ? "保存失败，请检查配置目录权限" :
            draft.warmup != Preview.settings().warmup ? "预热模式将在重启客户端后生效" :
            draft.diagnostics() ? "Debug 已选中 · 将产生大量测试日志" : "鼠标悬停查看说明",
            width/2,y+181,error || draft.diagnostics() ? 0xffffaa77 : 0xffc1cddd);
    }
}
