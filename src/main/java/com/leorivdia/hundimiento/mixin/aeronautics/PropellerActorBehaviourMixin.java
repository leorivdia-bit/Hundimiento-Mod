package com.leorivdia.hundimiento.mixin.aeronautics;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ship.Screws;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.world.level.Level;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Una helice sumergida suelta burbujas en vez de rachas de viento. */
@Pseudo
@Mixin(targets = "dev.eriksonn.aeronautics.content.blocks.propeller.behaviour.PropellerActorBehaviour", remap = false)
public abstract class PropellerActorBehaviourMixin {
    @Shadow
    public double radius;
    @Shadow
    private Vector3dc thrustDirection;

    @Shadow
    public abstract float getParticleSpeed();

    @Inject(method = "spawnParticles", at = @At("HEAD"), cancellable = true)
    private void hundimiento$bubbles(CallbackInfo ci) {
        BlockEntityBehaviour self = (BlockEntityBehaviour) (Object) this;
        Level level = self.getWorld();
        if (level == null || !level.isClientSide || thrustDirection == null || !Config.PARTICULAS.get()) return;
        if (Screws.wash(level, self.getPos(), thrustDirection, Math.max(0.8, radius), getParticleSpeed())) {
            com.leorivdia.hundimiento.client.Foam.churn(level, self.getPos(), thrustDirection, Math.max(0.8, radius), getParticleSpeed());
            ci.cancel();
        }
    }
}
