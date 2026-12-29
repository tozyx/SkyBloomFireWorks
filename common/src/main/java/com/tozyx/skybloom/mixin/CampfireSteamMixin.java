package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.gameplay.GameplayView;
import com.tozyx.skybloom.crafting.SaltBoiling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CampfireBlock.class)
abstract class CampfireSteamMixin {
    // Vanilla already samples nearby blocks for ambient animation. No server particle packets.
    @Inject(method = "animateTick", at = @At("TAIL"))
    private void skybloom$steam(BlockState fire, Level level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (GameplayView.client.salt() && SaltBoiling.heated(fire) && level.getBlockState(pos.above()).is(Blocks.WATER_CAULDRON))
            level.addParticle(ParticleTypes.CLOUD,pos.getX()+.5,pos.getY()+2.02,pos.getZ()+.5,0,.035,0);
    }
}
