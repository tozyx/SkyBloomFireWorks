package com.tozyx.skybloom.crafting;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class FireworkTable extends HorizontalDirectionalBlock {
    private static final MapCodec<FireworkTable> CODEC = simpleCodec(FireworkTable::new);

    public FireworkTable() { this(Properties.ofFullCopy(Blocks.CRAFTING_TABLE).noOcclusion()); }
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE=net.minecraft.world.phys.shapes.Shapes.or(
        box(0,14,0,16,16,16),box(15,16,0,16,27,16),box(1,11,0,15,12,15),
        box(0,0,0,2,14,2),box(14,0,0,16,14,2),box(0,0,14,2,14,16),box(14,0,14,16,14,16));

    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter world,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    // The unrotated model has its backboard on the east edge.
    private static final java.util.Map<Direction,VoxelShape> SHAPES = shapes();
    private static java.util.Map<Direction,VoxelShape> shapes() {
        var result=new java.util.EnumMap<Direction,VoxelShape>(Direction.class);
        VoxelShape shape=SHAPE;
        for (Direction facing : new Direction[]{Direction.WEST,Direction.NORTH,Direction.EAST,Direction.SOUTH}) {
            result.put(facing,shape);
            var next=net.minecraft.world.phys.shapes.Shapes.empty();
            for (var b : shape.toAabbs()) {
                next=net.minecraft.world.phys.shapes.Shapes.or(next,
                    net.minecraft.world.phys.shapes.Shapes.box(1-b.maxZ,b.minY,b.minX,1-b.minZ,b.maxY,b.maxX));
            }
            shape=next;
        }
        return result;
    }

    private FireworkTable(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.WEST));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());
    }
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
