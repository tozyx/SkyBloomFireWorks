package com.tozyx.skybloom.launch;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tozyx.skybloom.engine.ContinuousSpray;
import com.tozyx.skybloom.item.BloomItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SprayBlock extends Block {
    private static final MapCodec<SprayBlock> CODEC=RecordCodecBuilder.mapCodec(instance ->
        instance.group(propertiesCodec(),Codec.BOOL.fieldOf("waterfall")
            .forGetter((SprayBlock b)->b.waterfall)).apply(instance,SprayBlock::new));
    private static final IntegerProperty PHASE=IntegerProperty.create("phase",0,2);
    private static final VoxelShape VOLCANO=net.minecraft.world.phys.shapes.Shapes.or(
        box(3.7,0,3.7,12.3,1,12.3),box(4.25,1,4.25,11.75,2,11.75),
        box(5,2,5,11,4,11),box(6,4,6,10,6,10),box(6.8,6,6.8,9.2,8,9.2));
    private static final VoxelShape X=box(0,5,5,16,11,11), Z=box(5,5,0,11,11,16);
    private final boolean waterfall;

    public SprayBlock(boolean waterfall) {
        this(Properties.ofFullCopy(Blocks.RED_WOOL).strength(.3f).noOcclusion()
            .pushReaction(PushReaction.DESTROY),waterfall);
    }

    private SprayBlock(Properties properties,boolean waterfall) {
        super(properties);
        this.waterfall=waterfall;
        registerDefaultState(stateDefinition.any().setValue(PHASE,0)
            .setValue(BlockStateProperties.HORIZONTAL_AXIS,Direction.Axis.X));
    }

    @Override protected MapCodec<SprayBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(PHASE,BlockStateProperties.HORIZONTAL_AXIS);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (!waterfall) return defaultBlockState();
        Direction face=context.getClickedFace();
        var support=context.getLevel().getBlockState(context.getClickedPos().relative(face.getOpposite()));
        var axis=face.getAxis().isVertical() ? context.getHorizontalDirection().getClockWise().getAxis()
            : support.is(this) ? face.getAxis() : face.getClockWise().getAxis();
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS,axis);
    }

    @Override protected BlockState rotate(BlockState state,Rotation rotation) {
        if (!waterfall || rotation==Rotation.NONE || rotation==Rotation.CLOCKWISE_180) return state;
        return state.cycle(BlockStateProperties.HORIZONTAL_AXIS);
    }

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return !waterfall ? VOLCANO : state.getValue(BlockStateProperties.HORIZONTAL_AXIS)==Direction.Axis.X ? X : Z;
    }

    public static boolean burning(BlockState state) {
        return state.getBlock() instanceof SprayBlock && state.getValue(PHASE)==2;
    }

    private boolean prime(Level level,BlockPos pos,BlockState state,int delay) {
        if (!(level instanceof ServerLevel world) || state.getValue(PHASE)!=0) return false;
        if (!world.setBlock(pos,state.setValue(PHASE,1),UPDATE_CLIENTS)) return false;
        world.scheduleTick(pos,this,delay);
        return true;
    }

    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving) {
        if (!old.is(this) && level.hasNeighborSignal(pos)) prime(level,pos,state,6);
    }

    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block from,BlockPos source,boolean moving) {
        if (state.getValue(PHASE)==0 && level.hasNeighborSignal(pos)) prime(level,pos,state,6);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player player,InteractionHand hand,BlockHitResult hit) {
        if (!stack.is(Items.FLINT_AND_STEEL) && !stack.is(Items.FIRE_CHARGE))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (prime(level,pos,state,6)) {
            if (stack.is(Items.FIRE_CHARGE)) stack.consume(1,player);
            else stack.hurtAndBreak(1,player,LivingEntity.getSlotForHand(hand));
            level.playSound(null,pos,SoundEvents.FLINTANDSTEEL_USE,SoundSource.BLOCKS,.65f,1);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        int phase=state.getValue(PHASE);
        if (phase==2) {
            world.removeBlock(pos,false);
            return;
        }
        if (phase!=1) return;
        world.setBlock(pos,state.setValue(PHASE,2),UPDATE_CLIENTS);
        var axis=state.getValue(BlockStateProperties.HORIZONTAL_AXIS);
        var profile=waterfall ? ContinuousSpray.WATERFALL : ContinuousSpray.VOLCANO;
        world.scheduleTick(pos,this,profile.duration());
        BloomItem.broadcast.accept(world,new BloomItem.Launch(profile.id(),Vec3.atCenterOf(pos),
            axis==Direction.Axis.X ? 90 : 0,random.nextLong()));
        if (!waterfall) return;
        // One hop per scheduled tick. Lit segments stop both propagation and retriggering.
        for (int sign=-1;sign<=1;sign+=2) {
            BlockPos next=pos.relative(axis,sign);
            if (!world.hasChunkAt(next)) continue;
            BlockState other=world.getBlockState(next);
            if (other.is(this) && other.getValue(BlockStateProperties.HORIZONTAL_AXIS)==axis)
                prime(world,next,other,2);
        }
    }
}
