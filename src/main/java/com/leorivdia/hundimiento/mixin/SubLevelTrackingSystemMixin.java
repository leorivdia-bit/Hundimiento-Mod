package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public abstract class SubLevelTrackingSystemMixin {
    /** El tamano de un barco que se esta separando tampoco encoge a la vista de los jugadores hasta el final. */
    @WrapOperation(method = "sendBoundsUpdates", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/SubLevel;isRemoved()Z"))
    private boolean hundimiento$shrinkLater(SubLevel body, Operation<Boolean> original) {
        return original.call(body) || Splitting.hides(body);
    }
}
