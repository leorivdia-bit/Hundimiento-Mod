package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Warp;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;

/** Las grietas de un bloque a medio picar van pegadas a la chapa deformada. */
@Mixin(BlockRenderDispatcher.class)
public abstract class BlockRenderDispatcherMixin {
    @WrapMethod(method = "renderBreakingTexture(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/neoforged/neoforge/client/model/data/ModelData;)V")
    private void hundimiento$bend(BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack pose, VertexConsumer out, ModelData data, Operation<Void> original) {
        Warp warp = Warp.get();
        if (!warp.start(level, state, pos)) {
            original.call(state, pos, level, pose, out, data);
            return;
        }
        warp.begin(null);
        try {
            original.call(state, pos, level, pose, out, data);
        } finally {
            warp.stop();
        }
    }
}
