package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Paneles de chapa con refuerzos resueltos a su tamano de verdad, contra ensayos publicados. */
public final class Panel {
    /** S235JR del ensayo de Alsos y Amdahl (2009): limite 285 MPa, K = 740, n = 0,24. Despacio, asi que sin prisa. */
    static final Steel PLATE = new Steel("S235JR", 210e9, 285e6, 740e6, 0.24, 0, 1, 0.20, 0.30, 7850, false);
    static final Steel BAR = new Steel("S235JR refuerzo", 210e9, 340e6, 760e6, 0.225, 0, 1, 0.19, 0.30, 7850, false);

    /** SPHC de 1,9 mm: Swift con A = 624,2 MPa, e0 = 0,0006 y n = 0,194 (Applied Sciences 11(9), 3774, 2021). Su limite medido, 312,7 MPa, dura todo un escalon del 2,8 %. */
    static final Steel SPHC = new Steel("SPHC", 200e9, 312.7e6, 624.2e6, 0.194, 0, 1, 0.194, 0.30, 7850, false);

    /** Un ensayo: ancho y largo libres, espesor, alto y espesor de las pletinas y a que distancia del centro van, y los semiejes del punzon. */
    record Test(String name, Steel steel, Steel barSteel, double long_, double wide, double thick, double tall, double barThick, double[] bars, double a, double b, double c, double rub, double seenForce, double seenDepth) {
    }

    static final Test[] TESTS = {
            new Test("Alsos, sin pletinas", PLATE, BAR, 1.2, 0.72, 0.005, 0.12, 0.006, new double[]{}, 0.2, 0.2, 0.2, 0.3, 0, 0),
            new Test("Alsos, 1 pletina", PLATE, BAR, 1.2, 0.72, 0.005, 0.12, 0.006, new double[]{0}, 0.2, 0.2, 0.2, 0.3, 0, 0.170),
            new Test("Alsos, 2 pletinas", PLATE, BAR, 1.2, 0.72, 0.005, 0.12, 0.006, new double[]{-0.12, 0.12}, 0.2, 0.2, 0.2, 0.3, 0, 0),
            new Test("SPHC, sin pletina", SPHC, SPHC, 0.6, 0.6, 0.0019, 0.025, 0.0019, new double[]{}, 0.05, 0.05, 0.025, 0.23, 82.8e3, 0.0724),
            new Test("SPHC, 1 pletina", SPHC, SPHC, 0.6, 0.6, 0.0019, 0.025, 0.0019, new double[]{0}, 0.05, 0.05, 0.025, 0.23, 97.6e3, 0.0719),
            new Test("SPHC, sin pletina, punzon alargado", SPHC, SPHC, 0.6, 0.6, 0.0019, 0.025, 0.0019, new double[]{}, 0.05, 0.025, 0.025, 0.23, 82.8e3, 0.0724),
            new Test("SPHC, 1 pletina, punzon alargado", SPHC, SPHC, 0.6, 0.6, 0.0019, 0.025, 0.0019, new double[]{0}, 0.05, 0.025, 0.025, 0.23, 97.6e3, 0.0719)};

    /** Devuelve hasta donde baja el punzon antes de que se rasgue la chapa, la energia, la fuerza mayor y donde. */
    static double[] punch(Test t, double cell, boolean loud) {
        int nx = 2 * (int) Math.round(t.long_ / cell / 2) + 1, nz = 2 * (int) Math.round(t.wide / cell / 2) + 1, tall = Math.max(1, (int) Math.round(t.tall / cell)), mid = nz / 2;
        List<int[]> cells = new ArrayList<>();
        for (int x = 0; x < nx; x++) for (int z = 0; z < nz; z++) {
            cells.add(new int[]{x, 0, z});
            for (double b : t.bars) if (z == mid + Math.round(b / cell)) for (int y = 1; y <= tall; y++) cells.add(new int[]{x, -y, z});
        }
        int[] flat = new int[3 * cells.size()];
        for (int i = 0; i < cells.size(); i++) System.arraycopy(cells.get(i), 0, flat, 3 * i, 3);
        Frame.Plate skin = Frame.Plate.bare(t.steel, t.thick, 4 * t.thick), bar = Frame.Plate.bare(t.barSteel, t.barThick * t.tall / (tall * cell), 4 * t.barThick);
        Frame f = Frame.of(flat, new Frame.Source() {
            public Frame.Plate plate(int x, int y, int z) {
                return y == 0 ? skin : bar;
            }

            public double mass(int x, int y, int z) {
                return Double.parseDouble(System.getProperty("masa", "1")) * 7850 * cell * cell * t.thick * 1.2;
            }
        }, cell);
        for (int i = 0; i < f.n; i++) if (f.cx[i] == 0 || f.cx[i] == nx - 1 || f.cz[i] == 0 || f.cz[i] == nz - 1) f.hold(i, 15);
        double px = nx * cell / 2, pz = nz * cell / 2, top = cell / 2, speed = t.long_ < 1 ? 0.5 : 1, work = 0, most = 0, mostAt = 0, breakAt = -1, breakWork = 0, last = 0, next = 0;
        while (speed * f.time < 0.5 * t.wide) {
            double deep = speed * f.time, cy = top + t.c - deep;
            double[] push = new double[1];
            f.advance(() -> {
            for (int i = 0; i < f.v.length; i++) f.v[i] *= 1 - 40 * f.step;
            // El punzon no rebota: el nudo que se le mete pasa a llevar su velocidad, y la fuerza es la que hace falta para eso.
            for (int i = 0; i < f.n; i++) {
                int k = 3 * i;
                if (f.cy[i] < 0) continue;
                double dx = f.x[k] - px, dy = f.x[k + 1] - cy, dz = f.x[k + 2] - pz, q = Math.sqrt(dx * dx / (t.a * t.a) + dz * dz / (t.b * t.b) + dy * dy / (t.c * t.c));
                if (q >= 1) continue;
                double nx_ = dx / (t.a * t.a), ny = dy / (t.c * t.c), nz_ = dz / (t.b * t.b), l = Math.sqrt(nx_ * nx_ + ny * ny + nz_ * nz_), d = (1 - q) * q / l;
                nx_ /= l;
                ny /= l;
                nz_ /= l;
                double vx = f.v[k], vy = f.v[k + 1] + speed, vz = f.v[k + 2], in = vx * nx_ + vy * ny + vz * nz_, add = Math.min(d / (40 * f.step), 0.1 * speed) - in;
                if (add <= 0) continue;
                vx -= in * nx_;
                vy -= in * ny;
                vz -= in * nz_;
                double run = Math.sqrt(vx * vx + vy * vy + vz * vz), rub = run < 1e-9 ? 0 : Math.min(t.rub * add, run) / run, ay = add * ny - rub * vy;
                f.v[k] += add * nx_ - rub * vx;
                f.v[k + 1] += ay;
                f.v[k + 2] += add * nz_ - rub * vz;
                push[0] -= f.mass[i] * ay / f.step;
            }
            });
            double force = push[0];
            last += (force - last) * Math.min(1, f.step * speed / 0.002);
            work += force * speed * f.step;
            if (last > most) {
                most = last;
                mostAt = deep;
            }
            if (breakAt < 0) for (int q = 0; q < f.m; q++) if (f.cut[q] && f.cy[f.a[q]] == 0 && f.axis[q] != 1) {
                breakAt = deep;
                breakWork = work;
                break;
            }
            if (loud && deep >= next) {
                System.out.printf(Locale.ROOT, "%.1f %.2f %.2f%n", 1000 * deep, last / 1000, work / 1000);
                next += t.wide / 72;
            }
            if (breakAt >= 0 && last < 0.6 * most || last < 0.3 * most) break;
        }
        System.out.printf(Locale.ROOT, "%-34s malla %4.1f mm: se rasga a %5.1f mm%s, fuerza mayor %6.1f kN%s, %.1f kJ%n", t.name, 1000 * cell, 1000 * breakAt, t.seenDepth > 0 ? String.format(Locale.ROOT, " (ensayo %.1f, %+.0f %%)", 1000 * t.seenDepth, 100 * (breakAt / t.seenDepth - 1)) : "", most / 1000,
                t.seenForce > 0 ? String.format(Locale.ROOT, " (ensayo %.1f, %+.0f %%)", t.seenForce / 1000, 100 * (most / t.seenForce - 1)) : "", breakWork / 1000);
        return new double[]{breakAt, breakWork, most, mostAt, f.time};
    }

    public static void main(String[] a) {
        if (a.length == 1) {
            for (int k = 3; k < 7; k++) punch(TESTS[k], 0.0085, false);
            return;
        }
        if (a.length > 1) {
            punch(TESTS[Integer.parseInt(a[0])], Double.parseDouble(a[1]), a.length > 2);
            return;
        }
        java.util.stream.IntStream.range(0, TESTS.length).parallel().forEach(k -> {
            for (double c : TESTS[k].long_ > 1 ? new double[]{0.04, 0.03, 0.024} : new double[]{0.0125, 0.0085}) punch(TESTS[k], c, false);
        });
    }
}
