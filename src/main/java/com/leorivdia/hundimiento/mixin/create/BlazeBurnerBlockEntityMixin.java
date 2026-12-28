package com.leorivdia.hundimiento.mixin.create;

import com.leorivdia.hundimiento.ship.Power;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlazeBurnerBlockEntity.class, remap = false)
public abstract class BlazeBurnerBlockEntityMixin {
    /** Bajo el agua el blaze apenas humea, por mucho carbon que tenga. */
    @Inject(method = "getHeatLevel", at = @At("HEAD"), cancellable = true)
    private void hundimiento$drowned(CallbackInfoReturnable<HeatLevel> cir) {
        BlockEntity self = (BlockEntity) (Object) this;
        if (self.getLevel() != null && !self.getLevel().isClientSide && Power.stopped(self.getLevel(), self.getBlockPos())) cir.setReturnValue(HeatLevel.SMOULDERING);
    }
}
