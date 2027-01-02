package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Compara el agua del mod con las formulas de los libros de hidraulica. Sale una tabla: cosa, valor real, valor del mod y desviacion. */
public final class Medidas {
    static int rows, good;
    static double sum;

    static void row(String what, double real, double mod, String unit) {
        double off = Math.abs(mod - real) / Math.abs(real) * 100;
        rows++;
        sum += off;
        if (off <= 5) good++;
        System.out.printf(Locale.ROOT, "%-62s real %8.3f  mod %8.3f %-5s desvio %5.1f%%%n", what, real, mod, unit, off);
    }

    /** Una sala rectangular cerrada, de largo x, ancho z y alto y por dentro. */
    static HullLayout box(int lx, int ly, int lz) {
        HullGrid g = new HullGrid(0, 0, 0, lx + 4, ly + 4, lz + 4);
        for (int x = 1; x <= lx + 2; x++) for (int y = 1; y <= ly + 2; y++) for (int z = 1; z <= lz + 2; z++)
            if (x == 1 || y == 1 || z == 1 || x == lx + 2 || y == ly + 2 || z == lz + 2) solid(g, x, y, z);
        return HullAnalyzer.analyze(g);
    }

    static void solid(HullGrid g, int x, int y, int z) {
        int i = g.index(x, y, z);
        g.mask[i] = 0;
        g.solid[i] = HullGrid.packVolume(1);
    }

    static Fluid fluid(HullLayout l, double ux, double uy, double uz) {
        double n = Math.sqrt(ux * ux + uy * uy + uz * uz);
        return Fluid.of(l, 1, ux / n, uy / n, uz / n, -1);
    }

    static final double DT = 0.025, G = 9.81;

    /** Rotura de presa sobre agua: Stoker. Devuelve altura del escalon y velocidad del frente. */
    static double[] stoker(double hl, double hr) {
        double lo = hr, hi = hl;
        for (int k = 0; k < 80; k++) {
            double h = (lo + hi) / 2;
            // Velocidad detras de la onda por un lado y por el otro.
            double a = 2 * (Math.sqrt(G * hl) - Math.sqrt(G * h)), b = (h - hr) * Math.sqrt(G * (h + hr) / (2 * h * hr));
            if (a > b) lo = h;
            else hi = h;
        }
        double h = (lo + hi) / 2, v = 2 * (Math.sqrt(G * hl) - Math.sqrt(G * h));
        return new double[]{h, h * v / (h - hr), v};
    }

    static void dam(double hl, double hr) {
        Fluid f = fluid(box(120, 6, 1), 0, 1, 0);
        int mid = 60;
        f.slick = true;
        for (int i = 0; i < f.count; i++) f.depth[i] = f.before[i] = (float) (f.u[i] - 2 < mid ? hl : hr);
        double t = 0;
        double x1 = 0, x2 = 0;
        double[] at = new double[120];
        double plateau = 0, speed = 0;
        for (int k = 1; k <= 200; k++) {
            f.step(DT);
            f.currents();
            t += DT;
            for (int i = 0; i < f.count; i++) at[f.u[i] - 2] = f.depth[i];
            double front = 0, half = hr + 0.5 * (stoker(hl, hr)[0] - hr);
            for (int x = 119; x > 0; x--) if (at[x - 1] >= half && at[x] < half) {
                front = x - 0.5 + (at[x - 1] - half) / Math.max(1e-6, at[x - 1] - at[x]);
                break;
            }
            if (k == 100) x1 = front;
            if (k == 200) {
                x2 = front;
                plateau = at[(int) Math.min(118, mid + 0.45 * (front - mid))];
                for (int i = 0; i < f.count; i++) if (f.u[i] - 2 == (int) (mid + 0.45 * (front - mid))) speed = f.su[i];
            }
        }
        double[] s = stoker(hl, hr);
        String name = String.format(Locale.ROOT, "presa que revienta, %.1f m sobre %.1f m", hl, hr);
        row(name + ": altura de la ola", s[0], plateau, "m");
        row(name + ": velocidad de la ola", s[1], (x2 - x1) / (100 * DT), "m/s");
        row(name + ": velocidad del agua detras", s[2], speed, "m/s");
    }

    /** Agua que va y viene en una sala: periodo de Merian y lo que tarda en calmarse. */
    static void seiche(int length, double h) {
        Fluid f = fluid(box(length, 6, 3), 0, 1, 0);
        for (int i = 0; i < f.count; i++) f.depth[i] = f.before[i] = (float) (h + 0.05 * h * Math.cos(Math.PI * (f.u[i] - 2 + 0.5) / length));
        double last = 0, first = 0, now = 0, peak0 = 0, peakN = 0;
        int crossings = 0;
        double t = 0, tFirst = 0, tLast = 0, amp = 0;
        java.util.List<Double> peaks = new java.util.ArrayList<>();
        for (int k = 0; k < 40 * 60; k++) {
            double a = 0;
            for (int i = 0; i < f.count; i++) if (f.u[i] == 2) a = f.depth[i] - h;
            if (k > 0 && last * a < 0) {
                double tc = t - DT * Math.abs(a) / (Math.abs(a) + Math.abs(last));
                if (crossings++ == 0) tFirst = tc;
                tLast = tc;
                peaks.add(amp);
                amp = 0;
            }
            amp = Math.max(amp, Math.abs(a));
            last = a;
            f.step(DT);
            t += DT;
            if (crossings >= 13) break;
        }
        double period = 2 * (tLast - tFirst) / (crossings - 1), decay = Math.log(peaks.get(1) / peaks.get(peaks.size() - 1)) / (Math.PI * (peaks.size() - 2));
        // Con la dispersion de ondas de verdad.
        double kk = Math.PI / length, real = 2 * Math.PI / Math.sqrt(G * kk * Math.tanh(kk * h));
        row(String.format(Locale.ROOT, "vaiven en una sala de %d m con %.1f m de agua: periodo", length, h), real, period, "s");
        System.out.printf(Locale.ROOT, "%-62s amortiguamiento %.2f%% (en tanques reales, del 0,5 al 3%%)%n", "", 100 * decay);
    }

    /** Agua que baja por un suelo inclinado: velocidad a la que se estabiliza, Manning. */
    static void slope(double degrees, double h) {
        double a = Math.toRadians(degrees);
        Fluid f = fluid(box(100, 6, 1), -Math.sin(a), Math.cos(a), 0);
        double t = 0, v = 0;
        for (int k = 0; k < 800; k++) {
            for (int i = 0; i < f.count; i++) if (f.u[i] == 2) {
                f.depth[i] = (float) h;
                f.pour(i, 0, 0, 0);
            } else if (f.u[i] > 98) f.depth[i] = 0;
            f.step(DT);
            f.currents();
        }
        double dep = 0;
        for (int i = 0; i < f.count; i++) if (f.u[i] == 70) {
            v = f.su[i];
            dep = f.depth[i];
        }
        System.out.printf(Locale.ROOT, "suelo a %.0f grados: %.2f m/s con %.3f m de agua; Manning n=0.02 daria %.2f, n=0.03 %.2f%n", degrees, v, dep, Math.pow(dep, 2 / 3.0) * Math.sqrt(Math.sin(a)) / 0.02, Math.pow(dep, 2 / 3.0) * Math.sqrt(Math.sin(a)) / 0.03);
    }

    /** Un chorro que entra por una esquina de una sala: hace girar el agua? */
    static void swirl() {
        Fluid f = fluid(box(14, 6, 14), 0, 1, 0);
        for (int i = 0; i < f.count; i++) f.depth[i] = f.before[i] = 0.8f;
        for (int k = 0; k < 400; k++) {
            for (int i = 0; i < f.count; i++) {
                if (f.u[i] == 2 && f.v[i] >= 2 && f.v[i] <= 3) f.pour(i, 0.05, 4, 0);
                if (f.u[i] == 2 && f.v[i] >= 13) f.draw(i, 0.05);
            }
            f.step(DT);
            f.currents();
        }
        double spin = 0, fast = 0;
        for (int i = 0; i < f.count; i++) {
            double x = f.u[i] - 8.5, z = f.v[i] - 8.5;
            spin += (x * f.sv[i] - z * f.su[i]) / f.count;
            fast = Math.max(fast, Math.hypot(f.su[i], f.sv[i]));
        }
        StringBuilder b = new StringBuilder();
        for (int z = 2; z < 16; z += 2) {
            for (int x = 2; x < 16; x += 2) for (int i = 0; i < f.count; i++) if (f.u[i] == x && f.v[i] == z) b.append(String.format(Locale.ROOT, "%5.1f,%4.1f", f.su[i], f.sv[i]));
            b.append('\n');
        }
        for (int z = 2; z < 16; z += 2) {
            for (int x = 2; x < 16; x += 2) for (int i = 0; i < f.count; i++) if (f.u[i] == x && f.v[i] == z) b.append(String.format(Locale.ROOT, "%6.2f", f.foam[i]));
            b.append('\n');
        }
        System.out.printf(Locale.ROOT, "chorro de lado en una sala: giro medio %.3f, mayor velocidad %.2f%n%s", spin, fast, b);
    }

    public static void main(String[] args) {
        dam(2, 0.5);
        dam(3, 1);
        dam(2, 0.1);
        seiche(12, 1);
        seiche(20, 2);
        seiche(8, 0.5);
        slope(5, 0.3);
        slope(15, 0.2);
        swirl();
        System.out.printf(Locale.ROOT, "%n%d de %d a menos del 5%%; desvio medio %.1f%%%n", good, rows, sum / rows);
    }
}
