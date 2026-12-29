package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Bends;
import com.leorivdia.hundimiento.client.Strains;
import com.leorivdia.hundimiento.client.Warp;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Las camas y los cofres de un casco doblado siguen la curva como los demas bloques. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("HEAD"))
    private void hundimiento$bend(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        pose.pushPose();
        if (!entity.hasLevel() || !Bends.any() && !Strains.any()) return;
        Warp warp = Warp.get();
        if (!warp.start(entity.getLevel(), entity.getBlockState(), entity.getBlockPos())) return;
        float[] move = warp.at(0.5f, 0.5f, 0.5f);
        pose.translate(move[0], move[1], move[2]);
    }

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("RETURN"))
    private void hundimiento$unbend(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        pose.popPose();
    }
}
