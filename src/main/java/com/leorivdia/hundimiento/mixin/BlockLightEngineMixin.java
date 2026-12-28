package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Lights;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineMixin {
    /** Las lamparas de un barco sin corriente dejan de alumbrar, aunque el bloque siga siendo el mismo. */
    @Inject(method = "getEmission", at = @At("RETURN"), cancellable = true)
    private void hundimiento$noPower(long pos, BlockState state, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() > 0 && Lights.isOut(pos)) cir.setReturnValue(0);
    }
}
