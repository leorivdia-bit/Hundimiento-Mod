package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Haze;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Con el mar transparente, bajo el agua se ve como con el poder de un conducto: el juego deja a oscuras todo lo que esta a mas de quince bloques de hondo. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @ModifyExpressionValue(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/core/Holder;)Z", ordinal = 1))
    private boolean hundimiento$see(boolean has) {
        return has || Haze.bright();
    }

    @ModifyExpressionValue(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getWaterVision()F"))
    private float hundimiento$sight(float vision) {
        return Haze.bright() ? Math.max(vision, 0.72f) : vision;
    }
}
