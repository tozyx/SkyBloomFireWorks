package com.tozyx.skybloom.client.guide;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.client.FireworkExamples;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.ShellData;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

final class GuideIndex {
    static String tr(String key,Object... args) {
        return Component.translatable("guide.skybloom."+key,args).getString();
    }
    static String label(String key) { return Component.translatable("gui.skybloom.editor."+key).getString(); }
    static String shape(ShellDesign.Shape shape) { return label(shape==ShellDesign.Shape.pinwheel?"wreath":shape.name()); }
    static String star(ShellDesign.Star star) { return label(star==ShellDesign.Star.colorShift?"shift":star.name()); }
    static ResourceLocation id(String key) { return ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,key); }
    static String itemKey(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(); }

    interface Design { ShellDesign read() throws IOException; }
    record Page(String key,String group,String title,String body,String recipe,Design design,List<String> links) {
        String search() { return (title+" "+key+" "+body+" "+tr(group)).toLowerCase(Locale.ROOT); }
    }
    final Map<String,Page> pages=new LinkedHashMap<>();
    final Map<String,String> search=new HashMap<>();
    private final Map<String,String> basic=new HashMap<>();
    final String start;
    final GuideBookmarks bookmarks=GuideBookmarks.INSTANCE;
    final Map<String,String> snapshots=new HashMap<>();

    private void snapshot(String key,String title,String json) {
        if (snapshots.putIfAbsent(key,json)!=null) return;
        add(new Page(key,"selection",title,tr("current.body"),null,
            ()->ShellData.design(json),List.of("firework_table","ranks")));
    }

    static Recipe<?> recipe(String key) {
        var connection=Minecraft.getInstance().getConnection();
        if (key==null || connection==null) return null;
        return connection.getRecipeManager().byKey(id(key)).map(holder->holder.value()).orElse(null);
    }

    private void article(String group,String key,String... links) {
        var item=BuiltInRegistries.ITEM.getOptional(id(key));
        String title=item.isPresent()?item.get().getDescription().getString():tr(key);
        add(new Page(key,group,title,tr(key+".body"),item.isPresent()?key:null,null,List.of(links)));
    }

    private void add(Page page) {
        if (pages.putIfAbsent(page.key,page)!=null) throw new IllegalStateException("Duplicate guide entry "+page.key);
        search.put(page.key,page.search());
    }

    GuideIndex(ItemStack source) {
        article("start","guide_book","first","firework_table","ranks");
        article("start","first","red_peony","launch_tube","salt");
        article("start","ranks","designer","advanced");
        article("materials","shell_casing","fuse","first");
        article("materials","fuse","shell_casing","firework_box");
        article("materials","copper_nugget","green","cyan");
        article("materials","salt","yellow","orange");
        article("editor","firework_table","designer","layers","ranks");
        article("editor","designer","layers","templates","firework_table");
        article("editor","layers","advanced","saturn","shift");
        article("editor","templates","designer","layers");
        article("editor","advanced","flight","senrin","ranks");
        article("launchers","launch_tube","adjustable_launch_tube","firework_box");
        article("launchers","adjustable_launch_tube","launch_tube","firework_box");
        article("launchers","firework_box","launch_tube","advanced");
        article("launchers","firecracker","sparkler","fuse");
        article("launchers","sparkler","firecracker");
        var connection=Minecraft.getInstance().getConnection();
        for (String key:List.of("red_peony","orange_fan","yellow_palm","green_cross","cyan_cross","blue_ring","purple_ring","white_peony")) {
            var recipe=recipe(key);
            if (recipe==null || connection==null) continue;
            var output=recipe.getResultItem(connection.registryAccess());
            if (!(output.getItem() instanceof CustomShell)) continue;
            String json=CustomShell.read(output);
            basic.put(json,key);
            add(new Page(key,"basic",output.getHoverName().getString(),tr("basic.body"),key,
                ()->ShellData.design(json),List.of("launch_tube","firework_table")));
        }
        for (String key:BundledFireworks.IDS)
            add(new Page(key,"gallery",Component.translatable("gui.skybloom.firework."+key).getString(),
                tr(key+".body"),null,()->DesignLibrary.localized(key),List.of("designer","launch_tube")));
        for (var example:FireworkExamples.ALL) {
            String key=example.key().equals("bees")?"bee_star":example.key();
            add(new Page(key,example.flame()?"flames":"effects",example.title().getString(),tr(key+".body"),
                null,example::design,List.of("firework_table","ranks")));
        }
        for (var type:ShellDesign.Shape.values()) {
            String key=type.name();
            add(new Page(key,"shapes",shape(type),tr(key+".body"),null,()->sample(type),List.of("layers","designer")));
        }
        for (var saved:bookmarks.entries.values()) {
            if (saved.key().startsWith("shell/") && saved.title()!=null && saved.design()!=null)
                snapshot(saved.key(),saved.title(),saved.design());
        }
        String key=lookup(source);
        if (source.getItem() instanceof CustomShell && key==null) {
            var json=CustomShell.read(source);
            if (!json.isEmpty()) {
                key="shell/"+UUID.nameUUIDFromBytes(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                snapshot(key,source.getHoverName().getString(),json);
            } else key="firework_table";
        }
        start=key==null?"guide_book":key;
    }

    String lookup(ItemStack stack) {
        if (!GuideInput.supported(stack)) return null;
        if (stack.getItem() instanceof CustomShell) return basic.get(CustomShell.read(stack));
        String key=itemKey(stack);
        if (key.equals("willow")) key="golden_willow";
        return pages.containsKey(key)?key:null;
    }

    private static ShellDesign sample(ShellDesign.Shape shape) {
        var d=ShellDesign.parse("""
            {"version":1,"name":"Sample","layers":[{"shape":"%s","count":120,"speed":1.6,
            "life":58,"trail":12,"colors":["#FFBD45","#FF6950"]}]}
            """.formatted(shape.name()));
        return new ShellDesign(d.version(),shape(shape),d.seed(),d.layers(),d.flash(),d.launch(),d.launchSmoke(),d.burstSmoke(),d.casing());
    }
}
