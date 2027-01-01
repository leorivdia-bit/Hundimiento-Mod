package com.leorivdia.hundimiento.plate;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Un ancla de patente estibada contra la amura, con la cana hacia el escoben. Se pone en la cara del costado. */
public class AnchorBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<AnchorBlock> CODEC = simpleCodec(AnchorBlock::new);

    public AnchorBlock(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<AnchorBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction d = context.getClickedFace();
        return defaultBlockState().setValue(FACING, d.getAxis().isHorizontal() ? d : context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape seen = Outline.of(state, level, pos);
        if (seen != null) return seen;
        return solid(state, level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid(state, level, pos);
    }

    private VoxelShape solid(BlockState state, BlockGetter level, BlockPos pos) {
        return switch (state.getValue(FACING)) {
            case NORTH -> Shapes.box(0, 0, 0.6, 1, 1, 1);
            case SOUTH -> Shapes.box(0, 0, 0, 1, 1, 0.4);
            case WEST -> Shapes.box(0.6, 0, 0, 1, 1, 1);
            default -> Shapes.box(0, 0, 0, 0.4, 1, 1);
        };
    }
}
