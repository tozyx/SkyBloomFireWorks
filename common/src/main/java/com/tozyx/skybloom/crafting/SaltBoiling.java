package com.tozyx.skybloom.crafting;

import com.tozyx.skybloom.gameplay.GameplayConfig;
import com.tozyx.skybloom.item.SaltItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Schedule the fire, leaving the cauldron's own dripstone ticks untouched. */
public final class SaltBoiling {

    private SaltBoiling() {}

    public static boolean heated(BlockState fire) {
        return (fire.is(Blocks.CAMPFIRE) || fire.is(Blocks.SOUL_CAMPFIRE))
            && fire.getValue(CampfireBlock.LIT);
    }

    public static void schedule(ServerLevel level, BlockPos pos, BlockState fire) {
        if (GameplayConfig.get().enableSaltBoiling && !level.getBlockTicks().hasScheduledTick(pos,fire.getBlock()))
            level.scheduleTick(pos,fire.getBlock(),GameplayConfig.get().saltBoilingTicks);
    }

    public static void evaporate(ServerLevel level, BlockPos pos, BlockState fire) {
        var config = GameplayConfig.get();
        if (!config.enableSaltBoiling || !heated(fire)) return;
        BlockPos pot = pos.above();
        BlockState water = level.getBlockState(pot);
        if (!water.is(Blocks.WATER_CAULDRON)) return;

        LayeredCauldronBlock.lowerFillLevel(water,level,pot);
        BlockState after = level.getBlockState(pot);
        if (after == water) return;
        var biome = level.getBiome(pot);
        int amount = biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH) ? config.coastalSaltYield : config.saltYield;
        Block.popResourceFromFace(level,pot,Direction.UP,
            new ItemStack(BuiltInRegistries.ITEM.get(SaltItem.ID),amount));
        if (after.is(Blocks.WATER_CAULDRON)) schedule(level,pos,fire);
    }
}
