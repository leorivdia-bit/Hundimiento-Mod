package com.leorivdia.hundimiento.ship;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

/**
 * Altura del agua del mundo alrededor de un barco, por columnas de 4x4 bloques que se vuelven a mirar cada poco.
 * Asi un barco puede estar medio varado, en un rio o pasar por una esclusa.
 */
final class SeaMap {
    static final double DRY = -1e9;
    private static final int REFRESH = 40;

    private static final class Column {
        double height;
        long due;
    }

    private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private long nextPurge;

    double heightAt(ServerLevel level, double x, double z, double minY, double maxY, long now) {
        int cx = (int) Math.floor(x) >> 2, cz = (int) Math.floor(z) >> 2;
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        Column c = columns.get(key);
        if (c == null) {
            c = new Column();
            columns.put(key, c);
        } else if (now < c.due) {
            return c.height;
        }
        c.height = sample(level, (cx << 2) + 2, (cz << 2) + 2, (int) Math.floor(minY) - 2, (int) Math.ceil(maxY) + 2);
        // Desfase por columna para repartir el trabajo.
        c.due = now + REFRESH + Math.floorMod(cx * 31 + cz * 17, REFRESH);
        return c.height;
    }

    private double sample(ServerLevel level, int x, int z, int minY, int maxY) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return DRY;
        minY = Math.max(minY, level.getMinBuildHeight());
        maxY = Math.min(maxY, level.getMaxBuildHeight() - 1);
        int y = maxY;
        while (y >= minY && !isWater(chunk, x, y, z)) y--;
        if (y < minY) return DRY;
        if (y == maxY) while (y + 1 < level.getMaxBuildHeight() && isWater(chunk, x, y + 1, z)) y++;
        FluidState fluid = chunk.getFluidState(x, y, z);
        return y + (fluid.isEmpty() ? 1 : fluid.getOwnHeight());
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
