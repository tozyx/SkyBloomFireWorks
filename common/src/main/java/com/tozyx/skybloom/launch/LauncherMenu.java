package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.item.CustomShell;
import java.util.function.Supplier;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public final class LauncherMenu extends AbstractContainerMenu {
    public static Supplier<MenuType<LauncherMenu>> tube, box;
    public final int count;
    private final LauncherEntity entity;
    private final ContainerData data;

    public LauncherMenu(int id,Inventory inv,LauncherEntity entity,int count) {
        super((count==9?box:tube).get(),id);
        this.entity=entity;
        this.count=count;
        Container storage=entity==null?new SimpleContainer(count):entity.ammo;
        data=entity==null?new SimpleContainerData(3):new ContainerData() {
            public int getCount() { return 3; }
            public int get(int i) {
                if (i==2) return entity.adjustable?1:0;
                if (count==9) return i==0?entity.interval:entity.order.ordinal();
                return i==0?entity.tilt:entity.yaw;
            }
            public void set(int i,int value) { }
        };
        addDataSlots(data);
        for (int i=0;i<count;i++) {
            int cell=count==1?4:i;
            addSlot(new Slot(storage,i,18+26*(cell%3),34+26*(cell/3)) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPlace(ItemStack stack) { return CustomShell.valid(stack); }
            });
        }
        for (int i=0;i<36;i++)
            addSlot(new Slot(inv,(i+9)%36,56+18*(i%9),136+18*(i/9)+(i>=27?4:0)));
    }

    public boolean adjustable() { return count==1 && data.get(2)==1; }
    public int tilt() { return data.get(0); }
    public int yaw() { return data.get(1); }
    public int interval() { return data.get(0); }
    public FiringOrder order() { return FiringOrder.from(data.get(1)); }

    @Override public boolean stillValid(Player p) {
        return entity==null || (!entity.isRemoved() && !entity.playing() && entity.getLevel()==p.level()
            && p.canInteractWithBlock(entity.getBlockPos(),4) && !p.isSpectator());
    }

    @Override public void clicked(int slot,int button,ClickType type,Player p) {
        if (!stillValid(p)) return;
        if (entity==null) {
            super.clicked(slot,button,type,p);
            return;
        }
        // A drag or shift-click can change several one-shell slots in one action.
        var before = new ItemStack[count];
        for (int i=0;i<count;i++) before[i]=entity.ammo.getItem(i);
        super.clicked(slot,button,type,p);
        for (int i=0;i<count;i++) {
            var now=entity.ammo.getItem(i);
            if (now!=before[i]) entity.loaders[i]=now.isEmpty()?null:p.getUUID();
        }
    }

    @Override public ItemStack quickMoveStack(Player p,int index) {
        if (!stillValid(p) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot slot=slots.get(index);
        ItemStack stack=slot.getItem();
        if (stack.isEmpty() || (index>=count && !CustomShell.valid(stack))) return ItemStack.EMPTY;
        var original=stack.copy();
        if (index<count ? !moveItemStackTo(stack,count,slots.size(),true) :
            !moveItemStackTo(stack,0,count,false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(p,stack);
        return original;
    }

    // Button IDs stay within the vanilla signed byte. Selection is local to each viewer.
    @Override public boolean clickMenuButton(Player p,int id) {
        if (entity==null || !stillValid(p) || id<0 || id>=129) return false;
        int i=id%10, op=id/10;
        if (i>=count) return false;
        if (entity.adjustable) {
            if (op==12) entity.yaw=Math.floorMod(Math.round(p.getYRot()),360);
            else if (op<4) entity.tilt=Math.clamp(tilt()+new int[]{-5,-1,1,5}[op],0,45);
            else if (op<8) entity.yaw=Math.floorMod(yaw()+new int[]{-15,-1,1,15}[op-4],360);
            else return false;
        } else if (count!=9 || op<9 || op>11 || (op==11 && i>1)) {
            return false;
        } else if (op==9) {
            var modes=FiringOrder.values();
            entity.order=modes[(order().ordinal()+1)%modes.length];
        } else if (op==10) {
            var sample=entity.ammo.getItem(i);
            if (!CustomShell.valid(sample)) return false;
            for (int j=0;j<count;j++) if (entity.ammo.getItem(j).isEmpty()) {
                if (!p.isCreative()) {
                    int source=p.getInventory().findSlotMatchingItem(sample);
                    if (source<0) break;
                    p.getInventory().removeItem(source,1);
                }
                entity.loaders[j]=p.getUUID();
                entity.ammo.setItem(j,sample.copyWithCount(1));
            }
        } else entity.interval=Math.clamp(interval()+(i==0?-1:1),1,100);
        entity.setChanged();
        broadcastChanges();
        return true;
    }
}
