package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Droplets;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Junto a un barco, el agua que salpica y las burbujas son las nuestras. */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void hundimiento$droplets(ParticleOptions what, double x, double y, double z, double vx, double vy, double vz, CallbackInfoReturnable<Particle> cir) {
        if (Droplets.instead(what, x, y, z, vx, vy, vz)) cir.setReturnValue(null);
    }
}
