package com.leorivdia.hundimiento.mixin.sodium;

import com.leorivdia.hundimiento.client.SeaMask;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderLoader;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ShaderLoader.class, remap = false)
public abstract class ShaderLoaderMixin {
    @Inject(method = "getShaderSource", at = @At("RETURN"), cancellable = true)
    private static void hundimiento$hideSea(ResourceLocation name, CallbackInfoReturnable<String> cir) {
        if (name.getPath().equals("blocks/block_layer_opaque.fsh")) {
            cir.setReturnValue(SeaMask.patchSodium(cir.getReturnValue()));
        }
    }
}
