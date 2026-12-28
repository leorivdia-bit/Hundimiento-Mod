package com.leorivdia.hundimiento.mixin.create;

import com.leorivdia.hundimiento.ship.Power;
import com.simibubi.create.api.boiler.BoilerHeater;
import com.simibubi.create.content.fluids.tank.BoilerHeaters;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BoilerHeaters.class, remap = false)
public abstract class BoilerHeatersMixin {
    /** Un quemador bajo el agua no calienta la caldera, y sin calor no hay vapor para las maquinas. */
    @Inject(method = "blazeBurner", at = @At("HEAD"), cancellable = true)
    private static void hundimiento$drowned(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Integer> cir) {
        if (Power.stopped(level, pos)) cir.setReturnValue(BoilerHeater.NO_HEAT);
    }
}
