package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.physics.floating_block.FloatingBlockCluster;
import dev.ryanhcode.sable.physics.floating_block.FloatingBlockController;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create Aeronautics hace globos de lana, y frena cada bloque de lana como la tela de un globo en el aire. Un barco de lana llevaria dentro del agua un freno
 * veinte veces mayor que el del mar: se pararia en seco al apagar el motor. En el agua manda la resistencia del casco, que calcula este mod.
 */
@Mixin(value = FloatingBlockController.class, remap = false)
public abstract class FloatingBlockControllerMixin {
    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Inject(method = "applyFriction", at = @At("TAIL"), require = 0)
    private void hundimiento$noBalloon(CallbackInfo ci, @Local(argsOnly = true) FloatingBlockCluster cluster, @Local(argsOnly = true, ordinal = 0) Vector3d force, @Local(argsOnly = true, ordinal = 1) Vector3d torque) {
        if (cluster.getMaterial().liftStrength() != 0) return;
        Ship ship = ShipManager.get(subLevel.getLevel(), subLevel);
        double part = ship == null ? 1 : ship.sailcloth();
        if (part >= 1) return;
        force.mul(part);
        torque.mul(part);
    }
}
