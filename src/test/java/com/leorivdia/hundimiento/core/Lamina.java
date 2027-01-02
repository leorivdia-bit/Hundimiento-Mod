package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.IntToDoubleFunction;

/** Los elementos de lamina contra soluciones conocidas, antes de fiarse de ellos. */
public final class Lamina {
    static final double E = Steel.MILD.young, NU = 0.3;
    static int bad, all;

    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    static void check(String what, double got, double want, double slack) {
        all++;
        boolean ok = Math.abs(got / want - 1) <= slack;
        if (!ok) bad++;
        say("  %s %s: %.5g; la teoria, %.5g (%+.1f %%)", ok ? "bien" : "MAL ", what, got, want, 100 * (got / want - 1));
    }

    interface Place {
        double[] at(double a, double b);
    }

    /** Una superficie de nx por nz elementos. skew, cuanto se tuercen los nudos de dentro, para que la malla no sea perfecta. */
    static Shell sheet(int nx, int nz, double t, Steel steel, double skew, Place place) {
        double[] p = new double[3 * (nx + 1) * (nz + 1)];
        java.util.Random dice = new java.util.Random(5);
        for (int j = 0; j <= nz; j++) for (int i = 0; i <= nx; i++) {
            boolean rim = i == 0 || j == 0 || i == nx || j == nz;
            double a = i + (rim ? 0 : skew * (dice.nextDouble() - 0.5)), b = j + (rim ? 0 : skew * (dice.nextDouble() - 0.5));
            System.arraycopy(place.at(a / nx, b / nz), 0, p, 3 * (i + j * (nx + 1)), 3);
        }
        int[] q = new int[4 * nx * nz];
        for (int j = 0; j < nz; j++) for (int i = 0; i < nx; i++) {
            int e = 4 * (i + j * nx), o = i + j * (nx + 1);
            q[e] = o;
            q[e + 1] = o + 1;
            q[e + 2] = o + nx + 2;
            q[e + 3] = o + nx + 1;
        }
        double[] thick = new double[nx * nz];
        Arrays.fill(thick, t);
        Steel[] s = new Steel[nx * nz];
        Arrays.fill(s, steel);
        return new Shell(p, q, thick, s);
    }

    static void rest(Shell s, double pulse, double turns) {
        double until = s.time + turns / pulse;
        while (s.time < until) s.advance(2 * pulse, null);
    }

    static Place flat(double a, double b) {
        return (u, v) -> new double[]{u * a, 0, v * b};
    }

    static void square(int n, boolean built, double skew) {
        double a = 1.2, t = 0.012, D = E * t * t * t / 12 / (1 - NU * NU), q = 2000;
        Shell s = sheet(n, n, t, Steel.MILD, skew, flat(a, a));
        double up = 0;
        for (int i = 0; i < s.n; i++) {
            int x = i % (n + 1), z = i / (n + 1);
            boolean rim = x == 0 || z == 0 || x == n || z == n;
            s.hold(i, rim ? built ? 63 : 2 : 0);
            // Sin carril no se queda quieta en su plano.
            if (i == 0) s.fixed[i] |= 5;
            if (i == n) s.fixed[i] |= 4;
            s.load[3 * i + 1] = q * s.mass[i] / 7850 / t;
        }
        rest(s, (built ? 36 : 19.7) / (a * a) * Math.sqrt(D / (7850 * t)), 12);
        for (int i = 0; i < s.n; i++) up = Math.max(up, Math.abs(s.x[3 * i + 1]));
        check(String.format(Locale.ROOT, "placa %s, %d x %d%s, flecha (mm)", built ? "empotrada" : "apoyada", n, n, skew > 0 ? " torcida" : ""), 1000 * up, 1000 * (built ? 0.00126 : 0.00406) * q * a * a * a * a / D, 0.04);
    }

    static void corners(int n) {
        double a = 1.2, t = 0.012, D = E * t * t * t / 12 / (1 - NU * NU), F = 200;
        Shell s = sheet(n, n, t, Steel.MILD, 0, flat(a, a));
        int[] c = {0, n, (n + 1) * (n + 1) - 1, n * (n + 1)};
        for (int k = 0; k < 4; k++) s.load[3 * c[k] + 1] = k % 2 == 0 ? F : -F;
        rest(s, 13.5 / (a * a) * Math.sqrt(D / (7850 * t)), 12);
        check("placa torcida por las esquinas, " + n + " x " + n + " (mm)", 1000 * (s.x[1] - s.x[3 * n + 1]), 1000 * F / (2 * D * (1 - NU)) * a * a / 2, 0.04);
    }

    /** Estirada sin dejarla estrecharse, en las dos direcciones y a cortante: es donde se ve el Poisson. */
    static void plane() {
        for (int way = 0; way < 4; way++) {
            Shell s = sheet(6, 6, 0.01, Steel.MILD, 0.4, flat(1, 1));
            double g = 1e-4, time = 0.02;
            for (int i = 0; i < s.n; i++) {
                int x = i % 7, z = i / 7;
                double px = s.x[3 * i], pz = s.x[3 * i + 2];
                if (way == 0) {
                    // Tirando de dos lados, y los otros libres.
                    s.hold(i, (x == 0 || x == 6 ? 1 : 0) | (z == 0 ? 4 : 0) | 2);
                    s.v[3 * i] = g * px / time;
                } else {
                    boolean rim = x == 0 || z == 0 || x == 6 || z == 6;
                    s.hold(i, rim ? 7 : 2);
                    s.v[3 * i] = (way == 3 ? g / 2 * pz : g * px) / time;
                    s.v[3 * i + 2] = (way == 1 ? 0 : way == 2 ? g * pz : g / 2 * px) / time;
                }
            }
            while (s.time < time) s.advance(way == 0 ? 300 : 0, null);
            Arrays.fill(s.v, 0);
            rest(s, 3000, 40);
            double sx = 0, sz = 0, ss = 0;
            for (int e = 0; e < s.m; e++) {
                double[] f = tension(s, e, 2);
                sx += f[0] / s.m;
                sz += f[1] / s.m;
                ss += f[2] / s.m;
            }
            if (way == 0) check("tirando de ella (GPa)", sx / g / 1e9, E / 1e9, 0.01);
            if (way == 1) {
                check("sin dejarla estrecharse (GPa)", sx / g / 1e9, E / (1 - NU * NU) / 1e9, 0.01);
                check("y lo que tira de lado (GPa)", sz / g / 1e9, NU * E / (1 - NU * NU) / 1e9, 0.01);
            }
            if (way == 2) check("en las dos direcciones (GPa)", sx / g / 1e9, E / (1 - NU) / 1e9, 0.01);
            if (way == 3) check("a cortante (GPa)", Math.abs(ss) / g / 1e9, E / 2.6 / 1e9, 0.01);
        }
    }

    /** Las tensiones de una capa en los ejes x y z del mundo, para una chapa tumbada. */
    static double[] tension(Shell s, int e, int layer) {
        double[] f = new double[32], x = new double[12];
        for (int i = 0; i < 4; i++) System.arraycopy(s.x, 3 * s.at[4 * e + i], x, 3 * i, 3);
        Shell.axes(x, f);
        int o = 3 * (Shell.LAYERS * e + layer);
        double a = s.stress[o], b = s.stress[o + 1], c = s.stress[o + 2], px = f[0], pz = f[2], qx = f[3], qz = f[5];
        return new double[]{a * px * px + b * qx * qx + 2 * c * px * qx, a * pz * pz + b * qz * qz + 2 * c * pz * qz, a * px * pz + b * qx * qz + c * (px * qz + pz * qx)};
    }

    /** Un cuarto de cilindro largo con presion por dentro: se abre p r2 / E t, y cada seccion lleva p r / t. Una chapa curva. */
    static void barrel(int n) {
        double r = 2, t = 0.01, p = 1e5;
        Shell s = sheet(n, 4, t, Steel.MILD, 0, (u, v) -> new double[]{r * Math.sin(u * Math.PI / 2), r * Math.cos(u * Math.PI / 2), v * 0.5});
        for (int i = 0; i < s.n; i++) {
            int a = i % (n + 1);
            s.hold(i, (a == 0 ? 1 | 48 : a == n ? 2 | 48 : 0) | (i / (n + 1) == 0 ? 4 | 8 | 16 : 0));
            double area = s.mass[i] / 7850 / t, x = s.x[3 * i], y = s.x[3 * i + 1], d = Math.hypot(x, y);
            s.load[3 * i] = p * area * x / d;
            s.load[3 * i + 1] = p * area * y / d;
        }
        rest(s, Math.sqrt(E / 7850) / r, 20);
        double open = 0;
        for (int i = 0; i < s.n; i++) open += (Math.hypot(s.x[3 * i], s.x[3 * i + 1]) - Math.hypot(s.start[3 * i], s.start[3 * i + 1])) / s.n;
        check("cilindro con presion, " + n + " elementos por cuarto: se abre (mm)", 1000 * open, 1000 * p * r * r / E / t, 0.02);
    }

    /** El cilindro pellizcado de MacNeal y Harder (1985), con los extremos rigidos: la prueba mas dura para una lamina curva. Un octavo, por simetria. */
    static void pinched(int n) {
        double r = 300, long_ = 600, t = 3, young = 3e6;
        Steel soft = new Steel("prueba", young, 1e30, 1e30, 0, 0, 1, 1, 1, 1e-3, false);
        Shell s = sheet(n, n, t, soft, 0, (u, v) -> new double[]{r * Math.sin(u * Math.PI / 2), r * Math.cos(u * Math.PI / 2), v * long_ / 2});
        for (int i = 0; i < s.n; i++) {
            int a = i % (n + 1), b = i / (n + 1);
            // b = 0 es el centro y b = n el extremo, con diafragma. a = 0 es donde aprieta.
            s.hold(i, (a == 0 ? 1 | 16 | 32 : 0) | (a == n ? 2 | 8 | 32 : 0) | (b == 0 ? 4 | 8 | 16 : 0) | (b == n ? 1 | 2 | 32 : 0));
        }
        s.load[1] = -0.25;
        double pulse = Math.sqrt(young / 1e-3) / r * 0.05;
        rest(s, pulse, 25);
        if (System.getProperty("saca") != null && n == 32) try (java.io.PrintWriter o = new java.io.PrintWriter("/tmp/pellizco.csv")) {
            for (int i = 0; i < s.n; i++) o.printf(Locale.ROOT, "%d,%d,%.12g,%.12g,%.12g,%.12g,%.12g,%.12g%n", i % (n + 1), i / (n + 1), s.start[3 * i], s.start[3 * i + 1], s.start[3 * i + 2], s.x[3 * i], s.x[3 * i + 1], s.x[3 * i + 2]);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        check("cilindro pellizcado, " + n + " x " + n + ": baja bajo la carga (1e-5)", -1e5 * (s.x[1] - s.start[1]), 1.8248, n < 24 ? 0.4 : 0.1);
    }

    /** Panel apretado de punta, por Southwell. */
    static void bryan(int n, int longer) {
        double wide = 0.6, t = 0.008, D = E * t * t * t / 12 / (1 - NU * NU), bryan = 4 * Math.PI * Math.PI * D / (wide * wide * t), best = 1e9;
        int nx = n * longer, at = 0;
        for (int m = longer - 1; m <= longer + 1; m++) {
            double[] up = new double[2], load = {0.3, 0.5};
            for (int c = 0; c < 2; c++) {
                int turns = m;
                Shell s = sheet(nx, n, t, Steel.MILD, 0, (u, v) -> new double[]{u * wide * longer, 2e-5 * Math.sin(Math.PI * turns * u) * Math.sin(Math.PI * v), v * wide});
                for (int i = 0; i < s.n; i++) {
                    int x = i % (nx + 1), z = i / (nx + 1);
                    s.hold(i, (x == 0 || x == nx || z == 0 || z == n ? 2 : 0) | (x == 0 ? 1 : 0) | (z == n / 2 && x == 0 ? 4 : 0));
                    if (x == nx) s.load[3 * i] = -load[c] * bryan * t * wide / n * (z == 0 || z == n ? 0.5 : 1);
                }
                double pulse = 19.7 / (wide * wide) * Math.sqrt(D / (7850 * t)) / 1.5;
                rest(s, pulse, 16);
                double sum = 0, all = 0;
                for (int i = 0; i < s.n; i++) {
                    double shape = Math.sin(Math.PI * m * (i % (nx + 1)) / nx) * Math.sin(Math.PI * (i / (nx + 1)) / n);
                    sum += shape * s.x[3 * i + 1];
                    all += shape * shape;
                }
                up[c] = sum / all;
            }
            double g = up[0] / up[1], critical = (load[1] - g * load[0]) / (1 - g), k = m / (double) longer, want = Math.pow(k + 1 / k, 2) / 4;
            check(String.format(Locale.ROOT, "panel de 2,4 x 0,6 con %d elementos de ancho, %d semiondas: pandea con (MPa)", n, m), critical * bryan / 1e6, want * bryan / 1e6, 0.06);
            if (critical < best) {
                best = critical;
                at = m;
            }
        }
        all++;
        if (at != longer) bad++;
        say("  %s la forma mas facil es la de %d semiondas", at == longer ? "bien" : "MAL ", at);
    }

    /** Cede donde dice von Mises: tirando, sin dejarla estrecharse (1,155 veces) y a cortante (0,577). */
    static void yields() {
        for (int way = 0; way < 3; way++) {
            Steel plain = new Steel("sin endurecer", E, 284e6, 284e6, 0, 0, 1, 1, 1, 7850, false);
            Shell s = sheet(2, 2, 0.01, plain, 0, flat(1, 1));
            double g = 0.01, time = 0.05;
            for (int i = 0; i < s.n; i++) {
                double px = s.x[3 * i], pz = s.x[3 * i + 2];
                s.hold(i, way == 0 ? 3 | (i / 3 == 0 ? 4 : 0) : 7);
                s.v[3 * i] = (way == 2 ? g / 2 * pz : g * px) / time;
                s.v[3 * i + 2] = way == 2 ? g / 2 * px / time : 0;
            }
            while (s.time < time) s.advance(0, null);
            double[] f = tension(s, 0, 2);
            check(way == 0 ? "cede tirando (MPa)" : way == 1 ? "cede sin dejarla estrecharse (MPa)" : "cede a cortante (MPa)", Math.abs(f[way == 2 ? 2 : 0]) / 1e6, 284 * (way == 0 ? 1 : way == 1 ? 2 / Math.sqrt(3) : 1 / Math.sqrt(3)), 0.01);
        }
    }

    /** Un trozo suelto que da vueltas: ni gana ni pierde energia, ni nota que gira. */
    static void spinning() {
        Shell s = sheet(8, 8, 0.01, Steel.MILD, 0.3, (u, v) -> new double[]{u, 0.2 * u * u + 0.1 * v * v, v});
        double[] c = new double[3], w = {3, -5, 8};
        double heft = 0;
        for (int i = 0; i < s.n; i++) {
            heft += s.mass[i];
            for (int k = 0; k < 3; k++) c[k] += s.mass[i] * s.x[3 * i + k];
        }
        for (int k = 0; k < 3; k++) c[k] /= heft;
        for (int i = 0; i < s.n; i++) {
            double x = s.x[3 * i] - c[0], y = s.x[3 * i + 1] - c[1], z = s.x[3 * i + 2] - c[2];
            s.v[3 * i] = w[1] * z - w[2] * y;
            s.v[3 * i + 1] = w[2] * x - w[0] * z;
            s.v[3 * i + 2] = w[0] * y - w[1] * x;
            System.arraycopy(w, 0, s.w, 3 * i, 3);
        }
        double e = s.kinetic(), t0 = turning(s, c)[0], t1 = turning(s, c)[1], t2 = turning(s, c)[2];
        while (s.time < 1) s.advance(0, null);
        double[] now = turning(s, c);
        check("un trozo suelto dando vueltas 1 s: energia (kJ)", s.kinetic() / 1000, e / 1000, 0.01);
        check("y su momento de giro", Math.sqrt(now[0] * now[0] + now[1] * now[1] + now[2] * now[2]), Math.sqrt(t0 * t0 + t1 * t1 + t2 * t2), 0.001);
        say("       lo que se ha torcido la direccion de ese momento: %.4f grados", Math.toDegrees(Math.acos(Math.min(1, (now[0] * t0 + now[1] * t1 + now[2] * t2) / Math.sqrt((now[0] * now[0] + now[1] * now[1] + now[2] * now[2]) * (t0 * t0 + t1 * t1 + t2 * t2))))));
    }

    static double[] turning(Shell s, double[] c) {
        double[] out = new double[3];
        for (int i = 0; i < s.n; i++) {
            double x = s.x[3 * i] - c[0], y = s.x[3 * i + 1] - c[1], z = s.x[3 * i + 2] - c[2], a = s.mass[i] * s.v[3 * i], b = s.mass[i] * s.v[3 * i + 1], d = s.mass[i] * s.v[3 * i + 2];
            out[0] += y * d - z * b + s.inertia[i] * s.w[3 * i];
            out[1] += z * a - x * d + s.inertia[i] * s.w[3 * i + 1];
            out[2] += x * b - y * a + s.inertia[i] * s.w[3 * i + 2];
        }
        return out;
    }

    public static void main(String[] a) {
        String what = a.length == 0 ? "psycbnv" : a[0];
        if (what.contains("p")) plane();
        if (what.contains("y")) yields();
        if (what.contains("s")) {
            for (int n : new int[]{4, 8, 16, 32}) square(n, false, 0);
            for (int n : new int[]{4, 8, 16, 32}) square(n, true, 0);
            square(16, false, 0.25);
            square(16, true, 0.25);
            for (int n : new int[]{8, 16}) corners(n);
        }
        if (what.contains("c")) for (int n : new int[]{8, 16, 32}) barrel(n);
        if (what.contains("n")) for (int n : new int[]{8, 16, 32, 48}) pinched(n);
        if (what.contains("b")) for (int n : new int[]{4, 8, 16}) bryan(n, 4);
        if (what.contains("v")) spinning();
        say("%d de %d", all - bad, all);
    }
}
