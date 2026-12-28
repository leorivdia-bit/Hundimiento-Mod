package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.SeaMask;
import dev.ryanhcode.sable.render.water_occlusion.WaterOcclusionRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sin Sodium, el recorte del mar pasa por el shader que ya prepara Sable. */
@Mixin(value = WaterOcclusionRenderer.class, remap = false)
public abstract class WaterOcclusionRendererMixin {
    @Inject(method = "setupTranslucentShader", at = @At("HEAD"), cancellable = true)
    private void hundimiento$useOwnMask(ShaderInstance shader, CallbackInfo ci) {
        if (WaterOcclusionRenderer.isEnabled() && SeaMask.isActive()) {
            SeaMask.setup(shader);
            ci.cancel();
        }
    }
}
