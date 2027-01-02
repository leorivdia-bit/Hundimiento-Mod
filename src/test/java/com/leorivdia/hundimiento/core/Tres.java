package com.leorivdia.hundimiento.core;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Las tres pruebas que pide el jugador: abollar sin romper, rasgar poco a poco, y hundir una estructura entera. */
public final class Tres {
    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    static void save(Banco b, String file) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(raw);
        Sheets s = b.sheets(4);
        s.build((node, kind, at, n, map) -> {
            try {
                o.writeByte(b.part[node]);
                o.writeByte(kind);
                for (double v : at) o.writeFloat((float) v);
                for (double v : map) o.writeFloat((float) v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(raw.toByteArray());
        }
        say("   %s: %d caras, %d sin superficie; acero %+.2f %%; espesor de %.2f a %.2f veces el suyo; %d uniones rotas (chapa %d, cuadernas %d, bularcama %d, palmejares %d, cubiertas %d, baos %d, puntales %d); lo mas estirado sin romperse %.1f %%", file.substring(file.lastIndexOf('/') + 1), s.quads, s.bad, 100 * (s.volume / s.first - 1), s.thinnest, s.thickest,
                b.cuts(), b.cuts(0), b.cuts(1), b.cuts(2), b.cuts(3), b.cuts(4), b.cuts(5), b.cuts(6), 100 * b.longest());
    }

    static Banco.Ram ball(double x, double y, double z, double r) {
        return (px, py, pz, out) -> {
            double dx = px - x, dy = py - y, dz = pz - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            out[0] = dx / d;
            out[1] = dy / d;
            out[2] = dz / d;
            return r - d;
        };
    }

    /** Lo que se ha hundido la chapa a cada distancia del punto que mas. */
    static String dent(Banco b, double cx, double cy) {
        double[] sum = new double[9], many = new double[9];
        for (int i = 0; i < b.f.n; i++) if (b.part[i] == 0) {
            int k = (int) (Math.hypot((b.f.cx[i] + 0.5) * b.size - cx, (b.f.cy[i] + 0.5) * b.size - cy) / 0.3);
            if (k > 8) continue;
            sum[k] += b.f.x[3 * i + 2] - b.size / 2;
            many[k]++;
        }
        StringBuilder s = new StringBuilder();
        for (int k = 0; k < 9; k++) s.append(String.format(Locale.ROOT, " %.1f m: %.0f;", 0.3 * k + 0.15, 100 * sum[k] / many[k]));
        return s.toString();
    }

    static void one() throws IOException {
        say("PRUEBA 1. Deformacion sin rotura: una defensa de 1,1 m de radio aprieta el costado 28 cm y se retira");
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        double cx = 2.95, cy = 1.9, deep = 0, speed = 1.2, r = 1.1, most = 0;
        while (deep < 0.28) {
            double[] n = b.advance(8, ball(cx, cy, b.size / 2 - r + deep, r), 0, 0, speed, 0.3);
            most = Math.max(most, n[2]);

            deep += speed * b.f.step;
        }
        double peak = 0;
        for (int i = 0; i < b.f.n; i++) if (b.part[i] == 0) peak = Math.max(peak, b.f.x[3 * i + 2] - b.size / 2);
        double until = b.f.time + 0.15;
        while (b.f.time < until) b.advance(25, null);
        double left = 0;
        for (int i = 0; i < b.f.n; i++) if (b.part[i] == 0) left = Math.max(left, b.f.x[3 * i + 2] - b.size / 2);
        say("   fuerza mayor %.1f MN; hundida %.0f cm, y al soltarla se queda en %.0f; hundimiento medio en cm segun la distancia al centro:%s", most / 1e6, 100 * peak, 100 * left, dent(b, cx, cy));
        save(b, "/tmp/tres1.bin");
    }

    static void two() throws IOException {
        say("PRUEBA 2. Desgarro: una roca de 75 cm de radio entra 60 cm y corre 2,4 m a lo largo");
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        double cx = 1.7, cy = 1.9, went = 0, speed = 2, r = 0.75, in = 0.6, total = in + 2.4, torn = -1;
        double[] stops = {0.3, 0.45, 0.6, 1.8, total - 0.001};
        int stage = 0;
        b.ground(0);
        while (went < total) {
            double d = Math.min(went, in), x = cx + Math.max(0, went - in);
            boolean slide = went > in;
            b.advance(2, ball(x, cy, b.size / 2 - r + d, r), slide ? speed : 0, 0, slide ? 0 : speed, 0.3);
            went += speed * b.f.step;
            if (torn < 0 && b.cuts(0) > 0) {
                torn = went;
                say("   la chapa empieza a rasgarse a %.0f cm; alrededor ya estaba hundida (cm):%s", 100 * torn, dent(b, cx, cy));
            }
            if (stage < stops.length && went >= stops[stage]) save(b, "/tmp/tres2" + stage++ + ".bin");
        }
        double until = b.f.time + 1.2;
        while (b.f.time < until) b.advance(0.5, null);
        save(b, "/tmp/tres25.bin");
        shards(b);
    }

    /** De que tamano son los trozos, cuanta energia y cuanto momento se llevan. */
    static void crumbs(Banco b, double work) {
        List<Banco.Shard> all = b.shards();
        double kilos = 0, energy = 0;
        int one = 0, few = 0, big = 0;
        for (Banco.Shard s : all) {
            kilos += s.kilos();
            energy += 0.5 * s.kilos() * Math.pow(len(s.speed()), 2);
            for (int k = 0; k < 3; k++) energy += 0.5 * s.inertia()[k] * s.spin()[k] * s.spin()[k];
            if (s.nodes().size() == 1) one++;
            else if (s.nodes().size() < 5) few++;
            else big++;
        }
        double[] e = b.energy();
        say("   masa x%s: %d trozos (%d de una pieza, %d de 2 a 4, %d mayores), %.0f kg; se mueven con %.1f kJ de los %.0f que ha puesto la roca; %d uniones rotas, %.1f m de grieta en la chapa; plastica %.2f MJ, elastica %.2f, choques entre chapas %+.2f", System.getProperty("masa", "12"), all.size(), one, few, big, kilos, energy / 1000, work / 1000, b.cuts(), b.cuts(0) * b.size, e[0] / 1e6, e[1] / 1e6, b.f.given / 1e6);
    }

    /** Un golpe a 12 m/s en el costado pequeno, con masa de verdad: cuantos trozos salen, de que tamano y con que velocidad, y si sueltos conservan su energia y su momento. */
    static void burst(Steel steel) {
        Banco b = Banco.patch(steel, 3, 1);
        double deep = 0, speed = 12, r = 0.45, work = 0, rub = 0, hit = 0;
        while (deep < 1.2) {
            double[] n = b.advance(0, ball(1.2, 1.2, b.size / 2 - r + deep, r), 0, 0, speed, 0.3);
            deep += speed * b.f.step;
            work += n[2] * speed * b.f.step;
            rub += n[3] * b.f.step;
            hit += n[4] * b.f.step;
        }
        say("  %s", steel.name);
        crumbs(b, work);
        double[] e = b.energy();
        double all = e[0] + e[1] + b.f.kinetic() + rub + hit - b.f.given + b.f.lossy();
        say("   balance: %.1f kJ de entrada; plastica y rotura %.1f, elastica %.1f, movimiento %.1f, rozamiento %.1f, choque con la roca %.1f, entre chapas %.1f, amortiguacion %.1f; suma %.1f (%+.1f %%)", work / 1e3, e[0] / 1e3, e[1] / 1e3, b.f.kinetic() / 1e3, rub / 1e3, hit / 1e3, -b.f.given / 1e3, b.f.lossy() / 1e3, all / 1e3, 100 * (all / work - 1));
        List<Banco.Shard> list = b.shards();
        list.sort((p, q) -> Double.compare(q.kilos(), p.kilos()));
        StringBuilder s = new StringBuilder("   masas (kg):");
        for (Banco.Shard p : list) s.append(String.format(Locale.ROOT, " %.1f", p.kilos()));
        say("%s", s);
        s = new StringBuilder("   velocidades (m/s):");
        for (Banco.Shard p : list) s.append(String.format(Locale.ROOT, " %.1f", len(p.speed())));
        say("%s", s);
        double volume = 0;
        for (Banco.Shard p : list) for (int i : p.nodes()) volume += b.size * b.size * b.thick[i];
        double kilos = 0;
        for (Banco.Shard p : list) kilos += p.kilos();
        say("   por volumen y densidad: %.5f m3 x %.0f = %.2f kg; sumando piezas, %.2f kg", volume, steel.density, volume * steel.density, kilos);
        // Una decima de segundo volando, sin peso ni nada que toque: tienen que seguir igual.
        b.f.contact = false;
        double[] before = flight(b);
        double until = b.f.time + 0.1;
        while (b.f.time < until) b.advance(0, null);
        double[] after = flight(b);
        say("   sueltos 0,1 s: momento %.3f %.3f %.3f kg m/s antes y %.3f %.3f %.3f despues; energia de movimiento %.4f kJ antes y %.4f despues", before[0], before[1], before[2], after[0], after[1], after[2], before[3] / 1000, after[3] / 1000);
    }

    private static double[] flight(Banco b) {
        double[] out = new double[4];
        for (Banco.Shard p : b.shards()) {
            for (int k = 0; k < 3; k++) {
                out[k] += p.kilos() * p.speed()[k];
                out[3] += 0.5 * p.kilos() * p.speed()[k] * p.speed()[k] + 0.5 * p.inertia()[k] * p.spin()[k] * p.spin()[k];
            }
        }
        return out;
    }

    static void rake() {
        long t = System.nanoTime();
        Banco b = Banco.side(Steel.MILD.fine(), 3);
        b.f.calm = Double.parseDouble(System.getProperty("calma", "0.05"));
        b.f.press = Double.parseDouble(System.getProperty("tope", "0.35"));
        double cx = 1.7, went = 0, speed = 2, r = 0.75, in = 0.8, work = 0, rub = 0, hit = 0;
        while (went < in + 1.8) {
            double d = Math.min(went, in), x = cx + Math.max(0, went - in);
            boolean slide = went > in;
            double[] n = b.advance(Double.parseDouble(System.getProperty("freno", "2")), ball(x, 1.9, b.size / 2 - r + d, r), slide ? speed : 0, 0, slide ? 0 : speed, 0.3);
            work += (slide ? n[0] : n[2]) * speed * b.f.step;
            rub += n[3] * b.f.step;
            hit += n[4] * b.f.step;
            went += speed * b.f.step;
        }
        crumbs(b, work);
        shards(b);
        double[] e = b.energy();
        double all = e[0] + e[1] + b.f.kinetic() + rub + hit - b.f.given + b.f.lossy() + b.damped;
        say("   balance en MJ: pone %.2f; plastica y rotura %.2f + elastica %.2f + movimiento %.2f + rozamiento %.2f + choque con la roca %.2f + choques entre chapas %.2f + amortiguacion %.2f + freno %.2f = %.2f (%+.1f %%)", work / 1e6, e[0] / 1e6, e[1] / 1e6, b.f.kinetic() / 1e6, rub / 1e6, hit / 1e6, -b.f.given / 1e6, b.f.lossy() / 1e6, b.damped / 1e6, all / 1e6, 100 * (all / work - 1));
        System.out.printf(Locale.ROOT, "   sin redondear, en julios: trabajo de la roca %.1f; plastica y rotura %.1f; elastica %.1f; cinetica residual %.3f; rozamiento con la roca %.1f; choque con la roca %.1f; choques entre chapas %.1f; amortiguacion interna %.1f; freno general %.1f; apoyos %.1f; suma %.1f; diferencia %.1f%n", work, e[0], e[1], b.f.kinetic(), rub, hit, -b.f.given, b.f.lossy(), b.damped, 0.0, all, all - work);
        say("   %.0f s", (System.nanoTime() - t) / 1e9);
    }

    static void shards(Banco b) {
        List<Banco.Shard> all = b.shards();
        double kilos = 0;
        for (Banco.Shard s : all) kilos += s.kilos();
        say("   %d trozos sueltos, %.0f kg en total; los mayores:", all.size(), kilos);
        all.stream().sorted((x, y) -> Double.compare(y.kilos(), x.kilos())).limit(6).forEach(s -> say("      %5.1f kg, %2d nudos, por lo mas estrecho %2.0f cm; a %.2f m del suelo, va a %.2f m/s y gira a %.1f rad/s; inercia %.2f %.2f %.2f kg m2", s.kilos(), s.nodes().size(), 100 * s.narrow(), s.at()[1], len(s.speed()), len(s.spin()), s.inertia()[0], s.inertia()[1], s.inertia()[2]));
    }

    private static double len(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    static void three() throws IOException {
        say("PRUEBA 3. Colapso: un trozo de casco con dos cubiertas, aplastado desde arriba 2 m por un peso algo inclinado");
        Banco b = Banco.hold(Steel.MILD.fine(), 3);
        b.ground(0);
        double top = 34 * b.size, down = 0, speed = Double.parseDouble(System.getProperty("v", "1.5")), most = 0;
        double[] stops = {0.2, 0.7, 1.3, 2.0};
        int stage = 0;
        while (down < 2.0) {
            double level = top - down;
            Banco.Ram plate = (x, y, z, out) -> {
                out[0] = 0;
                out[1] = -1;
                out[2] = 0;
                return y - (level + 0.06 * (z - 2.7));
            };
            double[] n = b.advance(2, plate, 0, -speed, 0, 0.3);
            most = Math.max(most, -n[1]);
            down += speed * b.f.step;
            if (stage < stops.length && down >= stops[stage] - 0.001) save(b, "/tmp/tres3" + stage++ + ".bin");
        }
        double until = b.f.time + 0.5;
        while (b.f.time < until) b.advance(2, null);
        say("   fuerza mayor %.1f MN; se queda en %.2f m de alto", most / 1e6, Arrays.stream(tops(b)).max().orElse(0));
        save(b, "/tmp/tres34.bin");
        shards(b);
    }

    private static double[] tops(Banco b) {
        double[] out = new double[b.f.n];
        for (int i = 0; i < b.f.n; i++) out[i] = b.f.x[3 * i + 1];
        return out;
    }

    public static void main(String[] a) throws IOException {
        long t = System.nanoTime();
        if (a[0].contains("f")) for (Steel k : new Steel[]{Steel.MILD.fine(), Steel.TITANIC.fine(), Steel.GRP}) burst(k);
        if (a[0].contains("r")) rake();
        if (a[0].contains("1")) one();
        if (a[0].contains("2")) two();
        if (a[0].contains("3")) three();
        say("%.0f s", (System.nanoTime() - t) / 1e9);
    }
}
