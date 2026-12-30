package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.item.CustomShell;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public final class LauncherMenu extends AbstractContainerMenu {
    public static Supplier<MenuType<LauncherMenu>> tube, box;
    public static final int BOX_SLOTS=FiringOrder.SLOTS;
    public static final int ORDER=90, FILL=100;
    // A yaw update uses two signed-byte button IDs. Only commit the complete pair.
    public static final int SECTOR=46, DEGREE=52, FACE_PLAYER=120;
    private int pendingSector=-1;
    public final int count;
    private final LauncherEntity entity;
    private final ContainerData data;
    private final boolean initiallySealed;
    public static final int NAME_LIMIT=32;
    public static java.util.function.Consumer<Rename> sendRename;

    public record Rename(int menuId,String name) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
        public static final Type<Rename> TYPE=new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
            com.tozyx.skybloom.SkyBloom.ID,"rename_box"));
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf,Rename>
            CODEC=net.minecraft.network.codec.StreamCodec.of((buf,msg)->{
                buf.writeVarInt(msg.menuId);
                buf.writeUtf(msg.name,NAME_LIMIT);
            },buf->new Rename(buf.readVarInt(),buf.readUtf(NAME_LIMIT)));
        @Override public Type<Rename> type() { return TYPE; }

        public void apply(Player player) {
            if (!(player.containerMenu instanceof LauncherMenu menu) || menu.containerId!=menuId ||
                    menu.count!=BOX_SLOTS || menu.entity==null || !menu.stillValid(player) || menu.sealed()) return;
            if (name.length()>NAME_LIMIT || name.chars().anyMatch(c->Character.isISOControl(c) || c==167)) return;
            menu.entity.rename(name.strip());
        }
    }

    public LauncherMenu(int id,Inventory inv,LauncherEntity entity,int count) {
        super((count==BOX_SLOTS?box:tube).get(),id);
        this.entity=entity;
        initiallySealed=entity!=null && entity.sealed();
        this.count=count;
        Container storage=entity==null?new SimpleContainer(count):entity.ammo;
        // Container data is transmitted as signed shorts. Keep all 64 position bits.
        int fields=count==1?7:3;
        data=entity==null?new SimpleContainerData(fields):new ContainerData() {
            public int getCount() { return fields; }
            public int get(int i) {
                if (i>=3) return (short)(entity.getBlockPos().asLong()>>>((i-3)*16));
                if (i==2) return (entity.adjustable || initiallySealed) ? 1 : 0;
                if (count==BOX_SLOTS) return i==0?entity.interval:entity.order.ordinal();
                return i==0?entity.tilt:entity.yaw;
            }
            public void set(int i,int value) { }
        };
        addDataSlots(data);
        for (int i=0;i<count;i++) {
            int x=11+20*(i%FiringOrder.SIDE);
            int y=28+20*(i/FiringOrder.SIDE);
            addSlot(new Slot(storage,i,x,y) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPlace(ItemStack stack) { return !sealed() && CustomShell.valid(stack); }
                @Override public boolean mayPickup(Player player) { return !sealed(); }
            });
        }
        for (int i=0;i<36;i++)
            addSlot(new Slot(inv,(i+9)%36,56+18*(i%9),136+18*(i/9)+(i>=27?4:0)));
    }

    public boolean sealed() { return count==BOX_SLOTS && data.get(2)==1; }
    public boolean adjustable() { return count==1 && data.get(2)==1; }
    public BlockPos tubePosition() {
        long packed=0;
        for (int i=0;i<4;i++) packed|=(data.get(i+3)&0xffffL)<<(16*i);
        return BlockPos.of(packed);
    }
    public int tilt() { return data.get(0); }
    public int yaw() { return data.get(1); }
    public int interval() { return data.get(0); }
    public FiringOrder order() { return FiringOrder.from(data.get(1)); }

    @Override public boolean stillValid(Player p) {
        return entity==null || (!entity.isRemoved() && entity.sealed()==initiallySealed && !entity.playing() && entity.getLevel()==p.level()
            && p.canInteractWithBlock(entity.getBlockPos(),4) && !p.isSpectator());
    }

    @Override public void clicked(int slot,int button,ClickType type,Player p) {
        if (!stillValid(p) || sealed()) return;
        if (entity==null) {
            super.clicked(slot,button,type,p);
            return;
        }
        // A drag or shift-click can change several one-shell slots in one action.
        var before = new ItemStack[count];
        for (int i=0;i<count;i++) before[i]=entity.ammo.getItem(i);
        super.clicked(slot,button,type,p);
        entity.syncDisplay();
        for (int i=0;i<count;i++) {
            var now=entity.ammo.getItem(i);
            if (now!=before[i]) entity.loaders[i]=now.isEmpty()?null:p.getUUID();
        }
    }

    @Override public ItemStack quickMoveStack(Player p,int index) {
        if (sealed() || !stillValid(p) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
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
        if (entity==null || sealed() || !stillValid(p) || id<0 || id>120) return false;
        if (entity.adjustable) {
            if (id>=SECTOR && id<DEGREE) {
                pendingSector=id-SECTOR;
                return true;
            }
            int sector=pendingSector;
            pendingSector=-1;
            if (id==FACE_PLAYER) entity.yaw=Math.floorMod(Math.round(p.getYRot()),360);
            else if (id<SECTOR) entity.tilt=id;
            else if (id>=DEGREE && id<DEGREE+60 && sector>=0) entity.yaw=sector*60+id-DEGREE;
            else return false;
            entity.syncAngles();
        } else if (count!=BOX_SLOTS) {
            return false;
        } else if (id<=FiringOrder.MAX_INTERVAL-FiringOrder.MIN_INTERVAL) {
            if (entity.order==FiringOrder.SALVO) return false;
            entity.interval=FiringOrder.MIN_INTERVAL+id;
        } else if (id==ORDER) {
            var modes=FiringOrder.values();
            entity.order=modes[(order().ordinal()+1)%modes.length];
        } else if (id>=FILL && id<FILL+count) {
            int i=id-FILL;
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
        } else return false;
        entity.syncDisplay();
        entity.setChanged();
        broadcastChanges();
        return true;
    }
}
