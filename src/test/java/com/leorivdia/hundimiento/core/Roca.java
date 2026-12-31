package com.leorivdia.hundimiento.core;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Locale;

/** La roca contra el costado, con laminas: el mismo caso que Informe nueve. */
public final class Roca {
    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    static void rake(double size) throws Exception {
        long t0 = System.nanoTime();
        Yard y = Yard.patch(Steel.MILD, size);
        Shell s = y.build();
        s.tears = true;
        s.contact = !Boolean.getBoolean("sinchoque");
        s.speed = new double[s.m];
        double heft = 0, steel = 0;
        for (int i = 0; i < s.n; i++) {
            heft += s.mass[i];
            if (s.x[3 * i] < 1e-6 || s.x[3 * i] > 3.6 - 1e-6 || s.x[3 * i + 1] < 1e-6 || s.x[3 * i + 1] > 2.4 - 1e-6) s.hold(i, 63);
        }
        double in = 0.45, run = 0.9, speed = 2, r = 0.45, went = 0, work = 0, rub = 0, hit = 0, most = 0, torn = -1, tornWork = 0, next = 0, last = 0;
        StringBuilder csv = new StringBuilder("cm,empuje_MN,trabajo,plastica,elastica,rozamiento,choque,entre_chapas,arena,cinetica,grieta_m,espesor_min\n");
        while (went < in + run) {
            double d = Math.min(went, in), cx = 1.5 + 0.0 + Math.max(0, went - in);
            boolean slide = went > in;
            double[] q = new double[3];
            s.advance(0, () -> System.arraycopy(s.press(Tres.ball(cx, 1.2, d - r, r), slide ? speed : 0, 0, slide ? 0 : speed, 0.3), 0, q, 0, 3));
            went += speed * s.step;
            work += (slide ? q[0] : q[2]) * speed * s.step;
            rub = s.rubbed;
            hit = s.struck;
            last += (q[2] - last) * Math.min(1, s.step * speed / 0.004);
            most = Math.max(most, last);
            if (torn < 0 && s.splits > 0) {
                torn = went;
                tornWork = work;
            }
            if (went >= next) {
                if (System.getProperty("ver") != null) say("%.1f cm %.2f MN splits %d kin %.3g vmax %.3g paso %.3g near %d %d s", 100 * went, last / 1e6, s.splits, s.kinetic(), Arrays.stream(s.v).max().orElse(0), s.step, s.close(), (System.nanoTime() - t0) / 1_000_000_000L);
                double keep = Shell.sum(s.stored);
                csv.append(String.format(Locale.ROOT, "%.1f,%.4f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.3f,%.3f%n", 100 * went, last / 1e6, work / 1e6, (Shell.sum(s.spent) - keep) / 1e6, keep / 1e6, rub / 1e6, hit / 1e6, s.knocked / 1e6, Shell.sum(s.sandy) / 1e6, s.kinetic() / 1e6, s.cracked(), 1000 * Arrays.stream(s.thick).min().orElse(0)));
                next += 0.01;
            }
        }
        double keep = Shell.sum(s.stored), plastic = Shell.sum(s.spent) - keep, sand = Shell.sum(s.sandy), kin = s.kinetic(), all = plastic + keep + rub + hit + s.knocked + sand + kin + s.damped;
        for (int e = 0; e < s.m; e++) steel += Steel.MILD.density * s.area[e] * s.gauge[e];
        say("laminas de %4.1f cm: %d elementos, paso %.4f ms; se rasga a %.1f cm con %.3f MJ; fuerza mayor %.2f MN; trabajo %.3f MJ = plastica %.3f + elastica %.3f + rozamiento %.3f + choque con la roca %.3f + entre chapas %.3f + reloj de arena %.3f + movimiento %.4f = %.3f (%+.2f %%); grieta %.2f m, %d nudos abiertos, %d elementos perdidos; lo mas fino %.1f mm; pesa %.1f kg y sus chapas %.1f; %d s", 100 * size, s.m, 1000 * s.step, 100 * torn, tornWork / 1e6, most / 1e6,
                work / 1e6, plastic / 1e6, keep / 1e6, rub / 1e6, hit / 1e6, s.knocked / 1e6, sand / 1e6, kin / 1e6, all / 1e6, 100 * (all / work - 1), s.cracked(), s.splits, s.spoils, 1000 * Arrays.stream(s.thick).min().orElse(0), heft, steel, (System.nanoTime() - t0) / 1_000_000_000L);
        String name = "/tmp/est/verdad/roca_" + Math.round(1000 * size);
        try (PrintWriter o = new PrintWriter(name + ".csv")) {
            o.print(csv);
        }
        int skin = 0;
        for (int p : y.part) if (p == 0) skin++;
        Punzon.save(s, name + ".bin", skin);
    }

    public static void main(String[] a) throws Exception {
        for (String c : a) rake(Double.parseDouble(c));
    }
}
