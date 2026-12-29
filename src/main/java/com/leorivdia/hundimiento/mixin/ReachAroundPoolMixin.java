package com.leorivdia.hundimiento.mixin;

import dev.ryanhcode.sable.sublevel.render.dispatcher.ReachAroundSubLevelRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Mas huecos para dibujar trozos de barco a la vez: ver ReachAroundSubLevelRenderDispatcherMixin. */
@Mixin(value = ReachAroundSubLevelRenderDispatcher.class, remap = false)
public abstract class ReachAroundPoolMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SectionBufferBuilderPool;allocate(I)Lnet/minecraft/client/renderer/SectionBufferBuilderPool;"), require = 0)
    private int hundimiento$moreAtOnce(int count) {
        return Math.max(count, Math.max(3, Math.min(8, Runtime.getRuntime().availableProcessors() - 1)));
    }
}
