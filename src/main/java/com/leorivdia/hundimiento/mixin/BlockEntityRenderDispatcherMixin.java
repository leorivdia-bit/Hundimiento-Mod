package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Bends;
import com.leorivdia.hundimiento.client.Hidden;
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

/** Las camas y los cofres de un casco doblado siguen la curva como los demas bloques, y los que tapa una pared no se dibujan. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @org.spongepowered.asm.mixin.Unique
    private static final float[] HUNDIMIENTO$MOVE = new float[3];

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("HEAD"), cancellable = true)
    private void hundimiento$bend(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (entity.hasLevel() && Hidden.hides(entity)) {
            ci.cancel();
            return;
        }
        pose.pushPose();
        if (!entity.hasLevel() || !Bends.any() && !Strains.any()) return;
        if (Warp.middle(entity.getBlockPos(), HUNDIMIENTO$MOVE)) pose.translate(HUNDIMIENTO$MOVE[0], HUNDIMIENTO$MOVE[1], HUNDIMIENTO$MOVE[2]);
    }

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("RETURN"))
    private void hundimiento$unbend(BlockEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        pose.popPose();
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("HEAD"), argsOnly = true)
    private MultiBufferSource hundimiento$age(MultiBufferSource buffers, BlockEntity entity) {
        if (!entity.hasLevel()) return buffers;
        int tint = com.leorivdia.hundimiento.client.Patina.worn(entity.getBlockState(), entity.getBlockPos());
        return tint < 0 ? buffers : new com.leorivdia.hundimiento.client.WornBuffers(buffers, tint);
    }
}
