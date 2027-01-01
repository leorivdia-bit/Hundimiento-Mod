package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Por donde se doblan los palos de un barco enorme despues del golpe: el giro de cada tramo, de abajo a arriba. */
public final class Palos {
    public static void main(String[] a) throws Exception {
        Estudio e = Estudio.barco(0, 269);
        double down = Double.parseDouble(a[0]), pitch = Math.toRadians(Double.parseDouble(a[1])), roll = Math.toRadians(Double.parseDouble(a[2]));
        double[] sky = {-Math.sin(pitch), Math.cos(pitch) * Math.cos(roll), Math.cos(pitch) * Math.sin(roll)};
        Mould.Hull h = Molde.hull(e);
        double low = 1e9;
        for (int y = 0; y < e.ny; y++) for (int z = 0; z < e.nz; z++) for (int x = 0; x < e.nx; x++) if (e.at(x, y, z) != 0) low = Math.min(low, (x + .5) * sky[0] + (y + .5) * sky[1] + (z + .5) * sky[2] - 0.6);
        double bulk = Mould.bulk(h), ground = low;
        long t = System.nanoTime();
        Mould m = new Mould(h, new Mould.Fall(sky, new double[]{-down * sky[0], -down * sky[1], -down * sky[2]}, new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, down, Molde.flat(sky, low, Soil.ARENA, down)), Integer.parseInt(a[3]));
        Frame f = m.frame;
        double[] stops = new double[40];
        for (int k = 0; k < 40; k++) stops[k] = 0.25 * (k + 1);
        java.util.function.Consumer<Mould.Result> show = r -> {
            double[] deep = new double[12];
            java.util.Arrays.fill(deep, 999);
            int[] cells = m.cells;
            for (int i = 0; i < f.n; i++) {
                int b = Math.min(11, (int) (12.0 * cells[3 * i] * f.size / h.nx()));
                deep[b] = Math.min(deep[b], f.x[3 * i] * sky[0] + f.x[3 * i + 1] * sky[1] + f.x[3 * i + 2] * sky[2] - ground);
            }
            StringBuilder s = new StringBuilder();
            for (double d : deep) s.append(String.format(Locale.ROOT, "%6.1f", d));
            System.out.printf(Locale.ROOT, "%5.2f s  rotas %4d  energia %.2e  %s%n", r.since, r.cuts, f.kinetic(), s);
        };
        Mould.Result r = m.run(Double.parseDouble(a[4]), show, stops);
        show.accept(r);
        boolean[] seen = new boolean[f.m];
        for (int k = 0; k < f.m; k++) if (f.lone[k] && !seen[k]) {
            int at = k, ax = f.axis[k];
            for (int d; (d = f.down[3 * f.a[at] + ax]) >= 0 && f.lone[d]; ) at = d;
            StringBuilder t2 = new StringBuilder();
            int n = 0;
            double all = 0;
            for (int d = at; d >= 0 && f.lone[d]; d = f.up[3 * f.b[d] + ax]) {
                seen[d] = true;
                double g = 0;
                for (int c = 1; c < 5; c++) g += Math.abs(f.slack[6 * d + c]);
                t2.append(f.cut[d] ? "  roto" : String.format(Locale.ROOT, "%6.1f", Math.toDegrees(g)));
                all += g;
                n++;
            }
            if (n >= 3 && all > 0.05) System.out.println("palo eje " + ax + " en " + f.cx[f.a[at]] + " " + f.cy[f.a[at]] + " " + f.cz[f.a[at]] + ": " + t2);
        double[] w = f.rigid();
        int[] ps = f.poles();
        for (int q = 0; q < ps.length; q += 2) { int i = ps[q]; if (ps[q + 1] != 1 || f.up[3 * i + 1] >= 0) continue; double qx = f.x[3 * i] - w[9], qy = f.x[3 * i + 1] - w[10], qz = f.x[3 * i + 2] - w[11]; System.out.printf(Locale.ROOT, "punta en %d %d %d: se ha ido %.1f a proa, %.1f arriba, %.1f de lado%n", f.cx[i], f.cy[i], f.cz[i], w[0] * qx + w[3] * qy + w[6] * qz + w[12] - (f.cx[i] + .5) * f.size, w[1] * qx + w[4] * qy + w[7] * qz + w[13] - (f.cy[i] + .5) * f.size, w[2] * qx + w[5] * qy + w[8] * qz + w[14] - (f.cz[i] + .5) * f.size); }
        System.out.println("islas " + r.islands.stream().map(q -> q.length).toList());
        }
        System.out.printf("%.1f s de calculo%n", (System.nanoTime() - t) / 1e9);
    }
}
