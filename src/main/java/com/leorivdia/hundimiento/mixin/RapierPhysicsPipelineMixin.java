package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.HiddenWater;
import com.leorivdia.hundimiento.ship.Impacts;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class RapierPhysicsPipelineMixin {
    @Shadow
    @Final
    private ServerLevel level;
    @Shadow
    @Final
    private Int2ObjectMap<ServerSubLevel> activeSubLevels;

    /** Sable solo usa los contactos para sus particulas; de paso los miramos nosotros. */
    @ModifyExpressionValue(method = "processCollisionEffects", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;clearCollisions(J)[D"))
    private double[] hundimiento$readCollisions(double[] collisions) {
        Impacts.read(level, collisions, activeSubLevels::get);
        return collisions;
    }

    /** Se llama justo despues de consultar el bloque; si era agua oculta, la celda queda vacia. */
    @Inject(method = "packBlockState", at = @At("HEAD"), cancellable = true)
    private static void hundimiento$emptyWater(VoxelNeighborhoodState state, int colliderId, CallbackInfoReturnable<Integer> cir) {
        if (colliderId == 0 && HiddenWater.consume()) cir.setReturnValue(0);
    }
}
