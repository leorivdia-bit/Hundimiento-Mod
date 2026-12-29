package com.leorivdia.hundimiento.core;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * El terreno que aparta un casco al clavarse: lo que sale del surco se amontona contra el casco en un reborde. Es lo que se ve en el fondo
 * junto a la proa del Titanic.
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

    /** Lo que baja el reborde por cada bloque que se aleja del casco, y hasta donde se mira el fondo de alrededor. */
    private static final double SLOPE = 0.5;
    private static final int REACH = 10;

    /**
     * Reparte la arena que ha apartado un casco ya posado: un reborde pegado a el, irregular y bajo, que nunca pasa de peak bloques sobre el nivel
     * del fondo de alrededor, asi que por muchas veces que caiga algo en el mismo sitio no se forma una montana. foot son las columnas donde el
     * casco toca el fondo. Devuelve cuantos bloques sube cada columna.
     */
    public static Map<Long, Integer> bank(long[] foot, Ground ground, int volume, double peak, long seed) {
        Map<Long, Double> far = new HashMap<>();
        PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        for (long k : foot) {
            far.put(k, 0.0);
            queue.add(new double[]{0, x(k), z(k)});
        }
        while (!queue.isEmpty()) {
            double[] c = queue.poll();
            int x = (int) c[1], z = (int) c[2];
            if (c[0] > far.get(key(x, z))) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                double d = c[0] + (dx != 0 && dz != 0 ? 1.414 : 1);
                if (dx == 0 && dz == 0 || d > REACH) continue;
                long next = key(x + dx, z + dz);
                Double old = far.get(next);
                if (old != null && old <= d) continue;
                far.put(next, d);
                queue.add(new double[]{d, x + dx, z + dz});
            }
        }
        // El nivel del fondo, donde ya no llega lo que ha hecho este casco.
        double[] around = far.entrySet().stream().filter(e -> e.getValue() > 6).mapToDouble(e -> ground.at(x(e.getKey()), z(e.getKey()))).filter(h -> !Double.isNaN(h)).sorted().toArray();
        double bed = around.length == 0 ? Double.MAX_VALUE / 2 : around[around.length / 2];
        Map<Long, Integer> out = new HashMap<>();
        double low = 0, high = peak;
        for (int it = 0; it < 7; it++) {
            double h = it == 0 ? peak : it == 6 ? low : (low + high) / 2;
            out = new HashMap<>();
            int total = 0;
            for (Map.Entry<Long, Double> e : far.entrySet()) {
                double d = e.getValue();
                if (d == 0) continue;
                int x = x(e.getKey()), z = z(e.getKey());
                double g = ground.at(x, z), rise = h * (0.55 + 0.9 * wave(x, z, seed)) - SLOPE * (d - 1);
                if (Double.isNaN(g) || rise < 0.5) continue;
                int n = (int) Math.floor(Math.min(rise, bed + peak - g) + 0.5);
                if (n <= 0) continue;
                out.put(e.getKey(), n);
                total += n;
            }
            if (total <= volume) {
                if (it == 0) return out;
                low = h;
            } else high = h;
        }
        return out;
    }

    /** Ondulacion suave de 0 a 1, para que el monton no salga recortado a compas. */
    private static double wave(int x, int z, long seed) {
        double p = seed & 1023;
        return 0.5 + 0.2 * Math.sin(x * 0.55 + z * 0.21 + p) + 0.2 * Math.sin(z * 0.47 - x * 0.18 + p * 1.7) + 0.1 * Math.sin((x + z) * 0.9 + p * 0.3);
    }
}
