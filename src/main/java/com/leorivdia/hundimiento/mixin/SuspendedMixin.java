package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ShipWater;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SuspendedParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Las motas que flotan en el mar no salen en un camarote seco: para el juego, el aire de dentro del barco sigue siendo mar. */
@Mixin(SuspendedParticle.UnderwaterProvider.class)
public abstract class SuspendedMixin {
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/SimpleParticleType;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;", at = @At("HEAD"), cancellable = true, require = 0)
    private void hundimiento$dryRooms(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
        if (ShipWater.isDry(level, new Vec3(x, y, z))) cir.setReturnValue(null);
    }
}
