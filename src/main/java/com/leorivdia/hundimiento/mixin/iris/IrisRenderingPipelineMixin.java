package com.leorivdia.hundimiento.mixin.iris;

import com.leorivdia.hundimiento.client.Shaders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cada paquete guarda la imagen donde quiere: lo nuestro va al mismo sitio que sus particulas, o no se veria. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class IrisRenderingPipelineMixin {
    @Inject(method = "bindDefault", at = @At("HEAD"), cancellable = true, require = 0)
    private void hundimiento$sameAsParticles(CallbackInfo ci) {
        if (Shaders.isOwn() && Shaders.bind()) ci.cancel();
    }
}
