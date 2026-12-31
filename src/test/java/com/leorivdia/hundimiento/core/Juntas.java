package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Despues de un golpe, si las esquinas de dos bloques pegados siguen juntas: lo que no se ha roto no puede verse suelto. */
public final class Juntas {
    static void look(Mould m, int[] to) {
        Mould.Hull h = m.hull;
        int layer = h.nx() * h.nz();
        int[] order = new int[h.what().length];
        for (int k = 0; k < m.solid.length; k++) order[m.solid[k]] = k + 1;
        int[][] seen = new int[3][4];
        double[] worst = new double[3];
        for (int k = 0; k < m.solid.length; k++) {
            int i = m.solid[k];
            for (int d = 0; d < 3; d++) {
                int j = i + (d == 0 ? 1 : d == 1 ? layer : h.nx());
                if (j >= order.length || order[j] == 0) continue;
                int a = m.node[i] - 1, b = m.node[j] - 1, kind = 0;
                if (a != b) {
                    int bond = m.frame.up[3 * a + d];
                    kind = bond >= 0 && !m.frame.cut[bond] ? 1 : 2;
                }
                double off = 0;
                for (int c = 0; c < 8; c++) if ((c >> d & 1) == 1) {
                    int e = c ^ 1 << d;
                    double s = 0;
                    for (int q = 0; q < 3; q++) s += Math.pow(m.shape[24 * k + 3 * c + q] - m.shape[24 * (order[j] - 1) + 3 * e + q], 2);
                    off = Math.max(off, Math.sqrt(s));
                }
                worst[kind] = Math.max(worst[kind], off);
                seen[kind][off < 0.02 ? 0 : off < 0.2 ? 1 : off < 0.6 ? 2 : 3]++;
            }
        }
        String[] names = {"mismo grupo", "grupos unidos", "grupos rotos"};
        for (int k = 0; k < 3; k++) System.out.printf(Locale.ROOT, "%s: pegadas %d, hasta 0.2 %d, hasta 0.6 %d, mas %d; la peor %.2f%n", names[k], seen[k][0], seen[k][1], seen[k][2], seen[k][3], worst[k]);
    }
}
