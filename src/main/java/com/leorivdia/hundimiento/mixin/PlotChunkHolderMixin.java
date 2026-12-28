package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlotChunkHolder.class, remap = false)
public abstract class PlotChunkHolderMixin implements Splitting.Shrinkable {
    @Shadow
    protected abstract void buildBoundingBox();

    @Inject(method = "handleBlockChange", at = @At("HEAD"), cancellable = true)
    private void hundimiento$measureLater(int x, int y, int z, BlockState oldState, BlockState newState, CallbackInfo ci) {
        if (!oldState.isAir() && newState.isAir() && Splitting.postpone(this)) ci.cancel();
    }

    @Override
    public void hundimiento$measure() {
        buildBoundingBox();
    }
}
