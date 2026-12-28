package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.HiddenWater;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class RapierPhysicsPipelineMixin {
    /** Se llama justo despues de consultar el bloque; si era agua oculta, la celda queda vacia. */
    @Inject(method = "packBlockState", at = @At("HEAD"), cancellable = true)
    private static void hundimiento$emptyWater(VoxelNeighborhoodState state, int colliderId, CallbackInfoReturnable<Integer> cir) {
        if (colliderId == 0 && HiddenWater.consume()) cir.setReturnValue(0);
    }
}
