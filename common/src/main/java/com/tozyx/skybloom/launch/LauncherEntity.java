package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.gameplay.Progress;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.ShellData;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class LauncherEntity extends BlockEntity {
    public static Supplier<BlockEntityType<LauncherEntity>> type;
    // Integrated server only. No client classes or network protocol changes on dedicated servers.
    public static volatile boolean traceLaunches;
    final net.minecraft.world.SimpleContainer ammo;
    final boolean adjustable;
    int tilt, yaw;
    int interval=FiringOrder.DEFAULT_INTERVAL;
    FiringOrder order=FiringOrder.ROW;
    private int[] queue = new int[0];
    private int cursor;
    private boolean powered;
    final UUID[] loaders;
    private UUID igniter;
    private int shots;
    private Component customName;

    public boolean sealed() { return capacity()>1 && getBlockState().getValue(LauncherBlock.SEALED); }
    boolean portable() { return capacity()==1 || sealed(); }

    void rename(String name) {
        customName=name.isBlank() ? null : Component.literal(name);
        setChanged();
    }

    private boolean seal(ServerLevel world,boolean value) {
        if (capacity()==1 || sealed()==value || world.getBlockEntity(worldPosition)!=this) return false;
        if (!world.setBlock(worldPosition,getBlockState().setValue(LauncherBlock.SEALED,value),Block.UPDATE_CLIENTS)) return false;
        setChanged();
        return true;
    }

    // Only portable fields cross the item boundary. Never persist a live queue or a redstone edge.
    ItemStack packed() { return snapshot(false); }

    private ItemStack snapshot(boolean creativePick) {
        var stack=new ItemStack(getBlockState().getBlock());
        if (customName!=null) stack.set(DataComponents.CUSTOM_NAME,customName);
        if (!creativePick && !portable()) return stack;
        if (!ammo.isEmpty()) {
            var slots=NonNullList.withSize(capacity(),ItemStack.EMPTY);
            for (int i=0;i<capacity();i++) slots.set(i,ammo.getItem(i));
            stack.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(slots));
            stack.set(DataComponents.MAX_STACK_SIZE,1);
            if (portable()) stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(1));
        }
        var tag=new CompoundTag();
        if (capacity()>1) {
            if (!sealed()) tag.putBoolean(LauncherItem.OPEN_BOX,true);
            tag.putInt("Order",order.ordinal());
            tag.putInt("Interval",interval);
        } else if (adjustable && (tilt!=0 || yaw!=0)) {
            tag.putInt("Tilt",tilt);
            tag.putInt("Yaw",yaw);
        }
        if (!tag.isEmpty()) stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        return stack;
    }

    // Ctrl-pick can copy an open box without changing its normal break drops.
    @Override public void saveToItem(ItemStack target,HolderLookup.Provider registries) {
        if (!target.is(getBlockState().getBlock().asItem())) return;
        target.remove(DataComponents.BLOCK_ENTITY_DATA);
        target.remove(DataComponents.CONTAINER);
        target.remove(DataComponents.CUSTOM_MODEL_DATA);
        target.remove(DataComponents.CUSTOM_DATA);
        target.remove(DataComponents.CUSTOM_NAME);
        target.set(DataComponents.MAX_STACK_SIZE,target.getItem().getDefaultMaxStackSize());
        target.applyComponents(snapshot(true).getComponentsPatch());
    }

    @Override protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        // Claim all transport components so the BE cannot retain a second copy after firing.
        var name=input.get(DataComponents.CUSTOM_NAME);
        if (name!=null) customName=name;
        input.get(DataComponents.MAX_STACK_SIZE);
        input.get(DataComponents.CUSTOM_MODEL_DATA);
        var data=input.get(DataComponents.CUSTOM_DATA);
        var tag=data==null ? new CompoundTag() : data.copyTag();
        if (adjustable && data!=null) {
            tilt=Math.clamp(tag.getInt("Tilt"),0,45);
            yaw=Math.floorMod(tag.getInt("Yaw"),360);
        }
        // Empty boxes can also carry an edited firing sequence.
        if (capacity()>1 && tag.contains("Interval")) {
            order=FiringOrder.from(tag.getInt("Order"));
            interval=Math.clamp(tag.getInt("Interval"),FiringOrder.MIN_INTERVAL,FiringOrder.MAX_INTERVAL);
        }
        var contents=input.get(DataComponents.CONTAINER);
        if (contents==null || (level!=null && level.isClientSide)) return;
        var slots=NonNullList.withSize(capacity(),ItemStack.EMPTY);
        contents.copyInto(slots);
        for (int i=0;i<capacity();i++) {
            var shell=slots.get(i);
            if (CustomShell.valid(shell)) ammo.setItem(i,shell.copyWithCount(1));
        }
    }

    void placed(ServerLevel world,net.minecraft.world.entity.LivingEntity placer,ItemStack stack) {
        powered=world.hasNeighborSignal(worldPosition);
        if (!ammo.isEmpty()) {
            if (placer instanceof Player player)
                for (int i=0;i<capacity();i++) if (!ammo.getItem(i).isEmpty()) loaders[i]=player.getUUID();
            if (capacity()>1 && !LauncherItem.isOpenCopy(stack)) seal(world,true);
        }
        syncDisplay();
        if (adjustable) syncAngles();
        setChanged();
    }

    public LauncherEntity(BlockPos pos,BlockState state) {
        super(type.get(),pos,state);
        ammo=new net.minecraft.world.SimpleContainer(((LauncherBlock)state.getBlock()).box?FiringOrder.SLOTS:1);
        loaders=new UUID[ammo.getContainerSize()];
        ammo.addListener(c->setChanged());
        adjustable=((LauncherBlock)state.getBlock()).adjustable;
    }

    boolean playing() { return cursor<queue.length; }
    public boolean creative() { return ((LauncherBlock)getBlockState().getBlock()).creative; }
    private int capacity() { return ammo.getContainerSize(); }
    private int mask() {
        int result=0;
        for (int i=0;i<capacity();i++) if (!ammo.getItem(i).isEmpty()) result|=1<<i;
        return result;
    }

    public static final double PIVOT=3.5/16;
    public boolean isAdjustable() { return adjustable; }
    public boolean loaded() { return getBlockState().getValue(LauncherBlock.LOADED); }
    public int tilt() { return tilt; }
    public int yaw() { return yaw; }

    void syncAngles() {
        if (level instanceof ServerLevel world)
            world.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }

    private VoxelShape barrelShape;
    private int shapeTilt,shapeYaw;

    VoxelShape angledShape() {
        if (barrelShape==null || shapeTilt!=tilt || shapeYaw!=yaw) {
            Vec3 direction=axis();
            VoxelShape shape=Shapes.box(5/16.0,0,5/16.0,11/16.0,3/16.0,11/16.0);
            double r=2.75/16;
            for (int i=0;i<5;i++) {
                Vec3 center=direction.scale((1.5+i*2.75)/16).add(.5,PIVOT,.5);
                shape=Shapes.or(shape,Shapes.box(center.x-r,center.y-r,center.z-r,
                    center.x+r,center.y+r,center.z+r));
            }
            barrelShape=shape;
            shapeTilt=tilt;
            shapeYaw=yaw;
        }
        return barrelShape;
    }

    private Vec3 axis() {
        double pitch=Math.toRadians(tilt), bearing=Math.toRadians(yaw);
        return new Vec3(-Math.sin(bearing)*Math.sin(pitch),Math.cos(pitch),Math.cos(bearing)*Math.sin(pitch));
    }

    private Vec3 muzzle() {
        Vec3 origin=Vec3.atBottomCenterOf(worldPosition);
        return adjustable?origin.add(0,PIVOT,0).add(axis().scale(1.11-PIVOT)):
            origin.add(0,capacity()==1?1.11:.77,0);
    }

    private int displayMask;
    public int cappedHoles() { return capacity()==1 || sealed()?0:displayMask; }

    void syncDisplay() {
        if (!(level instanceof ServerLevel world)) return;
        int next=mask();
        var state=getBlockState();
        if (capacity()==1) {
            if (state.getValue(LauncherBlock.LOADED)!=(next!=0))
                world.setBlock(worldPosition,state.setValue(LauncherBlock.LOADED,next!=0),2);
        } else if (next!=displayMask) {
            displayMask=next;
            world.sendBlockUpdated(worldPosition,state,state,2);
        }
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag=new CompoundTag();
        tag.putInt("DisplayMask",displayMask);
        if (adjustable) {
            tag.putInt("Tilt",tilt);
            tag.putInt("Yaw",yaw);
        }
        return tag;
    }

    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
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

    void interact(ServerLevel world,Player player,ItemStack held,InteractionHand hand) {
        if (creative() && !player.isCreative()) return;
        if (playing()) {
            player.displayClientMessage(Component.translatable("message.skybloom.busy"),true);
            return;
        }
        boolean cutting=held.is(Items.SHEARS);
        if (cutting || (held.isEmpty() && player.isShiftKeyDown() && sealed())) {
            if (!seal(world,false)) return;
            if (cutting) {
                world.playSound(null,worldPosition,SoundEvents.SHEEP_SHEAR,SoundSource.BLOCKS,0.8F,1.1F);
                if (!player.isCreative()) {
                    held.hurtAndBreak(1,player,LivingEntity.getSlotForHand(hand));
                    player.getInventory().placeItemBackInInventory(new ItemStack(Items.PAPER));
                }
            } else {
                world.playSound(null,worldPosition,SoundEvents.BOOK_PAGE_TURN,SoundSource.BLOCKS,1F,0.8F);
                world.playSound(null,worldPosition,SoundEvents.WOOL_BREAK,SoundSource.BLOCKS,0.4F,1.6F);
            }
            player.displayClientMessage(Component.translatable("message.skybloom.unsealed"),true);
            return;
        }
        if (held.is(Items.PAPER)) {
            if (capacity()==1 || sealed()) return;
            if (ammo.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.skybloom.seal_empty"),true);
                return;
            }
            if (!seal(world,true)) return;
            held.consume(1,player);
            player.displayClientMessage(Component.translatable("message.skybloom.sealed"),true);
            return;
        }
        if (held.isEmpty()) {
            if (!player.isShiftKeyDown()) {
                player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id,inv,user)->new LauncherMenu(id,inv,this,capacity()),customName!=null ? customName : getBlockState().getBlock().getName()));
                return;
            }
            for (int i=0;i<capacity();i++) {
                loaders[i]=null;
                ItemStack stack=ammo.removeItemNoUpdate(i);
                if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack);
            }
        } else if (held.getItem() instanceof CustomShell) {
            if (sealed()) {
                player.displayClientMessage(Component.translatable("message.skybloom.sealed"),true);
                return;
            }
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
        } else if (held.is(Items.FLINT_AND_STEEL) && !ammo.isEmpty()) {
            ignite(world,player.getUUID());
            return;
        }
        syncDisplay();
        setChanged();
        player.displayClientMessage(Component.translatable("message.skybloom.loaded",Integer.bitCount(mask()),capacity()),true);
    }

    private void ignite(ServerLevel world, UUID player) {
        if (playing() || ammo.isEmpty()) return;
        if (sealed() && !seal(world,false)) return;
        igniter=player;
        shots=0;
        queue=capacity()==1?new int[]{0}:order.plan(mask(),new java.util.Random(world.random.nextLong()));
        cursor=0;
        advance(world);
    }

    void advance(ServerLevel world) {
        if (!playing()) return;
        fireNext(world);
        syncDisplay();
        if (playing()) world.scheduleTick(worldPosition,getBlockState().getBlock(),interval);
        setChanged();
    }

    private void fireNext(ServerLevel world) {
        int slot=queue[cursor++];
        ItemStack stack=ammo.getItem(slot);
        if (!(stack.getItem() instanceof CustomShell)) return;
        String json=CustomShell.read(stack);
        ShellData shell;
        try { shell=ShellData.parse(json); }
        catch (RuntimeException invalid) { return; }
        var cue=LaunchCue.slot(capacity()==FiringOrder.SLOTS,slot,adjustable?yaw:0,adjustable?tilt:0,
            shell.json(),(cursor-1)*interval);
        cue.fire(world,muzzle(),worldPosition);
        UUID owner=igniter==null ? loaders[slot] : igniter;
        if (!creative()) {
            ammo.removeItem(slot,1);
            loaders[slot]=null;
        }
        shots++;
        Progress.launch(world.getServer(),owner,json,igniter==null,capacity()==FiringOrder.SLOTS,adjustable,cue.tilt(),shots==FiringOrder.SLOTS);
        if (traceLaunches) com.mojang.logging.LogUtils.getLogger().info(
            "SkyBloomFireWorks launch tick={} source={} pos={} slot={} remaining={} tilt={} yaw={} order={}",
            world.getGameTime(),capacity()==FiringOrder.SLOTS?"box":adjustable?"adjustable_tube":"tube",worldPosition,slot+1,
            Integer.bitCount(mask()),cue.tilt(),cue.yaw(),order);
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        if (customName!=null) tag.putString("BoxName",Component.Serializer.toJson(customName,registries));
        tag.putInt("Grid",capacity()==1?1:FiringOrder.SIDE);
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
        if (tag.contains("DisplayMask")) {
            displayMask=tag.getInt("DisplayMask");
            return;
        }
        customName=tag.contains("BoxName") ? Component.Serializer.fromJson(tag.getString("BoxName"),registries) : null;
        int side=capacity()==1?1:tag.getInt("Grid")==FiringOrder.SIDE?FiringOrder.SIDE:3;
        for (int i=0;i<side*side;i++) {
            int slot=i/side*FiringOrder.SIDE+i%side;
            loaders[slot]=tag.hasUUID("Loader"+i)?tag.getUUID("Loader"+i):null;
            var stack=ItemStack.parseOptional(registries,tag.getCompound("Slot"+i));
            ammo.setItem(slot,stack.getItem() instanceof CustomShell?stack.copyWithCount(1):ItemStack.EMPTY);
        }
        displayMask=mask();
        interval=tag.contains("Interval")?Math.clamp(tag.getInt("Interval"),
            FiringOrder.MIN_INTERVAL,FiringOrder.MAX_INTERVAL):FiringOrder.DEFAULT_INTERVAL;
        order=FiringOrder.from(tag.getInt("Order"));
        cursor=0;
        int[] remaining=java.util.Arrays.stream(tag.getIntArray("Remaining"))
            .filter(i->i>=0 && i<side*side).map(i->i/side*FiringOrder.SIDE+i%side).distinct().toArray();
        queue=order.remaining(remaining,displayMask);
        igniter=tag.hasUUID("Igniter")?tag.getUUID("Igniter"):null;
        shots=tag.getInt("Shots");
        powered=tag.getBoolean("Powered");
    }
}
