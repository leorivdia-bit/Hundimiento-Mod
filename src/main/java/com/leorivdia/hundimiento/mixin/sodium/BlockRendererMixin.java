package com.leorivdia.hundimiento.mixin.sodium;

import com.leorivdia.hundimiento.client.Bends;
import com.leorivdia.hundimiento.core.Curve;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Los bloques de un casco doblado se dibujan inclinados, tambien con Sodium. */
@Mixin(value = BlockRenderer.class, remap = false)
public abstract class BlockRendererMixin {
    @Shadow
    @Final
    private ChunkVertexEncoder.Vertex[] vertices;

    @Unique
    private float hundimiento$from, hundimiento$rise, hundimiento$base;
    @Unique
    private boolean hundimiento$bent, hundimiento$alongX;

    @Inject(method = "renderModel", at = @At("HEAD"), require = 0)
    private void hundimiento$find(BakedModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
        Curve c = Bends.at(pos.getX(), pos.getZ());
        hundimiento$bent = false;
        if (c == null) return;
        int slice = c.alongX ? pos.getX() : pos.getZ();
        float a = c.shift(slice, 0), b = c.shift(slice, 1);
        if (a == 0 && b == 0) return;
        hundimiento$bent = true;
        hundimiento$alongX = c.alongX;
        hundimiento$from = a;
        hundimiento$rise = b - a;
        hundimiento$base = c.alongX ? origin.getX() : origin.getZ();
    }

    @Inject(method = "bufferQuad", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material;bits()I"), require = 0)
    private void hundimiento$bend(MutableQuadViewImpl quad, float[] brightness, Material material, CallbackInfo ci) {
        if (!hundimiento$bent) return;
        for (ChunkVertexEncoder.Vertex v : vertices) v.y += hundimiento$from + hundimiento$rise * ((hundimiento$alongX ? v.x : v.z) - hundimiento$base);
    }
}
