package com.leorivdia.hundimiento.mixin;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Sable recorre la lista de cuerpos mientras la vacia y se salta uno por cada cuerpo que retira. */
@Mixin(value = SubLevelContainer.class, remap = false)
public abstract class SubLevelContainerMixin {
    @Shadow
    @Final
    private List<SubLevel> allSubLevels;
    @Unique
    private int hundimiento$passes;

    @Shadow
    public abstract void processSubLevelRemovals();

    @Inject(method = "processSubLevelRemovals", at = @At("RETURN"))
    private void hundimiento$removeTheRest(CallbackInfo ci) {
        if (hundimiento$passes > 0) return;
        try {
            while (++hundimiento$passes < 256) {
                boolean left = false;
                for (SubLevel body : allSubLevels) left |= body.isRemoved();
                if (!left) return;
                processSubLevelRemovals();
            }
        } finally {
            hundimiento$passes = 0;
        }
    }
}
