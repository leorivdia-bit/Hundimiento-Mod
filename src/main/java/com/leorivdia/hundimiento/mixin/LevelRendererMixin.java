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

    /** En un mar muy hondo las nubes del juego quedan a la altura del agua y se verian pasar por debajo del barco: desde dentro del mar no hay nubes. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void hundimiento$noCloudsInTheSea(CallbackInfo ci) {
        if (level == null || Float.isNaN(level.effects().getCloudHeight())) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (level.getFluidState(BlockPos.containing(eye.x, level.effects().getCloudHeight(), eye.z)).is(FluidTags.WATER)) ci.cancel();
    }
}
