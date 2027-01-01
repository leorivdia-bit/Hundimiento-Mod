package com.leorivdia.hundimiento.core;

import java.util.List;

/**
 * Un tubo de chapa fina que se aplasta por su propio peso y por el golpe al posarse. Las chimeneas del Titanic tenian doce metros de alto por siete de largo y una chapa de un centimetro: en el
 * fondo ninguna ha quedado redonda. Se hunde la parte de arriba, mas por unos sitios que por otros, y los costados se abren.
 */
public final class Squash {
    private static final int MOST = 9000;

    private Squash() {
    }

    /**
     * cells, los bloques, de tres en tres; up, hacia donde queda el cielo, en sus ejes y de largo uno; amount, lo aplastado que va, de 0 a 1; blow, el numero de este golpe, el mismo en todas sus
     * etapas.
     */
    public static List<Strain.Cast> tube(int[] cells, double[] up, double amount, int blow) {
        int n = Math.min(MOST, cells.length / 3);
        double[] low = {1e9, 1e9, 1e9}, high = {-1e9, -1e9, -1e9};
        for (int i = 0; i < 3 * n; i++) {
            low[i % 3] = Math.min(low[i % 3], cells[i]);
            high[i % 3] = Math.max(high[i % 3], cells[i] + 1);
        }
        int axis = 0;
        for (int a = 1; a < 3; a++) if (high[a] - low[a] > high[axis] - low[axis]) axis = a;
        // Hacia los lados: lo que no es ni el largo del tubo ni la vertical.
        double[] long_ = new double[3], side = new double[3];
        long_[axis] = 1;
        for (int a = 0; a < 3; a++) side[a] = long_[(a + 1) % 3] * up[(a + 2) % 3] - long_[(a + 2) % 3] * up[(a + 1) % 3];
        double l = Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2]);
        if (l < 0.3) return List.of();
        for (int a = 0; a < 3; a++) side[a] /= l;
        double bottom = 1e9, tall = -1e9, left = 1e9, right = -1e9;
        for (int i = 0; i < n; i++) for (int c = 0; c < 8; c++) {
            double h = 0, s = 0;
            for (int a = 0; a < 3; a++) {
                double p = cells[3 * i + a] + (c >> a & 1);
                h += p * up[a];
                s += p * side[a];
            }
            bottom = Math.min(bottom, h);
            tall = Math.max(tall, h);
            left = Math.min(left, s);
            right = Math.max(right, s);
        }
        double middle = (left + right) / 2, half = Math.max(1, (right - left) / 2);
        byte[] step = new byte[3 * n], by = new byte[24 * n];
        double[] d = new double[24];
        for (int i = 0; i < n; i++) {
            double[] mean = new double[3];
            for (int c = 0; c < 8; c++) {
                double h = 0, s = 0, along = cells[3 * i + axis] + (c >> axis & 1);
                for (int a = 0; a < 3; a++) {
                    double p = cells[3 * i + a] + (c >> a & 1);
                    h += p * up[a];
                    s += p * side[a];
                }
                h -= bottom;
                s -= middle;
                double wave = Tint.noise(along / 4.5, 0, 0, blow & 1023), fold = Tint.noise(along / 1.9, s / 2.5, 3, blow & 1023) - 0.5;
                // Por el centro se hunde mas que por los costados, que aguantan de canto.
                double dent = amount * (0.42 + 0.34 * wave) * (1 - 0.25 * Math.min(1, Math.abs(s) / half)), fall = -h * dent + (h > 1 ? amount * 0.7 * fold : 0);
                double wide = s * amount * (0.10 + 0.16 * wave) * Math.min(1, 2 * (1 - Math.abs(h / (tall - bottom) - 0.4)));
                for (int a = 0; a < 3; a++) {
                    d[3 * c + a] = up[a] * fall + side[a] * wide;
                    mean[a] += d[3 * c + a] / 8;
                }
            }
            for (int a = 0; a < 3; a++) step[3 * i + a] = (byte) Math.round(Math.max(-Strain.Cast.LEASH, Math.min(Strain.Cast.LEASH, mean[a])));
            for (int k = 0; k < 24; k++) by[24 * i + k] = (byte) Math.max(-127, Math.min(127, Math.round(d[k] * Strain.Cast.PARTS) - (long) step[3 * i + k % 3] * Strain.Cast.PARTS));
        }
        Strain.Cast made = Strain.Cast.of(blow | 1, cells, step, by, n, true);
        return made == null ? List.of() : List.of(made.press());
    }
}
