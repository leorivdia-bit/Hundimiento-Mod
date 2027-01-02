package com.leorivdia.hundimiento.core;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Los ensayos de laboratorio de Panel, ahora con elementos de lamina. No se ajusta nada: del acero solo entra su curva de traccion. */
public final class Punzon {
    static double[] punch(Panel.Test t, double cell, double speed, String csv) throws Exception {
        int nx = 2 * (int) Math.round(t.long_() / cell / 2), nz = 2 * (int) Math.round(t.wide() / cell / 2), tall = t.bars().length == 0 ? 0 : Math.max(2, (int) Math.round(t.tall() / cell));
        double sx = t.long_() / nx, sz = t.wide() / nz, sy = tall == 0 ? 0 : t.tall() / tall;
        List<double[]> p = new ArrayList<>();
        List<int[]> q = new ArrayList<>();
        List<Double> thick = new ArrayList<>();
        List<Steel> steel = new ArrayList<>();
        for (int z = 0; z <= nz; z++) for (int x = 0; x <= nx; x++) p.add(new double[]{(x - nx / 2.0) * sx, 0, (z - nz / 2.0) * sz});
        for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int o = x + z * (nx + 1);
            q.add(new int[]{o, o + 1, o + nx + 2, o + nx + 1});
            thick.add(t.thick());
            steel.add(t.steel());
        }
        int skin = q.size();
        for (double b : t.bars()) {
            int z = nz / 2 + (int) Math.round(b / sz), base = p.size();
            for (int y = 1; y <= tall; y++) for (int x = 0; x <= nx; x++) p.add(new double[]{(x - nx / 2.0) * sx, -y * sy, (z - nz / 2.0) * sz});
            for (int y = 0; y < tall; y++) for (int x = 0; x < nx; x++) {
                int a = y == 0 ? x + z * (nx + 1) : base + (y - 1) * (nx + 1) + x, c = base + y * (nx + 1) + x;
                q.add(new int[]{a, a + 1, c + 1, c});
                thick.add(t.barThick());
                steel.add(t.barSteel());
            }
        }
        double[] at = new double[3 * p.size()], h = new double[q.size()];
        int[] quads = new int[4 * q.size()];
        for (int i = 0; i < p.size(); i++) System.arraycopy(p.get(i), 0, at, 3 * i, 3);
        for (int e = 0; e < q.size(); e++) {
            System.arraycopy(q.get(e), 0, quads, 4 * e, 4);
            h[e] = thick.get(e);
        }
        Shell s = new Shell(at, quads, h, steel.toArray(new Steel[0]));
        s.tears = true;
        for (int i = 0; i < s.n; i++) if (Math.abs(Math.abs(s.x[3 * i]) - t.long_() / 2) < 1e-9 || Math.abs(Math.abs(s.x[3 * i + 2]) - t.wide() / 2) < 1e-9) s.hold(i, 63);
        double deep = 0, work = 0, most = 0, last = 0, torn = -1, tornWork = 0, next = 0, rub = 0;
        StringBuilder curve = new StringBuilder();
        double top = 0;
        while (deep < 0.5 * t.wide()) {
            double cy = t.c() - deep;
            double[] push = new double[2];
            s.advance(30, () -> {
                for (int i = 0; i < s.n; i++) {
                    int k = 3 * i;
                    double dx = s.x[k], dy = s.x[k + 1] - cy, dz = s.x[k + 2], r = Math.sqrt(dx * dx / (t.a() * t.a()) + dz * dz / (t.b() * t.b()) + dy * dy / (t.c() * t.c()));
                    if (r >= 1) continue;
                    double ax = dx / (t.a() * t.a()), ay = dy / (t.c() * t.c()), az = dz / (t.b() * t.b()), l = Math.sqrt(ax * ax + ay * ay + az * az), d = (1 - r) * r / l;
                    ax /= l;
                    ay /= l;
                    az /= l;
                    double vx = s.v[k], vy = s.v[k + 1] + speed, vz = s.v[k + 2], in = vx * ax + vy * ay + vz * az, add = Math.min(d / (40 * s.step), 0.1 * speed) - in;
                    if (add <= 0) continue;
                    vx -= in * ax;
                    vy -= in * ay;
                    vz -= in * az;
                    double run = Math.sqrt(vx * vx + vy * vy + vz * vz), rubs = run < 1e-9 ? 0 : Math.min(t.rub() * add, run) / run, gy = add * ay - rubs * vy;
                    s.v[k] += add * ax - rubs * vx;
                    s.v[k + 1] += gy;
                    s.v[k + 2] += add * az - rubs * vz;
                    push[0] -= s.mass[i] * gy / s.step;
                }
            });
            deep += speed * s.step;
            work += push[0] * speed * s.step;
            last += (push[0] - last) * Math.min(1, s.step * speed / 0.002);
            if (last > most) {
                most = last;
                top = deep;
            }
            if (torn < 0 && s.splits > 0) {
                torn = deep;
                tornWork = work;
            }
            if (deep >= next) {
                curve.append(String.format(Locale.ROOT, "%.2f,%.3f,%.4f,%.3f%n", 1000 * deep, last / 1000, work / 1000, s.cracked()));
                next += t.wide() / 100;
            }
            if (torn >= 0 && last < 0.5 * most) break;
        }
        if (csv != null) try (PrintWriter o = new PrintWriter(csv + ".csv")) {
            o.print("mm,kN,kJ,grieta_m\n" + curve);
        }
        if (csv != null) save(s, csv + ".bin", skin);
        System.out.printf(Locale.ROOT, "%-34s malla %4.1f mm: se rasga a %5.1f mm%s; fuerza mayor %6.1f kN a %.1f mm%s; %.1f kJ al rasgarse; reloj de arena %.1f %% del trabajo, movimiento %.2f %%; %d nudos abiertos, grieta %.2f m%n", t.name(), 1000 * cell, 1000 * torn, t.seenDepth() > 0 ? String.format(Locale.ROOT, " (ensayo %.1f, %+.0f %%)", 1000 * t.seenDepth(), 100 * (torn / t.seenDepth() - 1)) : "",
                most / 1000, 1000 * top, t.seenForce() > 0 ? String.format(Locale.ROOT, " (ensayo %.1f, %+.0f %%)", t.seenForce() / 1000, 100 * (most / t.seenForce() - 1)) : "", tornWork / 1000, 100 * Shell.sum(s.sandy) / work, 100 * s.kinetic() / work, s.splits, s.cracked());
        return new double[]{torn, most};
    }

    /** Nudos, elementos, espesor y lo que ha cedido, para dibujarlo. */
    static void save(Shell s, String file, int skin) throws Exception {
        try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(file)))) {
            o.writeInt(s.n);
            o.writeInt(s.m);
            o.writeInt(skin);
            for (int i = 0; i < 3 * s.n; i++) o.writeFloat((float) s.x[i]);
            for (int i = 0; i < 4 * s.m; i++) o.writeInt(s.at[i]);
            for (int e = 0; e < s.m; e++) o.writeFloat((float) s.thick[e]);
            for (int e = 0; e < s.m; e++) o.writeFloat((float) s.drawn[Shell.LAYERS * e + 2]);
        }
    }

    public static void main(String[] a) throws Exception {
        int k = Integer.parseInt(a[0]);
        double cell = Double.parseDouble(a[1]);
        long t = System.nanoTime();
        punch(Panel.TESTS[k], cell, a.length > 2 ? Double.parseDouble(a[2]) : 1, "/tmp/est/verdad/lamina_" + k + "_" + a[1]);
        System.out.printf("   %d s%n", (System.nanoTime() - t) / 1_000_000_000L);
    }
}
