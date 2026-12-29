package com.leorivdia.hundimiento.mixin.prueba;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;

/** Solo en las pruebas: apunta si el mod obliga a cargar terreno en mitad de un tick, que se nota como un tiron. */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Unique
    private static final Map<String, Integer> hundimiento$SEEN = new HashMap<>();

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerChunkCache;getChunkFutureMainThread(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Ljava/util/concurrent/CompletableFuture;"))
    private void hundimiento$forced(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        if (!load || ((ServerChunkCache) (Object) this).getChunkNow(x, z) != null) return;
        for (StackTraceElement line : Thread.currentThread().getStackTrace()) {
            if (!line.getClassName().startsWith("com.leorivdia.hundimiento.") || line.getClassName().contains(".prueba.") || line.getClassName().contains("Prueba")
                    || line.getMethodName().contains("$forced")) continue;
            String who = line.getClassName().replace("com.leorivdia.hundimiento.", "") + "." + line.getMethodName() + ":" + line.getLineNumber();
            if (hundimiento$SEEN.merge(who, 1, Integer::sum) <= 3) Hundimiento.LOG.warn("[prueba] carga forzada del trozo {} {} en {}", x, z, who);
            return;
        }
    }
}
