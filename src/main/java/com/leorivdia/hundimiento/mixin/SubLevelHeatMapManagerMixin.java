package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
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
        if (Splitting.involves(subLevel)) ci.cancel();
    }
}
