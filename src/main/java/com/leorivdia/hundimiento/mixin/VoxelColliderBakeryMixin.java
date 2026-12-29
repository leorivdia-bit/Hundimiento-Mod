package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.HiddenWater;
import com.leorivdia.hundimiento.ship.SoftGround;
import com.leorivdia.hundimiento.wreck.Toughness;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Para el motor de fisicas el agua no existe cuando la flotacion la calcula este mod. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery", remap = false)
public abstract class VoxelColliderBakeryMixin {
    @Inject(method = "getPhysicsDataForBlock", at = @At("HEAD"), cancellable = true)
    private void hundimiento$hideWater(BlockState state, CallbackInfoReturnable<Object> cir) {
        if (HiddenWater.check(state)) cir.setReturnValue(null);
    }

    /** La tierra pregunta en cada contacto si lo que la toca es un casco hundido. */
    @ModifyExpressionValue(method = "buildPhysicsDataForBlock", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/api/block/BlockWithSubLevelCollisionCallback;sable$getCallback(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/api/physics/callback/BlockSubLevelCollisionCallback;"))
    private BlockSubLevelCollisionCallback hundimiento$softGround(BlockSubLevelCollisionCallback own, @Local(argsOnly = true) BlockState state) {
        return own == null && Toughness.isSoil(state) ? SoftGround.INSTANCE : own;
    }
}
