package com.leorivdia.hundimiento.mixin.simulated;

import com.leorivdia.hundimiento.ship.Power;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** El motor portatil de Create Aeronautics se para bajo el agua sin gastar el combustible que le queda, y arranca otra vez en seco. */
@Pseudo
@Mixin(targets = "dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity", remap = false)
public abstract class PortableEngineBlockEntityMixin extends GeneratingKineticBlockEntity {
    @Shadow
    protected float generatedSpeed;

    private PortableEngineBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "tick()V", ordinal = 0, shift = At.Shift.AFTER), cancellable = true)
    private void hundimiento$drowned(CallbackInfo ci) {
        if (level == null || !Power.stopped(level, worldPosition)) return;
        if (!level.isClientSide) {
            BlockState state = getBlockState();
            boolean running = generatedSpeed != 0;
            generatedSpeed = 0;
            if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)) level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_CLIENTS);
            if (running) updateGeneratedRotation();
        }
        ci.cancel();
    }
}
