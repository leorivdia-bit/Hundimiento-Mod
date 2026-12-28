package com.leorivdia.hundimiento.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    /**
     * Amontona un volumen de tierra contra el casco. hull son las columnas que tienen casco encima y (sx, sz) la velocidad con la que
     * resbalaba. Devuelve cuantos bloques sube cada columna de alrededor: mas junto al casco y suavemente hacia fuera.
     */
    public static Map<Long, Integer> rim(Set<Long> hull, int volume, double peak, double sx, double sz, long seed) {
        Map<Long, Integer> out = new HashMap<>();
        if (volume <= 0 || hull.isEmpty()) return out;
        double mx = 0, mz = 0;
        for (long k : hull) {
            mx += x(k);
            mz += z(k);
        }
        mx /= hull.size();
        mz /= hull.size();
        double slide = Math.hypot(sx, sz), pull = Math.min(0.8, slide * 0.3);
        // Distancia de cada columna al casco: se propaga cual es la columna de casco mas cercana.
        int reach = 11;
        Map<Long, Long> nearest = new HashMap<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        for (long k : hull) {
            nearest.put(k, k);
            queue.add(k);
        }
        List<Long> free = new ArrayList<>();
        while (!queue.isEmpty()) {
            long k = queue.poll(), from = nearest.get(k);
            for (int s = 0; s < 8; s++) {
                int dx = s == 0 || s == 4 || s == 5 ? 1 : s == 1 || s == 6 || s == 7 ? -1 : 0, dz = s == 2 || s == 4 || s == 6 ? 1 : s == 3 || s == 5 || s == 7 ? -1 : 0;
                long next = key(x(k) + dx, z(k) + dz);
                if (nearest.containsKey(next) || Math.hypot(x(next) - x(from), z(next) - z(from)) > reach) continue;
                nearest.put(next, from);
                queue.add(next);
                free.add(next);
            }
        }
        double[] shape = new double[free.size()];
        int[] height = new int[free.size()];
        for (double width = 3.5; ; width += 1) {
            for (int i = 0; i < shape.length; i++) {
                long k = free.get(i), from = nearest.get(k);
                double d = Math.hypot(x(k) - x(from), z(k) - z(from)) - 0.8, dx = x(k) - mx, dz = z(k) - mz, r = Math.max(1, Math.hypot(dx, dz));
                double w = Math.pow(Math.max(0, 1 - d / width), 1.3);
                if (slide > 0.2) w *= 1 + pull * (dx * sx + dz * sz) / (r * slide);
                shape[i] = w * (0.7 + 0.6 * wave(x(k), z(k), seed));
            }
            // Se busca la altura con la que cuadra el volumen.
            double low = 0, high = peak;
            for (int it = 0; it < 14; it++) {
                double h = (low + high) / 2;
                if (fill(shape, h, height) > volume) high = h;
                else low = h;
            }
            int total = fill(shape, low, height);
            if (total > 0.9 * volume || width >= reach - 1) break;
        }
        for (int i = 0; i < height.length; i++) if (height[i] > 0) out.put(free.get(i), height[i]);
        return out;
    }

    private static int fill(double[] shape, double h, int[] height) {
        int total = 0;
        for (int i = 0; i < shape.length; i++) total += height[i] = (int) Math.floor(shape[i] * h + 0.45);
        return total;
    }

    /** Ondulacion suave de 0 a 1, para que el monton no salga recortado a compas. */
    private static double wave(int x, int z, long seed) {
        double p = seed & 1023;
        return 0.5 + 0.2 * Math.sin(x * 0.55 + z * 0.21 + p) + 0.2 * Math.sin(z * 0.47 - x * 0.18 + p * 1.7) + 0.1 * Math.sin((x + z) * 0.9 + p * 0.3);
    }
}
