package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.client.Lights;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineMixin {
    /** Las lamparas de un barco sin corriente dejan de alumbrar, aunque el bloque siga siendo el mismo. */
    @ModifyReturnValue(method = "getEmission", at = @At("RETURN"))
    private int hundimiento$noPower(int light, long pos, BlockState state) {
        return light > 0 && Lights.isOut(pos) ? 0 : light;
    }
}
