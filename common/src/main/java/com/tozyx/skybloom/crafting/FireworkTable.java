package com.tozyx.skybloom.crafting;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class FireworkTable extends Block {
    private static final MapCodec<FireworkTable> CODEC = simpleCodec(FireworkTable::new);

    public FireworkTable() { this(Properties.ofFullCopy(Blocks.CRAFTING_TABLE)); }
    private FireworkTable(Properties properties) { super(properties); }
    @Override protected MapCodec<FireworkTable> codec() { return CODEC; }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!level.isClientSide && !player.isSpectator()) {
            player.openMenu(new SimpleMenuProvider((id, inventory, owner) ->
                new TableMenu(id, inventory, ContainerLevelAccess.create(level, pos), this), getName()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
