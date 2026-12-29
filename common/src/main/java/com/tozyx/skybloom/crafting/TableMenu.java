package com.tozyx.skybloom.crafting;

import java.util.function.Supplier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public final class TableMenu extends AbstractContainerMenu {
    public static Supplier<MenuType<TableMenu>> type;
    private final ContainerLevelAccess access;
    private final FireworkTable table;

    public TableMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL, null);
    }

    TableMenu(int id, Inventory inventory, ContainerLevelAccess access, FireworkTable table) {
        super(type.get(), id);
        this.access = access;
        this.table = table;
        // Mirror inventory changes for the material list without exposing storage in the editor.
        for (int i = 0; i < inventory.items.size(); i++) addSlot(new Slot(inventory, i, 0, 0));
    }

    @Override public boolean stillValid(Player player) {
        return table == null ? player.level().isClientSide : stillValid(access, player, table);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
