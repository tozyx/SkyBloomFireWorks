package com.tozyx.skybloom.compat.recipes;

import com.tozyx.skybloom.client.recipes.BlockPreview;

import com.tozyx.skybloom.client.guide.GuideInput;
import net.minecraft.world.item.ItemStack;

import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.tozyx.skybloom.compat.recipes.RecipePage.*;

public class BloomEmi implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        GuideInput.register("emi",(screen,x,y)->{
            if (dev.emi.emi.api.EmiApi.isSearchFocused()) return null;
            var stacks=dev.emi.emi.api.EmiApi.getHoveredStack(x,y,true).getStack().getEmiStacks();
            return stacks.size()==1 ? stacks.getFirst().getItemStack() : ItemStack.EMPTY;
        });
        registry.setDefaultComparison(shellItem(),Comparison.compareComponents());
        for (var stack:starters()) registry.addEmiStack(EmiStack.of(stack));
        var categories=new EnumMap<Kind,EmiRecipeCategory>(Kind.class);
        for (Kind kind:Kind.values()) {
            var category=new EmiRecipeCategory(id(kind.name()),EmiStack.of(kind.icon())) {
                @Override public Component getName() { return kind.title(); }
            };
            registry.addCategory(category);
            registry.addWorkstation(category,EmiStack.of(kind.station()));
            categories.put(kind,category);
        }
        for (var page:pages()) {
            if (page.kind()==Kind.designs) registry.addEmiStack(EmiStack.of(page.output().copyWithCount(1)));
            var inputs=page.inputs().stream().map(options -> EmiIngredient.of(
                options.stream().map(EmiStack::of).toList(),options.getFirst().getCount())).toList();
            registry.addRecipe(new Guide(categories.get(page.kind()),page,inputs,List.of(EmiStack.of(page.output()))));
        }
    }

    private record Guide(EmiRecipeCategory category, RecipePage page, List<EmiIngredient> inputs,
                         List<EmiStack> outputs) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return category; }
        @Override public ResourceLocation getId() { return page.location(); }
        @Override public List<EmiIngredient> getInputs() { return inputs; }
        @Override public List<EmiStack> getOutputs() { return outputs; }
        @Override public int getDisplayWidth() { return W; }
        @Override public int getDisplayHeight() { return H; }
        @Override public boolean supportsRecipeTree() { return false; }

        @Override public void addWidgets(WidgetHolder widgets) {
            widgets.add(new Widget() {
                private final Bounds bounds=new Bounds(0,0,W,H);
                @Override public Bounds getBounds() { return bounds; }
                @Override public void render(GuiGraphics g,int mx,int my,float delta) { page.draw(g,0,0,mx,my,false); }
                @Override public boolean mouseClicked(int mx,int my,int button) {
                    return button==0 && page.click(mx,my);
                }
            });
            page.layout((i,x,y)->widgets.addSlot(inputs.get(i),x-1,y-1),
                (i,x,y)->widgets.add(new BlockSlot(page.blocks(i).stream().map(EmiStack::of).toList(),x,y)));
            widgets.addSlot(outputs.getFirst(),OUT_X-5,OUT_Y-5).large(true).recipeContext(this);
        }
    }

    private static final class BlockSlot extends SlotWidget {
        private final List<EmiStack> options;

        BlockSlot(List<EmiStack> options,int x,int y) {
            super(options.getFirst(),x-1,y-1);
            this.options=options;
            drawBack(false);
        }

        @Override public EmiStack getStack() {
            return options.get((int)(net.minecraft.Util.getMillis()/1500%options.size()));
        }

        @Override public void drawStack(GuiGraphics g,int mx,int my,float delta) {
            BlockPreview.render(g,getStack().getItemStack(),x+1,y+1);
        }
    }
}
