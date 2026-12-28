package com.leorivdia.hundimiento.ship;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Oculta el agua al motor de fisicas de Sable. Solo se usa desde el hilo del servidor. */
public final class HiddenWater {
    private static boolean last;

    private HiddenWater() {
    }

    public static boolean check(BlockState state) {
        last = ShipManager.ownBuoyancy() && isWater(state);
        return last;
    }

    public static boolean consume() {
        boolean was = last;
        last = false;
        return was;
    }

    private static boolean isWater(BlockState state) {
        Block block = state.getBlock();
        return (block instanceof LiquidBlock || block == Blocks.BUBBLE_COLUMN || block == Blocks.KELP || block == Blocks.KELP_PLANT)
                && state.getFluidState().is(FluidTags.WATER);
    }
}
