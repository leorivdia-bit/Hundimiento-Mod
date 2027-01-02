package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Por donde se puede senalar un bloque con el raton: por donde se ve, que en las piezas curvas no es su cubo. Lo pone el cliente, que es quien sabe como se dibuja. */
public interface Outline {
    @Nullable VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos);

    Outline[] SEEN = new Outline[1];

    static @Nullable VoxelShape of(BlockState state, BlockGetter level, BlockPos pos) {
        Outline o = SEEN[0];
        return o == null ? null : o.shape(state, level, pos);
    }
}
