package com.leorivdia.hundimiento.mixin.create;

import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.simibubi.create.content.fluids.OpenEndedPipe;
import net.createmod.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bombas de Create a bordo: una tuberia abierta en una sala inundada la achica, una que da al exterior tira el agua por la
 * borda y una que vierte en una sala la llena, asi que sirve para hacer tanques de lastre.
 */
@Mixin(value = OpenEndedPipe.class, remap = false)
public abstract class OpenEndedPipeMixin {
    @Shadow
    private Level world;
    @Shadow
    private BlockPos outputPos;
    @Unique
    private BlockPos hundimiento$mouth;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void hundimiento$rememberMouth(BlockFace face, CallbackInfo ci) {
        hundimiento$mouth = outputPos;
    }

    @Inject(method = "removeFluidFromSpace", at = @At("HEAD"), cancellable = true)
    private void hundimiento$pumpOut(boolean simulate, CallbackInfoReturnable<FluidStack> cir) {
        if (!(world instanceof ServerLevel level) || hundimiento$mouth == null) return;
        Ship ship = ShipManager.at(level, hundimiento$mouth);
        if (ship == null || ship.roomAt(hundimiento$mouth) == 0) return;
        // En una sala seca bajo el nivel del mar tampoco hay nada que aspirar.
        cir.setReturnValue(ship.takeWater(hundimiento$mouth, 1, simulate) ? new FluidStack(Fluids.WATER, 1000) : FluidStack.EMPTY);
    }

    @Inject(method = "provideFluidToSpace", at = @At("HEAD"), cancellable = true)
    private void hundimiento$pumpIn(FluidStack fluid, boolean simulate, CallbackInfoReturnable<Boolean> cir) {
        if (!(world instanceof ServerLevel level) || hundimiento$mouth == null || !fluid.getFluid().is(FluidTags.WATER)) return;
        Ship ship = ShipManager.at(level, hundimiento$mouth);
        if (ship == null || !level.getBlockState(hundimiento$mouth).canBeReplaced()) return;
        cir.setReturnValue(ship.pourWater(hundimiento$mouth, 1, simulate));
    }
}
