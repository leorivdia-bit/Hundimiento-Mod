package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Screws;
import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerSubLevel.class, remap = false)
public abstract class ServerSubLevelMixin {
    /** Mientras un barco enorme se separa en dos se mueve como una sola pieza: volver a pesarlo en cada paso solo da tirones. */
    @Inject(method = "updateMergedMassData", at = @At("HEAD"), cancellable = true)
    private void hundimiento$waitToWeigh(float partialPhysicsTick, CallbackInfo ci) {
        if (Splitting.unweighed((ServerSubLevel) (Object) this)) ci.cancel();
    }

    /** Un timon o una aleta sumergidos hacen mas fuerza que en el aire. */
    @WrapOperation(method = "prePhysicsTick", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/block/BlockSubLevelLiftProvider;sable$contributeLiftAndDrag(Ldev/ryanhcode/sable/api/block/BlockSubLevelLiftProvider$LiftProviderContext;Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Ldev/ryanhcode/sable/companion/math/Pose3d;DLorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;Lorg/joml/Vector3d;Ldev/ryanhcode/sable/api/block/BlockSubLevelLiftProvider$LiftProviderGroup;)V"))
    private void hundimiento$rudder(BlockSubLevelLiftProvider fin, BlockSubLevelLiftProvider.LiftProviderContext context, ServerSubLevel body, Pose3d pose, double step, Vector3dc linear, Vector3dc angular,
                                    Vector3d push, Vector3d turn, BlockSubLevelLiftProvider.LiftProviderGroup group, Operation<Void> original) {
        double more = Screws.fin(body, pose, context.pos(), fin.sable$getLiftScalar()) - 1;
        if (more <= 0) {
            original.call(fin, context, body, pose, step, linear, angular, push, turn, group);
            return;
        }
        Vector3d before = new Vector3d(push), spin = new Vector3d(turn);
        original.call(fin, context, body, pose, step, linear, angular, push, turn, group);
        push.fma(more, new Vector3d(push).sub(before));
        turn.fma(more, new Vector3d(turn).sub(spin));
    }
}
