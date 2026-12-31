package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.Locale;

/** Las cinco cosas que vigilar del prototipo: cuadernas, cubiertas, pliegues, conexiones y que lo que se ve no toque lo que se calcula. */
public final class Cinco {
    static final String[] NAMES = {"chapa", "cuadernas", "bularcama", "palmejares", "cubiertas", "baos", "puntales"};

    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    // ---------------------------------------------------------------- 1

    /** Una cuaderna con su franja de chapa de 60 cm, apoyada en las puntas y empujada por fuera con una carga repartida. */
    static void frame(int r, boolean tee) {
        Steel steel = Steel.MILD.fine();
        double s = 0.15 / r;
        Banco b = new Banco(s, steel);
        int ny = 30 * r + 1, x0 = 2 * r;
        b.sheet(Banco.SHELL, 2, 0.012, 0, 4 * r, 0, ny - 1, 0, 0).sheet(Banco.FRAME, 0, 0.010, x0, x0, 0, ny - 1, 1, 2 * r).sheet(Banco.FRAME, 2, 0.012, tee ? x0 - r : x0 + 1, x0 + r, 0, ny - 1, 2 * r, 2 * r);
        b.build(1, 1);
        Frame f = b.f;
        f.even();
        f.contact = false;
        double long_ = (ny - 1) * s;
        for (int i = 0; i < f.n; i++) {
            int how = 0;
            if (b.part[i] == 0) how |= 1;
            if (f.cy[i] == 0 || f.cy[i] == ny - 1) how |= 4;
            f.hold(i, how);
        }
        // La seccion, con las medidas del dibujo: chapa, alma y ala, cada una por su linea media.
        double wp = (4 * r + 1) * s, high = 2 * r * s, wf = tee ? (2 * r + 1) * s : (r + 0.5) * s;
        double[][] bits = {{wp * 0.012, 0, 0}, {high * 0.010, high / 2, high * high / 12}, {wf * 0.012, high, 0}};
        double a = 0, z = 0;
        for (double[] q : bits) {
            a += q[0];
            z += q[0] * q[1];
        }
        z /= a;
        double inertia = 0;
        for (double[] q : bits) inertia += q[0] * (q[2] + (q[1] - z) * (q[1] - z));
        // Eje plastico: reparte el area en dos mitades. Aqui cae en el alma o en la chapa.
        double half = a / 2, cut = Math.max(0, (half - bits[0][0]) / 0.010), zp = bits[0][0] * cut + 0.010 * (cut * cut + (high - cut) * (high - cut)) / 2 + bits[2][0] * (high - cut);
        double limit = 8 * zp * steel.yield / (long_ * long_), web = high * 0.010;
        double w = 0.3 * limit;
        push(b, w, ny);
        double until = 0.12;
        while (f.time < until) b.advance(260, null);
        double mid = 0;
        int n = 0;
        // Se mide al pie de la cuaderna: la chapa de los lados se comba ademas por su cuenta.
        for (int i = 0; i < f.n; i++) if (b.part[i] == 0 && f.cx[i] == x0 && f.cy[i] == (ny - 1) / 2) {
            mid += f.x[3 * i + 2] - s / 2;
            n++;
        }
        mid /= n;
        double want = 5 * w * Math.pow(long_, 4) / (384 * steel.young * inertia) + w * long_ * long_ / (8 * web * steel.young / 2.6);
        double held = 0, slope = 0;
        // Se sube la carga despacio hasta que se hunde.
        double ramp = limit / 0.5, start = f.time;
        String curve = "";
        double nextAt = 0.02;
        double at50 = 0;
        while (f.time - start < 1.5) {
            double now = w + ramp * (f.time - start);
            push(b, now, ny);
            b.advance(150, null);
            double low = 0;
            for (int i = 0; i < f.n; i++) if (b.part[i] == 0 && f.cy[i] == (ny - 1) / 2) low = Math.max(low, f.x[3 * i + 2] - s / 2);
            if (low > nextAt) {
                curve += String.format(Locale.ROOT, " %.0f cm: %.2f;", 100 * low, now / limit);
                nextAt += 0.04;
            }
            if (at50 == 0 && low > long_ / 50) at50 = now / limit;
            if (low > 0.3) break;
        }
        double tilt = 0;
        for (int i = 0; i < f.n; i++) if (f.cz[i] == 2 * r && f.cx[i] == x0 && f.cy[i] == (ny - 1) / 2) tilt = Math.abs(f.x[3 * i] - (x0 + 0.5) * s);
        say("   %s, piezas de %4.1f cm: flecha %.2f mm, la formula da %.2f (%+.0f %%); al hundirse un cincuentavo de su largo lleva %.2f veces su carga plastica; carga segun lo hundida:%s el ala se ha ido de lado %.0f cm", tee ? "en T" : "en L", 100 * s, 1000 * mid, 1000 * want, 100 * (mid / want - 1), at50, curve, 100 * tilt);
    }

    private static void push(Banco b, double w, int ny) {
        Frame f = b.f;
        int wide = 0;
        for (int i = 0; i < f.n; i++) if (b.part[i] == 0 && f.cy[i] == 1) wide++;
        for (int i = 0; i < f.n; i++) if (b.part[i] == 0) f.load[3 * i + 2] = w * b.size / wide * (f.cy[i] == 0 || f.cy[i] == ny - 1 ? 0.5 : 1);
    }

    // ---------------------------------------------------------------- 2

    /** Quien lleva la fuerza de la roca hasta los apoyos. */
    static void path(String name, double cy, double cx) {
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        Frame f = b.f;
        double deep = 0, speed = 2, r = 0.75;
        double[] stops = {0.10, 0.20, 0.30, 0.40, 0.50};
        int at = 0;
        double ram = 0;
        double[] got = new double[7], side = new double[7];
        double heft = 0;
        int n = 0;
        say("   %s", name);
        while (at < stops.length) {
            double[] q = b.advance(2, Tres.ball(cx, cy, b.size / 2 - r + deep, r), 0, 0, speed, 0.3);
            deep += speed * f.step;
            if (deep < stops[at] - 0.03) continue;
            ram += q[2];
            n++;
            double before = heft;
            for (int k = 0; k < f.m; k++) {
                if (f.cut[k]) continue;
                boolean one = f.fixed[f.a[k]] != 0, two = f.fixed[f.b[k]] != 0;
                if (one == two) continue;
                // Lo que la union hace sobre el apoyo.
                double sign = two ? 1 : -1;
                int who = b.part[one ? f.a[k] : f.b[k]];
                got[who] += sign * f.push[9 * k + 2];
                side[who] += Math.hypot(f.push[9 * k], f.push[9 * k + 1]);
            }
            if (deep < stops[at]) continue;
            double all = 0;
            for (double v : got) all += v;
            StringBuilder s = new StringBuilder();
            for (int p = 0; p < 7; p++) if (Math.abs(got[p]) > 1) s.append(String.format(Locale.ROOT, " %s %.0f %%;", NAMES[p], 100 * got[p] / all));
            say("      a %2.0f cm: la roca empuja %.2f MN y a los apoyos llegan %.2f (%.0f %%). Lo llevan:%s %d uniones rotas", 100 * stops[at], ram / n / 1e6, all / n / 1e6, 100 * all / ram, s, b.cuts());
            Arrays.fill(got, 0);
            Arrays.fill(side, 0);
            ram = 0;
            n = 0;
            at++;
        }
    }

    /** El trozo de casco aplastado: que lleva cada pieza a cada altura, cuanto llega al suelo, y cuanto de lo que se acorta es pliegue de verdad. */
    static void fall(double until) {
        Banco b = Banco.hold(Steel.MILD.fine(), 3);
        Frame f = b.f;
        b.ground(0);
        double top = 34 * b.size, down = 0, speed = 1.5, next = 0.1;
        double force = 0;
        int[] heights = {3, 12, 15, 19, 28, 31};
        double[][] by = new double[heights.length][7];
        int n = 0;
        while (down < until) {
            double level = top - down;
            force -= b.advance(2, (x, y, z, out) -> {
                out[0] = out[2] = 0;
                out[1] = -1;
                return y - (level + 0.06 * (z - 2.7));
            }, 0, -speed, 0, 0.3)[1];
            n++;
            down += speed * f.step;
            for (int k = 0; k < f.m; k++) if (!f.cut[k] && f.axis[k] == 1) for (int h = 0; h < heights.length; h++) if (f.cy[f.a[k]] == heights[h]) by[h][Math.max(b.part[f.a[k]], b.part[f.b[k]])] += f.push[9 * k + 1];
            if (down < next) continue;
            StringBuilder s = new StringBuilder();
            for (int h = 0; h < heights.length; h++) {
                double all = 0;
                for (double v : by[h]) all += v;
                s.append(String.format(Locale.ROOT, "%n         por y=%2d pasan %.1f MN:", heights[h], -all / n / 1e6));
                for (int p = 0; p < 7; p++) if (Math.abs(by[h][p]) > 0.005 * Math.abs(all)) s.append(String.format(Locale.ROOT, " %s %.1f;", NAMES[p], -by[h][p] / n / 1e6));
            }
            double[] c = shorten(b);
            say("      bajado %.0f cm: empuja %.1f MN; %d uniones rotas; de lo que se acortan las chapas de pie, plegandose a la vista %.0f %% y encogiendose dentro de la pieza %.0f %%; la pieza que mas ha encogido, un %.0f %%%s", 100 * down, force / n / 1e6, b.cuts(), 100 * c[0], 100 * c[1], 100 * c[2], s);
            for (double[] v : by) Arrays.fill(v, 0);
            force = n = 0;
            next += down < 0.35 ? 0.1 : 0.3;
        }
    }

    /** De lo que se han acercado los extremos de cada columna de chapa de pie: parte que es doblez de verdad, parte que es encogerse la propia pieza, y lo mas que ha encogido una. */
    static double[] shorten(Banco b) {
        Frame f = b.f;
        double own = 0, all = 0, most = 0;
        for (int k = 0; k < f.m; k++) {
            if (f.axis[k] != 1 || f.cut[k]) continue;
            int i = f.a[k], j = f.b[k];
            double len = Math.sqrt(Math.pow(f.x[3 * j] - f.x[3 * i], 2) + Math.pow(f.x[3 * j + 1] - f.x[3 * i + 1], 2) + Math.pow(f.x[3 * j + 2] - f.x[3 * i + 2], 2)), rise = f.x[3 * j + 1] - f.x[3 * i + 1];
            own += Math.max(0, b.size - len);
            all += Math.max(0, b.size - rise);
            most = Math.max(most, 1 - len / b.size);
        }
        return new double[]{1 - own / all, own / all, most};
    }

    // ---------------------------------------------------------------- 3

    /**
     * Una tira de chapa apretada de punta, empotrada: con que tension pandea, contra Euler. Por el metodo de Southwell: una combadura inicial de nada crece con la carga como 1 / (1 - P / Pc), asi que dos
     * cargas por debajo de la critica dicen cual es.
     */
    static void euler(double s, double t, double long_) {
        double want = Math.PI * Math.PI * Steel.MILD.young * t * t / (3 * long_ * long_);
        double[] load = {0.5, 0.75}, up = new double[2];
        double first = 0.0005 * long_;
        for (int c = 0; c < 2; c++) {
            int nx = (int) Math.round(long_ / s);
            Banco b = new Banco(s, Steel.MILD.fine());
            b.sheet(Banco.SHELL, 1, t, 0, nx, 0, 0, 0, 1).build(1, 1);
            Frame f = b.f;
            f.even();
            f.contact = false;
            for (int i = 0; i < f.n; i++) {
                if (f.cx[i] == 0) f.hold(i, 15);
                if (f.cx[i] == nx) {
                    f.hold(i, 14);
                    f.load[3 * i] = -load[c] * want * t * s;
                }
                f.x[3 * i + 1] += first * (1 - Math.cos(2 * Math.PI * f.cx[i] / nx)) / 2;
            }
            // La primera vibracion de una tira empotrada: con el doble de su frecuencia de freno se para sin rebotar.
            double pulse = 22.4 / (long_ * long_) * Math.sqrt(Steel.MILD.young * t * t / 12 / 7850) * Math.sqrt(1 - load[c]);
            while (f.time < 12 / pulse) b.advance(2 * pulse, null);
            for (int i = 0; i < f.n; i++) if (f.cx[i] == nx / 2) up[c] = Math.max(up[c], f.x[3 * i + 1] - s / 2);
        }
        // d = d0 / (1 - P/Pc) en cada carga.
        double g = up[0] / up[1], critical = (load[1] - g * load[0]) / (1 - g);
        say("   tira de %.1f m y %.0f mm, piezas de %4.1f cm: pandea con %.1f MPa; Euler, %.1f (%+.0f %%)", long_, 1000 * t, 100 * s, critical * want / 1e6, want / 1e6, 100 * (critical - 1));
    }

    /** Un panel largo apoyado en sus dos bordes largos, apretado de punta: con que tension pandea y cuantas ondas hace. El clasico de Bryan. */
    static void bryan(int across, double t, double wide, double long_) {
        double s = wide / across;
        int nx = (int) Math.round(long_ / s);
        Banco b = new Banco(s, Steel.MILD.fine());
        b.sheet(Banco.SHELL, 1, t, 0, nx, 0, 0, 0, across).build(1, 1);
        Frame f = b.f;
        f.even();
        f.contact = false;
        java.util.Random dice = new java.util.Random(7);
        double want = 4 * Math.PI * Math.PI * Steel.MILD.young / 12 / 0.91 * t * t / (wide * wide), rate = 0.01, most = 0;
        for (int i = 0; i < f.n; i++) {
            int how = 0;
            if (f.cx[i] == 0 || f.cx[i] == nx) how |= 1 | 2;
            if (f.cz[i] == 0 || f.cz[i] == across) how |= 2;
            f.hold(i, how);
            // Imperfeccion al azar, sin ninguna onda preferida: medio milimetro como mucho.
            if ((how & 2) == 0) f.x[3 * i + 1] += 0.001 * (dice.nextDouble() - 0.5);
            f.v[3 * i] = -rate * long_ * f.cx[i] / nx;
        }
        double e = want / Steel.MILD.young, strain = 0, knee = 0;
        double[] log = new double[4];
        while (strain < 5 * e) {
            b.advance(5, null);
            for (int i = 0; i < f.n; i++) if (f.cx[i] == nx) f.v[3 * i] = -rate * long_;
            strain += rate * f.step;
            double pull = -Acero.across(f, nx / 2) / ((across + 1) * s * t), up = 0;
            for (int i = 0; i < f.n; i++) up = Math.max(up, Math.abs(f.x[3 * i + 1] - s / 2));
            // Pandea cuando sale del plano un cuarto de su espesor.
            if (knee == 0 && up > 0.25 * t) knee = pull;
            most = Math.max(most, pull);
        }
        // Las ondas: cuantas veces cambia de signo la linea del medio.
        double[] line = new double[nx + 1];
        for (int i = 0; i < f.n; i++) if (f.cz[i] == across / 2) line[f.cx[i]] = f.x[3 * i + 1] - s / 2;
        int waves = 1;
        for (int i = 2; i < nx - 1; i++) if (line[i] * line[i + 1] < 0) waves++;
        say("   panel de %.1f x %.1f m y %.0f mm, piezas de %4.1f cm: pandea con %.0f MPa; la teoria de placas, %.0f (%+.0f %%); hace %d medias ondas de %.2f m; la teoria, %.0f de %.2f", long_, wide, 1000 * t, 100 * s, knee / 1e6, want / 1e6, 100 * (knee / want - 1), waves, long_ / waves, long_ / wide, wide);
    }

    /** Un puntal cuadrado aplastado de punta: la fuerza media y lo que mide cada pliegue, contra Wierzbicki y Abramowicz (1983). */
    static void tube(int across, double t, double wide, double high) {
        double s = wide / across;
        int ny = (int) Math.round(high / s);
        Steel steel = Steel.MILD.fine();
        Banco b = new Banco(s, steel);
        b.sheet(Banco.PILLAR, 0, t, 0, 0, 0, ny, 0, across).sheet(Banco.PILLAR, 0, t, across, across, 0, ny, 0, across).sheet(Banco.PILLAR, 2, t, 1, across - 1, 0, ny, 0, 0).sheet(Banco.PILLAR, 2, t, 1, across - 1, 0, ny, across, across);
        b.build(1, 3);
        Frame f = b.f;
        double top = (ny + 0.5) * s, down = 0, speed = 2, work = 0, peak = 0;
        java.util.Random dice = new java.util.Random(7);
        for (int i = 0; i < f.n; i++) {
            if (f.cy[i] == 0 || f.cy[i] == ny) f.hold(i, 15);
            else for (int k = 0; k < 3; k += 2) f.x[3 * i + k] += 0.1 * t * (dice.nextDouble() - 0.5);
        }
        double most = 0.55 * high, began = 0;
        for (int i = 0; i < f.n; i++) if (f.cy[i] == ny) f.v[3 * i + 1] = -speed;
        while (down < most) {
            b.advance(2, null);
            down += speed * f.step;
            double force = 0;
            for (int k = 0; k < f.m; k++) if (f.axis[k] == 1 && f.cy[f.b[k]] == ny && !f.cut[k]) force -= f.push[9 * k + 1];
            force = Math.abs(force);
            peak = Math.max(peak, force);
            work += force * speed * f.step;
        }
        double flow = steel.flow(0.1) , mean = 13.06 * flow * Math.pow(wide, 1 / 3.0) * Math.pow(t, 5 / 3.0), leaf = 0.983 * Math.pow(wide * wide * t, 1 / 3.0);
        double[] c = shorten(b);
        say("   puntal de %.0f cm, %.0f mm y %.1f m, piezas de %4.1f cm: fuerza media %.2f MN; la formula, %.2f (%+.0f %%); pico %.1f; se acorta plegandose %.0f %% y encogiendose %.0f %%; medio pliegue segun la formula %.1f cm; %d uniones rotas", 100 * wide, 1000 * t, high, 100 * s, work / down / 1e6, mean / 1e6, 100 * (work / down / mean - 1), peak / 1e6, 100 * c[0], 100 * c[1], 100 * leaf, b.cuts());
    }

    // ---------------------------------------------------------------- 4

    /** Se tira de una cuaderna para arrancarla de su chapa. */
    static void tear(int r) {
        double s = 0.15 / r;
        Steel steel = Steel.MILD.fine();
        Banco b = new Banco(s, steel);
        int ny = 8 * r, x0 = 2 * r;
        b.sheet(Banco.SHELL, 2, 0.012, 0, 4 * r, 0, ny - 1, 0, 0).sheet(Banco.FRAME, 0, 0.010, x0, x0, 0, ny - 1, 1, 3 * r).build(1, 3);
        Frame f = b.f;
        f.even();
        f.contact = false;
        double speed = 0.2, most = 0, at = 0;
        for (int i = 0; i < f.n; i++) {
            // La chapa, soldada a un banco: lo que se prueba es la union.
            if (b.part[i] == 0) f.hold(i, 15);
            else if (f.cz[i] == 3 * r) f.hold(i, 15);
            f.v[3 * i + 2] = b.part[i] == 0 ? 0 : speed * f.cz[i] / (3 * r);
        }
        int joint = 0, web = 0;
        while (joint + web < ny && f.time < 2) {
            b.advance(0, null);
            double force = 0;
            joint = web = 0;
            for (int k = 0; k < f.m; k++) if (f.axis[k] == 2) {
                boolean foot = b.part[f.a[k]] == 0;
                if (f.cut[k]) {
                    if (foot) joint++;
                    else web++;
                } else if (foot) force += f.axial(k);
            }
            if (force > most) {
                most = force;
                at = f.time * speed;
            }
        }
        say("   piezas de %4.1f cm: la union aguanta %.0f MPa de los %.0f que cede el acero; se suelta del todo a los %.0f mm; se han roto %d uniones del pie y %d del alma", 100 * s, most / (ny * s * 0.010) / 1e6, steel.yield / 1e6, 1000 * f.time * speed, joint, web);
    }

    /** En una estructura rota: si alguna union sigue unida por encima de lo que aguanta. */
    static void grip(Banco b, String name) {
        Frame f = b.f;
        double[] most = new double[2], long_ = new double[2];
        int[] alive = new int[2], dead = new int[2], over = new int[2];
        for (int k = 0; k < f.m; k++) {
            int c = b.part[f.a[k]] != b.part[f.b[k]] ? 0 : 1;
            if (f.cut[k]) {
                dead[c]++;
                continue;
            }
            alive[c]++;
            Frame.Section s = f.section(k);
            double limit = s.maxN * s.plate.steel().flow(f.drawn[k]) / s.plate.steel().yield * f.strong[k] * s.plate.steel().hurry(f.speed[k]);
            most[c] = Math.max(most[c], f.axial(k) / limit);
            double pulled = f.slack[6 * k] / b.size / (s.reach * f.tough[k]);
            long_[c] = Math.max(long_[c], pulled);
            if (f.axial(k) > 1.02 * limit || pulled > 1.02) over[c]++;
        }
        for (int c = 0; c < 2; c++) say("   %s, %s: %d vivas y %d rotas; la que mas carga lleva, un %.0f %% de lo que aguanta; la mas estirada, un %.0f %% de su limite de rotura; por encima de su limite, %d", name, c == 0 ? "uniones entre piezas distintas" : "uniones dentro de una pieza", alive[c], dead[c], 100 * most[c], 100 * long_[c], over[c]);
    }

    static Banco rake(boolean draw) {
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        double went = 0, speed = 2, r = 0.75, in = 0.8, total = in + 1.0, next = 0.02, torn = -1;
        while (went < total) {
            double d = Math.min(went, in), x = 1.7 + Math.max(0, went - in);
            boolean slide = went > in;
            b.advance(2, Tres.ball(x, 1.9, b.size / 2 - r + d, r), slide ? speed : 0, 0, slide ? 0 : speed, 0.3);
            went += speed * b.f.step;
            if (torn < 0 && b.cuts(0) > 0) torn = went;
            if (draw && went > next) {
                b.sheets(4).build((node, kind, at, n, map) -> {
                });
                next += 0.02;
            }
        }
        int[] foot = new int[7], all = new int[7];
        for (int k = 0; k < b.f.m; k++) if (b.part[b.f.a[k]] == 0 && b.part[b.f.b[k]] != 0) {
            all[b.part[b.f.b[k]]]++;
            if (b.f.cut[k]) foot[b.part[b.f.b[k]]]++;
        }
        StringBuilder s = new StringBuilder();
        for (int p = 1; p < 5; p++) s.append(String.format(Locale.ROOT, " %s %d de %d;", NAMES[p], foot[p], all[p]));
        say("   la chapa se rasga a %.1f cm; %d uniones rotas, %d de la chapa; sueltas de la chapa:%s", 100 * torn, b.cuts(), b.cuts(0), s);
        return b;
    }

    // ---------------------------------------------------------------- 5

    static void same() {
        Banco a = rake(false), b = rake(true);
        long off = 0;
        for (double[][] p : new double[][][]{{a.f.x, b.f.x}, {a.f.v, b.f.v}, {a.f.hurt, b.f.hurt}, {a.f.held, b.f.held}, {a.f.drawn, b.f.drawn}}) for (int i = 0; i < p[0].length; i++) if (Double.doubleToLongBits(p[0][i]) != Double.doubleToLongBits(p[1][i])) off++;
        say("   la misma raja sin dibujar nada y dibujandola 90 veces: %d numeros comparados bit a bit (posiciones, velocidades, danos, fuerzas y estiramientos), %d distintos", 2L * 3 * a.f.n + 6L * a.f.m + 2L * a.f.m, off);
    }

    public static void main(String[] args) {
        String what = args.length == 0 ? "12345" : args[0];
        say("masa x%s, acero con su rigidez de verdad%s", System.getProperty("masa", "1"), Boolean.getBoolean("cosido") ? ", uniones entre piezas como costuras" : "");
        if (what.contains("1")) {
            say("1. CUADERNAS");
            for (int r = 1; r < 4; r++) frame(r, false);
            for (int r = 1; r < 3; r++) frame(r, true);
        }
        if (what.contains("2")) {
            say("2. CUBIERTAS");
            path("roca entre dos cuadernas, lejos de la cubierta", 1.9, 2.95);
            path("roca contra el canto de la cubierta", 3.67, 2.95);
        }
        if (what.contains("a")) fall(1.6);
        if (what.contains("3")) {
            say("3. PLIEGUES");
            euler(0.15, 0.010, 1.5);
            euler(0.075, 0.010, 1.5);
            euler(0.15, 0.010, 2.4);
            euler(0.05, 0.010, 1.5);
            bryan(6, 0.008, 0.6, 2.4);
            bryan(12, 0.008, 0.6, 2.4);
        }
        if (what.contains("t")) for (int n : new int[]{2, 6, 10}) tube(n, 0.010, 0.30, 1.2);
        if (what.contains("4")) {
            say("4. CONEXIONES");
            for (int r = 1; r < 4; r++) tear(r);
            grip(rake(false), "raja");
        }
        if (what.contains("5")) {
            say("5. LO QUE SE VE");
            same();
        }
    }
}
