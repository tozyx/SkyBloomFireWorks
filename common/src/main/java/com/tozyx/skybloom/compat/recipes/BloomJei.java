package com.tozyx.skybloom.compat.recipes;

import com.tozyx.skybloom.client.guide.GuideInput;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.EnumMap;
import java.util.List;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.tozyx.skybloom.compat.recipes.RecipePage.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

@JeiPlugin
public final class BloomJei implements IModPlugin {
    private final EnumMap<Kind,RecipeType<RecipePage>> types=new EnumMap<>(Kind.class);

    @Override public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        GuideInput.register("jei",(screen,x,y)->{
            var list=runtime.getIngredientListOverlay();
            if (list.hasKeyboardFocus()) return null;
            var item=list.getIngredientUnderMouse().flatMap(i->i.getItemStack());
            if (item.isEmpty()) item=runtime.getBookmarkOverlay().getIngredientUnderMouse().flatMap(i->i.getItemStack());
            if (item.isEmpty() && screen==runtime.getRecipesGui()) item=runtime.getRecipesGui().getIngredientUnderMouse(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
            return item.orElse(ItemStack.EMPTY);
        });
    }

    @Override public void onRuntimeUnavailable() { GuideInput.unregister("jei"); }

    @Override public ResourceLocation getPluginUid() { return id("guide"); }

    @Override public void registerItemSubtypes(ISubtypeRegistration registry) {
        registry.registerSubtypeInterpreter(shellItem(),new ISubtypeInterpreter<ItemStack>() {
            @Override public Object getSubtypeData(ItemStack stack,UidContext context) {
                return stack.get(DataComponents.CUSTOM_DATA);
            }
            @Override public String getLegacyStringSubtypeInfo(ItemStack stack,UidContext context) {
                return com.tozyx.skybloom.item.CustomShell.read(stack);
            }
        });
    }

    private List<RecipePage> pending;

    @Override public void registerExtraIngredients(IExtraIngredientRegistration registry) {
        pending=pages();
        registry.addExtraItemStacks(starters());
        registry.addExtraItemStacks(pending.stream().filter(p->p.kind()==Kind.designs)
            .map(p->p.output().copyWithCount(1)).toList());
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registry) {
        var gui=registry.getJeiHelpers().getGuiHelper();
        for (Kind kind:Kind.values()) {
            var type=RecipeType.create("skybloom",kind.name(),RecipePage.class);
            types.put(kind,type);
            registry.addRecipeCategories(new Category(kind,type,gui.createDrawableItemLike(kind.icon())));
        }
    }

    @Override public void registerRecipes(IRecipeRegistration registry) {
        var pages=pending==null ? pages() : pending;
        pending=null;
        types.forEach((kind,type)->registry.addRecipes(type,pages.stream().filter(p->p.kind()==kind).toList()));
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registry) {
        types.forEach((kind,type)->registry.addRecipeCatalyst(kind.station(),type));
    }

    private record Category(Kind kind, RecipeType<RecipePage> type, IDrawable icon) implements IRecipeCategory<RecipePage> {
        @Override public RecipeType<RecipePage> getRecipeType() { return type; }
        @Override public ResourceLocation getRegistryName(RecipePage page) { return page.location(); }
        @Override public Component getTitle() { return kind.title(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return W; }
        @Override public int getHeight() { return H; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder,RecipePage page,IFocusGroup focus) {
            page.layout((i,x,y)->builder.addSlot(INPUT,x,y).setStandardSlotBackground().addItemStacks(page.inputs().get(i)),
                (i,x,y)->JeiBlockPreview.add(builder,x,y,page.blocks(i)));
            builder.addSlot(OUTPUT,OUT_X,OUT_Y).setOutputSlotBackground().addItemStack(page.output());
        }

        @Override public void draw(RecipePage page,IRecipeSlotsView slots,GuiGraphics g,double mx,double my) {
            page.draw(g,0,0,mx,my,false);
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder builder,RecipePage page,IFocusGroup focus) {
            if (page.design()==null) return;
            builder.addInputHandler(new IJeiInputHandler() {
                private final ScreenRectangle area=new ScreenRectangle(BUTTON_X,BUTTON_Y,BUTTON_W,BUTTON_H);

                @Override public ScreenRectangle getArea() { return area; }

                @Override public boolean handleInput(double mx,double my,IJeiUserInput input) {
                    var key=input.getKey();
                    if (key.getType()!=InputConstants.Type.MOUSE || key.getValue()!=0) return false;
                    if (!input.isSimulate()) page.open();
                    return true;
                }
            });
        }
    }
}
