package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.plate.Sheer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quien anda por un barco pisa la cubierta donde se ve, con su arrufo, y no los escalones de bloque que hay debajo. */
@Mixin(targets = "dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision", remap = false)
public abstract class SubLevelEntityCollisionMixin {
    @Inject(method = "collide", at = @At("HEAD"))
    private static void hundimiento$enter(Entity entity, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, @org.spongepowered.asm.mixin.injection.Coerce Object sink, CallbackInfoReturnable<?> back) {
        Sheer.enter(entity.level());
    }

    @Inject(method = "collide", at = @At("RETURN"))
    private static void hundimiento$leave(Entity entity, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, @org.spongepowered.asm.mixin.injection.Coerce Object sink, CallbackInfoReturnable<?> back) {
        Sheer.leave();
    }

    @WrapOperation(method = {"getSubLevelEntityCollisionShape", "sweep", "shouldStopStepUp"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private static VoxelShape hundimiento$onDeck(BlockState state, BlockGetter level, BlockPos pos, Operation<VoxelShape> original) {
        return Sheer.shift(original.call(state, level, pos), pos);
    }
}
