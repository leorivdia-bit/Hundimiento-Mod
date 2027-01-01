package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Chapa de chimenea. Se pone en redondo, una capa encima de otra, aunque cada una se corra un poco hacia popa: entre todas se dibujan como un solo tubo, ver FunnelModel. */
public class FunnelBlock extends HullBlock {
    public FunnelBlock(Properties p, DyeColor dye, int paint) {
        super(p, Hulls.Style.SOLDADA, dye, paint);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1;
    }
}
