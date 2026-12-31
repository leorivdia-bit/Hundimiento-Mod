package com.leorivdia.hundimiento.core;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Locale;
import java.util.TreeMap;

/** Un choque de principio a fin, medido centimetro a centimetro: fuerza, energia, espesor, estiramiento, grieta y cada refuerzo. */
public final class Informe {
    /** Lo mismo con golpes distintos: radio de lo que pega, velocidad y sitio. */
    static void conditions() {
        double[][] all = {{0.3, 2, 1.95}, {0.75, 2, 1.95}, {1.5, 2, 1.95}, {0.75, 0.7, 1.95}, {0.75, 6, 1.95}, {0.75, 2, 2.25}, {0.75, 2, 3.67}};
        String[] name = {"roca picuda, 30 cm de radio", "roca de 75 cm", "proa roma, 1,5 m", "la de 75 cm, despacio (0,7 m/s)", "la de 75 cm, deprisa (6 m/s)", "la de 75 cm, entre dos cuadernas", "la de 75 cm, en el bularcama"};
        for (int c = 0; c < all.length; c++) {
            Banco b = Banco.side(Steel.MILD.fine(), 3);
            double radius = all[c][0], speed = all[c][1], cx = all[c][2], deep = 0, most = 0, last = 0, torn = -1, far = 0, work = 0, before = 0;
            while (deep < 1.0 && (torn < 0 || deep < torn + 0.1)) {
                double[] n = b.advance(2, Tres.ball(cx, 1.9, b.size / 2 - radius + deep, radius), 0, 0, speed, 0.3);
                deep += speed * b.f.step;
                work += n[2] * speed * b.f.step;
                last += (n[2] - last) * Math.min(1, speed * b.f.step / 0.01);
                most = Math.max(most, last);
                if (torn < 0 && b.cuts(0) > 0) {
                    torn = deep;
                    before = work;
                    int many = 0;
                    for (int i = 0; i < b.f.n; i++) if (b.part[i] == 0 && Math.abs(Math.hypot((b.f.cx[i] + 0.5) * b.size - cx, (b.f.cy[i] + 0.5) * b.size - 1.9) - 0.75) < 0.1) {
                        far += b.f.x[3 * i + 2] - b.size / 2;
                        many++;
                    }
                    far /= many;
                }
            }
            System.out.printf(Locale.ROOT, "%s;%.0f;%.0f;%.1f;%.1f;%d;%d;%d%n", name[c], 100 * torn, 100 * far, most / 1e6, before / 1e6, b.cuts(1), b.cuts(2), b.cuts(3));
        }
    }

    /** Metros cuadrados de costado por los que se ve el otro lado: la chapa que ha dejado de tapar su sitio. */
    static double hole(Banco b, double wide, double tall) {
        double cell = 0.05;
        int nx = (int) Math.round(wide / cell), ny = (int) Math.round(tall / cell);
        boolean[] shut = new boolean[nx * ny];
        b.sheets(3).build((node, kind, at, normal, map) -> {
            if (b.part[node] != 0 || kind != Sheets.FRONT) return;
            double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
            for (int c = 0; c < 4; c++) {
                x0 = Math.min(x0, at[3 * c]);
                x1 = Math.max(x1, at[3 * c]);
                y0 = Math.min(y0, at[3 * c + 1]);
                y1 = Math.max(y1, at[3 * c + 1]);
            }
            for (int x = (int) Math.max(0, Math.floor(x0 / cell)); x < nx && x <= x1 / cell; x++) for (int y = (int) Math.max(0, Math.floor(y0 / cell)); y < ny && y <= y1 / cell; y++) shut[x + nx * y] = true;
        });
        int open = 0;
        for (boolean v : shut) if (!v) open++;
        return open * cell * cell;
    }

    /** El mismo golpe en el costado pequeno: 45 cm hacia dentro y 90 a lo largo. Todo lo que hace falta para comparar mallas y masas. */
    static void nine(int r) throws IOException {
        String mass = System.getProperty("masa", "12"), name = "/tmp/est/n" + r + "_" + mass;
        long clock = System.nanoTime();
        Banco b = Banco.patch(Steel.MILD.fine(), 3, r);
        double radius = 0.45, in = 0.45, run = 0.9, speed = 2, went = 0, work = 0, rub = 0, hit = 0, begun = -1, most = 0, next = 0.01, force = 0, side = 0, grown = 0;
        int steps = 0;
        try (PrintWriter out = new PrintWriter(name + ".csv")) {
            out.println("cm,empuje_MN,arrastre_MN,trabajo,plastica,elastica,rozamiento,amortiguacion,grieta_m");
            while (went < in + run) {
                double d = Math.min(went, in), x = 1.2 + Math.max(0, went - in);
                boolean slide = went > in;
                double[] n = b.advance(0, Tres.ball(x, 1.2, b.size / 2 - radius + d, radius), slide ? speed : 0, 0, slide ? 0 : speed, 0.3);
                double dt = b.f.step;
                work += (slide ? n[0] : n[2]) * speed * dt;
                rub += n[3] * dt;
                hit += n[4] * dt;
                force += n[2];
                side += n[0];
                steps++;
                went += speed * dt;
                if (begun < 0 && b.cuts(0) > 0) {
                    begun = went;
                    grown = work;
                }
                if (went < next) continue;
                most = Math.max(most, force / steps);
                double[] e = b.energy();
                out.printf(Locale.ROOT, "%.1f,%.4f,%.4f,%.5f,%.5f,%.5f,%.5f,%.5f,%.3f%n", 100 * went, force / steps / 1e6, side / steps / 1e6, work / 1e6, e[0] / 1e6, e[1] / 1e6, rub / 1e6, b.f.lossy() / 1e6, b.cuts(0) * b.size);
                force = side = steps = 0;
                next += 0.01;
            }
        }
        double[] e = b.energy();
        double all = e[0] + e[1] + b.f.kinetic() + rub + hit - b.f.given + b.f.lossy();
        java.util.List<Banco.Shard> shards = b.shards();
        shards.sort((p, q) -> Double.compare(q.kilos(), p.kilos()));
        double kilos = 0, moving = 0, fast = 0;
        StringBuilder sizes = new StringBuilder();
        for (Banco.Shard s : shards) {
            double v = Math.sqrt(s.speed()[0] * s.speed()[0] + s.speed()[1] * s.speed()[1] + s.speed()[2] * s.speed()[2]), own = 0.5 * s.kilos() * v * v;
            for (int k = 0; k < 3; k++) own += 0.5 * s.inertia()[k] * s.spin()[k] * s.spin()[k];
            kilos += s.kilos();
            moving += own;
            fast = Math.max(fast, v);
            sizes.append(String.format(Locale.ROOT, " %.2f", s.kilos()));
        }
        Sheets s = b.sheets(3);
        s.build((node, kind, at, normal, map) -> {
        });
        System.out.printf(Locale.ROOT, "%.1f;%s;%d;%.4f;%.1f;%.3f;%.2f;%.3f;%.3f;%.3f;%.4f;%.3f;%.3f;%+.1f;%.2f;%.2f;%.3f;%d;%.2f;%.3f;%.1f;%d;%.2f;%.0f;%s%n", 100 * b.size, mass, b.f.n, 1000 * b.f.step, 100 * begun, grown / 1e6, most / 1e6, work / 1e6, e[0] / 1e6, e[1] / 1e6, b.f.kinetic() / 1e6, rub / 1e6, b.f.lossy() / 1e6, 100 * (all / work - 1), b.cuts(0) * b.size, (b.cuts() - b.cuts(0)) * b.size,
                hole(b, 3.6, 2.4), shards.size(), kilos, moving / 1000, fast, b.f.clashes, s.thinnest, (System.nanoTime() - clock) / 1e9, sizes);
    }

    public static void main(String[] a) throws IOException {
        if (a[0].equals("nueve")) {
            nine(Integer.parseInt(a[1]));
            return;
        }
        if (a[0].equals("golpes")) {
            conditions();
            return;
        }
        int r = Integer.parseInt(a[0]);
        double speed = a.length > 1 ? Double.parseDouble(a[1]) : 2;
        Banco b = Banco.side(Steel.MILD.fine(), 3, r);
        String name = "/tmp/informe_" + r + "_m" + System.getProperty("masa", "12") + (a.length > 1 ? "_" + a[1] : "");
        double cx = 1.95, cy = 1.9, radius = 0.75, deep = 0, work = 0, rub = 0, hit = 0, next = 0.01, force = 0, begun = -1;
        int steps = 0;
        try (PrintWriter out = new PrintWriter(name + ".csv")) {
            out.println("cm,MN,trabajo,plastica,elastica,movimiento,rozamiento,espesor_min,espesor_borde,estirada_max,grieta_chapa,grieta_refuerzos,hundida_60,trozos,choque");
            while (deep < 0.9) {
                double[] n = b.advance(2, Tres.ball(cx, cy, b.size / 2 - radius + deep, radius), 0, 0, speed, 0.3);
                double dt = b.f.step;
                work += n[2] * speed * dt;
                rub += n[3] * dt;
                hit += n[4] * dt;
                if (begun < 0 && b.cuts(0) > 0) begun = deep;
                force += n[2];
                steps++;
                deep += speed * dt;
                if (deep < next) continue;
                Sheets s = b.sheets(3);
                s.build((node, kind, at, normal, map) -> {
                });
                double[] e = b.energy();
                double far = 0, whole = 1;
                int many = 0;
                for (int i = 0; i < b.f.n; i++) if (b.part[i] == 0) {
                    double d = Math.hypot((b.f.cx[i] + 0.5) * b.size - cx, (b.f.cy[i] + 0.5) * b.size - cy);
                    if (Math.abs(d - 0.75) < 0.1) {
                        far += b.f.x[3 * i + 2] - b.size / 2;
                        many++;
                    }
                    whole = Math.min(whole, s.slim(i));
                }
                out.printf(Locale.ROOT, "%.1f,%.4f,%.5f,%.5f,%.5f,%.5f,%.5f,%.4f,%.4f,%.4f,%.3f,%.3f,%.4f,%d,%.5f%n", 100 * deep, force / steps / 1e6, work / 1e6, e[0] / 1e6, e[1] / 1e6, e[2] / 1e6, rub / 1e6, whole, s.thinnest, b.longest(), b.cuts(0) * b.size, (b.cuts() - b.cuts(0)) * b.size, 100 * far / many, b.shards().size(), (hit - b.f.given) / 1e6);
                force = steps = 0;
                next += 0.01;
            }
        }
        // Cada refuerzo: su nombre sale de donde esta.
        TreeMap<String, double[]> all = new TreeMap<>();
        for (int k = 0; k < b.f.m; k++) {
            int i = b.f.a[k], j = b.f.b[k], p = Math.max(b.part[i], b.part[j]);
            if (p == 0) continue;
            double x = b.f.cx[i] * b.size, y = b.f.cy[i] * b.size;
            String who = p == Banco.FRAME ? String.format(Locale.ROOT, "1 cuaderna a %.1f m", Math.floor(x / 0.6 + 1e-6) * 0.6) : p == Banco.WEB ? "2 bularcama a 3.6 m" : p == Banco.STRINGER ? y < 1.8 ? "3 palmejar de abajo" : "3 palmejar de arriba" : "4 cubierta";
            double[] v = all.computeIfAbsent(who, q -> new double[6]);
            v[0]++;
            if (b.f.cut[k]) {
                v[1]++;
                if (b.part[i] == 0 || b.part[j] == 0) v[2]++;
                continue;
            }
            v[3] = Math.max(v[3], b.f.drawn[k]);
            v[4] += b.f.spent[k];
            // Lo que se ha movido el centro del refuerzo hacia dentro.
            v[5] = Math.max(v[5], b.f.x[3 * i + 2] - (b.f.cz[i] + 0.5) * b.size);
        }
        try (PrintWriter out = new PrintWriter(name + "_refuerzos.csv")) {
            out.println("refuerzo,uniones,rotas,soltadas_de_la_chapa,estirado_max,energia_kJ,movido_cm");
            all.forEach((who, v) -> out.printf(Locale.ROOT, "%s,%.0f,%.0f,%.0f,%.1f,%.1f,%.0f%n", who.substring(2), v[0], v[1], v[2], 100 * v[3], v[4] / 1000, 100 * v[5]));
        }
        double[] e = b.energy();
        java.util.List<Banco.Shard> shards = b.shards();
        double kilos = 0, area = hole(b, 7.2, 4.8);
        StringBuilder sizes = new StringBuilder();
        for (Banco.Shard s : shards) {
            kilos += s.kilos();
            sizes.append(String.format(Locale.ROOT, " %.1f", s.kilos()));
        }
        System.out.printf(Locale.ROOT, "RESUMEN;%.1f;%s;%.1f;%.2f;%.2f;%.2f;%.2f;%.2f;%.2f;%.2f;%d;%.1f;%.3f;%s%n", 100 * b.size, System.getProperty("masa", "12"), 100 * begun, work / 1e6, e[0] / 1e6, e[1] / 1e6, rub / 1e6, (hit - b.f.given) / 1e6, b.cuts(0) * b.size, (b.cuts() - b.cuts(0)) * b.size, shards.size(), kilos, area, sizes);
        System.out.printf(Locale.ROOT, "malla de %.1f cm: %d nudos, %d uniones, %.1f s de golpe%n", 100 * b.size, b.f.n, b.f.m, b.f.time);
        System.out.println(new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(name + "_refuerzos.csv"))));
    }
}
