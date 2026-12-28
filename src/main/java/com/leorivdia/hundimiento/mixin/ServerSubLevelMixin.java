package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerSubLevel.class, remap = false)
public abstract class ServerSubLevelMixin {
    /** Mientras un barco enorme se separa en dos se mueve como una sola pieza: volver a pesarlo en cada paso solo da tirones. */
    @Inject(method = "updateMergedMassData", at = @At("HEAD"), cancellable = true)
    private void hundimiento$waitToWeigh(float partialPhysicsTick, CallbackInfo ci) {
        if (Splitting.unweighed((ServerSubLevel) (Object) this)) ci.cancel();
    }
}
