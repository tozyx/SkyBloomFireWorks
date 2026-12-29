package com.tozyx.skybloom.compat.recipes;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.recipes.RecipeLayout;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.client.editor.DesignLibrary;
import com.tozyx.skybloom.client.editor.DesignerScreen;
import com.tozyx.skybloom.client.FireworkExamples;
import com.tozyx.skybloom.crafting.ShellCost;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.gameplay.RankRules;
import com.tozyx.skybloom.gameplay.Research;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.SaltItem;
import com.tozyx.skybloom.item.ShellData;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** Built at viewer registration, independent of the editor and its particle simulation. */
public record RecipePage(Kind kind, String key, Component name, ShellDesign design, int rank, int swatch,
                         List<List<ItemStack>> inputs, ItemStack output) {
    static final int BUTTON_X=72, BUTTON_Y=88, BUTTON_W=90, BUTTON_H=17;
    static final int W=RecipeLayout.WIDTH, H=108, OUT_X=RecipeLayout.OUT_X, OUT_Y=RecipeLayout.OUT_Y;

    void layout(RecipeLayout.SlotConsumer input,RecipeLayout.SlotConsumer block) {
        RecipeLayout.layout(kind==Kind.boiling,inputs.size(),input,block);
    }

    List<ItemStack> blocks(int index) {
        return index==RecipeLayout.STATION ? List.of(kind.station().getDefaultInstance()) : inputs.get(index);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,path); }
    static Component text(String key,Object... args) { return Component.translatable("recipe.skybloom."+key,args); }
    ResourceLocation location() { return id("guide/"+kind.name()+"/"+key); }

    enum Kind {
        designs, flames, stars, boiling;
        Item station() { return this==boiling ? Items.CAULDRON : BuiltInRegistries.ITEM.get(id("firework_table")); }
        Item icon() {
            return switch (this) {
                case flames -> Items.LAPIS_LAZULI;
                case stars -> Items.FIREWORK_STAR;
                default -> station();
            };
        }
        Component title() { return text(name()); }
    }

    static Item shellItem() { return BuiltInRegistries.ITEM.get(CustomShell.ID); }

    // Use the actual synchronized results, including components and any server recipe overrides.
    static List<ItemStack> starters() {
        var connection=Minecraft.getInstance().getConnection();
        if (connection==null) return List.of();
        var results=new ArrayList<ItemStack>();
        for (String key:List.of("red_peony","orange_fan","yellow_palm","green_cross",
                "cyan_cross","blue_ring","purple_ring","white_peony")) {
            connection.getRecipeManager().byKey(id(key))
                .map(holder->holder.value().getResultItem(connection.registryAccess()))
                .filter(stack->stack.is(shellItem()))
                .ifPresent(stack->results.add(stack.copyWithCount(1)));
        }
        return results;
    }

    // Costs in recipe indices are for the standard rules. Server settings may change without a viewer reload.
    static List<RecipePage> pages() {
        var pages=new ArrayList<RecipePage>();
        for (String key:BundledFireworks.IDS) {
            try {
                var design=DesignLibrary.localized(key);
                pages.add(shell(Kind.designs,key,Component.translatable("gui.skybloom.firework."+key),design));
            } catch (IOException | IllegalArgumentException e) {
                LogUtils.getLogger().warn("Cannot display bundled firework {}",key,e);
            }
        }
        for (var example:FireworkExamples.ALL) {
            pages.add(shell(example.flame()?Kind.flames:Kind.stars,example.key(),example.title(),example.design()));
        }
        pages.add(new RecipePage(Kind.boiling,"salt",text("heat"),null,0,0,
            List.of(List.of(new ItemStack(Items.WATER_BUCKET)),List.of(new ItemStack(Items.CAMPFIRE),new ItemStack(Items.SOUL_CAMPFIRE))),
            new ItemStack(BuiltInRegistries.ITEM.get(SaltItem.ID))));
        return List.copyOf(pages);
    }

    private static RecipePage shell(Kind kind,String key,Component title,ShellDesign design) {
        var inputs=new ArrayList<List<ItemStack>>();
        new ShellCost(design,1).required(ShellCost.BATCH_SIZE).forEach((item,count) ->
            inputs.add(ShellCost.alternatives(item,count)));
        var output=CustomShell.create(design,ShellData.of(design),ShellCost.BATCH_SIZE);
        return new RecipePage(kind,key,title,design,Research.minimumRank(Research.required(design)),
            CustomShell.tint(output,1),List.copyOf(inputs),output);
    }

    void open() { DesignerScreen.importRecipe(design); }

    static boolean overImport(double mx,double my) {
        return mx>=BUTTON_X && mx<BUTTON_X+BUTTON_W && my>=BUTTON_Y && my<BUTTON_Y+BUTTON_H;
    }

    boolean click(double mx,double my) {
        if (design==null || !overImport(mx,my)) return false;
        open();
        return true;
    }

    void draw(GuiGraphics g,int left,int top,double mx,double my,boolean nativeButton) {
        RecipeLayout.arrows(kind==Kind.boiling,inputs.size(),g,left,top);
        var font=Minecraft.getInstance().font;
        var rules=GameplayView.client;
        g.drawString(font,font.plainSubstrByWidth(name.getString(),W-6),left+3,top+3,0xFFFFFF);
        if (design!=null) g.fill(left+4,top+13,left+160,top+15,0xFF000000|swatch);
        if (design==null) {
            g.drawString(font,rules.salt()?text("water",rules.boilTicks()/20.0):text("off"),left+3,top+75,0xFFFFFF);
            if (rules.salt()) g.drawString(font,text("yield",rules.saltYield(),rules.coastYield()),left+3,top+90,0xFFFFFF);
            return;
        }
        g.drawString(font,text("price",rules.price()),left+3,top+75,0xFFFFFF);
        g.drawString(font,RankRules.label(rank),left+3,top+92,0xFFDF83);
        if (nativeButton) return;
        int x=left+BUTTON_X, y=top+BUTTON_Y;
        g.fill(x,y,x+BUTTON_W,y+BUTTON_H,overImport(mx,my)?0xFF496CA5:0xFF343F58);
        g.drawCenteredString(font,text("import"),x+BUTTON_W/2,y+4,0xFFFFFF);
    }
}
