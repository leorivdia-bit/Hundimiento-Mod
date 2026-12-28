package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SubLevelHeatMapManager.class, remap = false)
public abstract class SubLevelHeatMapManagerMixin {
    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hundimiento$waitForSplit(CallbackInfo ci) {
        // Un cuerpo ya deshecho puede tener separaciones pendientes; intentarlas cierra la partida con un error.
        if (subLevel.isRemoved() || Splitting.unsettled(subLevel)) ci.cancel();
    }

    /** Si el cuerpo desaparece a mitad de una separacion, se deja estar en lugar de cerrar la partida. */
    @WrapMethod(method = "split")
    private void hundimiento$splitSafely(Operation<Void> original) {
        try {
            original.call();
        } catch (RuntimeException e) {
            if (!subLevel.isRemoved()) throw e;
        }
    }
}
