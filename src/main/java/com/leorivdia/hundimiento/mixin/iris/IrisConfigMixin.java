package com.leorivdia.hundimiento.mixin.iris;

import com.leorivdia.hundimiento.client.Shaders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iris se salta lo que no conoce: los chorros, la espuma, el humo y el aceite los tiene que dejar pasar. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.config.IrisConfig", remap = false)
public abstract class IrisConfigMixin {
    @Inject(method = "shouldAllowUnknownShaders", at = @At("HEAD"), cancellable = true, require = 0)
    private void hundimiento$letOursThrough(CallbackInfoReturnable<Boolean> cir) {
        if (Shaders.isOwn()) cir.setReturnValue(true);
    }
}
