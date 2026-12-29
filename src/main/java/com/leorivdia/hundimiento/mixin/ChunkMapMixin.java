package com.leorivdia.hundimiento.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.BooleanSupplier;

/**
 * Al cerrar el mundo, Minecraft repasa sin limite de tiempo los trozos de terreno que quedan por descargar. Si uno todavia esta a medias, por
 * ejemplo esperando a que se calcule su luz tras un naufragio, se apunta otra vez a la misma cola y el juego da vueltas para siempre en
 * "Guardando el mundo", sin dejar que ese trozo termine nunca. Con un tope por vuelta, entre una y otra se atiende lo pendiente y se cierra bien.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow
    @Final
    private ServerLevel level;

    @ModifyVariable(method = "processUnloads", at = @At("HEAD"), argsOnly = true)
    private BooleanSupplier hundimiento$letItFinish(BooleanSupplier more) {
        if (level.getServer().isRunning()) return more;
        int[] left = {20_000};
        return () -> left[0]-- > 0 && more.getAsBoolean();
    }
}
