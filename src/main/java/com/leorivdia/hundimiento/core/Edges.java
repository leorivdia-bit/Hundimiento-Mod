package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * El borde de un agujero en la chapa. Un metro de acero no se corta a escuadra: alrededor del hueco cada bloque se afina hasta quedar en una hoja, se dobla hacia donde iba lo que lo ha
 * roto, unas lenguas mas que otras, y acaba a dentelladas. Sale un molde, como los del armazon, que mueve las esquinas de los bloques que quedan.
 */
public final class Edges {
    public interface Cells {
        /** 0 si no hay nada, 1 si es un bloque entero y 2 si es una plancha conformada, que ya es fina. */
        int at(int x, int y, int z);
    }

    private static final int TAPER = 3;
    private static final float THIN = 0.10f;
    private static final int[][] D = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};

    private Edges() {
    }

    private static long key(int x, int y, int z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
    }

    private static float noise(int x, int y, int z, int seed) {
        int h = x * 0x27D4EB2D ^ y * 0x165667B1 ^ z * 0x9E3779B1 ^ seed * 0x2545F491;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        return ((h ^ h >>> 13) & 1023) / 1023f;
    }

    /** gone, lo que falta; way, hacia donde iba el golpe, de largo uno y en ejes del barco; depth, lo que se mete la punta de la lengua que mas se dobla, en bloques. */
    public static Strain.Cast around(Cells cells, List<int[]> gone, double[] way, double depth, int seed) {
        HashSet<Long> lost = new HashSet<>(), seen = new HashSet<>();
        for (int[] g : gone) lost.add(key(g[0], g[1], g[2]));
        // Los bloques que quedan a tres o menos del hueco.
        List<int[]> ring = new ArrayList<>(), now = gone;
        for (int step = 0; step <= TAPER; step++) {
            List<int[]> next = new ArrayList<>();
            for (int[] p : now) for (int a = 0; a < 3; a++) for (int w = -1; w <= 1; w += 2) {
                int x = p[0] + w * D[a][0], y = p[1] + w * D[a][1], z = p[2] + w * D[a][2];
                long k = key(x, y, z);
                if (lost.contains(k) || seen.contains(k) || cells.at(x, y, z) == 0) continue;
                seen.add(k);
                next.add(new int[]{x, y, z});
            }
            ring.addAll(next);
            now = next;
        }
        int n = ring.size();
        if (n == 0) return null;
        byte[] normal = new byte[n], torn = new byte[n];
        HashMap<Long, Integer> off = new HashMap<>();
        for (int i = 0; i < n; i++) {
            int[] p = ring.get(i);
            int best = 9, axis = 1;
            for (int a : new int[]{1, 0, 2}) {
                int near = 0;
                // Hasta dos mas alla: donde una cubierta se une al costado manda el costado, que por fuera se acaba.
                for (int w = -2; w <= 2; w++) {
                    if (w == 0) continue;
                    int x = p[0] + w * D[a][0], y = p[1] + w * D[a][1], z = p[2] + w * D[a][2];
                    if (lost.contains(key(x, y, z)) || cells.at(x, y, z) != 0) near++;
                }
                if (near < best) {
                    best = near;
                    axis = a;
                }
            }
            normal[i] = (byte) axis;
            for (int a = 0; a < 3; a++) for (int w = 0; w < 2; w++) {
                int s = w == 0 ? -1 : 1;
                if (a != axis && lost.contains(key(p[0] + s * D[a][0], p[1] + s * D[a][1], p[2] + s * D[a][2]))) torn[i] |= (byte) (1 << 2 * a + w);
            }
            if (torn[i] != 0) for (int c = 0; c < 8; c++) if (edge(torn[i], c)) off.put(key(p[0] + (c & 1), p[1] + (c >> 1 & 1), p[2] + (c >> 2)), 0);
        }
        for (int turn = 1; turn < TAPER; turn++) for (int i = 0; i < n; i++) {
            int[] p = ring.get(i);
            for (int c = 0; c < 8; c++) {
                int from = off.getOrDefault(key(p[0] + (c & 1), p[1] + (c >> 1 & 1), p[2] + (c >> 2)), TAPER);
                if (from >= turn) continue;
                for (int a = 0; a < 3; a++) {
                    if (a == normal[i]) continue;
                    int q = c ^ 1 << a;
                    long there = key(p[0] + (q & 1), p[1] + (q >> 1 & 1), p[2] + (q >> 2));
                    if (off.getOrDefault(there, TAPER) > from + 1) off.put(there, from + 1);
                }
            }
        }
        int[] cell = new int[3 * n];
        byte[] by = new byte[24 * n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            int[] p = ring.get(i);
            int a = normal[i];
            boolean wall = Math.abs(way[a]) > 0.5, any = false;
            // La cara que se queda en su sitio: la de fuera en un costado, que es por donde vino el golpe o por donde salio; la de arriba en una cubierta.
            int keep = a == 1 ? 1 : wall ? outside(cells, lost, p, a, way[a] > 0 ? -1 : 1) : 1;
            for (int c = 0; c < 8; c++) {
                int x = p[0] + (c & 1), y = p[1] + (c >> 1 & 1), z = p[2] + (c >> 2), d = off.getOrDefault(key(x, y, z), TAPER);
                if (d >= TAPER) continue;
                float[] m = new float[3];
                if (cells.at(p[0], p[1], p[2]) == 1 && (c >> a & 1) != keep) m[a] += (keep == 1 ? 1 : -1) * (1 - THIN - (1 - THIN) * d / TAPER);
                // Las esquinas de las dos caras de la chapa se doblan igual: se mira solo por donde caen en su plano.
                int u = a == 0 ? 0 : x, v = a == 1 ? 0 : y, t = a == 2 ? 0 : z;
                float near = 1 - d / (float) TAPER, tongue = 0.25f + 0.9f * (0.65f * noise(u >> 1, v >> 1, t >> 1, seed) + 0.35f * noise(u, v, t, seed + 7));
                float bend = (float) (wall ? depth : 0.45 * depth) * near * near * tongue;
                for (int e = 0; e < 3; e++) m[e] += (float) (wall ? way[e] : e == 1 ? -0.8 : 0.35 * way[e]) * bend;
                if (d == 0) for (int e = 0; e < 3; e++) {
                    int w = c >> e & 1;
                    if (e != a && (torn[i] >> 2 * e + w & 1) != 0) m[e] += (w == 1 ? -1 : 1) * 0.6f * noise(u, v, t, seed + 31 + 2 * e + w);
                }
                for (int e = 0; e < 3; e++) {
                    by[24 * count + 3 * c + e] = (byte) Math.max(-127, Math.min(127, Math.round(m[e] * Strain.Cast.PARTS)));
                    any |= by[24 * count + 3 * c + e] != 0;
                }
            }
            if (!any) {
                java.util.Arrays.fill(by, 24 * count, 24 * count + 24, (byte) 0);
                continue;
            }
            System.arraycopy(p, 0, cell, 3 * count++, 3);
        }
        return Strain.Cast.of(seed | 1, cell, new byte[3 * n], by, count);
    }

    /** El lado del eje en el que no hay nada; si los dos estan libres, el que se prefiera. 1 es el de coordenadas altas. */
    private static int outside(Cells cells, HashSet<Long> lost, int[] p, int a, int prefer) {
        boolean low = cells.at(p[0] - D[a][0], p[1] - D[a][1], p[2] - D[a][2]) == 0, high = cells.at(p[0] + D[a][0], p[1] + D[a][1], p[2] + D[a][2]) == 0;
        return low == high ? (prefer > 0 ? 1 : 0) : high ? 1 : 0;
    }

    private static boolean edge(int torn, int c) {
        for (int a = 0; a < 3; a++) if ((torn >> 2 * a + (c >> a & 1) & 1) != 0) return true;
        return false;
    }
}
