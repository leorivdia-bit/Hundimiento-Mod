package com.leorivdia.hundimiento.ship;

import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;

/**
 * Para un casco hundido la arena y el barro no son una pared: el motor de fisicas no choca con ellos y es Mire quien dice cuanto lo sujetan. Con la
 * roca y con todo lo demas choca como siempre, y a los demas cuerpos no les cambia nada.
 */
public final class SoftGround implements BlockSubLevelCollisionCallback {
    public static final SoftGround INSTANCE = new SoftGround();

    private static final double[] SOLID = {0, 0, 0, 0}, THROUGH = {0, 0, 0, 1};
    /** Las parcelas de los cuerpos empiezan mucho mas alla del borde del mundo. */
    private static final int PLOTS = 20_000_000, SHIFT = 11;

    private static final Map<ServerLevel, long[][]> LEVELS = new HashMap<>();
    private static volatile long[] known = {}, soft = {};

    private SoftGround() {
    }

    static void clear() {
        LEVELS.clear();
        known = new long[0];
        soft = new long[0];
    }

    private static long key(int x, int z) {
        return (long) (x >> SHIFT) << 32 | z >> SHIFT & 0xFFFFFFFFL;
    }

    /** Apunta que cuerpos hay y cuales estan hundidos en el barro. */
    static void refresh(ServerLevel level, Iterable<? extends SubLevel> bodies, Map<SubLevel, Ship> ships) {
        it.unimi.dsi.fastutil.longs.LongArrayList all = new it.unimi.dsi.fastutil.longs.LongArrayList(), some = new it.unimi.dsi.fastutil.longs.LongArrayList();
        for (SubLevel body : bodies) {
            LevelPlot plot = body.getPlot();
            BlockPos center = plot.getCenterBlock();
            long key = key(center.getX(), center.getZ());
            all.add(key);
            Ship ship = ships.get(body);
            if (ship != null && ship.throughSand()) some.add(key);
        }
        LEVELS.put(level, new long[][]{all.toLongArray(), some.toLongArray()});
        all.clear();
        some.clear();
        for (long[][] pair : LEVELS.values()) {
            for (long k : pair[0]) all.add(k);
            for (long k : pair[1]) some.add(k);
        }
        known = all.toLongArray();
        soft = some.toLongArray();
    }

    private static boolean in(long[] list, long key) {
        for (long k : list) if (k == key) return true;
        return false;
    }

    @Override
    public double[] onCollision(int x, int y, int z, int otherX, int otherY, int otherZ, double x1, double y1, double z1, double velocity, boolean hasOther) {
        if (!hasOther || x > PLOTS || otherX < PLOTS) return SOLID;
        long key = key(otherX, otherZ);
        // Un cuerpo recien cargado que aun no se conoce puede ser un pecio enterrado: un instante sin suelo no se nota, un empujon desde dentro si.
        return in(soft, key) || !in(known, key) ? THROUGH : SOLID;
    }

    @Override
    public CollisionResult sable$onCollision(BlockPos pos, @Nullable BlockPos other, Vector3d point, double velocity) {
        return CollisionResult.NONE;
    }
}
