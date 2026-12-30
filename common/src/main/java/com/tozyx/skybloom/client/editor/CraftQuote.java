package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.crafting.ShellCost;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.stream.Collectors;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import static com.tozyx.skybloom.client.UiText.tr;

/** Scoped to one craft dialog. Never retain inventory stacks or use cached counts for payment. */
final class CraftQuote {
    static final int PAGE_SIZE=5;
    record Row(ItemStack icon,String name,String purpose,int need,int have) {}

    final ShellCost cost;
    private final boolean standard;
    private final Map<Item,Integer> stock=new IdentityHashMap<>();
    private Item[] items;
    private int[] counts;
    private int quantity;
    private int maximum;
    private final List<Row> rows=new ArrayList<>();

    CraftQuote(ShellCost cost,double price) {
        this.cost=cost;
        standard=price==1;
    }

    int pages() { return Math.ceilDiv(cost.materialCount(),PAGE_SIZE); }
    int maximum() { return maximum; }

    private boolean changed(Inventory inventory) {
        int size=inventory.items.size();
        boolean dirty=items==null || items.length!=size;
        if (dirty) {
            items=new Item[size];
            counts=new int[size];
        }
        // Menu synchronization may replace stacks without incrementing Inventory.timesChanged.
        for (int i=0;i<size;i++) {
            var stack=inventory.items.get(i);
            if (items[i]!=stack.getItem() || counts[i]!=stack.getCount()) {
                items[i]=stack.getItem();
                counts[i]=stack.getCount();
                dirty=true;
            }
        }
        return dirty;
    }

    List<Row> rows(Inventory inventory,int amount) {
        if (changed(inventory)) {
            maximum=cost.inventoryLimit(inventory,stock);
        } else if (quantity==amount) return rows;
        quantity=amount;
        rows.clear();
        cost.required(amount).forEach((item,need)->{
            var uses=cost.purposes(item);
            String purpose=uses.stream().map(key->tr("material."+key)+
                (uses.size()>1 && standard?" ×"+need/uses.size():"")).collect(Collectors.joining(" + "));
            rows.add(new Row(item.getDefaultInstance(),item.getDescription().getString(),purpose,need,stock.get(item)));
        });
        return rows;
    }
}
