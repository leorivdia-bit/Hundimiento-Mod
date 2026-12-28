package com.leorivdia.hundimiento.ship;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Altura del agua del mundo alrededor de un barco, por columnas que se vuelven a mirar cada poco:
 * de un bloque en los pequenos y de 4x4 en los grandes.
 * Asi un barco puede estar medio varado, en un rio o pasar por una esclusa.
 */
final class SeaMap {
    static final double DRY = -1e9;
    private static final int REFRESH = 25;

    static final class Column {
        /** Superficie que se ve, techo del ultimo bloque de agua y fondo de esa masa de agua. */
        double height = DRY, top = DRY, floor = DRY;
        private long due;
        private int scannedTo;
    }

    /** Lado de cada columna, como potencia de dos. */
    int shift = 2;

    private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long nextPurge;

    Column at(ServerLevel level, double x, double z, double minY, double maxY, long now) {
        int cx = (int) Math.floor(x) >> shift, cz = (int) Math.floor(z) >> shift;
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        Column c = columns.get(key);
        if (c == null) {
            c = new Column();
            columns.put(key, c);
        } else if (now < c.due && !(c.height == DRY && minY < c.scannedTo - 1)) {
            return c;
        }
        int half = shift == 0 ? 0 : 1 << shift - 1;
        sample(c, level, (cx << shift) + half, (cz << shift) + half, (int) Math.floor(minY) - 2, (int) Math.ceil(maxY) + 2);
        // Desfase por columna para repartir el trabajo.
        c.due = now + REFRESH + Math.floorMod(cx * 31 + cz * 17, REFRESH);
        wake(c, level, cx, cz, half);
        return c;
    }

    /** Un hueco en el mar que nadie ha avisado al agua de al lado, por ejemplo donde se monto otro barco: se la despierta para que lo llene. */
    private void wake(Column c, ServerLevel level, int cx, int cz, int half) {
        for (int d = 0; d < 4; d++) {
            int dx = d == 0 ? 1 : d == 1 ? -1 : 0, dz = d == 2 ? 1 : d == 3 ? -1 : 0;
            Column n = columns.get((long) (cx + dx) << 32 | cz + dz & 0xFFFFFFFFL);
            if (n == null || n.top < c.top + 1 || n.height == DRY) continue;
            int x = (cx << shift) + half, z = (cz << shift) + half, y = (int) n.top - 1;
            for (int k = 1 << shift; k > 0; k--) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x + dx * k >> 4, z + dz * k >> 4), beside = level.getChunkSource().getChunkNow(x + dx * (k - 1) >> 4, z + dz * (k - 1) >> 4);
                if (chunk == null || beside == null) break;
                if (!chunk.getFluidState(x + dx * k, y, z + dz * k).isSource()) break;
                if (!beside.getBlockState(cursor.set(x + dx * (k - 1), y, z + dz * (k - 1))).isAir()) continue;
                level.scheduleTick(new BlockPos(x + dx * k, y, z + dz * k), Fluids.WATER, 5);
                break;
            }
        }
    }

    private void sample(Column c, ServerLevel level, int x, int z, int minY, int maxY) {
        c.height = c.top = c.floor = DRY;
        c.scannedTo = minY;
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return;
        minY = Math.max(minY, level.getMinBuildHeight());
        maxY = Math.min(maxY, level.getMaxBuildHeight() - 1);
        int y = maxY;
        while (y >= minY && !isWater(chunk, x, y, z)) y--;
        if (y < minY) return;
        if (y == maxY) while (y + 1 < level.getMaxBuildHeight() && isWater(chunk, x, y + 1, z)) y++;
        FluidState fluid = chunk.getFluidState(x, y, z);
        c.top = y + 1;
        c.height = y + (fluid.isEmpty() ? 1 : fluid.getOwnHeight());
        while (y > minY && isWater(chunk, x, y - 1, z)) y--;
        c.floor = y <= minY ? DRY : y;
    }

    private boolean isWater(LevelChunk chunk, int x, int y, int z) {
        return chunk.getFluidState(cursor.set(x, y, z)).is(FluidTags.WATER);
    }

    void purge(long now) {
        if (now < nextPurge) return;
        nextPurge = now + 200;
        columns.values().removeIf(c -> c.due + 200 < now);
    }

    void clear() {
        columns.clear();
    }
}
