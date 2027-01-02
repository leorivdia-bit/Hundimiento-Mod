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

/**
 * Cada cara de un casco castigado se dibuja con la forma de la chapa, con las marcas de los golpes y, si es de un pecio, con sus manchas. Vale con Sodium y sin
 * el: Sable prepara los barcos siempre por aqui.
 */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererMixin {
    @WrapMethod(method = "putQuadData")
    private void hundimiento$bend(BlockAndTintGetter level, BlockState state, BlockPos pos, VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, float b0, float b1, float b2, float b3, int l0, int l1, int l2, int l3, int overlay, Operation<Void> original) {
        // El arrufo se le da al final a cada pedazo: lo que decide que caras se ven y como se trocean cuenta con el bloque en su sitio.
        Warp warp = Warp.get();
        if (!warp.active()) {
            original.call(level, state, pos, out, pose, com.leorivdia.hundimiento.client.Loft.raise(state, pos, quad), b0, b1, b2, b3, l0, l1, l2, l3, overlay);
            return;
        }
        if (warp.skip(quad)) return;
        if (warp.buried(level, quad)) {
            b0 = Math.max(b0, 0.72f);
            b1 = Math.max(b1, 0.72f);
            b2 = Math.max(b2, 0.72f);
            b3 = Math.max(b3, 0.72f);
            l0 = l1 = l2 = l3 = warp.light(level, quad, l0);
        }
        // Las lenguas de un canto roto salen de la cara a la que siguen.
        java.util.List<BakedQuad> fringe = warp.fringe(quad);
        if (fringe != null) {
            for (int i = 0; i < fringe.size(); i++) {
                float k = warp.fringeGlow(i);
                original.call(level, state, pos, out, pose, com.leorivdia.hundimiento.client.Loft.raise(state, pos, fringe.get(i)), Math.min(1, b0 * k), Math.min(1, b1 * k), Math.min(1, b2 * k), Math.min(1, b3 * k), l0, l1, l2, l3, overlay);
            }
            VertexConsumer over = warp.over();
            if (over != null) for (BakedQuad q : warp.fringeOver()) original.call(level, state, pos, over, pose, com.leorivdia.hundimiento.client.Loft.raise(state, pos, q), b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        }
        if (!warp.carved()) {
            hundimiento$put(warp, level, state, pos, out, pose, com.leorivdia.hundimiento.client.Loft.raise(state, pos, quad), b0, b1, b2, b3, l0, l1, l2, l3, overlay, original);
            return;
        }
        BakedQuad[] pieces = warp.cut(quad);
        for (int i = 0; i < pieces.length; i++) {
            warp.depth(warp.depthOf(i));
            // A cada trozo, la parte que le toca de la sombra de la cara entera.
            float[] s = warp.share(quad, pieces[i]);
            hundimiento$put(warp, level, state, pos, out, pose, com.leorivdia.hundimiento.client.Loft.raise(state, pos, pieces[i]), hundimiento$mix(s, 0, b0, b1, b2, b3), hundimiento$mix(s, 4, b0, b1, b2, b3), hundimiento$mix(s, 8, b0, b1, b2, b3), hundimiento$mix(s, 12, b0, b1, b2, b3),
                    hundimiento$light(s, 0, l0, l1, l2, l3), hundimiento$light(s, 4, l0, l1, l2, l3), hundimiento$light(s, 8, l0, l1, l2, l3), hundimiento$light(s, 12, l0, l1, l2, l3), overlay, original);
        }
        warp.depth(0);
    }

    private static float hundimiento$mix(float[] s, int at, float a, float b, float c, float d) {
        return s[at] * a + s[at + 1] * b + s[at + 2] * c + s[at + 3] * d;
    }

    private static int hundimiento$light(float[] s, int at, int a, int b, int c, int d) {
        if (a == b && b == c && c == d) return a;
        return Math.round(hundimiento$mix(s, at, a >>> 16, b >>> 16, c >>> 16, d >>> 16)) << 16 | Math.round(hundimiento$mix(s, at, a & 0xFFFF, b & 0xFFFF, c & 0xFFFF, d & 0xFFFF));
    }

    private static void hundimiento$put(Warp warp, BlockAndTintGetter level, BlockState state, BlockPos pos, VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, float b0, float b1, float b2, float b3, int l0, int l1, int l2, int l3, int overlay, Operation<Void> original) {
        BakedQuad bent = warp.bend(quad);
        float k = warp.glow;
        b0 = Math.min(1, b0 * k);
        b1 = Math.min(1, b1 * k);
        b2 = Math.min(1, b2 * k);
        b3 = Math.min(1, b3 * k);
        original.call(level, state, pos, out, pose, bent, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        BakedQuad veil = warp.veiled(), run = warp.drained();
        BakedQuad[] drips = warp.aged() ? warp.drips(quad) : null;
        if (veil == null && run == null && drips == null && warp.extras().isEmpty()) return;
        VertexConsumer over = warp.over();
        if (over == null) return;
        if (veil != null) original.call(level, state, pos, over, pose, veil, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        if (run != null) original.call(level, state, pos, over, pose, run, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        for (BakedQuad q : warp.extras()) original.call(level, state, pos, over, pose, q, b0, b1, b2, b3, l0, l1, l2, l3, overlay);
        if (drips != null) for (BakedQuad q : drips) original.call(level, state, pos, over, pose, q, 0.8f, 0.8f, 0.8f, 0.8f, l0, l1, l2, l3, overlay);
    }
}
