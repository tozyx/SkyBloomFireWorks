package com.tozyx.skybloom.client.guide;

import com.tozyx.skybloom.client.recipes.BlockPreview;
import com.tozyx.skybloom.client.recipes.RecipeLayout;
import com.tozyx.skybloom.crafting.ShellCost;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.SaltItem;
import com.tozyx.skybloom.item.ShellData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;

import static com.tozyx.skybloom.client.guide.GuideIndex.*;

/** Slot contents and positions are built once per article, without a recipe viewer dependency. */
final class GuideRecipe {
    private static final int WIDTH=RecipeLayout.WIDTH+8, DX=4, DY=-8;
    private record Slot(int x,int y,int size,List<ItemStack> choices,String link,boolean block) {}
    private final List<Slot> slots=new ArrayList<>();
    private final boolean boiling;
    private final int count;
    final int y,height=72;
    private Slot pinned;
    private int choice;

    private GuideRecipe(GuideIndex index,int y,List<List<ItemStack>> inputs,ItemStack station,ItemStack output) {
        this.y=y;
        boiling=station.is(Items.CAULDRON);
        count=inputs.size();
        RecipeLayout.layout(boiling,count,
            (i,x,sy)->add(index,x,sy,inputs.get(i),false),
            (i,x,sy)->add(index,x,sy,i==RecipeLayout.STATION?List.of(station):inputs.get(i),true));
        slots.add(new Slot(DX+RecipeLayout.OUT_X-5,DY+RecipeLayout.OUT_Y-5,26,List.of(output),null,false));
    }

    private void add(GuideIndex index,int x,int y,List<ItemStack> options,boolean block) {
        String link=null;
        for (var stack:options) {
            link=index.lookup(stack);
            if (link!=null) break;
        }
        int border=block?0:1;
        slots.add(new Slot(DX+x-border,DY+y-border,16+2*border,options,link,block));
    }

    static GuideRecipe crafting(GuideIndex index,int y,Recipe<?> recipe,ItemStack output) {
        var inputs=new ArrayList<List<ItemStack>>(9);
        int stride=recipe instanceof ShapedRecipe shaped?shaped.getWidth():3;
        var ingredients=recipe.getIngredients();
        for (int i=0;i<9;i++) {
            int col=i%3,row=i/3,source=row*stride+col;
            var options=col<stride && source<ingredients.size()
                ? Arrays.asList(ingredients.get(source).getItems()) : List.<ItemStack>of();
            inputs.add(options);
        }
        return new GuideRecipe(index,y,inputs,new ItemStack(Items.CRAFTING_TABLE),output);
    }

    static GuideRecipe table(GuideIndex index,int y,ShellDesign design,double price) {
        var cost=new ShellCost(design,price==0?1:price).required(ShellCost.BATCH_SIZE);
        var inputs=new ArrayList<List<ItemStack>>(cost.size());
        cost.forEach((item,count)->inputs.add(ShellCost.alternatives(item,count)));
        var station=new ItemStack(BuiltInRegistries.ITEM.get(id("firework_table")));
        return new GuideRecipe(index,y,inputs,station,CustomShell.create(design,ShellData.of(design),ShellCost.BATCH_SIZE));
    }

    static GuideRecipe boiling(GuideIndex index,int y,GameplayView rules) {
        var inputs=List.of(List.of(new ItemStack(Items.WATER_BUCKET)),
            List.of(new ItemStack(Items.CAMPFIRE),new ItemStack(Items.SOUL_CAMPFIRE)));
        return new GuideRecipe(index,y,inputs,new ItemStack(Items.CAULDRON),
            new ItemStack(BuiltInRegistries.ITEM.get(SaltItem.ID),rules.saltYield()));
    }

    String linkAt(double localX,double localY,int available) {
        double x=localX-(available-WIDTH)/2;
        for (var slot:slots) {
            if (x>=slot.x && x<slot.x+slot.size && localY>=slot.y && localY<slot.y+slot.size)
                return slot.link;
        }
        return null;
    }

    ItemStack draw(GuiGraphics g,Font font,int left,int top,int available,int mx,int my) {
        int x=left+(available-WIDTH)/2;
        g.fill(x,top,x+WIDTH,top+height,0xff293b55);
        g.fill(x+1,top+1,x+WIDTH-1,top+height-1,0xff19283d);
        RecipeLayout.arrows(boiling,count,g,x+DX,top+DY);
        ItemStack hover=null;
        long cycle=Util.getMillis()/1200;
        for (var slot:slots) {
            int sx=x+slot.x,sy=top+slot.y,n=slot.size;
            if (n>16) {
                g.fill(sx,sy,sx+n,sy+n,n==26?GuideArticle.GOLD:0xff50627a);
                g.fill(sx+1,sy+1,sx+n-1,sy+n-1,0xff0f1928);
                g.fill(sx+2,sy+2,sx+n-1,sy+n-1,0xff27364b);
            }
            if (slot.choices.isEmpty()) continue;
            boolean over=mx>=sx && mx<sx+n && my>=sy && my<sy+n;
            int selected=slot==pinned?choice:(int)(cycle%slot.choices.size());
            ItemStack stack=slot.choices.get(selected);
            if (over) {
                pinned=slot;
                choice=selected;
                hover=stack;
                g.fill(sx,sy,sx+n,sy+n,slot.link==null?0x44ffffff:0x6685dbec);
            }
            int ix=sx+(n-16)/2,iy=sy+(n-16)/2;
            if (slot.block) BlockPreview.render(g,stack,ix,iy);
            else g.renderItem(stack,ix,iy);
            if (stack.getCount()>1) g.renderItemDecorations(font,stack,ix,iy);
        }
        if (hover==null) pinned=null;
        return hover;
    }
}
