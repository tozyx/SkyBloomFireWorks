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

    public FireworkTable() { this(Properties.ofFullCopy(Blocks.CRAFTING_TABLE).noOcclusion()); }
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE=net.minecraft.world.phys.shapes.Shapes.or(
        box(0,14,0,16,16,16),box(15,16,0,16,27,16),box(1,11,0,15,12,15),
        box(0,0,0,2,14,2),box(14,0,0,16,14,2),box(0,0,14,2,14,16),box(14,0,14,16,14,16));

    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter world,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
        return SHAPE;
    }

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
