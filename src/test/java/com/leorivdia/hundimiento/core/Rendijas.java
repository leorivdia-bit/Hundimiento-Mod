package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Monta salas al azar, con fosos, plataformas, pilares, escaleras, vigas y puertas, las agita y comprueba que en la superficie del agua no quede ni una rendija. */
public final class Rendijas {
    static HullGrid hall(SplittableRandom r, int nx, int ny, int nz) {
        HullGrid g = new HullGrid(0, 0, 0, nx + 4, ny + 4, nz + 4);
        for (int x = 1; x <= nx + 2; x++) for (int y = 1; y <= ny + 2; y++) for (int z = 1; z <= nz + 2; z++)
            if (x == 1 || y == 1 || z == 1 || x == nx + 2 || y == ny + 2 || z == nz + 2) Medidas.solid(g, x, y, z);
        int things = 3 + r.nextInt(9);
        for (int k = 0; k < things; k++) {
            int what = r.nextInt(6), x = 2 + r.nextInt(nx), z = 2 + r.nextInt(nz), a = 1 + r.nextInt(6), b = 1 + r.nextInt(6), y = 1 + r.nextInt(Math.max(1, ny - 2));
            int y0 = 2, y1 = 2 + y;
            if (what == 1) y1 = ny + 2;                              // pilar
            if (what == 1) a = b = 1 + r.nextInt(2);
            if (what == 2) y0 = ny + 2 - y;                          // viga
            if (what == 2) y1 = ny + 2;
            if (what == 3) { a = nx; x = 2; y1 = 2 + r.nextInt(ny); } // plataforma de lado a lado
            if (what == 4) { y0 = 2 + r.nextInt(ny); y1 = y0 + 1; }   // entreplanta
            for (int i = x; i < x + a; i++) for (int j = z; j < z + b; j++) for (int h = y0; h < y1; h++) {
                int top = what == 5 ? 2 + i - x : y1;                 // escalera
                if (i <= nx + 1 && j <= nz + 1 && h <= ny + 1 && h < top) Medidas.solid(g, i, h, j);
            }
        }
        // Un mamparo con su puerta.
        if (r.nextInt(3) == 0) {
            int x = 4 + r.nextInt(Math.max(1, nx - 4)), z = 3 + r.nextInt(Math.max(1, nz - 2));
            for (int j = 2; j < nz + 2; j++) for (int h = 2; h < ny + 2; h++) if (!(Math.abs(j - z) < 1 + r.nextInt(2) && h < 5)) Medidas.solid(g, x, h, j);
        }
        return g;
    }

    static int told;

    record Edge(double u0, double v0, double s0, double u1, double v1, double s1, int col, boolean curtain) {
    }

    /** Busca, en cada linea de la cuadricula entre dos columnas que se tocan, un tramo de altura por el que se vea a traves. */
    static int gaps(Fluid f, Surface s) {
        int[] bad = {0};
        List<double[][]>[] tops = new List[f.count];
        java.util.Map<Long, List<double[][]>> walls = new java.util.HashMap<>();
        float[] calm = new float[70000];
        for (float partial : new float[]{0, 0.37f, 1}) {
            for (int i = 0; i < f.count; i++) tops[i] = null;
            walls.clear();
            s.build(f, partial, calm, (i, n, p, curtain) -> {
                double[][] q = new double[n][];
                for (int k = 0; k < n; k++) {
                    q[k] = p[k].clone();
                    for (double x : q[k]) if (Double.isNaN(x) || Math.abs(x) > 1e6) throw new IllegalStateException("punto imposible");
                }
                boolean u = true, v = true;
                for (double[] x : q) {
                    u &= Math.abs(x[0] - q[0][0]) < 1e-9;
                    v &= Math.abs(x[1] - q[0][1]) < 1e-9;
                }
                boolean vertical = u || v;
                if (vertical) walls.computeIfAbsent(key(q), k -> new ArrayList<>()).add(q);
                else (tops[i] == null ? tops[i] = new ArrayList<>() : tops[i]).add(q);
            });
            for (int e = 0; e < f.faces(); e++) {
                int i = f.near(e), j = f.far(e);
                // Por donde cae en lamina, la lamina sale justo del borde.
                if (tops[i] == null || tops[j] == null || s.pours(e)) continue;
                boolean v = f.alongV(e);
                double line = v ? f.v[j] : f.u[j], from = v ? f.u[i] : f.v[i];
                for (double t : new double[]{0.02, 0.5, 0.98}) {
                    double a = at(tops[i], v, line, from + t), b = at(tops[j], v, line, from + t);
                    if (Double.isNaN(a) && Double.isNaN(b)) continue;
                    double sill = f.sillOf(e), lintel = f.lintelOf(e);
                    // Lo que no se dibuja es que esta seco, a ras de su suelo, o lleno hasta su techo.
                    if (Double.isNaN(a)) a = s.reach(e, true, t);
                    if (Double.isNaN(b)) b = s.reach(e, false, t);
                    a = Math.max(sill, Math.min(lintel, a));
                    b = Math.max(sill, Math.min(lintel, b));
                    if (Math.abs(a - b) < 0.02) continue;
                    double low = Math.min(a, b), high = Math.max(a, b), covered = 0;
                    List<double[][]> w = walls.get(v ? 1L << 60 | (long) (line + 1000) << 24 | (long) (from + 1000) : (long) (line + 1000) << 24 | (long) (from + 1000));
                    if (w != null) for (double[][] q : w) {
                        double low1 = 1e9, high1 = -1e9;
                        for (int k = 0; k < q.length; k++) {
                            double[] c = q[k], g = q[(k + 1) % q.length];
                            double pc = v ? c[0] : c[1], pg = v ? g[0] : g[1], x = from + t;
                            if (Math.min(pc, pg) > x || Math.max(pc, pg) < x || Math.abs(pc - pg) < 1e-9) continue;
                            double y = c[2] + (g[2] - c[2]) * (x - pc) / (pg - pc);
                            low1 = Math.min(low1, y);
                            high1 = Math.max(high1, y);
                        }
                        covered += Math.max(0, Math.min(high, high1) - Math.max(low, low1));
                    }
                    if (high - low - covered > 0.03) {
                        bad[0]++;
                        if (told++ < 14) System.out.printf(java.util.Locale.ROOT, "    t %.2f a %.2f b %.2f tapado %.2f | i suelo %.0f cabe %.0f hay %.2f alt %.2f | j suelo %.0f cabe %.0f hay %.2f alt %.2f | paso %.1f a %.1f, caras %d %d paredes %s, esquinas %s %s%n", t, a, b, covered, f.floor[i], f.cap[i], s.depth(i), s.height(i), f.floor[j], f.cap[j], s.depth(j), s.height(j), sill, lintel, tops[i].size(), tops[j].size(), w == null ? "no" : java.util.Arrays.deepToString(w.get(0)).length() > 0 ? w.size() + "" : "", s.corners(i), s.corners(j));
                    }
                }
            }
        }
        return bad[0];
    }

    private static long key(double[][] q) {
        boolean v = true;
        for (double[] x : q) v &= Math.abs(x[1] - q[0][1]) < 1e-9;
        double from = 1e9, line = v ? q[0][1] : q[0][0];
        for (double[] x : q) from = Math.min(from, v ? x[0] : x[1]);
        from = Math.floor(from + 1e-9);
        return (v ? 1L << 60 : 0) | (long) (line + 1000) << 24 | (long) (from + 1000);
    }

    /** Altura de la superficie en un punto de su borde; NaN si ahi no llega. */
    private static double at(List<double[][]> faces, boolean v, double line, double at) {
        for (double[][] q : faces) for (int k = 0; k < q.length; k++) {
            double[] a = q[k], b = q[(k + 1) % q.length];
            double la = v ? a[1] : a[0], lb = v ? b[1] : b[0], pa = v ? a[0] : a[1], pb = v ? b[0] : b[1];
            if (Math.abs(la - line) > 1e-6 || Math.abs(lb - line) > 1e-6 || Math.abs(pa - pb) < 1e-9) continue;
            double t = (at - pa) / (pb - pa);
            if (t >= -1e-6 && t <= 1 + 1e-6) return a[2] + (b[2] - a[2]) * t;
        }
        return Double.NaN;
    }

    public static void main(String[] a) {
        int cases = a.length > 0 ? Integer.parseInt(a[0]) : 1500, bad = 0, looks = 0, merged = 0;
        long columns = 0, nanos = 0;
        Surface s = new Surface();
        for (int k = 0; k < cases; k++) {
            SplittableRandom r = new SplittableRandom(7919L * k + 3);
            HullLayout l = HullAnalyzer.analyze(hall(r, 8 + r.nextInt(22), 4 + r.nextInt(7), 6 + r.nextInt(14)));
            boolean[] in = new boolean[l.roomCount + 1];
            int[] rooms = new int[l.roomCount];
            for (int i = 0; i < rooms.length; i++) {
                rooms[i] = i + 1;
                in[i + 1] = true;
            }
            int[] same = Fluid.merged(l, in);
            for (int i = 1; i < same.length; i++) if (same[i] != i) merged++;
            double tilt = 0.45 * r.nextDouble() * (r.nextInt(3) == 0 ? 0 : 1), way = 6.28 * r.nextDouble(), ux = tilt * Math.cos(way), uz = tilt * Math.sin(way), n = Math.sqrt(1 + tilt * tilt);
            Fluid f = Fluid.of(l, rooms, same, ux / n, 1 / n, uz / n, -1);
            if (f == null) continue;
            double[] have = new double[l.roomCount + 1];
            for (int q = 1; q <= l.roomCount; q++) have[same[q]] += l.roomCells[q];
            double part = r.nextDouble() * 0.95;
            for (int q = 1; q <= l.roomCount; q++) if (same[q] == q) f.fill(q, part * have[q]);
            f.keep();
            for (int step = 0; step < 14; step++) {
                double sway = 0.25 * Math.sin(step * 0.9);
                double x = ux / n + sway, z = uz / n + 0.6 * sway, m = Math.sqrt(x * x + z * z + 1);
                f.tilt(x / m, 1 / m, z / m);
                f.keep();
                if (step % 4 == 1) f.pour(r.nextInt(f.count), 0.6, 4, 2);
                for (int q = 0; q < 6; q++) f.step(0.025);
                f.currents();
                long t = System.nanoTime();
                int g = gaps(f, s);
                nanos += System.nanoTime() - t;
                columns += f.count;
                looks++;
                if (g > 0 && bad < 12) System.out.println("  rendija en la sala " + k + ", paso " + step + ": " + g + " sitios");
                if (g > 0) bad++;
            }
        }
        System.out.println(looks + " superficies de " + cases + " salas al azar, " + merged + " fosos unidos a su bodega, " + bad + " con alguna rendija");
        if (bad > 0) System.exit(1);
    }
}
