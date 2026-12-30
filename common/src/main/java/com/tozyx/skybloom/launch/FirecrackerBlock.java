package com.tozyx.skybloom.launch;

import com.mojang.serialization.MapCodec;
import com.tozyx.skybloom.engine.CrackerChain;
import com.tozyx.skybloom.item.BloomItem;
import net.minecraft.core.BlockPos;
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
    private static final VoxelShape SHAPE=box(4,0,4,12,16,12);

    public FirecrackerBlock() {
        this(Properties.ofFullCopy(Blocks.RED_WOOL).strength(.25f).noOcclusion().noCollission()
            .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY));
    }
    private FirecrackerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(STEP,0));
    }
    @Override protected MapCodec<FirecrackerBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(STEP);
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return SHAPE;
    }

    private void ignite(Level level,BlockPos pos,BlockState state) {
        if (!(level instanceof ServerLevel world) || state.getValue(STEP)!=0) return;
        world.setBlock(pos,state.setValue(STEP,1),UPDATE_CLIENTS);
        world.playSound(null,pos,SoundEvents.TNT_PRIMED,SoundSource.BLOCKS,.45f,1.9f);
        world.scheduleTick(pos,this,10);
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
        if (!level.isClientSide && state.getValue(STEP)==0) {
            ignite(level,pos,state);
            if (stack.is(Items.FIRE_CHARGE)) stack.consume(1,player);
            else stack.hurtAndBreak(1,player,net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        int step=state.getValue(STEP);
        if (step==0) return;
        if (step==1) BloomItem.broadcast.accept(world,new BloomItem.Launch("firecracker",
            Vec3.atBottomCenterOf(pos),0,random.nextLong()));
        world.playSound(null,pos,SoundEvents.FIREWORK_ROCKET_BLAST,SoundSource.BLOCKS,.45f,1.55f+random.nextFloat()*.45f);
        if (step==CrackerChain.COUNT) world.removeBlock(pos,false);
        else {
            world.setBlock(pos,state.setValue(STEP,step+1),UPDATE_CLIENTS);
            world.scheduleTick(pos,this,CrackerChain.gap(step));
        }
    }
}
