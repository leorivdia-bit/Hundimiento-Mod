package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.HiddenWater;
import com.leorivdia.hundimiento.ship.Impacts;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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

    /**
     * A un pecio parado en la arena se le da como caja un trozo vacio muy por encima de el: el motor de fisicas deja de comparar sus bloques con los del
     * fondo. Son los mismos dieciseis bloques de una seccion entera, como los guarda el, para que no descoloque ninguno.
     */
    @WrapOperation(method = "onStatsChanged", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;setLocalBounds(JIIIIIII)V"))
    private void hundimiento$thinWreck(long scene, int id, int x0, int y0, int z0, int x1, int y1, int z1, Operation<Void> original, @Local(argsOnly = true) ServerSubLevel body) {
        Ship ship = ShipManager.get(level, body);
        int[] box = ship == null ? null : ship.touchable();
        if (box == null || box.length > 0) {
            if (box == null) original.call(scene, id, x0, y0, z0, x1, y1, z1);
            else original.call(scene, id, box[0], box[1], box[2], box[3], box[4], box[5]);
            return;
        }
        int x = x0 & ~15, y = (y1 & ~15) + 64, z = z0 & ~15;
        original.call(scene, id, x, y, z, x + 15, y + 15, z + 15);
    }

    /** Se llama justo despues de consultar el bloque; si era agua oculta, la celda queda vacia. */
    @Inject(method = "packBlockState", at = @At("HEAD"), cancellable = true)
    private static void hundimiento$emptyWater(VoxelNeighborhoodState state, int colliderId, CallbackInfoReturnable<Integer> cir) {
        if (colliderId == 0 && HiddenWater.consume()) cir.setReturnValue(0);
    }

    /**
     * Un trozo de mundo que es solo agua queda igual de vacio que uno de aire, pero Sable lo mira bloque a bloque, con sus vecinos. Un barco enorme que se hunde entra en cientos de
     * ellos a la vez cada dieciseis metros, y el juego se paraba dos decimas cada segundo de caida.
     */
    @WrapOperation(method = "handleChunkSectionAddition", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"))
    private boolean hundimiento$onlyWater(net.minecraft.world.level.chunk.LevelChunkSection section, Operation<Boolean> original) {
        return original.call(section) || HiddenWater.only(section);
    }

    @Inject(method = "handleChunkSectionAddition", at = @At("HEAD"))
    private void hundimiento$another(CallbackInfo ci) {
        com.leorivdia.hundimiento.ship.Neighborhood.reset();
    }

    @WrapOperation(method = "handleChunkSectionAddition", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/physics/chunk/VoxelNeighborhoodState;getState(Ldev/ryanhcode/sable/util/LevelAccelerator;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk;)Ldev/ryanhcode/sable/physics/chunk/VoxelNeighborhoodState;"))
    private VoxelNeighborhoodState hundimiento$fromMemory(dev.ryanhcode.sable.util.LevelAccelerator level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.chunk.LevelChunk chunk, Operation<VoxelNeighborhoodState> original) {
        return com.leorivdia.hundimiento.ship.Neighborhood.state(level, pos, chunk);
    }
}
