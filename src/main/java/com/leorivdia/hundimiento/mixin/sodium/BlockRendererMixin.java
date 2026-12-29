package com.leorivdia.hundimiento.mixin.sodium;

import com.leorivdia.hundimiento.client.Warp;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Los bloques de un casco deformado se dibujan con la forma de la chapa, tambien con Sodium. */
@Mixin(value = BlockRenderer.class, remap = false)
public abstract class BlockRendererMixin {
    @Shadow
    @Final
    private ChunkVertexEncoder.Vertex[] vertices;
    @Shadow
    @Final
    private Vector3f posOffset;

    @Unique
    private Warp hundimiento$warp;
    @Unique
    private final float[] hundimiento$before = new float[12], hundimiento$after = new float[12];

    @Unique
    private BlockAndTintGetter hundimiento$level;

    @Inject(method = "prepare", at = @At("HEAD"), require = 0)
    private void hundimiento$prepare(@Coerce Object buffers, @Coerce BlockAndTintGetter level, @Coerce Object collector, CallbackInfo ci) {
        hundimiento$level = level;
    }

    @Inject(method = "release", at = @At("HEAD"), require = 0)
    private void hundimiento$release(CallbackInfo ci) {
        hundimiento$level = null;
    }

    @Inject(method = "renderModel", at = @At("HEAD"), require = 0)
    private void hundimiento$find(BakedModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
        Warp warp = Warp.get();
        hundimiento$warp = hundimiento$level != null && warp.start(hundimiento$level, pos) ? warp : null;
    }

    /** Lo que se ha separado de su vecino ensena los cantos. */
    @ModifyArg(method = "renderModel", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;prepareCulling(Z)V"), require = 0)
    private boolean hundimiento$edges(boolean cull) {
        return cull && (hundimiento$warp == null || !hundimiento$warp.loose());
    }

    @Inject(method = "bufferQuad", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material;bits()I"), require = 0)
    private void hundimiento$bend(MutableQuadViewImpl quad, float[] brightness, Material material, CallbackInfo ci) {
        Warp warp = hundimiento$warp;
        if (warp == null) return;
        float[] a = hundimiento$before, b = hundimiento$after;
        for (int i = 0; i < 4; i++) {
            ChunkVertexEncoder.Vertex v = vertices[i];
            float[] move = warp.at(v.x - posOffset.x, v.y - posOffset.y, v.z - posOffset.z);
            a[3 * i] = v.x;
            a[3 * i + 1] = v.y;
            a[3 * i + 2] = v.z;
            b[3 * i] = v.x += move[0];
            b[3 * i + 1] = v.y += move[1];
            b[3 * i + 2] = v.z += move[2];
        }
        float light = Warp.light(a, b);
        for (ChunkVertexEncoder.Vertex v : vertices) v.ao = Math.min(1, v.ao * light);
    }

    /** Una cara inclinada ya no mira a uno de los seis lados: si se guardara con ellas, desapareceria al mirarla de refilon. */
    @ModifyExpressionValue(method = "bufferQuad", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/frapi/mesh/MutableQuadViewImpl;normalFace()Lnet/caffeinemc/mods/sodium/client/model/quad/properties/ModelQuadFacing;"), require = 0)
    private ModelQuadFacing hundimiento$tilted(ModelQuadFacing face) {
        return hundimiento$warp == null ? face : ModelQuadFacing.UNASSIGNED;
    }
}
