package com.tozyx.skybloom.client.config;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.render.Preview;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static com.tozyx.skybloom.client.UiText.tr;
import static com.tozyx.skybloom.client.config.PerformanceConfig.*;

public final class PerformanceScreen extends Screen {
    private PerformanceConfig draft = Preview.settings().copy();
    private final List<Runnable> labels = new ArrayList<>();
    private int x, y, w, col;
    private Button targetButton;
    private boolean error;

    private final Screen parent;
    private static java.util.function.Function<Screen, Screen> externalPage;

    public static void registerExternalPage(java.util.function.Function<Screen, Screen> factory) {
        externalPage = factory;
    }

    private PerformanceScreen(Screen parent) {
        super(Component.literal(tr("settings.title")));
        this.parent = parent;
    }

    public static Screen create(Screen parent) {
        if (externalPage != null) {
            try {
                Screen screen = externalPage.apply(parent);
                if (screen != null) return screen;
            } catch (RuntimeException | LinkageError ex) {
                LogUtils.getLogger().warn("Cannot open external settings, using SkyBloom settings", ex);
            }
        }
        return new PerformanceScreen(parent);
    }

    @Override public void onClose() {
        minecraft.setScreen(parent);
    }

    public static int open() {
        var mc = Minecraft.getInstance();
        mc.tell(() -> { if (mc.level != null) mc.setScreen(create(null)); });
        return 1;
    }

    public static Component targetLabel(int target) {
        if (target != AUTO) return Component.literal(target + " FPS");
        if (Minecraft.getInstance().level == null) return Component.translatable("gui.skybloom.settings.auto");
        return Component.translatable("gui.skybloom.settings.auto_fps", Preview.automaticTarget());
    }

    private static int next(int[] values, int value) {
        for (int i : values) if (i>value) return i;
        return values[0];
    }

    private void refresh() {
        labels.forEach(Runnable::run);
        targetButton.active = draft.adaptive;
    }

    private Button option(int side,int row,Supplier<String> text,Runnable action,String key) {
        var b = addRenderableWidget(Button.builder(Component.literal(text.get()), ignored -> {
            action.run();
            refresh();
        }).bounds(x+side*(col+8),y+41+row*22,col,20)
          .tooltip(Tooltip.create(SettingImpact.forKey(key).tooltip(key))).build());
        labels.add(() -> b.setMessage(Component.literal(text.get())));
        return b;
    }

    @Override protected void init() {
        labels.clear();
        w = Math.min(372,width-28);
        col = (w-8)/2;
        x = (width-w)/2;
        y = (height-228)/2;
        option(0,0,()->tr("settings.preset")+tr(NAMES[draft.preset()]),
            ()->draft.preset(draft.preset()==4 ? 0 : (draft.preset()+1)%4),"preset");
        option(0,1,()->tr("settings.shells",draft.maxShells),
            ()->draft.maxShells=next(SHELLS,draft.maxShells),"shells");
        option(0,2,()->tr("settings.budget")+String.format(java.util.Locale.ROOT,"%,d",draft.instances),
            ()->draft.instances=next(BUDGETS,draft.instances),"budget");
        option(0,3,()->tr("settings.adaptive")+(draft.adaptive?tr("settings.on"):tr("settings.off")),
            ()->draft.adaptive=!draft.adaptive,"adaptive");
        targetButton=option(0,4,()->tr("settings.target")+targetLabel(draft.target).getString(),
            ()->draft.target=next(TARGETS,draft.target),"target");
        option(1,0,()->tr("settings.embers")+draft.embers+"%",
            ()->draft.embers=next(DENSITY,draft.embers),"embers");
        option(1,1,()->tr("settings.smoke")+draft.smoke+"%",
            ()->draft.smoke=next(DENSITY,draft.smoke),"smoke");
        option(1,2,()->tr("settings.trails")+new String[]{tr("settings.full"),tr("settings.two"),tr("settings.three")}[draft.trailStep-1],
            ()->draft.trailStep=draft.trailStep%3+1,"trails");
        option(1,3,()->tr("settings.reflection")+new String[]{tr("settings.off"),tr("settings.half"),tr("settings.full")}[draft.reflection],
            ()->draft.reflection=(draft.reflection+1)%3,"reflection");
        option(1,4,()->tr("settings.flash")+(draft.flash?tr("settings.on"):tr("settings.off")),
            ()->draft.flash=!draft.flash,"flash");
        option(0,5,()->tr("settings.warmup")+tr(draft.warmup.label),
            ()->draft.warmup=draft.warmup.next(),"warmup");
        option(1,5,()->tr("settings.debug")+(draft.diagnostics()?tr("settings.on"):tr("settings.off")),this::toggleDebug,
            "debug");
        int third=(w-12)/3;
        addRenderableWidget(Button.builder(Component.literal(tr("settings.defaults")),b->{
            draft = new PerformanceConfig();
            draft.debug = false;
            refresh();
        }).bounds(x,y+200,third,20).build());
        addRenderableWidget(Button.builder(Component.literal(tr("settings.cancel")),b->onClose())
            .bounds(x+third+6,y+200,third,20).build());
        addRenderableWidget(Button.builder(Component.literal(tr("settings.apply")),b->save())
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
        },Component.literal(tr("settings.warning")).withStyle(net.minecraft.ChatFormatting.RED),
          Component.literal(tr("settings.warning_text")),
          Component.literal(tr("settings.confirm")),Component.literal(tr("settings.cancel"))));
    }

    private void save() {
        try {
            Preview.applySettings(draft);
            onClose();
        } catch (IOException | RuntimeException ex) {
            error = true;
            LogUtils.getLogger().warn("Cannot save SkyBloomFireWorks settings",ex);
        }
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        super.renderBackground(g,mx,my,partial);
        g.fill(x-10,y-4,x+w+10,y+229,0xf0101624);
        g.fill(x-10,y-4,x+w+10,y-2,0xffffcf72);
        g.drawCenteredString(font,title,width/2,y+7,0xffffdf9a);
        g.drawString(font,tr("settings.limits"),x+2,y+27,0xffabdbff);
        g.drawString(font,tr("settings.details"),x+col+10,y+27,0xffabdbff);
        g.drawCenteredString(font,error ? tr("settings.error") :
            draft.warmup != Preview.settings().warmup ? tr("settings.restart") :
            draft.diagnostics() ? tr("settings.logging") : tr("settings.hover"),
            width/2,y+181,error || draft.diagnostics() ? 0xffffaa77 : 0xffc1cddd);
    }
}
