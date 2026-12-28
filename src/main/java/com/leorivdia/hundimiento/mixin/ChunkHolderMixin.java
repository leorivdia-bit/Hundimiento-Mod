package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mientras un barco se separa, sus cambios se guardan y se cuentan a los jugadores todos juntos al final. */
@Mixin(ChunkHolder.class)
public abstract class ChunkHolderMixin {
    @Inject(method = "broadcastChanges", at = @At("HEAD"), cancellable = true)
    private void hundimiento$tellLater(LevelChunk chunk, CallbackInfo ci) {
        if ((Object) this instanceof PlotChunkHolder plot && Splitting.hides(plot)) ci.cancel();
    }
}
