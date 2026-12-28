package com.leorivdia.hundimiento.mixin.sodium;

import com.leorivdia.hundimiento.client.SeaMask;
import net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShaderChunkRenderer.class, remap = false)
public abstract class ShaderChunkRendererMixin {
    @Inject(method = "begin", at = @At("TAIL"))
    private void hundimiento$bindMask(TerrainRenderPass pass, CallbackInfo ci) {
        SeaMask.setupSodium(pass.isTranslucent());
    }
}
