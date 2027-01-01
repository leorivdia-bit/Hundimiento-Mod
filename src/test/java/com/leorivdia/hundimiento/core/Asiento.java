package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Donde queda cada parte de un barco enorme despues del golpe: a que altura del fondo esta la quilla a lo largo del barco, segundo a segundo. */
public final class Asiento {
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
        System.out.printf("%.1f s de calculo%n", (System.nanoTime() - t) / 1e9);
    }
}
