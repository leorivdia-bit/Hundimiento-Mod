package com.leorivdia.hundimiento.ship;

import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import dev.ryanhcode.sable.util.LevelAccelerator;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Para el motor de fisicas cada bloque de terreno es interior, cara, arista o esquina segun sus seis vecinos. Sable los pregunta uno a uno al mundo, siete consultas por bloque y
 * cuatro mil bloques por trozo; al entrar un barco enorme en un terreno nuevo son cientos de trozos en el mismo tick. Aqui se lee el trozo una vez y los vecinos salen de memoria. La
 * respuesta es la misma. Solo desde el hilo del servidor.
 */
public final class Neighborhood {
    private static final byte EMPTY = 1, CORNER = 2, FULL = 3;
    private static final int SIDE = 18;
    private static final byte[] KIND = new byte[SIDE * SIDE * SIDE];
    private static final Reference2ByteOpenHashMap<BlockState> KNOWN = new Reference2ByteOpenHashMap<>();
    private static int x0, y0, z0;
    private static boolean ready;

    private Neighborhood() {
    }

    /** Empieza otro trozo. */
    public static void reset() {
        ready = false;
    }

    public static VoxelNeighborhoodState state(LevelAccelerator level, BlockPos pos, LevelChunk chunk) {
        if (chunk == null) return VoxelNeighborhoodState.getState(level, pos, null);
        if (!ready) read(level, pos, chunk);
        int i = at(pos.getX() - x0, pos.getY() - y0, pos.getZ() - z0);
        byte kind = KIND[i];
        if (kind != FULL) return kind == EMPTY ? VoxelNeighborhoodState.EMPTY : VoxelNeighborhoodState.CORNER;
        boolean all = true, corner = true;
        int both = 0;
        for (int step = 1; step <= SIDE * SIDE; step *= SIDE) {
            boolean n = KIND[i - step] == FULL, p = KIND[i + step] == FULL;
            if (!n || !p) all = false;
            else {
                corner = false;
                both++;
            }
        }
        return all ? VoxelNeighborhoodState.INTERIOR : both == 1 ? VoxelNeighborhoodState.EDGE : corner ? VoxelNeighborhoodState.CORNER : VoxelNeighborhoodState.FACE;
    }

    private static int at(int x, int y, int z) {
        return x + 1 + SIDE * (y + 1 + SIDE * (z + 1));
    }

    private static void read(LevelAccelerator level, BlockPos pos, LevelChunk chunk) {
        x0 = pos.getX() & ~15;
        y0 = pos.getY() & ~15;
        z0 = pos.getZ() & ~15;
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y0));
        for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) KIND[at(x, y, z)] = kind(level, pos, section.getBlockState(x, y, z));
        // De fuera, solo lo que de verdad toca a un bloque entero: preguntar por un trozo de barco que todavia no existe hace que el juego recuerde que ahi no hay nada, y despues no
        // deja poner bloques.
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int cx = x0 >> 4, cz = z0 >> 4;
        var chunks = chunk.getLevel().getChunkSource();
        // Un trozo de mundo que no esta cargado no se carga por esto: el juego se pararia a esperarlo.
        boolean[] east = {chunks.getChunkNow(cx - 1, cz) != null, chunks.getChunkNow(cx + 1, cz) != null}, south = {chunks.getChunkNow(cx, cz - 1) != null, chunks.getChunkNow(cx, cz + 1) != null};
        for (int a = 0; a < 16; a++) for (int b = 0; b < 16; b++) for (int e = -1; e <= 16; e += 17) {
            int in = e < 0 ? 0 : 15;
            KIND[at(e, a, b)] = !east[in >> 3] || KIND[at(in, a, b)] != FULL ? EMPTY : kind(level, pos, level.getBlockState(p.set(x0 + e, y0 + a, z0 + b)));
            KIND[at(a, e, b)] = KIND[at(a, in, b)] != FULL ? EMPTY : kind(level, pos, level.getBlockState(p.set(x0 + a, y0 + e, z0 + b)));
            KIND[at(a, b, e)] = !south[in >> 3] || KIND[at(a, b, in)] != FULL ? EMPTY : kind(level, pos, level.getBlockState(p.set(x0 + a, y0 + b, z0 + e)));
        }
        ready = true;
    }

    private static byte kind(LevelAccelerator level, BlockPos pos, BlockState s) {
        byte k = KNOWN.getByte(s);
        if (k != 0) return k;
        k = VoxelNeighborhoodState.isLiquid(s) || BlockWithSubLevelCollisionCallback.hasCallback(s) ? CORNER : !VoxelNeighborhoodState.isSolid(level, pos, s) ? EMPTY
                : !VoxelNeighborhoodState.isFullBlock(level, pos, s) ? CORNER : FULL;
        KNOWN.put(s, k);
        return k;
    }
}
