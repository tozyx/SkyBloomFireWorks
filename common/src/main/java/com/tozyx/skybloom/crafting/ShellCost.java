package com.tozyx.skybloom.crafting;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.item.SaltItem;
import com.tozyx.skybloom.engine.ShellDesign;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;

/** Prices use authored parameters, independent of client graphics settings. */
public final class ShellCost {
    public static final int BATCH_SIZE = 4;

    public static boolean validQuantity(int count) {
        return count >= BATCH_SIZE && count <= 64 && count % BATCH_SIZE == 0;
    }

    private final double multiplier;
    private final Map<Item,Integer> perBatch = new LinkedHashMap<>();
    private static final TagKey<Item> SALT = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"flame_materials/salt"));
    private static final TagKey<Item> COPPER = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath("c","nuggets/copper"));
    private static final ResourceLocation NUGGET = ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"copper_nugget");
    private final Set<FlameColor> colors = EnumSet.noneOf(FlameColor.class);
    private final Map<Item,Set<String>> supplies = new LinkedHashMap<>();
    private int stars, layers;
    private boolean split;

    public ShellCost(ShellDesign design, double multiplier) {
        this.multiplier = multiplier;
        collect(design.layers(), 1);
        if (layers == 0) throw new IllegalArgumentException("No visible layers");
        var casing = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"shell_casing"));
        perBatch.put(casing, 1);
        int size = Math.max(stars, layers * 100);
        int charge = size <= 256 ? 1 : size <= 768 ? 2 : size <= 1536 ? 3 : size <= 4096 ? 5 : 8;
        perBatch.put(Items.GUNPOWDER, 1 + charge + (split ? 1 : 0) + (design.launch().height() > 100 ? 1 : 0));
        if (design.launch().path() != ShellDesign.Path.straight) add(Items.FEATHER,"flight");
        for (var color : colors) {
            String key = color.name().toLowerCase(Locale.ROOT);
            switch (color) {
                case RED -> add(Items.IRON_NUGGET,key);
                case ORANGE -> { add(Items.IRON_NUGGET,key); add(BuiltInRegistries.ITEM.get(SaltItem.ID),key); }
                case YELLOW -> add(BuiltInRegistries.ITEM.get(SaltItem.ID),key);
                case GREEN -> add(BuiltInRegistries.ITEM.get(NUGGET),key);
                case CYAN -> { add(BuiltInRegistries.ITEM.get(NUGGET),key); add(Items.LAPIS_LAZULI,key); }
                case BLUE -> add(Items.LAPIS_LAZULI,key);
                case PURPLE -> add(Items.AMETHYST_SHARD,key);
                case WHITE -> add(Items.QUARTZ,key);
            }
        }
        supplies.forEach((item, uses) -> perBatch.merge(item, uses.size(), Integer::sum));
    }

    private void add(Item item, String purpose) {
        supplies.computeIfAbsent(item, ignored -> new LinkedHashSet<>()).add(purpose);
    }

    public Set<String> purposes(Item item) {
        return supplies.getOrDefault(item, Set.of("base"));
    }

    private void collect(List<ShellDesign.Layer> group, int copies) {
        for (var layer : group) {
            // A hidden parent can still position visible child bursts.
            var child = layer.child();
            if (child != null) {
                int before = layers;
                collect(child.layers(), copies * Math.ceilDiv(layer.count(), child.every()));
                if (layers > before) split = true;
            }
            if (layer.hidden()) continue;
            layers += copies;
            stars += copies * layer.count();
            if (layer.trail() > 15 && layer.trailBrightness() > 0) add(Items.GLOWSTONE_DUST,"trail");
            var main = FlameColor.primary(layer.colors());
            if (layer.star() == ShellDesign.Star.colorShift) {
                colors.add(FlameColor.of(layer.colors().getFirst()));
                colors.add(FlameColor.of(layer.colors().getLast()));
            } else colors.add(main);
            switch (layer.star()) {
                case twinkle -> add(Items.GLOWSTONE_DUST,"twinkle");
                case bees -> add(Items.HONEYCOMB,"bees");
                case crackle -> add(Items.REDSTONE,"crackle");
                case willow -> add(main == FlameColor.WHITE ? Items.IRON_NUGGET : Items.GOLD_NUGGET,"willow");
                case colorShift, plain -> { }
            }
        }
    }

    public static List<ItemStack> alternatives(Item item, int count) {
        var tag = item instanceof SaltItem ? SALT : item == BuiltInRegistries.ITEM.get(NUGGET) ? COPPER : null;
        if (tag == null) return List.of(new ItemStack(item,count));
        var result = new ArrayList<ItemStack>();
        for (var entry : BuiltInRegistries.ITEM.getTagOrEmpty(tag))
            result.add(new ItemStack(entry.value(),count));
        return result.isEmpty() ? List.of(new ItemStack(item,count)) : List.copyOf(result);
    }

    public static boolean matches(ItemStack stack, Item item) {
        if (item instanceof SaltItem) return stack.is(SALT);
        return stack.is(item) || (item == BuiltInRegistries.ITEM.get(NUGGET) && stack.is(COPPER));
    }

    public Map<Item,Integer> required(int count) {
        if (!validQuantity(count)) throw new IllegalArgumentException("Expected a multiple of 4 from 4 to 64");
        int batches = count / BATCH_SIZE;
        Map<Item,Integer> result = new LinkedHashMap<>();
        perBatch.forEach((item, amount) -> result.put(item, price(amount * batches)));
        return result;
    }

    private int price(int units) { return (int)Math.ceil(units * multiplier); }

    public int materialCount() { return perBatch.size(); }

    public int inventoryLimit(Inventory inventory,Map<Item,Integer> stock) {
        stock.clear();
        int max = 64 / BATCH_SIZE;
        for (var entry : perBatch.entrySet()) {
            int count=available(inventory,entry.getKey());
            stock.put(entry.getKey(),count);
            max=Math.min(max,affordable(count,entry.getValue(),max));
        }
        return max * BATCH_SIZE;
    }

    private int affordable(int have, int units, int upper) {
        int count = Math.min(upper,(int)(have / multiplier) / units);
        while (count < upper && price((count+1)*units) <= have) count++;
        while (count > 0 && price(count*units) > have) count--;
        return count;
    }

    public static int available(Inventory inventory, Item item) {
        int found = 0;
        for (var stack : inventory.items) if (matches(stack,item)) found += stack.getCount();
        return found;
    }
}
