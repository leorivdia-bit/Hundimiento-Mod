package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Con cada bloque que cambia, Sable avisa al motor de fisicas de el y de sus seis vecinos. Cuando cambian cien mil de golpe se avisa una sola vez de cada uno, al final. */
@Mixin(value = SubLevelPhysicsSystem.class, remap = false)
public abstract class SubLevelPhysicsSystemMixin {
    @org.spongepowered.asm.mixin.Shadow
    public abstract net.minecraft.server.level.ServerLevel getLevel();

    /** Con F3 y L, lo que tarda el motor de fisicas sale con su nombre y no mezclado con lo demas. */
    @WrapOperation(method = "tickPipelinePhysics", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/PhysicsPipeline;physicsTick(D)V"))
    private void hundimiento$measure(PhysicsPipeline pipeline, double step, Operation<Void> original) {
        var profiler = getLevel().getProfiler();
        profiler.push("sable_fisica");
        long from = System.nanoTime();
        try {
            original.call(pipeline, step);
        } finally {
            com.leorivdia.hundimiento.ship.Meter.physics(System.nanoTime() - from);
            profiler.pop();
        }
    }

    @WrapOperation(method = "handleBlockChange", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/PhysicsPipeline;handleBlockChange(Lnet/minecraft/core/SectionPos;Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void hundimiento$tellLater(PhysicsPipeline pipeline, SectionPos section, LevelChunkSection chunk, int x, int y, int z, BlockState before, BlockState after, Operation<Void> original) {
        if (!Splitting.tellLater((section.x() << 4) + x, (section.y() << 4) + y, (section.z() << 4) + z)) original.call(pipeline, section, chunk, x, y, z, before, after);
    }

    @Inject(method = "wakeUpObjectsAt", at = @At("HEAD"), cancellable = true)
    private void hundimiento$wakeLater(int x, int y, int z, CallbackInfo ci) {
        if (Splitting.telling()) ci.cancel();
    }
}
