package com.leorivdia.hundimiento.mixin.aeronautics;

import com.leorivdia.hundimiento.ship.Screws;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** Las helices grandes, hechas con velas sobre un cojinete, tambien. */
@Pseudo
@Mixin(targets = "dev.eriksonn.aeronautics.content.blocks.propeller.bearing.propeller_bearing.PropellerBearingBlockEntity", remap = false)
public abstract class PropellerBearingBlockEntityMixin implements BlockEntityPropeller {
    @Shadow
    public float totalSailPower;

    @Override
    public double getCurrentAirPressure() {
        return Screws.pressure(getLevel(), getBlockPos(), getBlockDirection(), 0.6 * Math.sqrt(Math.max(1, totalSailPower)));
    }
}
