package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Warp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Las grietas de un bloque a medio picar van pegadas a la chapa deformada. */
@Mixin(BlockRenderDispatcher.class)
public abstract class BlockRenderDispatcherMixin {
    @ModifyVariable(method = "renderBreakingTexture(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/neoforged/neoforge/client/model/data/ModelData;)V", at = @At("HEAD"), argsOnly = true, require = 0)
    private VertexConsumer hundimiento$bend(VertexConsumer out, BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack pose, VertexConsumer same, ModelData data) {
        Warp warp = Warp.get();
        return warp.start(level, pos) ? warp.wrap(out) : out;
    }
}
