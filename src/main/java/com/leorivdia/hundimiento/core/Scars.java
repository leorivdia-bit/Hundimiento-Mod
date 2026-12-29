package com.leorivdia.hundimiento.core;

import java.util.SplittableRandom;

/**
 * Donde salen las arrugas, las grietas y las abolladuras de un casco. No van al azar por todo el barco: la chapa se arruga encima de lo que
 * se ha aplastado, se raja donde la quilla cambia de golpe de altura, y se hunde hacia dentro entre costilla y costilla.
 */
public final class Scars {
    /** Ejes de la rejilla: a lo largo, hacia arriba y de lado a lado. */
    private final int along, up, across, sense;
    private final HullGrid g;
    private final int[] size, origin;
    private final SplittableRandom random;
    private final Strain out;
    private final java.util.function.IntPredicate solid;

    public Scars(Strain out, HullGrid g, int up, int sense, long seed, java.util.function.IntPredicate solid) {
        this.out = out;
        this.solid = solid;
        this.g = g;
        this.up = up;
        this.sense = sense;
        size = new int[]{g.nx, g.ny, g.nz};
        origin = new int[]{g.ox, g.oy, g.oz};
        int p = (up + 1) % 3, q = (up + 2) % 3;
        along = size[p] >= size[q] ? p : q;
        across = 3 - up - along;
        random = new SplittableRandom(seed);
    }

    private boolean solid(int a, int h, int c) {
        if (a < 0 || h < 0 || c < 0 || a >= size[along] || h >= size[up] || c >= size[across]) return false;
        int t = sense > 0 ? h : size[up] - 1 - h;
        int x = along == 0 ? a : up == 0 ? t : c, y = along == 1 ? a : up == 1 ? t : c, z = along == 2 ? a : up == 2 ? t : c;
        return solid.test(g.index(x, y, z));
    }

    /** Punto de la rejilla en coordenadas de la parcela: a lo largo, de alto contando desde abajo, y de lado a lado. */
    private double[] point(double a, double h, double c) {
        double[] p = new double[3];
        p[along] = origin[along] + a;
        p[up] = sense > 0 ? origin[up] + h : origin[up] + size[up] - h;
        p[across] = origin[across] + c;
        return p;
    }

    private double[] way(double a, double h, double c) {
        double[] p = new double[3];
        p[along] = a;
        p[up] = h * sense;
        p[across] = c;
        return p;
    }

    /** Lo primero que se encuentra entrando por un costado; NaN si no hay casco. */
    private double skin(int a, int h, int side) {
        for (int k = 0; k < size[across] / 2 + 1; k++) {
            int c = side > 0 ? size[across] - 1 - k : k;
            if (solid(a, h, c)) return side > 0 ? c + 1 : c;
        }
        return Double.NaN;
    }

    private void add(int kind, double a, double h, double c, double[] n, double[] t, double long_, double wide, double thick, double depth) {
        double[] p = point(a, h, c);
        out.entries.add(new Strain.Dent(kind, random.nextInt(1 << 20), p[0], p[1], p[2], n[0], n[1], n[2], t[0], t[1], t[2], long_, wide, thick, depth));
    }

    private double range(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    // ---------------------------------------------------------------- contra el fondo

    /** Lo que deja en los costados y en las cubiertas un golpe contra el fondo que ya ha aplastado el casco. */
    public void landing(Crumple c, double speed, double strength) {
        int n = size[along];
        double[] low = new double[n], high = new double[n], down = new double[n], count = new double[n];
        for (int k = 0; k < c.first.length; k++) {
            if (c.first[k] < 0) continue;
            int u = k % c.nu, v = k / c.nu, a = (c.axis + 1) % 3 == along ? u : v;
            count[a]++;
            low[a] += c.pressed(k);
            high[a] = Math.max(high[a], c.folded(k));
            down[a] += c.slumped(k);
        }
        double most = 0, sag = 0;
        int first = -1, last = -1;
        for (int a = 0; a < n; a++) if (count[a] > 0) {
            most = Math.max(most, low[a] /= count[a]);
            sag = Math.max(sag, down[a] /= count[a]);
            if (first < 0) first = a;
            last = a;
        }
        if (first < 0) return;
        double length = last - first + 1, force = Math.min(1.6, strength) * Math.min(1, speed / 7);
        if (most > 0.8) {
            // Arrugas: justo encima de lo aplastado, y mas donde mas ha cedido.
            int folds = (int) Math.round(length / 6 * Math.min(1, most / 3) * force);
            for (int k = 0; k < 12 * folds && folds > 0; k++) {
                int a = first + random.nextInt((int) length);
                if (random.nextDouble() * most > low[a]) continue;
                int side = random.nextBoolean() ? 1 : -1;
                // Las mas fuertes, pegadas a lo aplastado; hacia arriba se van borrando.
                double rise = random.nextDouble() * random.nextDouble(), h = high[a] - 1 + rise * 0.6 * c.height, skin = skin(a, (int) h, side);
                if (Double.isNaN(skin)) continue;
                folds--;
                add(Strain.WRINKLE, a + 0.5, h + 0.5, skin, way(0, 0, side), way(1, range(-0.6, 0.6), 0), range(6, 13), range(4, 8), 2.5, Math.min(0.95, 0.4 + 0.14 * low[a]) * Math.min(1, force + 0.2) * (1 - 0.6 * rise));
            }
            // Grietas: donde la quilla cambia de altura de golpe. Suben desde abajo, mas anchas en la boca.
            int cracks = (int) Math.round(length / 24 * Math.min(1, most / 2.5) * force + 0.4);
            boolean[] used = new boolean[n];
            for (; cracks > 0; cracks--) {
                int best = -1;
                double worst = 0;
                for (int a = first + 3; a < last - 3; a++) {
                    if (used[a] || count[a] == 0) continue;
                    double turn = Math.abs(low[a + 3] - 2 * low[a] + low[a - 3]) + 0.25 * Math.abs(low[a + 3] - low[a - 3]) + 0.12 * low[a];
                    turn *= range(0.6, 1.4);
                    if (turn > worst) {
                        worst = turn;
                        best = a;
                    }
                }
                if (best < 0 || worst < 0.15) break;
                for (int a = Math.max(0, best - 9); a < Math.min(n, best + 10); a++) used[a] = true;
                double tall = Math.min(0.62 * c.height, 5 + 3 * most + 4 * force) * range(0.6, 1.1), open = Math.min(2, 0.5 + 0.35 * Math.min(4, most)) * Math.min(1.1, 0.3 + force) * range(0.7, 1.15);
                boolean both = random.nextInt(3) > 0;
                int lucky = random.nextBoolean() ? 1 : -1;
                for (int side = -1; side <= 1; side += 2) {
                    if (!both && side != lucky) continue;
                    int bottom = 0;
                    while (bottom < size[up] && Double.isNaN(skin(best, bottom, side))) bottom++;
                    // La panza se curva: se busca el costado a media altura de la grieta.
                    double h = Math.max(bottom + tall / 2, high[best] - 2 + tall / 2), skin = skin(best, (int) h, side);
                    if (Double.isNaN(skin)) continue;
                    add(Strain.CRACK, best + 0.5, h, skin, way(0, 0, side), way(range(-0.35, 0.35), 1, 0), tall / 2 + 1, Math.min(9, 4 + tall / 3), 3, open);
                }
            }
            // Y donde el casco se dobla, la borda tira hasta rajarse de arriba abajo.
            int tops = (int) Math.round(length / 50 * force * random.nextDouble() * 1.6);
            for (int k = 0; k < 8 * tops && tops > 0; k++) {
                int a = first + 4 + random.nextInt(Math.max(1, (int) length - 8)), side = random.nextBoolean() ? 1 : -1, h = size[up] - 1;
                if (random.nextDouble() * most > low[a]) continue;
                while (h > 0 && Double.isNaN(skin(a, h, side))) h--;
                // El costado, no la caseta de encima: se baja hasta donde el barco es ancho.
                double wide = skin(a, (int) (0.35 * h), side);
                while (h > 0 && (Double.isNaN(skin(a, h, side)) || Math.abs(skin(a, h, side) - wide) > 3)) h--;
                double tall = Math.min(0.5 * h, range(6, 14)), skin = skin(a, (int) (h - tall / 2), side);
                if (h < 6 || Double.isNaN(skin)) continue;
                tops--;
                add(Strain.CRACK, a + 0.5, h - tall / 2 + 1, skin, way(0, 0, side), way(range(-0.4, 0.4), -1, 0), tall / 2 + 1, Math.min(9, 4 + tall / 3), 3, range(0.8, 1.9) * Math.min(1.1, 0.3 + force));
            }
            // Panos hundidos hacia dentro.
            int dishes = (int) Math.round(length / 9 * force);
            for (int k = 0; k < 6 * dishes && dishes > 0; k++) {
                int a = first + random.nextInt((int) length), side = random.nextBoolean() ? 1 : -1;
                double h = high[a] + range(0, 0.35 * c.height), skin = skin(a, (int) h, side);
                if (Double.isNaN(skin)) continue;
                dishes--;
                add(Strain.DISH, a + 0.5, h + 0.5, skin, way(0, 0, -side), way(1, 0, 0), range(5, 10), range(3, 5), 3, range(0.5, 1.2) * Math.min(1, 0.4 + 0.6 * force));
            }
        }
        // Cubiertas que se comban y se arrugan de lado a lado.
        int waves = (int) Math.round(length / 14 * Math.min(1, sag / 2) * force);
        for (int k = 0; k < 10 * waves && waves > 0; k++) {
            int a = first + random.nextInt((int) length), b = random.nextInt(size[across]);
            if (random.nextDouble() * sag > down[a]) continue;
            int h = size[up] - 1;
            while (h > 0 && !solid(a, h, b)) h--;
            if (h < 0.4 * c.height) continue;
            waves--;
            add(random.nextBoolean() ? Strain.WRINKLE : Strain.DISH, a + 0.5, h + 1, b + 0.5, way(0, -1, 0), way(1, 0, range(-0.3, 0.3)), range(4, 8), range(4, 8), 2, range(0.35, 0.8));
        }
    }

    // ---------------------------------------------------------------- extremos rotos

    /** Los bordes de la rotura: la chapa se abre hacia fuera en petalos y se raja hacia dentro del barco. end es la rebanada del corte y into hacia donde sigue el barco. */
    public void torn(double end, int into, double strength) {
        int rows = size[up];
        for (int side = -1; side <= 1; side += 2) {
            for (int h = 1; h < rows; h += 5 + random.nextInt(4)) {
                int a = (int) end + 2 * into;
                double skin = Double.NaN;
                for (int k = 0; k < 8 && Double.isNaN(skin); k++, a += into) skin = skin(a, h, side);
                if (Double.isNaN(skin)) continue;
                boolean outward = random.nextInt(3) > 0;
                add(Strain.CURL, a - 1.5 * into, h + 0.5, skin, way(0, 0, outward ? side : -side), way(0, 1, 0), range(2.5, 4), range(1.2, 2.2), 2.5, range(0.6, 1.3) * strength);
                if (random.nextInt(2) == 0) {
                    double long_ = range(3, 7) * strength;
                    add(Strain.CRACK, a + into * (long_ - 2), h + range(-2, 2), skin, way(0, 0, side), way(into, range(-0.3, 0.3), 0), long_, 4, 2.5, range(0.7, 1.5) * strength);
                }
            }
        }
    }
}
