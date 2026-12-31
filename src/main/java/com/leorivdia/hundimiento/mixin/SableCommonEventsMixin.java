package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.SableCommonEvents;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Con cada bloque que cambia, Sable vuelve a medir la caja del barco entero. Cuando cambian cien mil de golpe se mide una sola vez, al final. */
@Mixin(value = SableCommonEvents.class, remap = false)
public abstract class SableCommonEventsMixin {
    @WrapOperation(method = "handleBlockChange", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/plot/LevelPlot;updateBoundingBox()V"))
    private static void hundimiento$measureOnce(LevelPlot plot, Operation<Void> original) {
        if (!Splitting.bulking()) original.call(plot);
    }
}
