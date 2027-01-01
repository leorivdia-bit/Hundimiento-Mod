package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Un barco de bloques contra el fondo por el mismo camino que en el juego, dibujado y medido. */
public final class Molde {
    static Mould.Hull hull(Estudio e) {
        byte[] what = new byte[e.id.length];
        for (int i = 0; i < what.length; i++) what[i] = e.id[i] == 0 ? Mould.AIR : e.id[i] == Estudio.GLASS ? Mould.GLASS : e.id[i] == Estudio.DECK || e.id[i] == Estudio.FLOOR ? Mould.WOOD : Mould.STEEL;
        return new Mould.Hull(0, 0, 0, e.nx, e.ny, e.nz, what);
    }

    /** El casco de lana de la prueba del juego. */
    static Estudio wool() {
        Estudio e = new Estudio(92 + 20, 40, 13 + 20);
        for (int y = 0; y < 12; y++) for (int z = 0; z < 92; z++) for (int x = 0; x < 13; x++) {
            int off = Math.abs(x - 6), w = y < 8 ? half(y, z) : half(7, z), b = 0;
            if (y < 8 && off <= w) {
                boolean rim = y == 0 || off == w || z == 0 || z == 91 || off > half(y, Math.max(0, z - 1)) || off > half(y, Math.min(91, z + 1)) || y > 0 && off > half(y - 1, z);
                b = rim ? y < 3 ? Estudio.RED : y == 7 ? Estudio.GOLD : Estudio.BLACK : z % 15 == 0 ? Estudio.GREY : y == 7 ? Estudio.DECK : y == 3 && z % 15 != 7 ? Estudio.FLOOR : 0;
            } else if (y == 8 && off == w) b = Estudio.GOLD;
            else if (y > 7 && z > 26 && z < 62 && off <= 3) b = y < 11 ? off == 3 || z == 27 || z == 61 ? y == 9 && z % 3 != 0 ? Estudio.GLASS : Estudio.WHITE : 0 : y == 11 ? Estudio.GREY : 0;
            if (b != 0) e.set(z + 10, y + 14, x + 10, b);
        }
        return e;
    }

    private static int half(int y, int z) {
        return Math.min(6, Math.min((91 - z + y / 4) / 2 + (y > 5 ? 1 : 0), z / 2 + 2));
    }

    static Frame.Ground flat(double[] sky, double level, Soil soil, double fast) {
        return new Frame.Ground() {
            @Override
            public double deep(double x, double y, double z) {
                return level - (x * sky[0] + y * sky[1] + z * sky[2]);
            }

            @Override
            public double push(double deep) {
                return soil == null ? 9e6 * Math.min(1, deep / 0.25) : 1000 * (soil.strength(deep) + Soil.FLOW * fast * fast * Math.min(1, deep / 0.5));
            }

            @Override
            public double grip() {
                return soil == null ? 0.8 : 0.3;
            }
        };
    }

    public static void main(String[] a) throws Exception {
        Estudio e = a[0].equals("lana") ? wool() : a[0].equals("liner") ? Estudio.liner() : Estudio.barco(Integer.parseInt(a[0].split("-")[1]), Integer.parseInt(a[0].split("-")[2]));
        double down = Double.parseDouble(a[1]), pitch = Math.toRadians(Double.parseDouble(a[2])), roll = Math.toRadians(Double.parseDouble(a[3]));
        Soil soil = a[4].equals("ROCA") ? null : Soil.valueOf(a[4]);
        double[] sky = {-Math.sin(pitch), Math.cos(pitch) * Math.cos(roll), Math.cos(pitch) * Math.sin(roll)};
        Mould.Hull h = hull(e);
        int count = 0, x0 = 999, x1 = 0, y0 = 999, y1 = 0, z0 = 999, z1 = 0;
        double low = 1e9;
        for (int y = 0; y < e.ny; y++) for (int z = 0; z < e.nz; z++) for (int x = 0; x < e.nx; x++) if (e.at(x, y, z) != 0) {
            count++;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
            z0 = Math.min(z0, z);
            z1 = Math.max(z1, z);
            low = Math.min(low, (x + .5) * sky[0] + (y + .5) * sky[1] + (z + .5) * sky[2] - 0.6);
        }
        double bulk = Mould.bulk(h);
        System.out.printf("ocupa %.0f m3; %.0f t en marcha, %.0f t de peso bajo el agua%n", bulk, Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk / 9.81);
        Mould m = new Mould(h, new Mould.Fall(sky, new double[]{-down * sky[0], -down * sky[1], -down * sky[2]}, new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, down, flat(sky, low, soil, down)), a.length > 7 ? Integer.parseInt(a[7]) : 0);
        long t = System.nanoTime();
        java.util.List<Mould.Result> all = new java.util.ArrayList<>();
        all.add(m.run(a.length > 6 ? Double.parseDouble(a[6]) : 7, all::add, new double[]{0.25, 0.6, 1.1, 1.8, 2.8, 4.2}));
        // Etapa a etapa, como en el juego: tiene que acabar igual que de una vez.
        for (Mould.Result p : all) {
            byte[] was = e.id.clone();
            for (Mould.Move v : p.moves) if (was[v.from()] == 0) throw new IllegalStateException("se mueve un hueco");
            for (int i : p.lost) if (was[i] == 0) throw new IllegalStateException("se pierde un hueco");
            for (int i : p.lost) e.id[i] = 0;
            for (Mould.Move v : p.moves) e.id[v.from()] = 0;
            for (Mould.Move v : p.moves) {
                if (e.id[v.to()] != 0) throw new IllegalStateException("dos en el mismo sitio");
                e.id[v.to()] = was[v.from()];
            }
            System.out.printf(Locale.ROOT, "  a los %.2f s: %d cambian de sitio, %d se pierden, %d rotas%n", p.since, p.moves.size(), p.lost.length, p.cuts);
        }
        Mould.Result r = all.getLast();
        System.out.printf(Locale.ROOT, "%d bloques, %d uniones, paso %.2f ms; %.1f s de golpe en %.1f s; %.0f MJ; %d rotas, %d trozos; %d se mueven, %d se pierden; girado %.1f%n", r.nodes, r.bonds, 1000 * m.frame.step, r.seconds, (System.nanoTime() - t) / 1e9, r.work / 1e6, r.cuts, r.pieces, r.moves.size(), r.lost.length, r.lean);
        java.io.ByteArrayOutputStream size = new java.io.ByteArrayOutputStream();
        for (Strain.Cast c : r.casts) c.write(new java.io.DataOutputStream(size));
        System.out.println(r.casts.size() + " moldes, " + size.size() / 1024 + " KB");
        measure(m);
        Juntas.look(m, null);
        if (a[5].equals("-")) return;
        e.strain.addAll(r.casts);
        e.age = 0;
        double long_ = x1 - x0 + 1, cx = 0;
        double[][] cam = {{0.5, 0.2, 0.55, 0.15, 0, 0}, {0.75, 0.08, 0.2, 0.3, -0.02, 0}, {0.2, 0.45, 0.45, 0.15, 0, 0}, {-0.3, 0.15, 0.5, -0.1, 0, 0}};
        for (int k = 0; k < cam.length; k++) {
            double[] v = cam[k];
            Lienzo l = new Lienzo(1500, 900, new double[]{v[0] * long_, v[1] * long_, v[2] * long_}, new double[]{v[3] * long_, v[4] * long_, v[5] * long_}, 50);
            l.lit = false;
            e.draw(l);
            l.save(a[5] + k + ".png", 2);
        }
    }

    /** Las medidas de una chapa: cuanto se ha estirado cada union y como. */
    static void measure(Mould m) {
        Frame f = m.frame;
        int[] hist = new int[8];
        double longest = 0, bent = 0, crushed = 0;
        int flips = 0;
        for (int k = 0; k < f.m; k++) {
            if (f.cut[k]) continue;
            double e = f.slack[6 * k] / f.size;
            longest = Math.max(longest, e);
            crushed = Math.max(crushed, f.folded[k]);
            bent = Math.max(bent, Math.max(Math.hypot(f.slack[6 * k + 1], f.slack[6 * k + 2]), Math.hypot(f.slack[6 * k + 3], f.slack[6 * k + 4])));
            hist[e > 0.056 ? 7 : e > 0.03 ? 6 : e > 0.01 ? 5 : e > 0.002 ? 4 : e > -0.002 ? 3 : e > -0.05 ? 2 : e > -0.3 ? 1 : 0]++;
        }
        // Volumen de cada bloque con sus esquinas: si alguno sale del reves o aplastado del todo, el dibujo esta mal.
        float[] c = new float[24];
        double thin = 9, fat = 0;
        for (int i = 0; i < f.n; i++) {
            f.corners(i, c);
            double[][] p = new double[8][3];
            for (int k = 0; k < 8; k++) for (int q = 0; q < 3; q++) p[k][q] = c[3 * k + q] / f.size + (q == 0 ? k & 1 : q == 1 ? k >> 1 & 1 : k >> 2);
            double[] ex = mean(p, 1), ey = mean(p, 2), ez = mean(p, 4);
            double v = ex[0] * (ey[1] * ez[2] - ey[2] * ez[1]) - ex[1] * (ey[0] * ez[2] - ey[2] * ez[0]) + ex[2] * (ey[0] * ez[1] - ey[1] * ez[0]);
            if (v < 0.15) flips++;
            thin = Math.min(thin, v);
            fat = Math.max(fat, v);
        }
        System.out.printf(Locale.ROOT, "medidas: lo mas estirado sin romperse %.1f %%, lo mas plegado %.0f %%, lo mas doblado %.0f grados; volumen de un bloque de %.2f a %.2f, %d casi aplastados o del reves; metidos unos en otros %d%n", 100 * longest, 100 * crushed, Math.toDegrees(bent), thin, fat, flips, f.clashes);
        System.out.printf("reparto: aplastadas mas de un 30 %% %d, entre 5 y 30 %% %d, menos de un 5 %% %d, sin cambio %d, estiradas hasta un 1 %% %d, hasta un 3 %% %d, hasta un 5,6 %% %d, en estriccion %d%n", hist[0], hist[1], hist[2], hist[3], hist[4], hist[5], hist[6], hist[7]);
    }

    private static double[] mean(double[][] p, int bit) {
        double[] out = new double[3];
        for (int k = 0; k < 8; k++) for (int q = 0; q < 3; q++) out[q] += ((k & bit) != 0 ? 0.25 : -0.25) * p[k][q];
        return out;
    }
}
