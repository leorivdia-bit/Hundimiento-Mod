package com.leorivdia.hundimiento.mixin.sodium;

import com.leorivdia.hundimiento.client.Lights;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.caffeinemc.mods.sodium.client.model.light.data.LightDataAccess;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LightDataAccess.class, remap = false)
public abstract class LightDataAccessMixin {
    /** Una lampara sin corriente tampoco se ve encendida. */
    @ModifyExpressionValue(method = "compute", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/services/PlatformBlockAccess;getLightEmission(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"), require = 0)
    private int hundimiento$lampOff(int emission, int x, int y, int z) {
        return emission > 0 && Lights.isOff(BlockPos.asLong(x, y, z)) ? 0 : emission;
    }
}
