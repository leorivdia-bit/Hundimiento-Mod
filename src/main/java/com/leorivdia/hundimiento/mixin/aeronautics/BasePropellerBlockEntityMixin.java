package com.leorivdia.hundimiento.mixin.aeronautics;

import com.leorivdia.hundimiento.ship.Screws;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Las helices pequenas empujan segun esten en el agua o en el aire. */
@Pseudo
@Mixin(targets = "dev.eriksonn.aeronautics.content.blocks.propeller.small.BasePropellerBlockEntity", remap = false)
public abstract class BasePropellerBlockEntityMixin implements BlockEntityPropeller {
    @Override
    public double getCurrentAirPressure() {
        return Screws.pressure(getLevel(), getBlockPos(), getBlockDirection(), 1);
    }
}
