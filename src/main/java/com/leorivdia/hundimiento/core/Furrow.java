package com.leorivdia.hundimiento.core;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * El terreno que aparta un casco al clavarse: lo que sale del surco se amontona contra el casco en un reborde, mas alto por el lado hacia
 * el que resbalaba el barco. Es lo que se ve en el fondo junto a la proa del Titanic.
 */
public final class Furrow {
    private Furrow() {
    }

    public static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    public static int x(long key) {
        return (int) (key >> 32);
    }

    public static int z(long key) {
        return (int) key;
    }

    /** Altura del terreno en una columna, o NaN si no se puede amontonar nada ahi. */
    public interface Ground {
        double at(int x, int z);
    }

    /** Lo que baja el talud de arena por cada bloque que se aleja: unos treinta grados, como el de verdad bajo el agua. */
    private static final double SLOPE = 0.58;
    private static final int REACH = 14;

    /**
     * Amontona un volumen de tierra contra el casco. hull dice a que altura toca el casco en cada columna y (sx, sz) la velocidad con la que
     * resbalaba. Devuelve cuantos bloques sube cada columna de alrededor. El monton baja siempre en rampa hasta encontrar el terreno: si
     * el casco apoya mas alto, la tierra llega mas lejos en lugar de quedar cortada a pico como un muro.
     */
    public static Map<Long, Integer> rim(Map<Long, Double> hull, Ground ground, int volume, double peak, double sx, double sz, long seed) {
        Map<Long, Integer> out = new HashMap<>();
        if (hull.isEmpty()) return out;
        double mx = 0, mz = 0;
        for (long k : hull.keySet()) {
            mx += x(k);
            mz += z(k);
        }
        mx /= hull.size();
        mz /= hull.size();
        double low = 0, high = peak;
        for (int it = 0; it < 6; it++) {
            double h = (low + high) / 2;
            out = pile(hull, ground, h, mx, mz, sx, sz, seed);
            int total = 0;
            for (int n : out.values()) total += n;
            if (total > volume) high = h;
            else low = h;
        }
        return pile(hull, ground, low, mx, mz, sx, sz, seed);
    }

    private static Map<Long, Integer> pile(Map<Long, Double> hull, Ground ground, double rise, double mx, double mz, double sx, double sz, long seed) {
        double slide = Math.hypot(sx, sz), pull = Math.min(0.8, slide * 0.3);
        Map<Long, Double> top = new HashMap<>();
        PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(b[0], a[0]));
        for (Map.Entry<Long, Double> e : hull.entrySet()) {
            long k = e.getKey();
            double dx = x(k) - mx, dz = z(k) - mz, r = Math.max(1, Math.hypot(dx, dz)), lift = rise * (0.6 + 0.8 * wave(x(k), z(k), seed));
            if (slide > 0.2) lift *= 1 + pull * (dx * sx + dz * sz) / (r * slide);
            double h = e.getValue() + lift;
            top.put(k, h);
            queue.add(new double[]{h, x(k), z(k), 0});
        }
        Map<Long, Integer> out = new HashMap<>();
        while (!queue.isEmpty()) {
            double[] c = queue.poll();
            int x = (int) c[1], z = (int) c[2];
            if (c[0] < top.get(key(x, z)) || c[3] > REACH) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int nx = x + dx, nz = z + dz;
                long next = key(nx, nz);
                if (hull.containsKey(next)) continue;
                double step = dx != 0 && dz != 0 ? 1.414 : 1, h = c[0] - SLOPE * step * (0.75 + 0.5 * wave(nx, nz, seed + 77));
                Double old = top.get(next);
                if (old != null && old >= h) continue;
                double g = ground.at(nx, nz);
                if (Double.isNaN(g) || h < g + 0.35) continue;
                top.put(next, h);
                queue.add(new double[]{h, nx, nz, c[3] + step});
                int n = (int) Math.floor(h - g + 0.5);
                if (n > 0) out.put(next, Math.min(9, n));
            }
        }
        return out;
    }

    /** Ondulacion suave de 0 a 1, para que el monton no salga recortado a compas. */
    private static double wave(int x, int z, long seed) {
        double p = seed & 1023;
        return 0.5 + 0.2 * Math.sin(x * 0.55 + z * 0.21 + p) + 0.2 * Math.sin(z * 0.47 - x * 0.18 + p * 1.7) + 0.1 * Math.sin((x + z) * 0.9 + p * 0.3);
    }
}
