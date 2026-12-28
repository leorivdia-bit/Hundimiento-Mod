package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Power;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class AbstractFurnaceBlockEntityMixin {
    @Shadow
    int litTime;

    /** El agua apaga el horno; lo que tenga dentro se queda como estaba. */
    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void hundimiento$drowned(Level level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace, CallbackInfo ci) {
        if (!Power.stopped(level, pos)) return;
        ((AbstractFurnaceBlockEntityMixin) (Object) furnace).litTime = 0;
        if (state.getValue(AbstractFurnaceBlock.LIT)) level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, false), Block.UPDATE_ALL);
        ci.cancel();
    }
}
