package com.leorivdia.hundimiento.core;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** El prototipo: un trozo de costado con su chapa, sus cuadernas, un bularcama, dos longitudinales, un trozo de cubierta y una costura. Se dobla hasta que se rompe. */
public final class Costado {
    /** Lo que mide un nudo, en metros, y cuantos hay a lo largo y a lo alto. */
    public final double S;
    public final int NX, NY;
    private final int r;
    static final Steel STEEL = Steel.MILD.fine();
    final Frame f;
    final byte[] normal;
    final double[] thick;
    public final int[] part;
    public static final int SHELL = 0, FRAME = 1, WEB = 2, STRINGER = 3, DECK = 4;

    public Costado(boolean stiff, boolean seam) {
        this(stiff, seam, 1);
    }

    /** r, cuantas veces mas fina que de 15 centimetros es la malla. La estructura es la misma. */
    public Costado(boolean stiff, boolean seam, int r) {
        this.r = r;
        S = 0.15 / r;
        NX = 40 * r;
        NY = 30 * r;
        LinkedHashMap<Long, int[]> all = new LinkedHashMap<>();
        // x a lo largo del barco, y hacia arriba, z hacia dentro. La chapa en z = 0.
        for (int y = 0; y < NY; y++) for (int x = 0; x < NX; x++) put(all, x, y, 0, SHELL, 2);
        if (stiff) {
            for (int y = 0; y < NY; y++) for (int z = 1; z <= 5 * r; z++) put(all, 20 * r, y, z, WEB, 0);
            for (int x = 0; x < NX; x++) for (int y : new int[]{7 * r, 14 * r}) for (int z = 1; z <= 3 * r; z++) put(all, x, y, z, STRINGER, 1);
            for (int x = 0; x < NX; x++) for (int z = 1; z <= 9 * r; z++) put(all, x, 22 * r, z, DECK, 1);
            for (int x = 5 * r; x < NX; x += 5 * r) if (x != 20 * r) for (int y = 0; y < NY; y++) for (int z = 1; z <= 2 * r; z++) put(all, x, y, z, FRAME, 0);
        }
        int n = all.size();
        int[] cells = new int[3 * n];
        normal = new byte[n];
        thick = new double[n];
        part = new int[n];
        int i = 0;
        double[] gauge = {0.016, 0.010, 0.012, 0.012, 0.012};
        for (int[] c : all.values()) {
            System.arraycopy(c, 0, cells, 3 * i, 3);
            part[i] = c[3];
            normal[i] = (byte) c[4];
            thick[i++] = gauge[c[3]];
        }
        Map<Integer, Frame.Plate> plates = new HashMap<>();
        for (int k = 0; k < 5; k++) plates.put(k, Frame.Plate.bare(STEEL, gauge[k], 4 * gauge[k]));
        // El ala de cada refuerzo va en su ultima fila: alli la chapa es el doble de gruesa.
        Frame.Plate wing = Frame.Plate.bare(STEEL, 0.024, 0.1);
        f = Frame.of(cells, new Frame.Source() {
            public Frame.Plate plate(int x, int y, int z) {
                int[] c = all.get(Frame.key(x, y, z));
                boolean edge = c[3] == FRAME && z > 2 * r - 1 || c[3] == WEB && z > 5 * r - 1 || c[3] == STRINGER && z > 3 * r - 1;
                return edge ? wing : plates.get(c[3]);
            }

            public double mass(int x, int y, int z) {
                return Double.parseDouble(System.getProperty("masa", "1")) * 7850 * S * S * 0.016;
            }

            public boolean seam(int x, int y, int z, int axis) {
                return seam && z == 0 && axis == 0 && x == 27 * r - 1;
            }
        }, S);
        f.parallel = true;
        f.mix(3);
        for (int k = 0; k < f.n; k++) {
            boolean rim = f.cx[k] == 0 || f.cx[k] == NX - 1 || f.cy[k] == 0 || f.cy[k] == NY - 1 || part[k] == DECK && f.cz[k] == 9 * r;
            if (rim) f.hold(k, 15);
        }
    }

    private static void put(Map<Long, int[]> all, int x, int y, int z, int part, int normal) {
        all.putIfAbsent(Frame.key(x, y, z), new int[]{x, y, z, part, normal});
    }

    /** Una roca redonda de r metros que entra deep metros y luego corre a lo largo run metros. Devuelve la fuerza mayor. */
    public double push(double r, double cx, double cy, double deep, double run, double speed, double from) {
        double most = 0, went = from;
        double total = deep + run;
        while (went < total) {
            double in = Math.min(went, deep), px = cx + Math.max(0, went - deep), pz = S / 2 - r + in, force = 0;
            boolean sliding = went > deep;
            for (int i = 0; i < f.n; i++) {
                int k = 3 * i;
                f.load[k] = f.load[k + 1] = f.load[k + 2] = 0;
                double dx = f.x[k] - px, dy = f.x[k + 1] - cy, dz = f.x[k + 2] - pz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d >= r) continue;
                double g = 0.1 * f.mass[i] / (f.step * f.step) * (r - d) / d, vx = f.v[k] - (sliding ? speed : 0), vy = f.v[k + 1], vz = f.v[k + 2] - (sliding ? 0 : speed), q = (vx * dx + vy * dy + vz * dz) / (d * d);
                vx -= q * dx;
                vy -= q * dy;
                vz -= q * dz;
                double go = Math.sqrt(vx * vx + vy * vy + vz * vz), rub = go < 1e-9 ? 0 : Math.min(0.3 * g * d, 0.3 * f.mass[i] * go / f.step) / go;
                f.load[k] = g * dx - rub * vx;
                f.load[k + 1] = g * dy - rub * vy;
                f.load[k + 2] = g * dz - rub * vz;
                force += f.load[k + 2];
            }
            for (int i = 0; i < f.v.length; i++) f.v[i] *= 1 - 8 * f.step;
            f.advance();
            most = Math.max(most, force);
            went += speed * f.step;
        }
        return most;
    }

    /** Se retira la roca: vuelve lo elastico. */
    public void rest(double seconds) {
        Arrays.fill(f.load, 0);
        double until = f.time + seconds;
        while (f.time < until) {
            f.advance();
            for (int i = 0; i < f.v.length; i++) {
                f.v[i] *= 1 - 20 * f.step;
                f.w[i] *= 1 - 20 * f.step;
            }
        }
    }

    /** La malla de como esta ahora. */
    public Sheets sheets(int fine) {
        return new Sheets(f, new Sheets.Looks() {
            @Override
            public int normal(int i) {
                return normal[i];
            }

            @Override
            public double thick(int i) {
                return thick[i];
            }
        }, fine);
    }

    public void save(String file) throws IOException {
        Sheets s = sheets(4);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        s.build((node, kind, at, n, map) -> {
            try {
                o.writeByte(part[node]);
                o.writeByte(kind);
                for (double v : at) o.writeFloat((float) v);
                for (double v : map) o.writeFloat((float) v);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(b.toByteArray());
        }
        int cuts = 0;
        double longest = 0;
        for (int k = 0; k < f.m; k++) if (f.cut[k]) cuts++;
        else longest = Math.max(longest, f.slack[6 * k] / S);
        // De cuantos nudos es cada trozo suelto.
        f.group();
        int[] many = new int[f.n + 2];
        for (int k = 0; k < f.n; k++) many[f.groupOf(k)]++;
        int one = 0, few = 0, big = 0;
        for (int v : many) if (v > 0 && v < 4) one++;
        else if (v > 0 && v < 20) few++;
        else if (v > 0) big++;
        System.out.printf(Locale.ROOT, "   trozos: %d de menos de 4 nudos, %d de menos de 20, %d mayores; cortes por: %s%n", one, few, big, Arrays.toString(f.why));
        int[] by = new int[5];
        for (int k = 0; k < f.m; k++) if (f.cut[k]) by[Math.max(part[f.a[k]], part[f.b[k]])]++;
        System.out.printf(Locale.ROOT, "%s: %d caras, %d degeneradas; grueso dibujado de %.2f a %.2f veces el suyo; %d uniones rotas (chapa %d, cuadernas %d, bularcama %d, longitudinales %d, cubierta %d); lo mas estirado sin romperse %.1f %%; atraviesan %d%n", file, s.quads, s.bad, s.thinnest, s.thickest, cuts, by[0], by[1], by[2], by[3], by[4], 100 * longest, f.clashes);
    }

    public static void main(String[] a) throws IOException {
        Costado c = new Costado(true, true);
        if (a.length > 0 && a[0].contains("c")) c.f.contact = false;
        if (a.length > 0 && a[0].contains("m")) c.f.even();
        long t = System.nanoTime();
        System.out.printf(Locale.ROOT, "%d nudos, %d uniones, paso %.4f ms%n", c.f.n, c.f.m, 1000 * c.f.step);
        c.save("/tmp/cos0.bin");
        double r = 0.8, x = 2.4, y = 1.65, speed = a.length > 1 ? Double.parseDouble(a[1]) : 3;
        double m = c.push(r, x, y, 0.35, 0, speed, 0);
        System.out.printf(Locale.ROOT, "hasta 35 cm: %.1f MN%n", m / 1e6);
        c.save("/tmp/cos1.bin");
        m = c.push(r, x, y, 0.9, 0, speed, 0.35);
        System.out.printf(Locale.ROOT, "hasta 90 cm: %.1f MN%n", m / 1e6);
        c.save("/tmp/cos2.bin");
        m = c.push(r, x, y, 0.9, 1.8, speed, 0.9);
        System.out.printf(Locale.ROOT, "corriendo 1,8 m: %.1f MN%n", m / 1e6);
        c.rest(0.15);
        c.save("/tmp/cos3.bin");
        System.out.printf(Locale.ROOT, "%.1f s de calculo%n", (System.nanoTime() - t) / 1e9);
    }
}
