package com.tozyx.skybloom.launch;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tozyx.skybloom.item.CustomShell;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class LauncherBlock extends Block implements EntityBlock {
    private static final MapCodec<LauncherBlock> CODEC = RecordCodecBuilder.mapCodec(instance ->
        instance.group(propertiesCodec(),com.mojang.serialization.Codec.BOOL.fieldOf("box")
            .forGetter((LauncherBlock b)->b.box),com.mojang.serialization.Codec.BOOL.optionalFieldOf("adjustable",false)
            .forGetter((LauncherBlock b)->b.adjustable)).apply(instance,LauncherBlock::new));
    final boolean box, adjustable;
    static final net.minecraft.world.level.block.state.properties.BooleanProperty LOADED =
        net.minecraft.world.level.block.state.properties.BooleanProperty.create("loaded");

    static final net.minecraft.world.level.block.state.properties.BooleanProperty SEALED =
        net.minecraft.world.level.block.state.properties.BooleanProperty.create("sealed");

    @Override protected void createBlockStateDefinition(
            net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(LOADED,SEALED);
    }

    private static final net.minecraft.world.phys.shapes.VoxelShape BOX_SHAPE=Block.box(0,0,0,16,12,16);
    private static final net.minecraft.world.phys.shapes.VoxelShape TUBE_SHAPE=Block.box(5,0,5,11,17.5,11);
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter world,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
        if (adjustable && world.getBlockEntity(pos) instanceof LauncherEntity tube && tube.tilt()!=0)
            return tube.angledShape();
        return box?BOX_SHAPE:TUBE_SHAPE;
    }

    public LauncherBlock(boolean box) { this(box,false); }

    public static LauncherBlock adjustableTube() { return new LauncherBlock(false,true); }

    private LauncherBlock(boolean box,boolean adjustable) {
        // Tubes remain faster to mine with a pickaxe, but a bare hand must recover the loaded item.
        this((box ? Properties.ofFullCopy(Blocks.BARREL) :
            Properties.of().mapColor(net.minecraft.world.level.material.MapColor.STONE)).strength(2).noOcclusion()
            .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK),box,adjustable);
    }

    private LauncherBlock(Properties properties,boolean box,boolean adjustable) {
        super(adjustable?properties.dynamicShape():properties);
        registerDefaultState(stateDefinition.any().setValue(LOADED,false).setValue(SEALED,false));
        this.box=box;
        this.adjustable=adjustable && !box;
    }
    @Override protected MapCodec<LauncherBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return new LauncherEntity(pos,state);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level world,
            BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(stack.getItem() instanceof CustomShell) && !stack.is(Items.FLINT_AND_STEEL) && !(box && (stack.is(Items.PAPER) || stack.is(Items.SHEARS))))
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (world instanceof ServerLevel server && world.getBlockEntity(pos) instanceof LauncherEntity e)
            e.interact(server,player,stack,hand);
        return ItemInteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level world,BlockPos pos,
            Player player,BlockHitResult hit) {
        if (world instanceof ServerLevel server && world.getBlockEntity(pos) instanceof LauncherEntity e)
            e.interact(server,player,ItemStack.EMPTY,InteractionHand.MAIN_HAND);
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override protected void neighborChanged(BlockState state,Level world,BlockPos pos,Block from,
            BlockPos source,boolean moving) {
        if (world instanceof ServerLevel server && world.getBlockEntity(pos) instanceof LauncherEntity e)
            e.signal(server,world.hasNeighborSignal(pos));
    }

    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        if (world.getBlockEntity(pos) instanceof LauncherEntity e) e.advance(world);
    }

    @Override public void setPlacedBy(Level world,BlockPos pos,BlockState state,
            net.minecraft.world.entity.LivingEntity placer,ItemStack stack) {
        super.setPlacedBy(world,pos,state,placer,stack);
        if (world instanceof ServerLevel server && world.getBlockEntity(pos) instanceof LauncherEntity e)
            e.placed(server,placer,stack);
    }

    @Override protected java.util.List<ItemStack> getDrops(BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        var drops=super.getDrops(state,params);
        var be=params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
        if (!(be instanceof LauncherEntity launcher)) return drops;
        var result=new java.util.ArrayList<ItemStack>();
        boolean packed=false;
        for (var drop:drops) {
            if (!drop.is(asItem())) result.add(drop);
            else if (!packed) {
                result.add(launcher.packed());
                packed=true;
            }
        }
        return result;
    }

    @Override public BlockState playerWillDestroy(Level world,BlockPos pos,BlockState state,Player player) {
        // Creative destruction bypasses vanilla playerDestroy and its loot table.
        if (!world.isClientSide && player.isCreative() && world.getBlockEntity(pos) instanceof LauncherEntity e
                && e.portable() && !e.ammo.isEmpty()) popResource(world,pos,e.packed());
        return super.playerWillDestroy(world,pos,state,player);
    }

    @Override protected void onRemove(BlockState state,Level world,BlockPos pos,BlockState replacement,boolean moving) {
        if (!replacement.is(this) && !world.isClientSide && world.getBlockEntity(pos) instanceof LauncherEntity e && !e.portable())
            e.dropContents(world);
        super.onRemove(state,world,pos,replacement,moving);
    }
}
