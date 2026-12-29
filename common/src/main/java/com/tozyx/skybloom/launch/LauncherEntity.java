package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.gameplay.Progress;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.ShellData;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class LauncherEntity extends BlockEntity {
    public static Supplier<BlockEntityType<LauncherEntity>> type;
    // Integrated server only. No client classes or network protocol changes on dedicated servers.
    public static volatile boolean traceLaunches;
    final net.minecraft.world.SimpleContainer ammo;
    final boolean adjustable;
    int tilt, yaw;
    int interval=8;
    FiringOrder order=FiringOrder.ROW;
    private int[] queue = new int[0];
    private int cursor;
    private boolean powered;
    final UUID[] loaders;
    private UUID igniter;
    private int shots;

    public LauncherEntity(BlockPos pos,BlockState state) {
        super(type.get(),pos,state);
        ammo=new net.minecraft.world.SimpleContainer(((LauncherBlock)state.getBlock()).box?9:1);
        loaders=new UUID[ammo.getContainerSize()];
        ammo.addListener(c->setChanged());
        adjustable=((LauncherBlock)state.getBlock()).adjustable;
    }

    boolean playing() { return cursor<queue.length; }
    private int capacity() { return ammo.getContainerSize(); }
    private int mask() {
        int result=0;
        for (int i=0;i<capacity();i++) if (!ammo.getItem(i).isEmpty()) result|=1<<i;
        return result;
    }

    void dropContents(net.minecraft.world.level.Level world) {
        net.minecraft.world.Containers.dropContents(world,worldPosition,ammo);
    }

    void signal(ServerLevel world,boolean high) {
        if (powered==high) return;
        powered=high;
        setChanged();
        if (high) ignite(world,null);
    }

    void interact(ServerLevel world,Player player,ItemStack held) {
        if (playing()) {
            player.displayClientMessage(Component.translatable("message.skybloom.busy"),true);
            return;
        }
        if (held.isEmpty()) {
            if (!player.isShiftKeyDown()) {
                player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id,inv,user)->new LauncherMenu(id,inv,this,capacity()),getBlockState().getBlock().getName()));
                return;
            }
            for (int i=0;i<capacity();i++) {
                loaders[i]=null;
                ItemStack stack=ammo.removeItemNoUpdate(i);
                if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack);
            }
        } else if (held.getItem() instanceof CustomShell) {
            if (!CustomShell.valid(held)) {
                player.displayClientMessage(Component.translatable("message.skybloom.invalid"),true);
                return;
            }
            for (int i=0;i<capacity();i++) if (ammo.getItem(i).isEmpty()) {
                powered=world.hasNeighborSignal(worldPosition);
                loaders[i]=player.getUUID();
                ammo.setItem(i,held.copyWithCount(1));
                held.consume(1,player);
                break;
            }
        } else if (!ammo.isEmpty()) {
            ignite(world,player.getUUID());
            return;
        }
        setChanged();
        player.displayClientMessage(Component.translatable("message.skybloom.loaded",Integer.bitCount(mask()),capacity()),true);
    }

    private void ignite(ServerLevel world, UUID player) {
        if (playing() || ammo.isEmpty()) return;
        igniter=player;
        shots=0;
        queue=order.plan(mask(),new java.util.Random(world.random.nextLong()));
        cursor=0;
        advance(world);
    }

    void advance(ServerLevel world) {
        if (!playing()) return;
        do {
            int slot=queue[cursor++];
            ItemStack stack=ammo.getItem(slot);
            if (!(stack.getItem() instanceof CustomShell)) continue;
            String json=CustomShell.read(stack);
            ShellData shell;
            try { shell=ShellData.parse(json); }
            catch (RuntimeException invalid) { continue; }
            var cue=LaunchCue.slot(capacity()==9,slot,adjustable?yaw:0,adjustable?tilt:0,
                shell.json(),order==FiringOrder.SALVO?0:(cursor-1)*interval);
            cue.fire(world,Vec3.atBottomCenterOf(worldPosition).add(0,1.02,0));
            ammo.removeItem(slot,1);
            UUID owner=igniter==null ? loaders[slot] : igniter;
            loaders[slot]=null;
            shots++;
            Progress.launch(world.getServer(),owner,json,igniter==null,capacity()==9,adjustable,cue.tilt(),shots==9);
            if (traceLaunches) com.mojang.logging.LogUtils.getLogger().info(
                "SkyBloomFireWorks launch tick={} source={} pos={} slot={} remaining={} tilt={} yaw={} order={}",
                world.getGameTime(),capacity()==9?"box":adjustable?"adjustable_tube":"tube",worldPosition,slot+1,
                Integer.bitCount(mask()),cue.tilt(),cue.yaw(),order);
        } while (playing() && order==FiringOrder.SALVO);
        if (playing()) world.scheduleTick(worldPosition,getBlockState().getBlock(),interval);
        setChanged();
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        for (int i=0;i<capacity();i++) if (!ammo.getItem(i).isEmpty())
            tag.put("Slot"+i,ammo.getItem(i).save(registries));
        for (int i=0;i<capacity();i++) if (loaders[i]!=null && !ammo.getItem(i).isEmpty())
            tag.putUUID("Loader"+i,loaders[i]);
        if (playing()) {
            if (igniter!=null) tag.putUUID("Igniter",igniter);
            tag.putInt("Shots",shots);
        }
        if (adjustable) {
            tag.putInt("Tilt",tilt);
            tag.putInt("Yaw",yaw);
        }
        tag.putInt("Order",order.ordinal());
        tag.putInt("Interval",interval);
        tag.putIntArray("Remaining",java.util.Arrays.copyOfRange(queue,cursor,queue.length));
        tag.putBoolean("Powered",powered);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        tilt=adjustable?Math.clamp(tag.getInt("Tilt"),0,45):0;
        yaw=adjustable?Math.floorMod(tag.getInt("Yaw"),360):0;
        for (int i=0;i<capacity();i++) {
            loaders[i]=tag.hasUUID("Loader"+i)?tag.getUUID("Loader"+i):null;
            var stack=ItemStack.parseOptional(registries,tag.getCompound("Slot"+i));
            ammo.setItem(i,stack.getItem() instanceof CustomShell?stack.copyWithCount(1):ItemStack.EMPTY);
        }
        interval=Math.clamp(tag.getInt("Interval"),1,100);
        order=FiringOrder.from(tag.getInt("Order"));
        cursor=0;
        queue=java.util.Arrays.stream(tag.getIntArray("Remaining")).filter(i->i>=0 && i<capacity() &&
                !ammo.getItem(i).isEmpty()).distinct().toArray();
        igniter=tag.hasUUID("Igniter")?tag.getUUID("Igniter"):null;
        shots=tag.getInt("Shots");
        powered=tag.getBoolean("Powered");
    }
}
