package com.tozyx.skybloom.compat.recipes;

import com.tozyx.skybloom.client.recipes.BlockPreview;

import com.tozyx.skybloom.client.guide.GuideInput;
import net.minecraft.world.item.ItemStack;

import me.shedaniel.rei.api.client.entry.renderer.EntryRenderer;
import me.shedaniel.rei.api.client.gui.widgets.Tooltip;
import me.shedaniel.rei.api.client.gui.widgets.TooltipContext;
import me.shedaniel.rei.api.common.entry.EntryStack;
import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.tozyx.skybloom.compat.recipes.RecipePage.*;

public class BloomRei implements REIClientPlugin {
    private static CategoryIdentifier<Guide> category(Kind kind) { return CategoryIdentifier.of(id(kind.name())); }

    @Override public void registerScreens(me.shedaniel.rei.api.client.registry.screen.ScreenRegistry registry) {
        GuideInput.register("rei",(screen,x,y)->{
            var search=me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
            if (search!=null && search.isFocused()) return null;
            var entry=registry.getFocusedStack(screen,new Point(x,y));
            return entry!=null && entry.getValue() instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        });
    }

    @Override public void registerItemComparators(ItemComparatorRegistry registry) {
        registry.registerComponents(shellItem());
    }

    private List<RecipePage> pending;

    @Override public void registerEntries(EntryRegistry registry) {
        pending=pages();
        for (var page:pending) {
            if (page.kind()==Kind.designs)
                registry.addEntry(EntryStacks.of(page.output().copyWithCount(1)));
        }
        for (var stack:starters()) registry.addEntry(EntryStacks.of(stack));
    }

    @Override public void registerCategories(CategoryRegistry registry) {
        for (Kind kind:Kind.values()) {
            registry.add(new Category(kind));
            registry.addWorkstations(category(kind),EntryStacks.of(kind.station()));
        }
    }

    @Override public void registerDisplays(DisplayRegistry registry) {
        var catalog=pending==null ? pages() : pending;
        pending=null;
        for (var page:catalog) {
            var inputs=page.inputs().stream().map(options ->
                EntryIngredient.of(options.stream().map(EntryStacks::of).toList())).toList();
            registry.add(new Guide(page,inputs,List.of(EntryIngredient.of(EntryStacks.of(page.output())))));
        }
    }

    private record Guide(RecipePage page,List<EntryIngredient> inputs,List<EntryIngredient> outputs) implements Display {
        @Override public CategoryIdentifier<Guide> getCategoryIdentifier() { return category(page.kind()); }
        @Override public List<EntryIngredient> getInputEntries() { return inputs; }
        @Override public List<EntryIngredient> getOutputEntries() { return outputs; }
        @Override public Optional<ResourceLocation> getDisplayLocation() { return Optional.of(page.location()); }
    }

    private record Category(Kind kind) implements DisplayCategory<Guide> {
        @Override public CategoryIdentifier<Guide> getCategoryIdentifier() { return category(kind); }
        @Override public Component getTitle() { return kind.title(); }
        @Override public Renderer getIcon() { return EntryStacks.of(kind.icon()); }
        @Override public int getDisplayWidth(Guide guide) { return W+8; }
        @Override public int getDisplayHeight() { return H+8; }

        @Override public List<Widget> setupDisplay(Guide guide,Rectangle bounds) {
            var widgets=new ArrayList<Widget>();
            int left=bounds.getCenterX()-W/2, top=bounds.getY()+4;
            widgets.add(Widgets.createRecipeBase(bounds));
            widgets.add(Widgets.createDrawableWidget((g,mx,my,delta) ->
                guide.page.draw(g,left,top,mx-left,my-top,true)));
            guide.page.layout((i,x,y)->widgets.add(Widgets.createSlot(new Point(left+x,top+y))
                    .entries(guide.inputs.get(i)).markInput()),
                (i,x,y)->widgets.add(Widgets.createSlot(new Point(left+x,top+y)).disableBackground()
                    .entries(guide.page.blocks(i).stream().map(BloomRei::blockEntry).toList())));
            var output=new Point(left+OUT_X,top+OUT_Y);
            widgets.add(Widgets.createResultSlotBackground(output));
            widgets.add(Widgets.createSlot(output).disableBackground().entries(guide.outputs.getFirst()).markOutput());
            if (guide.page.design()!=null)
                widgets.add(Widgets.createButton(new Rectangle(left+BUTTON_X,top+BUTTON_Y,BUTTON_W,BUTTON_H),text("import"))
                    .onClick(button->guide.page.open()));
            return widgets;
        }
    }

    private static EntryStack<ItemStack> blockEntry(ItemStack stack) {
        var entry=EntryStacks.of(stack);
        var original=entry.getRenderer();
        return entry.withRenderer(new EntryRenderer<ItemStack>() {
            @Override public void render(EntryStack<ItemStack> value,GuiGraphics g,Rectangle bounds,int mx,int my,float delta) {
                BlockPreview.render(g,value.getValue(),bounds.getX(),bounds.getY());
            }

            @Override public Tooltip getTooltip(EntryStack<ItemStack> value,TooltipContext context) {
                return original.getTooltip(value,context);
            }
        });
    }
}
