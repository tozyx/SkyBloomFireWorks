package com.tozyx.skybloom.launch;

import com.mojang.serialization.MapCodec;
import com.tozyx.skybloom.engine.CrackerChain;
import com.tozyx.skybloom.item.BloomItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public final class FirecrackerBlock extends Block {
    private static final MapCodec<FirecrackerBlock> CODEC=simpleCodec(FirecrackerBlock::new);
    private static final IntegerProperty STEP=IntegerProperty.create("step",0,CrackerChain.COUNT);
    private static final BooleanProperty BELOW=BooleanProperty.create("connected_below");
    private static final VoxelShape SHAPE=box(4,0,4,12,16,12);

    public FirecrackerBlock() {
        this(Properties.ofFullCopy(Blocks.RED_WOOL).strength(.25f).noOcclusion().noCollission()
            .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY));
    }
    private FirecrackerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(STEP,0).setValue(BELOW,false));
    }
    @Override protected MapCodec<FirecrackerBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(STEP,BELOW);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean below=context.getLevel().getBlockState(context.getClickedPos().below()).is(this);
        return defaultBlockState().setValue(BELOW,below);
    }

    @Override protected BlockState updateShape(BlockState state,Direction direction,BlockState neighbor,
            LevelAccessor level,BlockPos pos,BlockPos neighborPos) {
        if (direction==Direction.DOWN && state.getValue(STEP)==0) return state.setValue(BELOW,neighbor.is(this));
        return super.updateShape(state,direction,neighbor,level,pos,neighborPos);
    }

    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return SHAPE;
    }

    private boolean ignite(Level level,BlockPos pos,BlockState state) {
        if (!(level instanceof ServerLevel world) || state.getValue(STEP)!=0) return false;
        while (world.getBlockState(pos.below()).is(this)) {
            pos=pos.below();
            state=world.getBlockState(pos);
            if (state.getValue(STEP)!=0) return false;
        }
        prime(world,pos,state,10);
        world.playSound(null,pos,SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,.45f,1.9f);
        return true;
    }

    private void prime(ServerLevel world,BlockPos pos,BlockState state,int delay) {
        world.setBlock(pos,state.setValue(STEP,1),UPDATE_CLIENTS);
        world.scheduleTick(pos,this,delay);
    }

    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving) {
        if (!old.is(this) && level.hasNeighborSignal(pos)) ignite(level,pos,state);
    }
    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block from,BlockPos source,boolean moving) {
        if (level.hasNeighborSignal(pos)) ignite(level,pos,state);
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player player,InteractionHand hand,BlockHitResult hit) {
        if (!stack.is(Items.FLINT_AND_STEEL) && !stack.is(Items.FIRE_CHARGE))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (ignite(level,pos,state)) {
            if (stack.is(Items.FIRE_CHARGE)) stack.consume(1,player);
            else stack.hurtAndBreak(1,player,net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        int step=state.getValue(STEP);
        if (step==0) return;
        if (step==1) BloomItem.broadcast.accept(world,new BloomItem.Launch(
            state.getValue(BELOW) ? "firecracker_joined" : "firecracker",
            Vec3.atBottomCenterOf(pos),0,random.nextLong()));
        if (step==CrackerChain.COUNT) {
            // Lock the joined model before removing its lower neighbor.
            BlockState next=world.getBlockState(pos.above());
            if (next.is(this) && next.getValue(STEP)==0)
                prime(world,pos.above(),next,CrackerChain.gap(step));
            world.removeBlock(pos,false);
        } else {
            world.setBlock(pos,state.setValue(STEP,step+1),UPDATE_CLIENTS);
            world.scheduleTick(pos,this,CrackerChain.gap(step));
        }
    }
}
