package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Warp;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** Los bloques de un casco deformado se dibujan con la forma de la chapa, y no a escalones. */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
    @Shadow
    protected abstract BufferBuilder getOrBeginLayer(Map<RenderType, BufferBuilder> layers, SectionBufferBuilderPack pack, RenderType type);

    @WrapOperation(method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderChunkRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;Ljava/util/List;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/BlockRenderDispatcher;renderBatched(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/BlockAndTintGetter;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;Lnet/neoforged/neoforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V"))
    private void hundimiento$bend(BlockRenderDispatcher renderer, BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack pose, VertexConsumer out, boolean cull, RandomSource random, ModelData data, RenderType type, Operation<Void> original,
                                   @Local(argsOnly = true) SectionBufferBuilderPack pack, @Local Map<RenderType, BufferBuilder> layers) {
        com.leorivdia.hundimiento.client.Sheath.Face[] sheet = com.leorivdia.hundimiento.client.Sheath.at(pos);
        if (sheet != null) {
            com.leorivdia.hundimiento.client.Sheath.draw(sheet, level, pos, pose.last(), out);
            return;
        }
        Warp warp = Warp.get();
        if (!warp.start(level, state, pos)) {
            original.call(renderer, state, pos, level, pose, out, cull, random, data, type);
            return;
        }
        warp.begin(() -> getOrBeginLayer(layers, pack, RenderType.cutoutMipped()));
        try {
            original.call(renderer, state, pos, level, pose, out, cull && !warp.loose(), random, data, type);
        } finally {
            warp.stop();
        }
    }
}
