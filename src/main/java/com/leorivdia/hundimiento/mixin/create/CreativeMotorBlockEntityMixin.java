package com.leorivdia.hundimiento.mixin.create;

import com.leorivdia.hundimiento.ship.Power;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CreativeMotorBlockEntity.class, remap = false)
public abstract class CreativeMotorBlockEntityMixin {
    @Inject(method = "getGeneratedSpeed", at = @At("HEAD"), cancellable = true)
    private void hundimiento$drowned(CallbackInfoReturnable<Float> cir) {
        BlockEntity self = (BlockEntity) (Object) this;
        if (self.getLevel() != null && !self.getLevel().isClientSide && Power.stopped(self.getLevel(), self.getBlockPos())) cir.setReturnValue(0f);
    }
}
