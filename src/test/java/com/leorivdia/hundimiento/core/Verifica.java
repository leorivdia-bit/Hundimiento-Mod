package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Las cinco preguntas del prototipo: el espesor, las curvas, el camino de la grieta, lo que llevan los refuerzos y la calidad de la malla. */
public final class Verifica {
    private static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    // ---------------------------------------------------------------- 1. el espesor

    static void thickness() {
        say("1. ESPESOR. Una tira de 16 mm, 3 x 0,6 m, de la que se tira hasta que se parte");
        double s = 0.15, t = 0.016;
        Steel steel = Steel.MILD.fine();
        Frame f = strip(20, 4, s, t, steel);
        while (f.time < 3 && !anyCut(f)) {
            pullEnds(f, 20, 0.6, 0);
            f.advance();
        }
        double[] lo = {9}, sum = {0};
        double uniform = 0;
        int count = 0;
        for (int k = 0; k < f.m; k++) if (f.axis[k] == 0 && !f.cut[k] && f.cx[f.a[k]] > 3 && f.cx[f.a[k]] < 16) {
            uniform += f.slack[6 * k] / s;
            count++;
        }
        uniform /= count;
        Sheets sheets = new Sheets(f, looks(1, t), 4);
        sheets.build((node, kind, at, n, map) -> {
        });
        say("   estirada repartida %.1f %%: por volumen le toca quedarse en %.3f de su espesor", 100 * uniform, 1 / (1 + uniform));
        say("   dibujada: lo mas fino, %.3f veces su espesor (%.1f mm de %.0f), en el borde roto: 1 / (1 + %.2f) / (1 + %.2f de estriccion) = %.3f", sheets.thinnest, 1000 * t * sheets.thinnest, 1000 * t, uniform, steel.neck, 1 / (1 + uniform) / (1 + steel.neck));
        say("   volumen de acero: %.5f m3 antes y %.5f despues (%+.2f %%)", sheets.first, sheets.volume, 100 * (sheets.volume / sheets.first - 1));
    }

    private static boolean anyCut(Frame f) {
        for (boolean c : f.cut) if (c) return true;
        return false;
    }

    static Frame strip(int nx, int nz, double s, double t, Steel steel) {
        int[] cells = new int[3 * nx * nz];
        for (int i = 0; i < nx * nz; i++) {
            cells[3 * i] = i % nx;
            cells[3 * i + 2] = i / nx;
        }
        Frame.Plate p = Frame.Plate.bare(steel, t, 4 * t);
        Frame f = Frame.of(cells, new Frame.Source() {
            @Override
            public Frame.Plate plate(int x, int y, int z) {
                return p;
            }

            @Override
            public double mass(int x, int y, int z) {
                return Double.parseDouble(System.getProperty("masa", "1")) * steel.density * s * s * t;
            }
        }, s);
        f.mix(5);
        return f;
    }

    private static void pullEnds(Frame f, int nx, double along, double across) {
        for (int i = 0; i < f.n; i++) {
            int side = f.cx[i] <= 1 ? -1 : f.cx[i] >= nx - 2 ? 1 : 0;
            if (side == 0) continue;
            f.hold(i, 15);
            f.v[3 * i] = side * along / 2;
            f.v[3 * i + 2] = side * across / 2;
        }
    }

    private static Sheets.Looks looks(int normal, double t) {
        return new Sheets.Looks() {
            @Override
            public int normal(int i) {
                return normal;
            }

            @Override
            public double thick(int i) {
                return t;
            }
        };
    }

    // ---------------------------------------------------------------- 3. el camino de la grieta

    static void path() {
        say("3. CAMINO DE LA GRIETA");
        say("   a) Chapa de 6 x 6 m con un corte de 1,3 m inclinado 45 grados en medio, tirando de los lados. Lo que manda es la tension mayor: la grieta debe girar y ponerse a escuadra de la carga (0 grados), no seguir el corte (45)");
        for (Steel steel : new Steel[]{Steel.MILD.fine(), Steel.TITANIC.fine(), Steel.GRP}) for (double s : new double[]{0.15, 0.1}) notch(steel, s, 1, 0);
        say("   b) Franja de 1,2 m entre dos mordazas de 3,6 m que se deslizan. Un material ductil falla por el plano de cortante (0 grados); uno fragil, atravesado, por donde mas tira (45)");
        for (Steel steel : new Steel[]{Steel.MILD.fine(), Steel.GRP}) for (double s : new double[]{0.15, 0.1}) notch(steel, s, 0, 1);
    }

    /** La misma chapa y la misma carga, pero tirando cada vez en una direccion distinta respecto a la cuadricula: la grieta tiene que girar con la carga. Si no gira, manda la malla. */
    static void grid() {
        say("   c) La cuadricula. Chapa de 6 x 6 m con un corte de 90 cm a escuadra de la carga; la carga gira 0, 15, 30 y 45 grados respecto a la malla y la grieta deberia girar lo mismo");
        for (double s : new double[]{0.15, 0.1}) for (int deg : new int[]{0, 15, 30, 45}) {
            Steel steel = Steel.MILD.fine();
            int n = (int) Math.round(6 / s);
            Frame f = strip(n, n, s, 0.016, steel);
            double c = Math.cos(Math.toRadians(deg)), d = Math.sin(Math.toRadians(deg)), mid = n * s / 2;
            boolean[] before = new boolean[f.m];
            for (int k = 0; k < f.m; k++) {
                int i = f.a[k], j = f.b[k];
                double xi = (f.cx[i] + 0.5) * s - mid, zi = (f.cz[i] + 0.5) * s - mid, xj = (f.cx[j] + 0.5) * s - mid, zj = (f.cz[j] + 0.5) * s - mid, a = xi * c + zi * d + 1e-6, b = xj * c + zj * d + 1e-6;
                if (a * b < 0 && Math.abs(-xi * d + zi * c) < 0.45) before[k] = f.cut[k] = true;
            }
            while (f.time < 2.5) {
                for (int i = 0; i < f.n; i++) {
                    if (f.cx[i] > 0 && f.cz[i] > 0 && f.cx[i] < n - 1 && f.cz[i] < n - 1) continue;
                    double x = (f.cx[i] + 0.5) * s - mid, z = (f.cz[i] + 0.5) * s - mid, v = 0.2 * (x * c + z * d);
                    f.hold(i, 15);
                    f.v[3 * i] = v * c;
                    f.v[3 * i + 2] = v * d;
                }
                f.advance();
                int cuts = 0;
                for (int k = 0; k < f.m; k++) if (f.cut[k] && !before[k]) cuts++;
                if (cuts * s > 2.6) break;
            }
            double xx = 0, zz = 0, xz = 0;
            int many = 0;
            for (int k = 0; k < f.m; k++) if (f.cut[k] && !before[k]) {
                double x = (f.cx[f.a[k]] + (f.axis[k] == 0 ? 1 : 0.5)) * s - mid, z = (f.cz[f.a[k]] + (f.axis[k] == 2 ? 1 : 0.5)) * s - mid;
                xx += x * x;
                zz += z * z;
                xz += x * z;
                many++;
            }
            // Angulo de la grieta con el eje z; tirando a deg de x, a escuadra es -deg.
            say("      malla de %2.0f cm, carga a %2d grados: grieta a %3.0f (%d uniones)", 100 * s, deg, -Math.toDegrees(0.5 * Math.atan2(2 * xz, zz - xx)), many);
        }
    }

    private static void notch(Steel steel, double s, double pull, double slide) {
        double t = 0.016;
        boolean open = pull > 0;
        int nx = (int) Math.round((open ? 6 : 1.8) / s), nz = (int) Math.round((open ? 6 : 3.6) / s), grip = open ? 2 : (int) Math.round(0.3 / s);
        Frame f = strip(nx, nz, s, t, steel);
        boolean[] before = new boolean[f.m];
        // El corte: las uniones que cruza una linea a 45 grados.
        if (open) for (int k = 0; k < f.m; k++) {
            int i = f.a[k], j = f.b[k];
            double di = (f.cx[i] - nx / 2) - (f.cz[i] - nz / 2) + 0.5, dj = (f.cx[j] - nx / 2) - (f.cz[j] - nz / 2) + 0.5, along = (f.cx[i] - nx / 2 + f.cz[i] - nz / 2) * s;
            if (di * dj < 0 && Math.abs(along) < 0.95) before[k] = f.cut[k] = true;
        }
        double speed = steel.brittle ? 0.5 : 1.2, begun = -1;
        while (f.time < 2.5) {
            for (int i = 0; i < f.n; i++) {
                int side = f.cx[i] < grip ? -1 : f.cx[i] >= nx - grip ? 1 : 0;
                if (side == 0) continue;
                f.hold(i, 15);
                f.v[3 * i] = side * speed * pull / 2;
                f.v[3 * i + 2] = side * speed * slide / 2;
            }
            f.advance();
            int cuts = 0;
            for (int k = 0; k < f.m; k++) if (f.cut[k] && !before[k]) cuts++;
            if (begun < 0 && cuts > 0) begun = f.time;
            if (cuts * s > (open ? 2.4 : 2.4)) break;
        }
        // Direccion de las grietas nuevas: la recta que mejor pasa por cada rama.
        double sum = 0, weight = 0;
        int cuts = 0;
        for (int branch = -1; branch <= 1; branch += 2) {
            List<double[]> at = new ArrayList<>();
            for (int k = 0; k < f.m; k++) if (f.cut[k] && !before[k]) {
                double x = f.cx[f.a[k]] + (f.axis[k] == 0 ? 1 : 0.5) - nx / 2.0, z = f.cz[f.a[k]] + (f.axis[k] == 2 ? 1 : 0.5) - nz / 2.0;
                if (!open || Math.signum(z) == branch) at.add(new double[]{x, z});
            }
            cuts += at.size();
            if (at.size() < 4) continue;
            double mx = 0, mz = 0, xz = 0, zz = 0, xx = 0;
            for (double[] p : at) {
                mx += p[0] / at.size();
                mz += p[1] / at.size();
            }
            for (double[] p : at) {
                xz += (p[0] - mx) * (p[1] - mz);
                zz += (p[1] - mz) * (p[1] - mz);
                xx += (p[0] - mx) * (p[0] - mx);
            }
            sum += Math.abs(Math.toDegrees(0.5 * Math.atan2(2 * xz, zz - xx))) * at.size();
            weight += at.size();
            if (!open) break;
        }
        f.group();
        int[] size = new int[f.n + 2];
        for (int i = 0; i < f.n; i++) size[f.groupOf(i)]++;
        int small = 0;
        for (int v : size) if (v > 0 && v * s * s < 0.3) small++;
        double drawn = 0;
        for (int k = 0; k < f.m; k++) if (f.cut[k] && !before[k]) drawn = Math.max(drawn, f.drawn[k]);
        say("      %-20s malla de %2.0f cm: la grieta nace con %5.1f mm, va a %3.0f grados, %3d uniones, %d trocitos sueltos; estirado hasta el %.1f %%", steel.name, 100 * s, 1000 * begun * speed, weight == 0 ? Double.NaN : sum / weight, cuts, small, 100 * drawn);
    }

    // ---------------------------------------------------------------- 4. los refuerzos

    static void frames() {
        say("4. REFUERZOS. La roca de 80 cm de radio entra despacio en el costado: que cambia al quitarlos o al soltar su union");
        for (int c = 0; c < 3; c++) {
            Costado k = new Costado(c != 1, false);
            if (c == 2) for (int b = 0; b < k.f.m; b++) if (k.part[k.f.a[b]] == Costado.SHELL ^ k.part[k.f.b[b]] == Costado.SHELL) k.f.cut[b] = true;
            double[] d = {0.05, 0.15, 0.30};
            double[] out = new double[3];
            double from = 0;
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                k.push(0.8, 2.4, 1.65, d[i] - 0.02, 0, 1.0, from);
                from = d[i] - 0.02;
                // La media de los dos ultimos centimetros: un instante suelto lleva la vibracion.
                double load = 0;
                double[] r = new double[3];
                for (int q = 0; q < 40; q++) {
                    k.push(0.8, 2.4, 1.65, from + 0.0005, 0, 1.0, from);
                    from += 0.0005;
                    for (int n = 0; n < k.f.n; n++) load += k.f.load[3 * n + 2] / 40;
                    double[] now = share(k);
                    for (int e = 0; e < 3; e++) r[e] += now[e] / 40;
                }
                out[i] = load;
                line.append(String.format(Locale.ROOT, "  a %2.0f cm: empuja %5.2f MN, llega a los apoyos %5.2f (%.0f %% por los refuerzos); cuaderna mas cargada al %3.0f %% de su limite", 100 * d[i], load / 1e6, r[0] / 1e6, 100 * r[1] / Math.max(1, r[0]), 100 * r[2]));
                if (i < 2) line.append("\n");
            }
            say("  %s%n%s", c == 0 ? "con cuadernas, bularcama, longitudinales y cubierta" : c == 1 ? "solo la chapa" : "los mismos refuerzos, sin unir a la chapa", line);
        }
    }

    /** Lo que llega a los apoyos hacia dentro, cuanto de ello por los refuerzos, y lo cargado que esta el que mas. */
    static double[] share(Costado c) {
        Frame f = c.f;
        double all = 0, ribs = 0, most = 0;
        for (int k = 0; k < f.m; k++) {
            int i = f.a[k], j = f.b[k];
            boolean hi = held(c, i), hj = held(c, j);
            if (f.cut[k]) continue;
            Frame.Section s = f.section(k);
            if (c.part[i] != Costado.SHELL && c.part[i] != Costado.DECK && c.part[i] == c.part[j]) {
                double use = Math.sqrt(sq(f.held[6 * k] / s.maxN) + sq(Math.max(Math.abs(f.held[6 * k + 1]), Math.abs(f.held[6 * k + 3])) / s.maxP) + sq(Math.max(Math.abs(f.held[6 * k + 2]), Math.abs(f.held[6 * k + 4])) / s.maxQ));
                most = Math.max(most, use);
            }
            if (hi == hj) continue;
            // La fuerza que la union hace sobre el nudo sujeto.
            double fz = hi ? -f.push[9 * k + 2] : f.push[9 * k + 2];
            all += fz;
            if (c.part[i] != Costado.SHELL || c.part[j] != Costado.SHELL) ribs += fz;
        }
        return new double[]{all, ribs, most};
    }

    private static double sq(double v) {
        return v * v;
    }

    private static boolean held(Costado c, int i) {
        Frame f = c.f;
        return f.cx[i] == 0 || f.cx[i] == c.NX - 1 || f.cy[i] == 0 || f.cy[i] == c.NY - 1 || c.part[i] == Costado.DECK && f.cz[i] == 9;
    }

    // ---------------------------------------------------------------- 5. la malla

    static void mesh() {
        say("5. MALLA del costado, antes y despues de rajarlo");
        Costado c = new Costado(true, true);
        quality(c, "entero");
        c.push(0.8, 2.4, 1.65, 0.9, 0, 2, 0);
        quality(c, "roca 90 cm dentro");
        c.push(0.8, 2.4, 1.65, 0.9, 1.8, 2, 0.9);
        c.rest(0.1);
        quality(c, "rajado 1,8 m");
    }

    static void quality(Costado c, String name) {
        List<double[]> faces = new ArrayList<>();
        List<Integer> owner = new ArrayList<>();
        Sheets s = c.sheets(3);
        s.build((node, kind, at, n, map) -> {
            // Las colisiones, con una sola cara de cada chapa.
            if (kind == Sheets.FRONT) {
                faces.add(at.clone());
                owner.add(node);
            }
        });
        double worst = 180;
        int thin = 0;
        double[] ratios = new double[faces.size()];
        for (int k = 0; k < faces.size(); k++) {
            double[] q = faces.get(k);
            double small = 180, shortest = 1e9, longest = 0;
            for (int i = 0; i < 4; i++) {
                double[] a = side(q, i, (i + 1) % 4), b = side(q, i, (i + 3) % 4);
                double la = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]), lb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
                small = Math.min(small, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (la * lb))))));
                shortest = Math.min(shortest, la);
                longest = Math.max(longest, la);
            }
            worst = Math.min(worst, small);
            if (small < 15) thin++;
            ratios[k] = longest / shortest;
        }
        Arrays.sort(ratios);
        int[] hits = collisions(c, faces, owner);
        say("   %-18s %6d caras de chapa; angulo mas cerrado %4.1f grados, %d con menos de 15 (%.2f %%); alargadas %.1f veces de media y %.1f la que mas; acero %.4f m3 (%+.2f %%); caras que se atraviesan %d, de %d parejas de chapas distintas",
                name, faces.size(), worst, thin, 100.0 * thin / faces.size(), ratios[ratios.length / 2], ratios[ratios.length - 1], s.volume, 100 * (s.volume / s.first - 1), hits[0], hits[1]);
    }

    private static double[] side(double[] q, int a, int b) {
        return new double[]{q[3 * b] - q[3 * a], q[3 * b + 1] - q[3 * a + 1], q[3 * b + 2] - q[3 * a + 2]};
    }

    /** Pares de triangulos que se cortan y no son vecinos en la estructura. */
    private static int[] collisions(Costado c, List<double[]> faces, List<Integer> owner) {
        Frame f = c.f;
        double cell = 0.12;
        Map<Long, List<Integer>> grid = new HashMap<>();
        for (int k = 0; k < faces.size(); k++) {
            double[] b = box(faces.get(k));
            for (int x = (int) Math.floor(b[0] / cell); x <= b[3] / cell; x++) for (int y = (int) Math.floor(b[1] / cell); y <= b[4] / cell; y++) for (int z = (int) Math.floor(b[2] / cell); z <= b[5] / cell; z++) grid.computeIfAbsent(Frame.key(x, y, z), q -> new ArrayList<>()).add(k);
        }
        java.util.Set<Long> seen = new java.util.HashSet<>(), pairs = new java.util.HashSet<>();
        int hits = 0;
        for (List<Integer> list : grid.values()) for (int a = 0; a < list.size(); a++) for (int b = a + 1; b < list.size(); b++) {
            int i = list.get(a), j = list.get(b), ni = owner.get(i), nj = owner.get(j);
            // Vecinos: comparten borde o una cuaderna sale de la chapa.
            if (Math.abs(f.cx[ni] - f.cx[nj]) <= 1 && Math.abs(f.cy[ni] - f.cy[nj]) <= 1 && Math.abs(f.cz[ni] - f.cz[nj]) <= 1) continue;
            long key = (long) Math.min(i, j) << 32 | Math.max(i, j);
            if (!seen.add(key)) continue;
            if (cross(faces.get(i), faces.get(j))) {
                hits++;
                pairs.add((long) Math.min(ni, nj) << 32 | Math.max(ni, nj));
            }
        }
        return new int[]{hits, pairs.size()};
    }

    private static double[] box(double[] q) {
        double[] b = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
        for (int i = 0; i < 12; i++) {
            b[i % 3] = Math.min(b[i % 3], q[i]);
            b[3 + i % 3] = Math.max(b[3 + i % 3], q[i]);
        }
        return b;
    }

    private static boolean cross(double[] a, double[] b) {
        int[][] t = {{0, 1, 2}, {0, 2, 3}};
        for (int[] p : t) for (int[] q : t) {
            for (int e = 0; e < 3; e++) if (pierce(a, p[e], p[(e + 1) % 3], b, q) || pierce(b, q[e], q[(e + 1) % 3], a, p)) return true;
        }
        return false;
    }

    /** Si el segmento atraviesa el triangulo (Moller y Trumbore). */
    private static boolean pierce(double[] s, int a, int b, double[] t, int[] q) {
        double[] d = side(s, a, b), e1 = side(t, q[0], q[1]), e2 = side(t, q[0], q[2]);
        double px = d[1] * e2[2] - d[2] * e2[1], py = d[2] * e2[0] - d[0] * e2[2], pz = d[0] * e2[1] - d[1] * e2[0], det = e1[0] * px + e1[1] * py + e1[2] * pz;
        if (Math.abs(det) < 1e-15) return false;
        double sx = s[3 * a] - t[3 * q[0]], sy = s[3 * a + 1] - t[3 * q[0] + 1], sz = s[3 * a + 2] - t[3 * q[0] + 2], u = (sx * px + sy * py + sz * pz) / det;
        if (u < 0 || u > 1) return false;
        double qx = sy * e1[2] - sz * e1[1], qy = sz * e1[0] - sx * e1[2], qz = sx * e1[1] - sy * e1[0], v = (d[0] * qx + d[1] * qy + d[2] * qz) / det;
        if (v < 0 || u + v > 1) return false;
        double w = (e2[0] * qx + e2[1] * qy + e2[2] * qz) / det;
        return w > 0 && w < 1;
    }

    /** El mismo costado con mallas cada vez mas finas. */
    static void finer() {
        say("6. CONVERGENCIA. El mismo costado y la misma roca, con nudos de 15, 7,5 y 5 cm");
        for (int r = 1; r <= 3; r++) {
            Costado c = new Costado(true, false, r);
            long t = System.nanoTime();
            StringBuilder line = new StringBuilder();
            double from = 0, work = 0, torn = -1;
            for (int d = 1; d <= 18; d++) {
                double to = 0.05 * d, load = 0;
                for (int q = 0; q < 10; q++) {
                    c.push(0.8, 2.4, 1.65, from + 0.005, 0, 2, from);
                    from += 0.005;
                    double now = 0;
                    for (int n = 0; n < c.f.n; n++) now += c.f.load[3 * n + 2];
                    load += now / 10;
                    work += now * 0.005;
                    if (torn < 0) for (int k = 0; k < c.f.m; k++) if (c.f.cut[k] && c.part[c.f.a[k]] == Costado.SHELL && c.part[c.f.b[k]] == Costado.SHELL) {
                        torn = from;
                        break;
                    }
                }
                if (d % 3 == 0) line.append(String.format(Locale.ROOT, "  %2.0f cm %5.1f MN", 100 * to, load / 1e6));
            }
            int cuts = 0;
            for (boolean x : c.f.cut) if (x) cuts++;
            say("   %4.1f cm, %5d nudos:%s; energia %.2f MJ; la chapa se rasga a %.0f cm; %.1f m de rotura; %.0f s", 100 * c.S, c.f.n, line, work / 1e6, 100 * torn, cuts * c.S, (System.nanoTime() - t) / 1e9);
        }
    }

    public static void main(String[] a) {
        String what = a.length > 0 ? a[0] : "1345";
        if (what.contains("1")) thickness();
        if (what.contains("3")) path();
        if (what.contains("c")) grid();
        if (what.contains("4")) frames();
        if (what.contains("5")) mesh();
        if (what.contains("6")) finer();
    }
}
