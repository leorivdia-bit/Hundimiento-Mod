package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ShipWater;
import net.minecraft.client.Camera;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vista submarina bajo el agua embarcada, y vista normal en una sala seca aunque este por debajo del nivel del mar. */
@Mixin(value = Camera.class, priority = 1500)
public abstract class CameraMixin {
    @Shadow
    private BlockGetter level;
    @Shadow
    private Vec3 position;

    @Inject(method = "getFluidInCamera", at = @At("RETURN"), cancellable = true)
    private void hundimiento$dryRoom(CallbackInfoReturnable<FogType> cir) {
        if (!(level instanceof Level world) || position == null) return;
        FogType seen = cir.getReturnValue();
        if (seen == FogType.WATER && ShipWater.isDry(world, position)) cir.setReturnValue(FogType.NONE);
        else if (seen == FogType.NONE && ShipWater.isWet(world, position)) cir.setReturnValue(FogType.WATER);
    }
}
