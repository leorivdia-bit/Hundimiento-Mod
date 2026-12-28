package com.leorivdia.hundimiento.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * El terreno que aparta un casco al clavarse: lo que sale del surco se amontona alrededor en un reborde, mas alto por el lado hacia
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
     * Reparte el volumen excavado. dug son las columnas excavadas con su profundidad, covered las que tienen casco encima y
     * (sx, sz) la velocidad con la que resbalaba. Devuelve cuantos bloques sube cada columna de alrededor.
     */
    public static Map<Long, Integer> rim(Map<Long, Integer> dug, Set<Long> covered, double sx, double sz, Random random) {
        Map<Long, Integer> out = new HashMap<>();
        int volume = 0, deepest = 0;
        double mx = 0, mz = 0;
        for (Map.Entry<Long, Integer> e : dug.entrySet()) {
            volume += e.getValue();
            deepest = Math.max(deepest, e.getValue());
            mx += x(e.getKey());
            mz += z(e.getKey());
        }
        if (volume == 0) return out;
        mx /= dug.size();
        mz /= dug.size();
        double slide = Math.hypot(sx, sz), pull = Math.min(0.9, slide * 0.35);
        // Distancia de cada columna de alrededor al borde del surco.
        Map<Long, Integer> far = new HashMap<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        for (long k : dug.keySet()) {
            far.put(k, 0);
            queue.add(k);
        }
        int reach = 10;
        List<Long> free = new ArrayList<>();
        while (!queue.isEmpty()) {
            long k = queue.poll();
            int d = far.get(k);
            if (d >= reach) continue;
            for (int s = 0; s < 4; s++) {
                long next = key(x(k) + (s == 0 ? 1 : s == 1 ? -1 : 0), z(k) + (s == 2 ? 1 : s == 3 ? -1 : 0));
                if (far.containsKey(next)) continue;
                // Bajo el casco no se puede amontonar nada, pero el reborde sale por el otro lado.
                boolean under = covered.contains(next);
                far.put(next, under ? d : d + 1);
                queue.add(next);
                if (!under) free.add(next);
            }
        }
        if (free.isEmpty()) return out;
        double most = 1.6 + 0.7 * deepest;
        double[] want = new double[free.size()];
        for (double width = 4; ; width += 1.5) {
            double sum = 0;
            for (int i = 0; i < want.length; i++) {
                long k = free.get(i);
                double w = Math.max(0, 1 - (far.get(k) - 1) / width), dx = x(k) - mx, dz = z(k) - mz, r = Math.max(1, Math.hypot(dx, dz));
                if (slide > 0.2) w *= 1 + pull * (dx * sx + dz * sz) / (r * slide);
                want[i] = w * w;
                sum += want[i];
            }
            double scale = volume / Math.max(1e-6, sum), peak = 0, kept = 0;
            for (int i = 0; i < want.length; i++) {
                want[i] = Math.min(most, want[i] * scale);
                peak = Math.max(peak, want[i]);
                kept += want[i];
            }
            if (kept > 0.93 * volume || width > reach) break;
        }
        double carry = 0;
        for (int i = 0; i < want.length; i++) {
            double w = want[i] + carry + (random.nextDouble() - 0.5) * 0.5 * Math.min(1, want[i]);
            int h = (int) Math.floor(w + 0.5);
            h = Math.max(0, Math.min(h, volume));
            carry = Math.max(-1, Math.min(1, want[i] + carry - h));
            if (h == 0) continue;
            out.put(free.get(i), h);
            volume -= h;
        }
        return out;
    }
}
