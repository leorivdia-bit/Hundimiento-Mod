package com.leorivdia.hundimiento.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Al cerrar el mundo, Minecraft repasa sin limite de tiempo los trozos de terreno que quedan por descargar. Si uno ha vuelto a hacer falta mientras
 * se descargaba y todavia esta a medias, por ejemplo esperando a que se calcule su luz tras un naufragio, se apunta otra vez a la misma
 * cola y el juego da vueltas para siempre en "Guardando el mundo", sin dejar que ese trozo termine nunca. Aqui cada vuelta tiene un tope, y
 * despues se atiende el terreno pendiente, que es lo que lo desatasca.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    /** Solo para comprobar en las pruebas que sin esto se queda colgado. */
    @Unique
    private static final boolean hundimiento$OFF = System.getProperty("hundimiento.sinArreglo") != null;

    @Shadow
    @Final
    private ServerLevel level;

    @ModifyVariable(method = "processUnloads", at = @At("HEAD"), argsOnly = true)
    private BooleanSupplier hundimiento$oneRound(BooleanSupplier more) {
        if (hundimiento$OFF || level.getServer().isRunning()) return more;
        int[] left = {1500};
        return () -> left[0]-- > 0 && more.getAsBoolean();
    }

    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("TAIL"))
    private void hundimiento$finishTerrain(BooleanSupplier more, CallbackInfo ci) {
        if (hundimiento$OFF || level.getServer().isRunning()) return;
        long end = System.nanoTime() + 4_000_000;
        while (System.nanoTime() < end && level.getChunkSource().pollTask()) Thread.onSpinWait();
    }
}
