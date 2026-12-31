package com.leorivdia.hundimiento.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/** Un transatlantico de lana, hundido y dibujado sin el juego: para ver en segundos como queda la chapa. Usa las mismas cuentas que el mod. */
public final class Estudio {
    static final int AIR = 0, BLACK = 1, RED = 2, WHITE = 3, DECK = 4, FLOOR = 5, GOLD = 6, GREY = 7, GLASS = 8;
    static final int[] COLOR = {0, 0x1D1D21, 0xA12722, 0xE9ECEC, 0xA2834F, 0x73553A, 0xF8C527, 0x8E8E86, 0xAFD5DF}, COAT = {0, Tint.PAINT, Tint.RED, Tint.WHITE, Tint.WOOD, Tint.WOOD, Tint.PAINT, Tint.PAINT, Tint.GLASS};
    static final int[][] STEP = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    static final double[] SHADE = {0.5, 1, 0.8, 0.8, 0.6, 0.6};

    final int nx, ny, nz;
    final byte[] id;
    byte[] sky;
    final List<Strain.Entry> strain = new ArrayList<>();
    Strain.Entry[] entries;
    Curve curve;
    double age = 1, smooth = 1;
    float shallow = 0.2f, deep = 0.4f;
    /** Hacia arriba en ejes del barco, y el giro que lo pone en el mundo. */
    double[][] turn = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    double[] shift = {0, 0, 0};
    int up = 1;

    Estudio(int nx, int ny, int nz) {
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        id = new byte[nx * ny * nz];
    }

    int at(int x, int y, int z) {
        return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? 0 : id[x + nx * (z + nz * y)];
    }

    void set(int x, int y, int z, int b) {
        if (x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz) id[x + nx * (z + nz * y)] = (byte) b;
    }

    boolean solid(int x, int y, int z) {
        int b = at(x, y, z);
        return b != AIR && b != GLASS;
    }

    static final int L = 150, B = 10, H = 17, PX = 12, PY = 24, PZ = 30;

    /** Media manga a esa altura. El barco va por x, con la proa en las x altas. */
    static double half(double x, double h) {
        double t = x / L, bow = Math.max(0, (t - 0.70) / 0.30), stern = Math.max(0, (0.13 - t) / 0.13), k = (1 - Math.pow(bow, 1.9)) * (1 - 0.75 * Math.pow(stern, 2.2));
        double low = h < 3 ? Math.sqrt(1 - Math.pow((3 - h) / 3.4, 2)) : 1;
        double keel = 1 - 0.35 * bow * (1 - h / H);
        return x < 0 || x >= L ? -1 : B * k * low * keel;
    }

    static Estudio liner() {
        Estudio e = new Estudio(L + 2 * PX, 60, 2 * PZ + 1);
        for (int y = 0; y < H; y++) for (int x = 0; x < L; x++) for (int z = -PZ; z <= PZ; z++) {
            double w = half(x + 0.5, y + 0.5);
            if (Math.abs(z) > w) continue;
            boolean skin = Math.abs(z) + 1 > w || y == 0 || Math.abs(z) > half(x + 1.5, y + 0.5) || Math.abs(z) > half(x - 0.5, y + 0.5) || y > 0 && Math.abs(z) > half(x + 0.5, y - 0.5);
            int b = skin ? y < 5 ? RED : y >= H - 1 ? WHITE : BLACK : y == H - 2 ? DECK : y % 4 == 2 && y > 2 ? FLOOR : x % 15 == 7 ? GREY : AIR;
            if (skin && y >= 6 && y < H - 2 && y % 4 == 0 && x % 3 == 1 && x > 8 && x < L - 14) b = GLASS;
            if (b != AIR) e.set(x + PX, y + PY, z + PZ, b);
        }
        // La borda es hueca por dentro.
        for (int x = 0; x < L; x++) for (int z = -PZ; z <= PZ; z++) if (e.at(x + PX, H - 1 + PY, z + PZ) == DECK) e.set(x + PX, H - 1 + PY, z + PZ, AIR);
        int[][] tier = {{26, 104, 8}, {30, 100, 7}, {34, 96, 6}};
        for (int t = 0; t < 3; t++) for (int x = tier[t][0]; x < tier[t][1]; x++) for (int z = -tier[t][2]; z <= tier[t][2]; z++) for (int y = 0; y < 3; y++) {
            boolean wall = x == tier[t][0] || x == tier[t][1] - 1 || Math.abs(z) == tier[t][2];
            int b = y == 2 ? DECK : wall ? y == 1 && (x % 3 != 0 || Math.abs(z) != tier[t][2]) && (Math.abs(z) == tier[t][2] || z % 3 != 0) ? GLASS : WHITE : x % 12 == 5 && z != 0 ? WHITE : AIR;
            if (b != AIR) e.set(x + PX, y + 3 * t + H - 1 + PY, z + PZ, b);
        }
        for (int x : new int[]{L - 26, L - 38, 12}) for (int a = 0; a < 5; a++) for (int c = -2; c <= 2; c++) e.set(x + a + PX, H - 2 + PY, c + PZ, AIR);
        // Huecos de las chimeneas.
        for (int x : new int[]{44, 62, 80}) for (int a = 0; a < 5; a++) for (int c = -2; c <= 2; c++) e.set(x + a + PX, H + 7 + PY, c + PZ, AIR);
        return e;
    }

    /** Dobla la proa: slope hacia abajo y side de costado, desde la rebanada hinge. */
    void bend(int hinge, double slope, double side, double arc) {
        int count = nx - hinge;
        byte[] moved = new byte[count], aside = new byte[count];
        byte[] old = id.clone();
        for (int i = 0; i < count; i++) {
            moved[i] = (byte) Math.round(Curve.drop(i + 0.5, arc, slope));
            aside[i] = (byte) Math.round(Math.signum(side) * Curve.drop(i + 0.5, arc, Math.abs(side)));
            for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) id[hinge + i + nx * (z + nz * y)] = 0;
            for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) {
                int b = old[hinge + i + nx * (z + nz * y)];
                if (b != 0) set(hinge + i, y - moved[i], z + aside[i], b);
            }
        }
        curve = new Curve(true, hinge, 1, -1, (float) arc, (float) slope, moved, (float) side, aside);
    }

    /** Luz del cielo: 15 fuera y uno menos por cada bloque que entra. */
    void light() {
        sky = new byte[id.length];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int x = 0; x < nx; x++) for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) if (x == 0 || z == 0 || y == 0 || x == nx - 1 || z == nz - 1 || y == ny - 1) {
            int i = x + nx * (z + nz * y);
            if (id[i] == 0 && sky[i] == 0) {
                sky[i] = 15;
                open.add(i);
            }
        }
        // Lo de fuera entero: todo lo que se ve desde el borde en linea recta.
        while (!open.isEmpty()) {
            int i = open.poll(), y = i / (nx * nz), r = i % (nx * nz), z = r / nx, x = r % nx;
            for (int[] s : STEP) {
                int a = x + s[0], b = y + s[1], c = z + s[2];
                if (a < 0 || b < 0 || c < 0 || a >= nx || b >= ny || c >= nz) continue;
                int j = a + nx * (c + nz * b);
                if (solid(a, b, c)) continue;
                boolean out = free(a, b, c);
                int l = out ? 15 : sky[i] - 2;
                if (l > sky[j]) {
                    sky[j] = (byte) l;
                    open.add(j);
                }
            }
        }
    }

    /** Si desde ahi se sale al mar en linea recta por algun lado sin tocar nada en doce bloques. */
    private boolean free(int x, int y, int z) {
        int n = 0;
        for (int[] s : STEP) {
            boolean clear = true;
            for (int k = 1; k < 26 && clear; k++) clear = !solid(x + k * s[0], y + k * s[1], z + k * s[2]);
            if (clear) n++;
        }
        return n >= 2;
    }

    double bright(int x, int y, int z) {
        int l = x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? 15 : Math.max(0, sky[x + nx * (z + nz * y)]);
        return 0.10 + 0.90 * Math.pow(0.80, 15 - l);
    }

    // ---------------------------------------------------------------- dibujo

    double[] world(double x, double y, double z) {
        double[] p = {x - PX - L / 2.0, y - PY - H / 2.0, z - PZ - 0.5}, q = new double[3];
        for (int i = 0; i < 3; i++) q[i] = turn[i][0] * p[0] + turn[i][1] * p[1] + turn[i][2] * p[2] + shift[i];
        return q;
    }

    double high(double x, double y, double z) {
        double h = up < 2 ? y : up < 4 ? z : x;
        return (up & 1) == 1 ? h : -h;
    }

    double along(double x, double y, double z) {
        return x;
    }

    double across(double x, double y, double z) {
        return up < 2 ? z : y;
    }

    void draw(Lienzo c) {
        entries = strain.toArray(new Strain.Entry[0]);
        light();
        Relief relief = new Relief();
        if (smooth > 0) relief.fair(new Fair(this::solid, curve, true, 0, 0, 0, nx - 1, ny - 1, nz - 1), smooth);
        Strain.Probe probe = new Strain.Probe();
        int fine = 0, quads = 0, total = 0;
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int b = at(x, y, z);
            if (b == AIR || b == GLASS) continue;
            boolean seen = false;
            for (int[] s : STEP) seen |= !solid(x + s[0], y + s[1], z + s[2]);
            Strain.Entry[] near = near(x, y, z);
            boolean bent = relief.start(near, curve, x, y, z, null) > 0.004;
            if (!seen && near == null) continue;
            total++;
            if (relief.fine) fine++;
            long cells = near == null ? Wear.WHOLE : cells(near, x, y, z);
            for (int side = 0; side < 6; side++) {
                int[] s = STEP[side];
                int ox = x + s[0], oy = y + s[1], oz = z + s[2];
                boolean covered = solid(ox, oy, oz);
                if (covered && near != null) {
                    covered = Strain.joined(near, probe, x, y, z, side);
                    long there = cells(near(ox, oy, oz), ox, oy, oz);
                    if (Wear.open(there, side ^ 1)) covered = false;
                }
                if (cells != Wear.WHOLE) quads += carved(c, relief, x, y, z, b, side, cells, covered);
                else if (!covered) quads += face(c, relief, x, y, z, b, side, relief.fine ? 4 : 1);
            }
            if (near != null) quads += fringe(c, relief, near, x, y, z, b);
        }
        System.out.println("bloques a la vista " + total + ", con relieve fino " + fine + ", caras " + quads);
    }

    private Strain.Entry[] near(int x, int y, int z) {
        List<Strain.Entry> out = null;
        for (Strain.Entry e : entries) {
            double[] b = e.box();
            if (x + 1 < b[0] || x > b[3] || y + 1 < b[1] || y > b[4] || z + 1 < b[2] || z > b[5]) continue;
            if (out == null) out = new ArrayList<>();
            out.add(e);
        }
        return out == null ? null : out.toArray(new Strain.Entry[0]);
    }

    private long cells(Strain.Entry[] near, int x, int y, int z) {
        return near == null ? Wear.WHOLE : Torn.cells(near, this::solid, x, y, z);
    }

    int face(Lienzo c, Relief relief, int x, int y, int z, int b, int side, int n) {
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) piece(c, relief, x, y, z, b, side, axis, side & 1, i / (double) n, j / (double) n, 1.0 / n, 0);
        return n * n;
    }

    int carved(Lienzo c, Relief relief, int x, int y, int z, int b, int side, long cells, boolean covered) {
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0, n = 0;
        for (int f : Wear.faces(cells, side)) {
            int layer = f & 3;
            if (layer == 0 && covered) continue;
            piece(c, relief, x, y, z, b, side, axis, (side & 1) == 1 ? 1 - layer / 4.0 : layer / 4.0, (f >> 2 & 3) / 4.0, (f >> 4) / 4.0, 0.25, layer);
            n++;
        }
        return n;
    }

    /** Un cuadrado de una cara: at es donde esta en el eje de la cara; i y j, su esquina en los otros dos ejes por orden x, y, z. */
    private void piece(Lienzo c, Relief relief, int x, int y, int z, int b, int side, int axis, double at, double i, double j, double size, int layer) {
        int ua = axis == 0 ? 1 : 0, va = axis == 2 ? 1 : 2;
        double[][] local = new double[4][3];
        int[][] order = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int k = 0; k < 4; k++) {
            local[k][axis] = at;
            local[k][ua] = i + size * order[k][0];
            local[k][va] = j + size * order[k][1];
        }
        int[] s = STEP[side];
        double[] e1 = {local[1][0] - local[0][0], local[1][1] - local[0][1], local[1][2] - local[0][2]}, e2 = {local[3][0] - local[0][0], local[3][1] - local[0][1], local[3][2] - local[0][2]}, n = Lienzo.cross(e1, e2);
        if (n[0] * s[0] + n[1] * s[1] + n[2] * s[2] < 0) {
            double[] t = local[1];
            local[1] = local[3];
            local[3] = t;
        }
        double[][] moved = new double[4][];
        for (int k = 0; k < 4; k++) {
            float[] m = relief.at((float) local[k][0], (float) local[k][1], (float) local[k][2]);
            moved[k] = new double[]{local[k][0] + m[0], local[k][1] + m[1], local[k][2] + m[2]};
        }
        double light = bright(x + s[0], y + s[1], z + s[2]) * (layer > 0 ? 0.8 : 1);
        if (layer > 0 && light < 0.3) light = 0.3;
        paint(c, x, y, z, b, side, local, moved, s, light, layer > 0 ? 1 : 0, false);
    }

    /** Pinta cuatro puntos con todo lo que lleva un pecio encima. kind: 0 la piel, 1 el corte de la chapa, 2 una lengua. */
    void paint(Lienzo c, int x, int y, int z, int b, int side, double[][] local, double[][] moved, int[] from, double light, int kind, boolean back) {
        double[] n = normal(moved);
        double[] flat = {from[0], from[1], from[2]};
        double[] nw = turned(n), fw = turned(flat);
        double shade = 1;
        int own = kind == 1 ? 0x6B402A : COLOR[b], coat = kind == 1 ? Tint.PAINT : COAT[b];
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0, upAxis = up < 2 ? 1 : up < 4 ? 2 : 0;
        boolean top = side == up && !solid(x + from[0], y + from[1], z + from[2]) && kind != 1, flatSide = axis == upAxis;
        double ripe = Tint.ripe(coat, age, along(x + .5, y + .5, z + .5), high(x + .5, y + .5, z + .5), across(x + .5, y + .5, z + .5));
        double cover = top ? Math.min(coat == Tint.WOOD ? 0.62 : 1, 2.2 * ripe) : Tint.cover(coat, ripe);
        int stage = (int) Math.ceil(cover * 8) - 1;
        double[][] base = new double[4][], veil = new double[4][];
        double u0 = 0, v0 = 0;
        boolean first = flatSide || axis != (upAxis == 0 ? 1 : 0);
        double cu = first ? along(x + .5, y + .5, z + .5) : across(x + .5, y + .5, z + .5), cv = flatSide ? across(x + .5, y + .5, z + .5) : -high(x + .5, y + .5, z + .5);
        u0 = Math.floor(cu);
        v0 = Math.floor(cv);
        for (int k = 0; k < 4; k++) {
            double lx = local[k][0], ly = local[k][1], lz = local[k][2], a = along(x + lx, y + ly, z + lz), h = high(x + lx, y + ly, z + lz), w = across(x + lx, y + ly, z + lz);
            int tint = Tint.color(coat, own, top, Tint.ripe(coat, age, a, h, w), shallow, -100, a, h, w), wash = Tint.wash(own, tint);
            double[] p = world(x + moved[k][0], y + moved[k][1], z + moved[k][2]);
            double u = (first ? a : w) - u0, v = (flatSide ? w : -h) - v0, l = shade;
            base[k] = new double[]{p[0], p[1], p[2], u, v, l * (own >> 16 & 255) / 255 * (wash >> 16 & 255) / 255, l * (own >> 8 & 255) / 255 * (wash >> 8 & 255) / 255, l * (own & 255) / 255 * (wash & 255) / 255, light};
            veil[k] = new double[]{p[0], p[1], p[2], u, v, l * (tint >> 16 & 255) / 255, l * (tint >> 8 & 255) / 255, l * (tint & 255) / 255, light};
        }
        if (stage < 7) c.quad(base, WOOL, null, back);
        if (stage >= 0) {
            int row = (int) v0, column = (int) u0;
            int cell = (row & 7) * 8 + (column + 3 * (int) (7.99 * Strain.hash(row >> 3, 5, axis)) & 7);
            String name = flatSide && upAxis != 1 && coat != Tint.WOOD ? "costra" + cell : flatSide ? "lodo" + ((row & 3) * 4 + (column & 3)) : "casco" + cell;
            int[][] tex = Lienzo.tex("patina/" + name + "_" + Math.min(7, stage));
            double[] nn = {nw[0] * 0.004, nw[1] * 0.004, nw[2] * 0.004};
            for (double[] p : veil) for (int k = 0; k < 3; k++) p[k] += nn[k];
            c.quad(veil, tex, Lienzo.bump(name), back);
        }
    }

    /** Una barra entre dos puntos del mundo: mastiles, pescantes y cables. */
    static void bar(Lienzo c, double[] a, double[] b, double r, double[] rgb, int[][] tex) {
        double[] d = Lienzo.unit(new double[]{b[0] - a[0], b[1] - a[1], b[2] - a[2]}), u = Lienzo.unit(Lienzo.cross(d, Math.abs(d[1]) > 0.9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0})), v = Lienzo.cross(d, u);
        double len = Math.sqrt(Math.pow(b[0] - a[0], 2) + Math.pow(b[1] - a[1], 2) + Math.pow(b[2] - a[2], 2));
        for (int k = 0; k < 6; k++) {
            double t0 = Math.PI / 3 * k, t1 = t0 + Math.PI / 3;
            double[][] p = new double[4][];
            for (int i = 0; i < 4; i++) {
                double t = i == 0 || i == 3 ? t0 : t1;
                double[] e = i < 2 ? a : b;
                p[i] = new double[]{e[0] + r * (Math.cos(t) * u[0] + Math.sin(t) * v[0]), e[1] + r * (Math.cos(t) * u[1] + Math.sin(t) * v[1]), e[2] + r * (Math.cos(t) * u[2] + Math.sin(t) * v[2]), (i == 0 || i == 3 ? k : k + 1) / 6.0, i < 2 ? 0 : len / 2, rgb[0], rgb[1], rgb[2], 1};
            }
            c.quad(p, tex, null, true);
        }
    }

    final List<double[][]> bars = new ArrayList<>();

    /** Restos por la arena: planchas dobladas, vigas y cables, mas cuanto mas cerca de la rotura. */
    void debris(Lienzo c, double level) {
        SplittableRandom r = new SplittableRandom(77);
        for (double[][] b : bars) bar(c, b[0], b[1], b[2][0], new double[]{0.50, 0.50, 0.40}, Lienzo.tex("patina/costra9_7"));
        if (dig == null) return;
        for (int k = 0; k < 150; k++) {
            double far = -Math.log(1 - r.nextDouble()) * 14 + 3, a = r.nextDouble() * 2 * Math.PI, x = dig[5] + far * Math.cos(a) * 1.7, z = dig[6] + far * Math.sin(a), y = sand(x, z, level);
            if (r.nextInt(3) == 0) {
                double len = 1 + 5 * r.nextDouble() * r.nextDouble(), b = r.nextDouble() * Math.PI;
                bar(c, new double[]{x, y, z}, new double[]{x + len * Math.cos(b), y + 0.7 * r.nextDouble(), z + len * Math.sin(b)}, 0.05 + 0.09 * r.nextDouble(), new double[]{0.42, 0.40, 0.33}, Lienzo.tex("patina/costra9_7"));
                continue;
            }
            // Una plancha, doblada por el medio y medio enterrada.
            double w = 0.6 + 1.6 * r.nextDouble(), l = 0.8 + 2.4 * r.nextDouble(), b = r.nextDouble() * Math.PI, t = 0.6 * r.nextDouble(), up = 0.5 * r.nextDouble();
            double cx = Math.cos(b), cz = Math.sin(b);
            int tex = r.nextInt(64);
            double[][] q = new double[6][];
            for (int i = 0; i < 6; i++) {
                double m = i % 3 - 1, n = i / 3 - 0.5;
                q[i] = new double[]{x + m * l / 2 * cx - n * w * cz, y + 0.05 + (m == 0 ? t : m > 0 ? up : -0.15), z + m * l / 2 * cz + n * w * cx, (m + 1) / 2, n + 0.5, 0.52, 0.51, 0.42, 1};
            }
            c.quad(new double[][]{q[0], q[1], q[4], q[3]}, Lienzo.tex("patina/costra" + tex + "_7"), Lienzo.bump("costra" + tex), true);
            c.quad(new double[][]{q[1], q[2], q[5], q[4]}, Lienzo.tex("patina/costra" + tex + "_7"), Lienzo.bump("costra" + tex), true);
        }
    }

    static final int[][] WOOL = new int[16][16];

    static {
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int g = (int) (232 + 12 * Math.sin(1.9 * x + 0.7 * y) + 11 * Math.sin(2.3 * y - 0.6 * x));
            WOOL[y][x] = 0xFF000000 | g << 16 | g << 8 | g;
        }
    }

    double[] turned(double[] n) {
        double[] q = new double[3];
        for (int i = 0; i < 3; i++) q[i] = turn[i][0] * n[0] + turn[i][1] * n[1] + turn[i][2] * n[2];
        return q;
    }

    static double shade(double[] n) {
        // Como el juego: mezcla de los tres ejes.
        return n[0] * n[0] * 0.62 + n[1] * n[1] * (n[1] > 0 ? 1 : 0.5) + n[2] * n[2] * 0.8;
    }

    static double[] normal(double[][] p) {
        double[] a = {p[2][0] - p[0][0], p[2][1] - p[0][1], p[2][2] - p[0][2]}, b = {p[3][0] - p[1][0], p[3][1] - p[1][1], p[3][2] - p[1][2]}, n = Lienzo.cross(a, b);
        double m = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        return m < 1e-9 ? new double[]{0, 1, 0} : new double[]{n[0] / m, n[1] / m, n[2] / m};
    }

    int fringe(Lienzo c, Relief relief, Strain.Entry[] near, int x, int y, int z, int b) {
        int n = 0;
        for (Torn.Edge e : Torn.edges(near, this::solid, x, y, z)) {
            for (Fringe.Leaf leaf : e.leaves()) {
                double[][] moved = new double[4][];
                for (int k = 0; k < 4; k++) {
                    double[] p = leaf.p()[k];
                    float[] m = relief.at((float) p[0], (float) p[1], (float) p[2]);
                    moved[k] = new double[]{p[0] + m[0], p[1] + m[1], p[2] + m[2]};
                }
                double l = leaf.front() ? Math.max(0.55, bright(x + STEP[e.face()][0], y + STEP[e.face()][1], z + STEP[e.face()][2])) : 0.42;
                paint(c, x, y, z, b, leaf.front() ? e.face() : e.face() ^ 1, leaf.p(), moved, STEP[leaf.front() ? e.face() : e.face() ^ 1], l, leaf.front() ? 0 : 1, true);
                n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- escenas

    /** Lo mismo que hace el mod: el que decide donde sale cada herida. */
    Scars scars(long seed) {
        HullGrid g = new HullGrid(0, 0, 0, nx, ny, nz);
        for (int i = 0; i < id.length; i++) if (id[i] != 0 && id[i] != GLASS) g.solid[i] = 32;
        Strain out = new Strain();
        made = out;
        return new Scars(out, g, 1, 1, seed, i -> g.solid[i] != 0);
    }

    Strain made;

    static Strain.Dent dent(int kind, int seed, double x, double y, double z, double[] n, double[] t, double a, double b, double h, double d) {
        return new Strain.Dent(kind, seed, x + PX, y + PY, z + PZ + 0.5, n[0], n[1], n[2], t[0], t[1], t[2], a, b, h, d);
    }

    static final double[] X = {1, 0, 0}, Y = {0, 1, 0}, Z = {0, 0, 1}, _X = {-1, 0, 0}, _Z = {0, 0, -1};

    /** Un barco sacado del juego con la caja negra, con sus deformaciones y su curva. from y to, las rebanadas a lo largo. */
    static Estudio caja(String file, int from, int to, boolean strained) throws Exception {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(new java.io.FileInputStream(file))))) {
            int x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), lx = in.readInt(), ly = in.readInt(), lz = in.readInt(), n = in.readInt();
            int[] kind = new int[n];
            for (int i = 0; i < n; i++) {
                String name = in.readUTF();
                boolean whole = in.readBoolean();
                kind[i] = !whole && !name.contains("glass") ? AIR : name.contains("glass") ? GLASS : name.contains("black") || name.contains("coal") ? BLACK : name.contains("red_") ? RED : name.contains("white") || name.contains("quartz") ? WHITE : name.contains("spruce") || name.contains("dark_oak") ? FLOOR : name.contains("plank") || name.contains("log") ? DECK : name.contains("yellow") || name.contains("gold") ? GOLD : GREY;
            }
            to = Math.min(to, lz);
            Estudio e = new Estudio(to - from + 2 * PX, ly + 8, lx + 8);
            for (int y = 0; y < ly; y++) for (int z = 0; z < lz; z++) for (int x = 0; x < lx; x++) {
                int k = kind[in.readUnsignedShort()];
                if (z >= from && z < to && k != AIR) e.set(z - from + PX, y + 4, x + 4, k);
            }
            List<Strain.Entry> all = Strain.readAll(in);
            System.out.println("caja " + lx + "x" + ly + "x" + lz + ", " + all.size() + " deformaciones, curva " + in.readBoolean());
            java.util.Map<String, Integer> sorts = new java.util.TreeMap<>();
            for (Strain.Entry q : all) {
                double[] b = q.box();
                String sort = q instanceof Strain.Dent d ? "golpe " + d.kind : q.getClass().getSimpleName();
                sorts.merge(sort, 1, Integer::sum);
                if (sorts.get(sort) < 4) System.out.printf("  %s  x %.0f..%.0f  y %.0f..%.0f  z %.0f..%.0f%n", sort, b[0] - x0, b[3] - x0, b[1] - y0, b[4] - y0, b[2] - z0, b[5] - z0);
            }
            System.out.println(sorts);
            return e;
        }
    }

    /** El transatlantico del mapa, tal cual: es el que se hunde en las pruebas grandes. from y to, las rebanadas que se cargan contando desde la popa. */
    static Estudio barco(int from, int to) throws Exception {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(new java.io.FileInputStream("/tmp/barco.bin.gz"))))) {
            int lz = in.readInt(), ly = in.readInt(), lx = in.readInt(), n = in.readInt();
            int[] kind = new int[n];
            for (int i = 0; i < n; i++) {
                String name = in.readUTF();
                boolean partial = name.matches(".*(stairs|slab|fence|door|carpet|pot|lantern|torch|candle|bars|chain|ladder|button|sign|banner|rail|lever|plate|bed|chest|rod|wall|pane|bell|campfire|cauldron|anvil|head|skull|tulip|poppy|orchid|fern|azalea|mushroom|bamboo|allium|lily).*");
                kind[i] = name.equals("air") || partial ? AIR : name.contains("glass") ? GLASS : name.contains("black") || name.contains("coal") ? BLACK : name.contains("red_") ? RED : name.contains("white") || name.contains("quartz") ? WHITE : name.contains("spruce") || name.contains("dark_oak") ? FLOOR : name.contains("plank") || name.contains("log") ? DECK : name.contains("yellow") || name.contains("gold") ? GOLD : GREY;
            }
            Estudio e = new Estudio(to - from + 2 * PX, ly + 8, lx + 8);
            for (int z = 0; z < lz; z++) for (int y = 0; y < ly; y++) for (int x = 0; x < lx; x++) {
                int k = kind[in.readUnsignedShort()];
                if (z >= from && z < to && k != AIR) e.set(z - from + PX, y + 4, x + 4, k);
            }
            return e;
        }
    }

    /** Tumbado sobre babor, con la proa torcida y el boquete a estribor, como el Britannic. */
    static Estudio britannic() {
        Estudio e = liner();
        SplittableRandom r = new SplittableRandom(5);
        int cut = 112;
        double side = -0.30, arc = 5;
        // El boquete: ancho en la banda que se abre y nada en la otra.
        for (int y = 0; y < H; y++) for (int z = -B - 1; z <= B + 1; z++) {
            double f = (z + B) / (2.0 * B), wide = 7.5 * Math.pow(Math.max(0, f - 0.12), 1.1), jag = 1.6 * Math.sin(0.9 * y + 1) + 1.3 * Math.sin(0.5 * z + 0.37 * y) + 1.1 * Math.sin(1.7 * y);
            for (int x = cut - 12; x < cut + 12; x++) if (Math.abs(x + 0.5 - cut - 0.6 * jag) < wide / 2 && !(y == H - 2 && z < 2)) e.set(x + PX, y + PY, z + PZ, AIR);
        }
        e.bend(cut + PX, 0.05, side, arc);
        e.scars(11).mouth(cut + PX, 1, 0.25, 0.97, 18, 1);
        e.strain.addAll(e.made.entries);
        e.strain.add(dent(Strain.ROLL, 31, cut + 22, 2.8, 4 - 5.5, Z, X, 13, 2.8, 4, 1.3));
        e.scars(12).sheet(0.8);
        e.strain.addAll(e.made.entries);
        return e;
    }

    /** De pie en el barro, con dos dobleces, el costado abombado junto a la rotura de la bodega y las cubiertas en panos, como la proa del Titanic. */
    static Estudio titanic() {
        Estudio e = liner();
        SplittableRandom r = new SplittableRandom(8);
        int cut = 34, fold = 108;
        for (int y = 0; y < H + 10; y++) for (int z = -B - 1; z <= B + 1; z++) {
            double jag = 1.8 * Math.sin(0.8 * y + 1) + 1.4 * Math.sin(0.55 * z + 0.3 * y) + 1.2 * Math.sin(1.9 * y + z);
            for (int x = 0; x < cut + 8; x++) if (x < cut + jag + 0.25 * (H - y)) e.set(x + PX, y + PY, z + PZ, AIR);
        }
        // Un roto en el costado, donde se dobla.
        for (int y = 6; y < 13; y++) for (int x = fold - 4; x < fold + 5; x++) for (int z = 0; z < B + 2; z++) if (z > half(x + .5, y + .5) - 2 && Math.pow((x - fold) / 4.2, 2) + Math.pow((y - 9.5) / 2.7, 2) + 0.5 * Strain.hash(x, y, 3) < 1.1) e.set(x + PX, y + PY, z + PZ, AIR);
        e.bend(fold + PX, 0.13, 0, 3);
        e.scars(5).torn(cut + PX, 1, 1);
        e.strain.addAll(e.made.entries);
        e.scars(6).kink(fold + PX, 1, 8, 1);
        e.strain.addAll(e.made.entries);
        e.strain.add(dent(Strain.CURL, 6, fold + 0.5, 9.5, half(fold, 9), Z, X, 4.5, 3, 2, 1.2));
        return e;
    }

    /** De costado y aplastado, con dos pliegues secos de quilla a cubierta, como el Lusitania. */
    static Estudio lusitania() {
        Estudio e = liner();
        HullGrid g = new HullGrid(0, 0, 0, e.nx, e.ny, e.nz);
        for (int i = 0; i < e.id.length; i++) if (e.id[i] != 0 && e.id[i] != GLASS) g.solid[i] = 32;
        Strain out = new Strain();
        new Scars(out, g, 2, 1, 4, i -> g.solid[i] != 0).lying(PX, PX + L - 1, 0.9);
        e.strain.addAll(out.entries);
        e.strain.add(dent(Strain.ROLL, 7, 100, 1.5, B * 0.97 - 1, Z, X, 26, 2.4, 4, 1.0));
        for (int y = 4; y < 12; y++) for (int x = 124; x < 133; x++) for (int z = 0; z < B; z++) if (z > half(x + .5, y + .5) - 2 && Math.pow((x - 128) / 3.6, 2) + Math.pow((y - 8) / 3.1, 2) + 0.5 * Strain.hash(x, y, 3) < 1.1) e.set(x + PX, y + PY, z + PZ, AIR);
        e.strain.add(dent(Strain.CURL, 6, 128.5, 8.5, half(128, 8), Z, X, 4, 3.4, 2, 1.0));
        e.strain.add(dent(Strain.SHEET, 12, 65, H + 7.5, 0, Y, X, 38, 8, 1.2, -1.6));
        return e;
    }

    static void roll(Estudio e, double degrees, double yaw) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a), b = Math.toRadians(yaw), cc = Math.cos(b), ss = Math.sin(b);
        double[][] r = {{1, 0, 0}, {0, c, s}, {0, -s, c}}, q = {{cc, 0, ss}, {0, 1, 0}, {-ss, 0, cc}};
        double[][] m = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) m[i][j] += q[i][k] * r[k][j];
        e.turn = m;
        double best = 0;
        for (int side = 0; side < 6; side++) {
            double d = m[1][0] * STEP[side][0] + m[1][1] * STEP[side][1] + m[1][2] * STEP[side][2];
            if (d > best) {
                best = d;
                e.up = side;
            }
        }
    }

    /** Alto de la arena: llana, con el labio que levanta la proa al clavarse, sus ondas en arco y el monton contra el casco. */
    double sand(double x, double z, double level) {
        double h = level + 0.35 * Tint.noise(x / 23, 0, z / 23, 91) + 0.10 * Math.sin(0.9 * x + 0.5 * z + 2 * Tint.noise(x / 9, 0, z / 9, 92));
        if (dig == null) return h;
        double dx = x - dig[0], dz = z - dig[1], r = Math.hypot(dx, dz), side = (dx * dig[2] + dz * dig[3]) / Math.max(1, r);
        double front = Math.max(0, Math.min(1, 0.5 + 0.9 * side)), wave = Math.exp(-Math.pow((r - dig[4]) / 3.2, 2)) * 2.1 + Math.exp(-Math.pow((r - dig[4] - 8.5) / 2.6, 2)) * 1.15 + Math.exp(-Math.pow((r - dig[4] - 15.5) / 2.4, 2)) * 0.65;
        return h + front * wave * (0.75 + 0.5 * Tint.noise(x / 6, 0, z / 6, 93));
    }

    double[] dig;

    static final int[][] SAND = new int[32][32];

    static {
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
            int g = (int) (214 + 26 * (Strain.hash(x, y, 5) - 0.5) + 14 * Math.sin(0.4 * y + 1.2 * Math.sin(0.2 * x)));
            SAND[y][x] = 0xFF000000 | g << 16 | g << 8 | g;
        }
    }

    void seabed(Lienzo c, double level) {
        double s = 1;
        for (double x = -130; x < 130; x += s) for (double z = -90; z < 110; z += s) {
            double[][] p = new double[4][];
            double[][] o = {{0, 0}, {0, s}, {s, s}, {s, 0}};
            for (int k = 0; k < 4; k++) p[k] = new double[]{x + o[k][0], sand(x + o[k][0], z + o[k][1], level), z + o[k][1], (x + o[k][0]) / 2, (z + o[k][1]) / 2, 0.80, 0.745, 0.60, 1};
            c.quad(p, SAND, null, true);
        }
    }

    static void ground(Lienzo c, double level) {
        for (int x = -140; x < 140; x += 2) for (int z = -110; z < 110; z += 2) {
            double[][] p = new double[4][];
            int[][] o = {{0, 0}, {0, 2}, {2, 2}, {2, 0}};
            for (int k = 0; k < 4; k++) p[k] = new double[]{x + o[k][0], level, z + o[k][1], o[k][0], o[k][1], 0.86, 0.80, 0.63, 1};
            c.quad(p, WOOL, null, true);
        }
    }

    public static void main(String[] a) throws Exception {
        String out = a[0], what = a[1];
        double age = Double.parseDouble(a[2]);
        boolean plain = a.length > 3 && a[3].contains("plano"), rough = a.length > 3 && a[3].contains("escalones");
        long t = System.nanoTime();
        Estudio e = what.startsWith("caja") ? caja(a.length > 4 ? a[4] : "/tmp/caja.bin.gz", Integer.parseInt(what.split("-")[1]), Integer.parseInt(what.split("-")[2]), true) : what.startsWith("barco") ? barco(Integer.parseInt(what.split("-")[1]), Integer.parseInt(what.split("-")[2])) : what.equals("titanic") ? titanic() : what.equals("lusitania") ? lusitania() : britannic();
        e.age = age;
        if (rough) e.smooth = 0;
        double level = -B + 1;
        if (what.equals("titanic")) {
            e.shift = new double[]{0, 0, 0};
            roll(e, 4, 0);
            level = -3;
            e.dig = new double[]{66, 0, 1, 0, 7, -45, 0};
        } else if (what.equals("lusitania")) {
            roll(e, 58, 0);
            e.dig = new double[]{0, 4, 0, 0, 30, 0, -18};
        } else {
            roll(e, 68, 0);
            e.dig = new double[]{62, 9, 0.75, 0.66, 15, 38, 14};
            double y = level;
            // El palo de proa, caido sobre la borda, y los pescantes.
            e.bars.add(new double[][]{{50, y + 6, -4}, {33, y + 0.4, -21}, {0.45}});
            e.bars.add(new double[][]{{34, y + 0.5, -20}, {28, y + 0.3, -17}, {0.3}});
            e.bars.add(new double[][]{{66, y + 3, 1}, {79, y + 0.4, -4}, {0.25}});
        }
        double[][] cam = switch (what) {
            case "titanic" -> new double[][]{{-78, 22, 60, -8, 2, 0, 50}, {62, 20, 48, 34, 3, 4, 42}, {-66, 16, 26, -36, 5, 2, 45}, {40, 36, 34, 8, 8, 0, 48}};
            case "lusitania" -> new double[][]{{70, 34, 62, 22, 0, 0, 50}, {40, 20, 38, 22, 3, 4, 44}, {78, 20, 34, 50, 0, 4, 40}, {-30, 40, 60, 0, 0, 0, 55}};
            case "barco-190-269", "caja-190-269" -> new double[][]{{40, 20, 62, -30, -10, -14, 50}, {30, 10, 40, -20, -10, -14, 45}, {-20, 20, 50, -40, -4, -14, 45}, {40, -10, 50, -30, -12, -14, 40}};
            case "barco-0-80", "caja-0-80" -> new double[][]{{-130, 20, 62, -40, -10, -14, 50}, {-110, 10, 40, -60, -10, -14, 45}, {-60, 20, 50, -40, -4, -14, 45}, {-120, -10, 50, -50, -12, -14, 40}};
            default -> new double[][]{{95, 42, 62, 32, -2, 0, 50}, {62, 26, 36, 38, 2, 2, 30}, {80, 14, 40, 58, -5, 4, 40}, {20, 30, 24, 40, 3, 0, 40}};
        };
        for (int k = 0; k < cam.length; k++) {
            double[] v = cam[k];
            Lienzo c = new Lienzo(1840, 1100, new double[]{v[0], v[1], v[2]}, new double[]{v[3], v[4], v[5]}, v[6]);
            c.lit = !plain;
            e.seabed(c, level);
            e.debris(c, level);
            e.draw(c);
            c.save(out + k + ".png", 2);
        }
        System.out.println((System.nanoTime() - t) / 1000000 + " ms");
    }
}
