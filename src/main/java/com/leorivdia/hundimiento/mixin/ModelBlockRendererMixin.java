package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Warp;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** Cada cara de un casco deformado se dibuja con la forma de la chapa y, si es de un pecio, con sus manchas. Vale con Sodium y sin el: Sable prepara los barcos siempre por aqui. */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererMixin {
    @WrapMethod(method = "putQuadData")
    private void hundimiento$bend(BlockAndTintGetter level, BlockState state, BlockPos pos, VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, float b0, float b1, float b2, float b3, int l0, int l1, int l2, int l3, int overlay, Operation<Void> original) {
        Warp warp = Warp.get();
        if (!warp.active()) {
            original.call(level, state, pos, out, pose, quad, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
            return;
        }
        BakedQuad bent = warp.bend(quad);
        float k = warp.glow;
        b0 = Math.min(1, b0 * k);
        b1 = Math.min(1, b1 * k);
        b2 = Math.min(1, b2 * k);
        b3 = Math.min(1, b3 * k);
        original.call(level, state, pos, out, pose, bent, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        if (!warp.aged()) return;
        BakedQuad veil = warp.veiled(), run = warp.drained();
        BakedQuad[] drips = warp.drips(quad);
        if (veil == null && run == null && drips == null) return;
        VertexConsumer over = warp.over();
        if (over == null) return;
        if (veil != null) original.call(level, state, pos, over, pose, veil, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        if (run != null) original.call(level, state, pos, over, pose, run, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        if (drips != null) for (BakedQuad q : drips) original.call(level, state, pos, over, pose, q, 0.8f, 0.8f, 0.8f, 0.8f, l0, l1, l2, l3, overlay);
    }
}
