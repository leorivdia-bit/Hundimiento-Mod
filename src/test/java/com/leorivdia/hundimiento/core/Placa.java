package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Placas elasticas contra la teoria: es donde se ve si la chapa tiene la rigidez que le toca. */
public final class Placa {
    static final double E = Steel.MILD.young, NU = 0.3;

    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    static Banco sheet(int nx, int nz, double s, double t) {
        Banco b = new Banco(s, Steel.MILD.fine());
        b.sheet(Banco.SHELL, 1, t, 0, nx, 0, 0, 0, nz).build(1, 1);
        b.f.even();
        b.f.contact = false;
        return b;
    }

    /** Placa cuadrada con presion repartida, apoyada o empotrada en los cuatro bordes. Timoshenko y Woinowsky-Krieger. */
    static void square(int n, boolean built) {
        double a = 1.2, s = a / n, t = 0.012, D = E * t * t * t / 12 / (1 - NU * NU), q = 2000;
        Banco b = sheet(n, n, s, t);
        Frame f = b.f;
        for (int i = 0; i < f.n; i++) {
            boolean rim = f.cx[i] == 0 || f.cz[i] == 0 || f.cx[i] == n || f.cz[i] == n;
            f.hold(i, rim ? built ? 15 : 2 : 0);
            if (!rim) f.load[3 * i + 1] = q * s * s;
        }
        double w = built ? 36 / (a * a) : 19.7 / (a * a), pulse = w * Math.sqrt(D / (7850 * t));
        while (f.time < 12 / pulse) b.advance(2 * pulse, null);
        double up = 0;
        for (int i = 0; i < f.n; i++) up = Math.max(up, f.x[3 * i + 1] - s / 2);
        double want = (built ? 0.00126 : 0.00406) * q * Math.pow(a, 4) / D;
        say("   placa cuadrada %s, %2d piezas por lado: flecha %.4f mm, la teoria %.4f (%+.1f %%)", built ? "empotrada" : "apoyada  ", n, 1000 * up, 1000 * want, 100 * (up / want - 1));
    }

    /** Torcida por las esquinas: solo trabaja a torsion. w = F a^2 / (2 D (1 - nu)) entre esquinas de una cuadrada con fuerzas F alternas. */
    static void twist(int n) {
        double a = 1.2, s = a / n, t = 0.012, D = E * t * t * t / 12 / (1 - NU * NU), F = 200;
        Banco b = sheet(n, n, s, t);
        Frame f = b.f;
        double side = n * s;
        for (int i = 0; i < f.n; i++) {
            boolean x = f.cx[i] == 0 || f.cx[i] == n, z = f.cz[i] == 0 || f.cz[i] == n;
            if (x && z) f.load[3 * i + 1] = (f.cx[i] == 0) == (f.cz[i] == 0) ? F : -F;
        }
        double pulse = 13.5 / (a * a) * Math.sqrt(D / (7850 * t));
        while (f.time < 12 / pulse) b.advance(2 * pulse, null);
        double[] y = new double[2];
        for (int i = 0; i < f.n; i++) if (f.cx[i] == 0 && f.cz[i] % n == 0) y[f.cz[i] / n] = f.x[3 * i + 1];
        // w = k x z, con 2 D (1 - nu) k = F: entre dos esquinas vecinas, k a^2 / 2 a cada lado.
        double got = y[0] - y[1], want = F / (2 * D * (1 - NU)) * side * side / 2;
        say("   placa torcida por las esquinas, %2d piezas por lado: %.4f mm, la teoria %.4f (%+.1f %%)", n, 1000 * got, 1000 * want, 100 * (got / want - 1));
    }

    /** Panel largo apoyado en los cuatro bordes y apretado de punta, con Southwell sobre cada forma de pandeo: da la carga critica de cada numero de semiondas. */
    static void bryan(int n, int longer) {
        double wide = 0.6, s = wide / n, t = 0.008, D = E * t * t * t / 12 / (1 - NU * NU), bryan = 4 * Math.PI * Math.PI * D / (wide * wide * t);
        int nx = n * longer;
        StringBuilder out = new StringBuilder();
        double best = 1e30;
        int at = 0;
        for (int m = longer - 1; m <= longer + 1; m++) {
            double[] up = new double[2], load = {0.3, 0.5};
            for (int c = 0; c < 2; c++) {
                Banco b = sheet(nx, n, s, t);
                Frame f = b.f;
                for (int i = 0; i < f.n; i++) {
                    boolean end = f.cx[i] == 0 || f.cx[i] == nx, rim = end || f.cz[i] == 0 || f.cz[i] == n;
                    f.hold(i, (rim ? 2 : 0) | (f.cx[i] == 0 ? 1 : 0));
                    if (f.cx[i] == nx) f.load[3 * i] = -load[c] * bryan * t * s;
                    f.x[3 * i + 1] += 2e-5 * Math.sin(Math.PI * m * f.cx[i] / nx) * Math.sin(Math.PI * f.cz[i] / n);
                }
                double pulse = 2 * 19.7 / (wide * wide) / 2 * Math.sqrt(D / (7850 * t)) / 1.5;
                while (f.time < 16 / pulse) b.advance(1.5 * pulse, null);
                // El tamano de esa forma, proyectando sobre ella.
                double sum = 0, all = 0;
                for (int i = 0; i < f.n; i++) {
                    double shape = Math.sin(Math.PI * m * f.cx[i] / nx) * Math.sin(Math.PI * f.cz[i] / n);
                    sum += shape * (f.x[3 * i + 1] - s / 2);
                    all += shape * shape;
                }
                up[c] = sum / all;
            }
            double g = up[0] / up[1], critical = (load[1] - g * load[0]) / (1 - g), k = m * wide / (longer * wide), want = Math.pow(k + 1 / k, 2) / 4;
            out.append(String.format(Locale.ROOT, " %d semiondas %.0f MPa (teoria %.0f, %+.0f %%);", m, critical * bryan / 1e6, want * bryan / 1e6, 100 * (critical / want - 1)));
            if (critical < best) {
                best = critical;
                at = m;
            }
        }
        say("   panel de %.1f x %.1f m y 8 mm, %d piezas de ancho:%s la mas facil, %d", longer * wide, wide, n, out, at);
    }

    public static void main(String[] a) {
        for (int n : new int[]{8, 16, 32}) square(n, false);
        for (int n : new int[]{8, 16, 32}) square(n, true);
        for (int n : new int[]{8, 16}) twist(n);
        for (int n : new int[]{4, 8}) bryan(n, 4);
    }
}
