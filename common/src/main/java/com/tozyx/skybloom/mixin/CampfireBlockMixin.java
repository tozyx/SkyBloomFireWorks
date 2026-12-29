package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.crafting.SaltBoiling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CampfireBlock.class)
abstract class CampfireBlockMixin extends BaseEntityBlock {
    protected CampfireBlockMixin(Properties properties) { super(properties); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state,level,pos,old,moved);
        if (level instanceof ServerLevel server && SaltBoiling.heated(state)
            && level.getBlockState(pos.above()).is(Blocks.WATER_CAULDRON))
            SaltBoiling.schedule(server,pos,state);
    }

    @Inject(method = "updateShape", at = @At("RETURN"))
    private void skybloom$waterChanged(BlockState state, Direction side, BlockState neighbor,
            LevelAccessor level, BlockPos pos, BlockPos neighborPos, CallbackInfoReturnable<BlockState> result) {
        if (side == Direction.UP && level instanceof ServerLevel server
            && neighbor.is(Blocks.WATER_CAULDRON) && SaltBoiling.heated(state))
            SaltBoiling.schedule(server,pos,state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.tick(state,level,pos,random);
        SaltBoiling.evaporate(level,pos,state);
    }
}
