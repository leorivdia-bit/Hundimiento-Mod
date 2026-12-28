package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.HiddenWater;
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
}
