package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ShipWater;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dentro de una sala seca no se nada ni se ve el mundo como bajo el agua; por debajo del agua embarcada, si. */
@Mixin(value = WaterOcclusionContainer.class, remap = false)
public abstract class WaterOcclusionContainerMixin {
    @Shadow
    @Final
    private Level level;

    @Inject(method = "isOccluded", at = @At("RETURN"), cancellable = true)
    private void hundimiento$drySpaces(Vec3 location, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && ShipWater.isDry(level, location)) cir.setReturnValue(true);
    }
}
