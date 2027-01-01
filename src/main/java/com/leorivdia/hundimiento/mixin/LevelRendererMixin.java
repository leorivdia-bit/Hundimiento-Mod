package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Lights;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow
    private ClientLevel level;

    /** Una lampara sin corriente tampoco se ve encendida. */
    @ModifyExpressionValue(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)I"), require = 0)
    private static int hundimiento$lampOff(int emission, BlockAndTintGetter level, BlockState state, BlockPos pos) {
        return emission > 0 && Lights.isOffAround(pos) ? 0 : emission;
    }

    /** El agua de dentro va justo antes que la del mundo: asi los cristales del barco se dibujan encima. Con shaders tiene que ser aqui y no antes. */
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "renderLevel", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void hundimiento$waterFirst(LevelRenderer self, net.minecraft.client.renderer.RenderType type, double x, double y, double z, org.joml.Matrix4f view, org.joml.Matrix4f projection,
                                        com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (type == net.minecraft.client.renderer.RenderType.translucent()) com.leorivdia.hundimiento.client.WaterRenderer.shaded();
        original.call(self, type, x, y, z, view, projection);
    }

    /** En un mar muy hondo las nubes del juego quedan a la altura del agua y se verian pasar por debajo del barco: desde dentro del mar no hay nubes. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void hundimiento$noCloudsInTheSea(CallbackInfo ci) {
        if (level == null || Float.isNaN(level.effects().getCloudHeight())) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (level.getFluidState(BlockPos.containing(eye.x, level.effects().getCloudHeight(), eye.z)).is(FluidTags.WATER)) ci.cancel();
    }

    @Shadow
    public abstract void setSectionDirty(int x, int y, int z);

    /** La superficie del fondo mira tres bloques a la redonda: al cambiar uno, el trozo de al lado tambien hay que volver a montarlo. */
    @Inject(method = "blockChanged", at = @At("HEAD"), require = 0)
    private void hundimiento$bedChanged(net.minecraft.world.level.BlockGetter level, BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        if (com.leorivdia.hundimiento.client.Loft.concerns(before) || com.leorivdia.hundimiento.client.Loft.concerns(after)) {
            // La chapa sigue una curva que mira cuatro bloques a la redonda.
            com.leorivdia.hundimiento.client.Loft.changed(pos, before, after);
            for (int x = pos.getX() - 5 >> 4; x <= pos.getX() + 5 >> 4; x++) for (int y = pos.getY() - 5 >> 4; y <= pos.getY() + 5 >> 4; y++) for (int z = pos.getZ() - 5 >> 4; z <= pos.getZ() + 5 >> 4; z++) setSectionDirty(x, y, z);
        }
        if (!com.leorivdia.hundimiento.client.BedModel.soil(before) && !com.leorivdia.hundimiento.client.BedModel.soil(after)) return;
        com.leorivdia.hundimiento.client.BedModel.changed();
        int y = pos.getY() >> 4;
        for (int x = pos.getX() - 4 >> 4; x <= pos.getX() + 4 >> 4; x++) for (int z = pos.getZ() - 4 >> 4; z <= pos.getZ() + 4 >> 4; z++) {
            setSectionDirty(x, y, z);
            if ((pos.getY() & 15) < 9) setSectionDirty(x, y - 1, z);
            if ((pos.getY() & 15) > 6) setSectionDirty(x, y + 1, z);
        }
    }

    /** El recuadro de lo que se senala: en las piezas nuestras, su propia silueta. */
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "renderHitOutline", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderShape(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/shapes/VoxelShape;DDDFFFF)V"))
    private void hundimiento$outline(com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer out, net.minecraft.world.phys.shapes.VoxelShape shape, double x, double y, double z, float r, float g,
                                     float b, float a, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) BlockPos pos,
                                     @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) BlockState state) {
        if (!com.leorivdia.hundimiento.client.Silhouette.draw(pose, out, state, pos, x, y, z, r, g, b, a)) original.call(pose, out, shape, x, y, z, r, g, b, a);
    }
}
