package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Como queda la roda despues del golpe: a cada altura, cuantos bloques de ancho tienen las primeras filas, antes y despues, y donde se dibujan. */
public final class Proa {
    static String[] rows(Estudio e, int[] cell, int end) {
        int[][] n = new int[e.ny][e.nx];
        for (int i = 0; i < cell.length; i++) if (cell[i] >= 0) n[cell[i] / (e.nx * e.nz)][cell[i] % (e.nx * e.nz) % e.nx]++;
        String[] out = new String[e.ny];
        for (int y = 0; y < e.ny; y++) {
            StringBuilder s = new StringBuilder();
            for (int d = 8; d < 30; d++) s.append(String.format("%3d", n[y][end > 0 ? e.nx - 1 - d : d]));
            out[y] = s.toString().replace("  0", "  .");
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        Estudio e = Estudio.barco(0, 269);
        double down = 12, pitch = Math.toRadians(Double.parseDouble(a[0])), roll = Math.toRadians(4);
        double[] sky = {-Math.sin(pitch), Math.cos(pitch) * Math.cos(roll), Math.cos(pitch) * Math.sin(roll)};
        Mould.Hull h = Molde.hull(e);
        double low = 1e9;
        int[] cell = new int[e.nx * e.ny * e.nz];
        java.util.Arrays.fill(cell, -1);
        for (int y = 0; y < e.ny; y++) for (int z = 0; z < e.nz; z++) for (int x = 0; x < e.nx; x++) if (e.at(x, y, z) != 0) {
            low = Math.min(low, (x + .5) * sky[0] + (y + .5) * sky[1] + (z + .5) * sky[2] - 0.6);
            int i = y * e.nx * e.nz + z * e.nx + x;
            cell[i] = i;
        }
        double bulk = Mould.bulk(h);
        Mould m = new Mould(h, new Mould.Fall(sky, new double[]{-down * sky[0], -down * sky[1], -down * sky[2]}, new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, down, Molde.flat(sky, low, Soil.ARENA, down)), 4);
        String[] was = rows(e, cell, 1);
        Mould.Result r = m.run(Double.parseDouble(a[1]), null, new double[0]);
        int gone = 0;
        for (int i : r.lost) {
            cell[i] = -1;
            if (i % (e.nx * e.nz) % e.nx > e.nx - 40) gone++;
        }
        for (Mould.Move v : r.moves) cell[v.from()] = v.to();
        String[] now = rows(e, cell, 1);
        for (int y = 8; y < 50; y++) System.out.println(String.format("%3d ", y) + was[y] + "  |  " + now[y]);
        // Como se dibuja la roda: de los tres primeros bloques de cada altura, lo que miden de ancho y de alto y lo que se han metido hacia dentro.
        for (int y = 8; y < 36; y++) {
            int front = -1;
            for (int k = 0; k < m.solid.length; k++) if (m.solid[k] / (e.nx * e.nz) == y) front = Math.max(front, m.solid[k] % (e.nx * e.nz) % e.nx);
            double lo = 1e9, hi = -1e9, x0 = 1e9, x1 = -1e9;
            int n = 0;
            for (int k = 0; k < m.solid.length; k++) if (m.solid[k] / (e.nx * e.nz) == y && m.solid[k] % (e.nx * e.nz) % e.nx == front) {
                n++;
                for (int c = 0; c < 8; c++) {
                    double z = m.solid[k] % (e.nx * e.nz) / e.nx + (c >> 2) + m.shape[24 * k + 3 * c + 2], x = (c & 1) + m.shape[24 * k + 3 * c];
                    lo = Math.min(lo, z);
                    hi = Math.max(hi, z);
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                }
            }
            System.out.printf(Locale.ROOT, "alto %d: %d de ancho, dibujado %.1f; de atras a delante %.1f a %.1f%n", y, n, hi - lo, x0, x1);
        }
        System.out.println("perdidos en la proa " + gone + " de " + r.lost.length + ", uniones rotas " + r.cuts);
    }
}
