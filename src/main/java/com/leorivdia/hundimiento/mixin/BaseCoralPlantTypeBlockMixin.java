package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Overgrowth;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BaseCoralPlantTypeBlock.class)
public abstract class BaseCoralPlantTypeBlockMixin {
    /** Los corales que crecen sobre un barco hundido tienen el mar alrededor aunque sus bloques no lo sepan. */
    @Inject(method = "scanForWater", at = @At("RETURN"), cancellable = true)
    private static void hundimiento$onWreck(BlockState state, BlockGetter getter, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && getter instanceof ServerLevel level && Overgrowth.alive(level, pos)) cir.setReturnValue(true);
    }
}
