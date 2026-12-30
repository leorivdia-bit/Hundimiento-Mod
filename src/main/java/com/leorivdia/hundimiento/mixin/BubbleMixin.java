package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ShipWater;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BubbleColumnUpParticle;
import net.minecraft.client.particle.BubbleParticle;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Una burbuja que llega a la superficie de una sala revienta ahi: para el juego, el aire de dentro del barco sigue siendo mar. */
@Mixin({BubbleParticle.class, BubbleColumnUpParticle.class})
public abstract class BubbleMixin extends TextureSheetParticle {
    protected BubbleMixin(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void hundimiento$surface(CallbackInfo ci) {
        if (isAlive() && ShipWater.isDry(level, new Vec3(x, y, z))) remove();
    }
}
