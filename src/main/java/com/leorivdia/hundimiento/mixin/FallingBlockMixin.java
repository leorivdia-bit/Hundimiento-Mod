package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La arena que tapa un pecio descansa sobre su casco: no se cae atravesandolo, que ademas soltaba cientos de bloques y objetos a la vez. */
@Mixin(FallingBlock.class)
public abstract class FallingBlockMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hundimiento$restOnHull(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (ShipManager.holdsUp(level, pos)) ci.cancel();
    }

    /** Mientras el golpe recoloca el casco entero, la arena y los yunques de la bodega van con el: no hay que soltarlos a mitad de camino, y cada uno que cae se compara con todo el barco. */
    @Inject(method = "onPlace", at = @At("HEAD"), cancellable = true)
    private void hundimiento$wait(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState old, boolean moving, CallbackInfo ci) {
        // Y la del fondo la mueve el mod columna a columna: descansa sobre lo que tiene debajo, o sobre el casco. Cada bloque que echaba a caer se comparaba con todo el barco.
        if (com.leorivdia.hundimiento.ship.Splitting.bulking() || com.leorivdia.hundimiento.ship.SeaFloor.isWriting()) ci.cancel();
    }
}
