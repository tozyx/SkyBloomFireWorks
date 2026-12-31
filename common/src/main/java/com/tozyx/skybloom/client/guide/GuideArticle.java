package com.tozyx.skybloom.client.guide;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.editor.DesignViewport;
import com.tozyx.skybloom.crafting.FlameColor;
import com.tozyx.skybloom.engine.LayeredBurst;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.engine.WillowLaunch;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.gameplay.RankRules;
import com.tozyx.skybloom.gameplay.Research;
import com.tozyx.skybloom.item.CustomShell;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.ShapedRecipe;

import static com.tozyx.skybloom.client.guide.GuideIndex.*;

/** Only the current article owns a simulation. Text and ingredient rows are laid out once. */
final class GuideArticle {
    static final int INK=0xffe6edf9, GOLD=0xffffd87f, MUTED=0xffaabed8, LINK=0xff85dbec;
    record Line(int y,FormattedCharSequence text,int color,String link) {}
    final List<Line> lines=new ArrayList<>();
    final List<GuideRecipe> recipes=new ArrayList<>(2);
    final Page page;
    final ItemStack icon;
    final GuideBlock block;
    final GameplayView rules=GameplayView.client;
    final boolean creative=Minecraft.getInstance().player.isCreative();
    private final Font font=Minecraft.getInstance().font;
    private final int width;
    private final GuideIndex index;
    int height, previewHeight;
    ShellDesign design;
    private final DesignViewport camera;
    private WillowLaunch effect;
    private float time;
    private int duration;
    private long last;

    GuideArticle(GuideIndex index,Page page,int width,int available,DesignViewport camera) {
        this.camera=camera;
        this.page=page;
        this.width=width;
        this.index=index;
        if (page.design()!=null) {
            try {
                var model=page.design().read();
                var burst=new LayeredBurst(model,0);
                effect=new WillowLaunch(model,burst);
                duration=Math.max(effect.tailEnd(),effect.flight()+burst.duration());
                design=model;
                previewHeight=Math.clamp(available/2,70,176);
                height=previewHeight+24;
            } catch (Exception e) {
                LogUtils.getLogger().warn("Cannot preview guide entry {}",page.key(),e);
                paragraph(tr("invalid"),GOLD);
            }
        }
        icon=design!=null ? CustomShell.icon(design.casing(),design.paper(),FlameColor.bandRgb(design))
            : BuiltInRegistries.ITEM.getOptional(id(page.key())).map(ItemStack::new).orElse(ItemStack.EMPTY);
        int size=Math.min(128,Math.min(available/2,width*35/100));
        block=design==null && size>0 && icon.getItem() instanceof net.minecraft.world.item.BlockItem item
            ? new GuideBlock(item,page.key(),size) : null;
        if (block==null) {
            paragraph(page.body(),INK);
        } else {
            var intro=font.split(Component.literal(page.body()),Math.max(1,width-size-14));
            height=Math.max(0,(size-intro.size()*13)/2);
            for (var line:intro) {
                lines.add(new Line(height,line,INK,null));
                height+=13;
            }
            height=Math.max(height,size)+4;
        }
        if (page.key().equals("ranks")) ranks();
        if (page.key().equals("salt")) salt();
        if (page.recipe()!=null) crafting(page.recipe());
        if (page.key().equals("copper_nugget")) crafting("copper_ingot");
        if (design!=null) details();
        section(tr("related"));
        for (String key:page.links()) {
            var next=index.pages.get(key);
            if (next!=null) link(next.title(),key);
        }
        height+=10;
    }

    private void paragraph(String text,int color) {
        for (var line:font.split(Component.literal(text),width-6)) {
            lines.add(new Line(height,line,color,null));
            height+=13;
        }
        height+=4;
    }
    private void section(String text) { height+=5; paragraph(text,GOLD); }
    private void link(String label,String key) {
        String prefix=key==null?"":"> ";
        for (var line:font.split(Component.literal(prefix+label),width-5)) {
            lines.add(new Line(height,line,key==null?INK:LINK,key));
            height+=13;
        }
        height+=3;
    }
    private void addRecipe(GuideRecipe card) {
        recipes.add(card);
        height+=card.height+6;
    }
    private void crafting(String key) {
        var recipe=recipe(key);
        if (recipe==null) return;
        var access=Minecraft.getInstance().getConnection().registryAccess();
        section(tr(recipe instanceof ShapedRecipe?"shaped":"workbench"));
        addRecipe(GuideRecipe.crafting(index,height,recipe,recipe.getResultItem(access)));
    }
    private void salt() {
        if (!rules.salt()) { paragraph(tr("disabled"),GOLD); return; }
        section(Component.translatable("recipe.skybloom.boiling").getString());
        addRecipe(GuideRecipe.boiling(index,height,rules));
        paragraph(tr("boil",rules.boilTicks()/20.0,rules.saltYield(),rules.coastYield()),MUTED);
    }
    private void ranks() {
        paragraph(tr("progress",RankRules.label(rules.rank()).getString(),rules.completed()),LINK);
        if (!rules.gated() || creative) paragraph(tr("free_rank"),MUTED);
        for (int i=1;i<=4;i++) {
            section(RankRules.label(i).getString()+"   "+tr("needs",rules.ranks().threshold(i)));
            paragraph(Component.translatable("rank.skybloom."+i+".effects").getString(),INK);
        }
    }
    private void details() {
        int required=Research.required(design);
        int missing=rules.gated() && !creative ? required & ~rules.unlocked() : 0;
        int rank=Research.minimumRank(missing==0?required:missing);
        section(tr("table"));
        link(tr(missing==0?"available":"locked",RankRules.label(rank).getString()),"ranks");
        if (missing!=0) paragraph(tr("needs",rules.ranks().threshold(rank))+" · "+Research.names(missing).getString(),MUTED);
        if (creative || rules.price()==0) paragraph(tr("free"),MUTED);
        try {
            addRecipe(GuideRecipe.table(index,height,design,rules.price()));
        } catch (IllegalArgumentException e) { paragraph(tr("invalid"),GOLD); }
        section(tr("specs"));
        var launch=design.launch();
        String path=label(launch.path()==ShellDesign.Path.doubleHelix?"double":launch.path().name());
        int rgb=FlameColor.bandRgb(design);
        link(tr("spec",label("casing_"+design.casing().name()),Math.round(launch.height()),path,
            String.format(Locale.ROOT,"#%06X",rgb)),null);
        paragraph(tr("layer_count",visible(design.layers())),MUTED);
        layers(design.layers(),0);
    }
    private int visible(List<ShellDesign.Layer> layers) {
        int count=0;
        for (var layer:layers) {
            if (!layer.hidden()) count++;
            if (layer.child()!=null) count+=visible(layer.child().layers());
        }
        return count;
    }
    private void layers(List<ShellDesign.Layer> layers,int depth) {
        for (var layer:layers) {
            if (!layer.hidden()) {
                String title="  ".repeat(depth)+shape(layer.shape())+" / "+star(layer.star())+" ×"+layer.count();
                link(title,layer.shape().name());
            }
            if (layer.child()!=null) layers(layer.child().layers(),depth+1);
        }
    }
    void replay() { time=0; last=0; }
    void drawPreview(GuiGraphics g,int x,int y,int scale) {
        long now=System.nanoTime();
        if (last!=0) time+=Math.min(2f,(now-last)/50_000_000f);
        last=now;
        if (time>duration+12) time=0;
        g.fillGradient(x,y,x+width,y+previewHeight,0xff050819,0xff1f304e);
        camera.seek(time);
        g.pose().pushPose();
        g.pose().scale(1f/scale,1f/scale,1);
        try {
            camera.render(g,effect,x*scale,y*scale,width*scale,previewHeight*scale);
        } finally {
            g.pose().popPose();
        }
    }
}
