package com.leorivdia.hundimiento.core;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Lo que un casco esta deformado de verdad, con decimales. Los bloques solo pueden estar en una celda, asi que aqui se guarda la forma de
 * la chapa: pliegues, abolladuras, arrugas, bordes levantados y grietas. Con eso se mueven las esquinas del dibujo de cada bloque. Dos
 * bloques vecinos comparten esquinas y se mueven juntos, asi que la chapa no se separa mas que donde hay una grieta.
 *
 * Cada deformacion esta medida en las coordenadas que tenia el casco cuando ocurrio; se recorren de la ultima a la primera, deshaciendo
 * por el camino lo que cada pliegue movio.
 */
public final class Strain {
    /** De donde se esta mirando: la celda del bloque y el punto de su dibujo, en coordenadas de la parcela. */
    public static final class Probe {
        public int bx, by, bz;
        public double x, y, z;
        public double dx, dy, dz;

        public Probe at(int bx, int by, int bz, double x, double y, double z) {
            this.bx = bx;
            this.by = by;
            this.bz = bz;
            this.x = x;
            this.y = y;
            this.z = z;
            dx = dy = dz = 0;
            return this;
        }
    }

    public sealed interface Entry permits Fold, Dent {
        /** Suma lo que mueve ese punto y deja la sonda donde estaba el bloque antes de esta deformacion. */
        void apply(Probe p);

        /** Caja que abarca, en coordenadas de cuando ocurrio: x0, y0, z0, x1, y1, z1. */
        double[] box();

        /** Los bloques enteros que puede haber movido algo. */
        int shift();

        /** La misma, contada desde otro origen. */
        Entry moved(int dx, int dy, int dz);

        void write(DataOutput out) throws IOException;
    }

    static Entry read(DataInput in) throws IOException {
        int kind = in.readByte();
        if (kind == Fold.MARK) {
            int axis = in.readByte(), sense = in.readByte(), nu = in.readInt(), nv = in.readInt(), u0 = in.readInt(), v0 = in.readInt(), t0 = in.readInt();
            boolean top = in.readBoolean();
            if (nu < 1 || nv < 1 || (long) nu * nv > 4_000_000) throw new IOException("pliegue de " + nu + " por " + nv);
            byte[] amount = new byte[nu * nv];
            in.readFully(amount);
            return new Fold(axis, sense, nu, nv, u0, v0, t0, top, amount, shorts(in, nu * nv), shorts(in, nu * nv), shorts(in, nu * nv));
        }
        int seed = in.readInt();
        double[] v = new double[13];
        for (int i = 0; i < 13; i++) v[i] = in.readFloat();
        return new Dent(kind, seed, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12]);
    }

    private static short[] shorts(DataInput in, int count) throws IOException {
        short[] out = new short[count];
        for (int i = 0; i < count; i++) out[i] = in.readShort();
        return out;
    }

    /** Lee las que haya seguidas. */
    public static List<Entry> readAll(DataInput in) throws IOException {
        int n = in.readInt();
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(read(in));
        return out;
    }

    public static void writeAll(List<Entry> entries, DataOutput out) throws IOException {
        out.writeInt(entries.size());
        for (Entry e : entries) e.write(out);
    }

    public final List<Entry> entries = new ArrayList<>();

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public void apply(Probe p) {
        for (int i = entries.size() - 1; i >= 0; i--) entries.get(i).apply(p);
    }

    public static void apply(Entry[] entries, Probe p) {
        for (int i = entries.length - 1; i >= 0; i--) entries[i].apply(p);
    }

    private static final double[][][] CORNERS = {
            {{0, 0, 0}, {1, 0, 1}}, {{0, 1, 0}, {1, 1, 1}}, {{0, 0, 0}, {1, 1, 0}}, {{0, 0, 1}, {1, 1, 1}}, {{0, 0, 0}, {0, 1, 1}}, {{1, 0, 0}, {1, 1, 1}}};

    /** Si la cara de un bloque y la de su vecino siguen pegadas. Si no, por la rendija se ve el canto y hay que dibujarlo. Lados: -y, +y, -z, +z, -x, +x, como en el juego. */
    public static boolean joined(Entry[] entries, Probe p, int bx, int by, int bz, int side) {
        int nx = bx + (side == 4 ? -1 : side == 5 ? 1 : 0), ny = by + (side == 0 ? -1 : side == 1 ? 1 : 0), nz = bz + (side == 2 ? -1 : side == 3 ? 1 : 0);
        for (double[] c : CORNERS[side]) {
            apply(entries, p.at(bx, by, bz, bx + c[0], by + c[1], bz + c[2]));
            double dx = p.dx, dy = p.dy, dz = p.dz;
            apply(entries, p.at(nx, ny, nz, bx + c[0], by + c[1], bz + c[2]));
            if (Math.abs(p.dx - dx) + Math.abs(p.dy - dy) + Math.abs(p.dz - dz) > 0.006) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- pliegues

    /**
     * Un aplastamiento de Crumple. Los bloques de cada columna se han movido un numero entero; field es lo que de verdad habia que
     * moverlos. La diferencia se le da al dibujo, y la quilla o la cubierta quedan en curva y no a escalones.
     */
    public static final class Fold implements Entry {
        private static final int MARK = -1;
        /** Filas por encima del pliegue que se estiran un poco para que no quede un corte. */
        private static final double STRETCH = 3;

        public final int axis, sense, nu, nv;
        /** Celda del bloque de la columna 0 y la fila 0. */
        public final int u0, v0, t0;
        /** Si es una cubierta que baja, y no un fondo que sube. */
        public final boolean top;
        /** Por columna: bloques enteros que se ha movido, y centesimas que tenia que moverse. */
        public final byte[] amount;
        public final short[] field;
        /** Por columna, en filas: donde empieza y donde acaba lo arrugado. */
        public final short[] low, high;

        public Fold(int axis, int sense, int nu, int nv, int u0, int v0, int t0, boolean top, byte[] amount, short[] field, short[] low, short[] high) {
            this.axis = axis;
            this.sense = sense;
            this.nu = nu;
            this.nv = nv;
            this.u0 = u0;
            this.v0 = v0;
            this.t0 = t0;
            this.top = top;
            this.amount = amount;
            this.field = field;
            this.low = low;
            this.high = high;
        }

        @Override
        public void apply(Probe p) {
            int bu = axis == 0 ? p.by : axis == 1 ? p.bz : p.bx, bv = axis == 0 ? p.bz : axis == 1 ? p.bx : p.by, bt = axis == 0 ? p.bx : axis == 1 ? p.by : p.bz;
            int u = bu - u0, v = bv - v0;
            if (u < 0 || v < 0 || u >= nu || v >= nv) return;
            int c = u + v * nu;
            double pu = (axis == 0 ? p.y : axis == 1 ? p.z : p.x) - u0, pv = (axis == 0 ? p.z : axis == 1 ? p.x : p.y) - v0;
            double pt = axis == 0 ? p.x : axis == 1 ? p.y : p.z;
            // Altura del punto contando filas desde abajo.
            double h = sense > 0 ? pt - t0 : t0 + 1 - pt;
            // Mezcla de las cuatro columnas que rodean el punto: asi es la misma para los bloques que comparten esquina.
            double fu = pu - 0.5, fv = pv - 0.5;
            int iu = (int) Math.floor(fu), iv = (int) Math.floor(fv);
            fu -= iu;
            fv -= iv;
            double sum = 0, weight = 0, lo = 0, hi = 0, zone = 0;
            for (int b = 0; b < 2; b++) for (int a = 0; a < 2; a++) {
                int qu = iu + a, qv = iv + b;
                double w = (a == 0 ? 1 - fu : fu) * (b == 0 ? 1 - fv : fv);
                if (w < 1e-6 || qu < 0 || qv < 0 || qu >= nu || qv >= nv) continue;
                int q = qu + qv * nu;
                // Una columna que se ha movido mucho mas ya no esta unida a esta: ahi la chapa se ha roto.
                if (field[q] == Short.MIN_VALUE || Math.abs(field[q] - field[c]) > 160 || Math.abs(amount[q] - amount[c]) > 1) continue;
                sum += w * field[q];
                weight += w;
                if (low[q] < 0) continue;
                lo += w * low[q];
                hi += w * high[q];
                zone += w;
            }
            if (weight == 0 || zone == 0) return;
            double real = sum / weight / 100;
            lo /= zone;
            hi /= zone;
            double w = top ? (h - lo + STRETCH) / Math.max(1, hi - lo + STRETCH) : (hi + STRETCH - h) / Math.max(1, hi + STRETCH - lo);
            w = Math.max(0, Math.min(1, w));
            w = w * w * (3 - 2 * w);
            int row = sense > 0 ? bt - t0 : t0 - bt, moved = 0;
            if (amount[c] > 0 && low[c] >= 0) {
                double part = top ? row + 0.5 >= high[c] ? 1 : row + 0.5 <= low[c] ? 0 : (row + 0.5 - low[c]) / (high[c] - low[c])
                        : row + 0.5 <= low[c] ? 1 : row + 0.5 >= high[c] ? 0 : (high[c] - row - 0.5) / (high[c] - low[c]);
                moved = (int) Math.round(part * amount[c]);
            }
            double push = Math.max(-1, Math.min(1, real - amount[c])) * w * (top ? -1 : 1) * sense;
            int undo = moved * (top ? 1 : -1) * sense;
            if (axis == 0) {
                p.dx += push;
                p.bx += undo;
                p.x += undo;
            } else if (axis == 1) {
                p.dy += push;
                p.by += undo;
                p.y += undo;
            } else {
                p.dz += push;
                p.bz += undo;
                p.z += undo;
            }
        }

        @Override
        public double[] box() {
            double[] b = new double[6];
            int ua = (axis + 1) % 3, va = (axis + 2) % 3;
            b[ua] = u0;
            b[ua + 3] = u0 + nu;
            b[va] = v0;
            b[va + 3] = v0 + nv;
            b[axis] = -1e6;
            b[axis + 3] = 1e6;
            return b;
        }

        @Override
        public int shift() {
            int most = 0;
            for (byte a : amount) most = Math.max(most, a);
            return most;
        }

        @Override
        public Entry moved(int dx, int dy, int dz) {
            int[] d = {dx, dy, dz};
            return new Fold(axis, sense, nu, nv, u0 + d[(axis + 1) % 3], v0 + d[(axis + 2) % 3], t0 + d[axis], top, amount, field, low, high);
        }

        @Override
        public void write(DataOutput out) throws IOException {
            out.writeByte(MARK);
            out.writeByte(axis);
            out.writeByte(sense);
            for (int i : new int[]{nu, nv, u0, v0, t0}) out.writeInt(i);
            out.writeBoolean(top);
            out.write(amount);
            for (short[] all : new short[][]{field, low, high}) for (short v : all) out.writeShort(v);
        }
    }

    // ---------------------------------------------------------------- abolladuras, arrugas, bordes y grietas

    /** Las formas que puede tomar una chapa. */
    public static final int DISH = 0, WRINKLE = 1, CURL = 2, CRACK = 3, SAG = 4;

    /**
     * Una deformacion de una zona. c es su centro, n hacia donde empuja y t su lado largo; a y b son medio largo y medio ancho, h hasta
     * donde llega hacia dentro y depth lo que mueve en el centro, todo en bloques.
     */
    public static final class Dent implements Entry {
        public final int kind, seed;
        /** El centro, con toda su precision: las parcelas estan a veinte millones de bloques. */
        public final double cx, cy, cz;
        public final float nx, ny, nz, tx, ty, tz, a, b, h, depth;
        private final float sx, sy, sz;

        public Dent(int kind, int seed, double cx, double cy, double cz, double nx, double ny, double nz, double tx, double ty, double tz, double a, double b, double h, double depth) {
            this.kind = kind;
            this.seed = seed;
            double n = Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= n;
            ny /= n;
            nz /= n;
            double k = tx * nx + ty * ny + tz * nz;
            tx -= k * nx;
            ty -= k * ny;
            tz -= k * nz;
            double m = Math.sqrt(tx * tx + ty * ty + tz * tz);
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.nx = (float) nx;
            this.ny = (float) ny;
            this.nz = (float) nz;
            this.tx = (float) (tx / m);
            this.ty = (float) (ty / m);
            this.tz = (float) (tz / m);
            this.a = (float) a;
            this.b = (float) b;
            this.h = (float) h;
            this.depth = (float) depth;
            sx = this.ny * this.tz - this.nz * this.ty;
            sy = this.nz * this.tx - this.nx * this.tz;
            sz = this.nx * this.ty - this.ny * this.tx;
        }

        /** Hasta donde se nota, en veces a y b. */
        private double reach() {
            return kind == CURL ? 2.6 : kind == CRACK ? 1 : 1.5;
        }

        @Override
        public void apply(Probe p) {
            double x = p.x - cx, y = p.y - cy, z = p.z - cz;
            double w = x * nx + y * ny + z * nz;
            if (Math.abs(w) > 2.5 * h) return;
            double u = x * tx + y * ty + z * tz, v = x * sx + y * sy + z * sz, k = reach();
            if (Math.abs(u) > k * a + 3 || Math.abs(v) > k * b + 3) return;
            double thick = Math.exp(-(w / h) * (w / h));
            switch (kind) {
                case DISH -> {
                    // Un pano hundido: fondo casi plano y rampas rectas, con arista donde empieza y donde acaba. Entre costilla y costilla cede algo mas.
                    double r = Math.pow(Math.pow(Math.abs(u) / (1.5 * a), 3) + Math.pow(Math.abs(v) / (1.5 * b), 3), 1 / 3.0);
                    if (r >= 1) return;
                    double f = Math.min(1, 1.9 * (1 - r)) * thick * (0.7 + 0.3 * cell(u + off(true), 4) * cell(v + off(false), 5));
                    push(p, depth * f, 0, 0);
                }
                case WRINKLE -> {
                    // Pliegues con arista, como un carton aplastado: cada uno nace, crece y muere en su sitio, en caras planas.
                    double wave = 4 + (int) (3 * unit(0)), q = (u + (1.4 * unit(1) - 0.7) * v + off(true)) / wave;
                    double side = Math.max(0, 1 - Math.abs(u) / (1.5 * a));
                    int i = (int) Math.floor(q);
                    double at = q - i, ridge = 1 - Math.abs(2 * at - 1), mid = b * (hash(i, seed, 31) - 0.5), half = b * (0.7 + 0.8 * hash(i, seed, 32));
                    double tent = Math.max(0, 1 - Math.abs(v - mid) / half), sign = hash(i, seed, 33) < 0.62 ? 1 : -0.7;
                    push(p, depth * 1.25 * sign * ridge * tent * Math.min(1, 2 * side) * thick * (0.55 + 0.45 * hash(i, seed, 34)), 0, 0);
                }
                case SAG -> {
                    // Una cubierta que cede entre dos mamparos: dos planos que bajan hasta una arista.
                    double k0 = Math.abs(u) / a, k1 = Math.abs(v) / b;
                    if (k0 >= 1 || k1 >= 1) return;
                    push(p, depth * (1 - k0) * Math.min(1, 2.2 * (1 - k1)) * thick, 0, 0);
                }
                case CURL -> {
                    double r = Math.sqrt(u * u / (a * a) + v * v / (b * b));
                    if (r > 2.2 || r < 1e-3) return;
                    // Solo la chapa: las cubiertas de detras no se doblan con ella.
                    double deep = (p.bx + 0.5 - cx) * nx + (p.by + 0.5 - cy) * ny + (p.bz + 0.5 - cz) * nz;
                    if (Math.abs(deep) > 1.2) return;
                    // Lenguas de chapa: cada bloque del borde es de una, y entre una y otra queda un corte. Unas se doblan mucho y otras casi nada.
                    double mx = p.bx + 0.5 - cx, my = p.by + 0.5 - cy, mz = p.bz + 0.5 - cz, mu = mx * tx + my * ty + mz * tz, mv = mx * sx + my * sy + mz * sz;
                    double angle = Math.atan2(mv / b, mu / a);
                    int tongues = Math.max(5, (int) Math.round(Math.PI * (a + b) / 2.1));
                    double q = (angle / (2 * Math.PI) + 0.5) * tongues + 0.3 * unit(0);
                    int i = Math.floorMod((int) Math.floor(q), tongues);
                    double bent = hash(i, seed, 21) < 0.25 ? 0.12 : 0.45 + 0.9 * hash(i, seed, 22), reach = 0.5 + 0.9 * hash(i, seed, 23);
                    double edge = Math.max(0, 1 - Math.max(0, r - 0.95) / reach), twist = (hash(i, seed, 24) - 0.5) * (q - Math.floor(q) - 0.5);
                    double f = depth * edge * bent * (1 + twist), out = 0.55 * Math.abs(f);
                    push(p, f, out * Math.cos(angle), out * Math.sin(angle));
                }
                case CRACK -> crack(p, u, v, thick);
            }
        }

        /** La grieta va de -a a a por t, haciendo zigzag; cada bloque se aparta hacia su lado y los bordes encajan como un papel roto. */
        private void crack(Probe p, double u, double v, double thick) {
            double x = p.bx + 0.5 - cx, y = p.by + 0.5 - cy, z = p.bz + 0.5 - cz;
            double bu = x * tx + y * ty + z * tz, bv = x * sx + y * sy + z * sz;
            double s = Math.max(-1, Math.min(1, u / a));
            // Ancha en la boca y cada vez mas fina hacia la punta.
            double open = u < -a - 1 ? 0 : 0.5 * depth * Math.pow(Math.max(0, 1 - Math.max(0, (u + a) / (2 * a))), 0.8);
            if (open < 0.01) return;
            double line = path(bu), side = bv >= line ? 1 : -1, far = Math.abs(v - path(u));
            double f = open * Math.exp(-far / Math.max(1.2, 0.5 * b)) * thick;
            // Un labio de la grieta se levanta y el otro se hunde.
            double strong = Math.min(1, 2.5 * open), lip = (side > 0 ? 0.75 : -0.45) * (0.3 + 1.2 * noise(u + 40 * side, 0, 0, 2.5)) * Math.exp(-far / 1.1) * strong * thick;
            double jag = far < 1.8 ? 0.45 * (hash(Math.round(p.x * 2), Math.round(p.y * 2), Math.round(p.z * 2)) - 0.5) * strong * thick : 0;
            push(p, lip, 0.7 * jag, side * f + jag);
        }

        /** Por donde pasa la grieta a esa altura: tramos rectos que cambian de lado de golpe, de costura en costura. */
        public double path(double u) {
            double q = (u + a) / 3.1;
            int i = (int) Math.floor(q);
            double f = q - i;
            return (knee(i) + (knee(i + 1) - knee(i)) * f);
        }

        private double knee(int i) {
            double drift = 0;
            for (int k = 1; k <= i; k++) drift += (hash(k, seed, 5) - 0.5) * 1.1;
            return b * 0.35 * (drift + (i % 2 == 0 ? 0.9 : -0.9) * (0.4 + hash(i, seed, 6)));
        }

        private void push(Probe p, double n, double t, double s) {
            p.dx += n * nx + t * tx + s * sx;
            p.dy += n * ny + t * ty + s * sy;
            p.dz += n * nz + t * tz + s * sz;
        }

        private double unit(int k) {
            return hash(seed, k, 11);
        }

        /** Lo que hay que sumar para que las costillas caigan justo entre bloque y bloque. */
        private double off(boolean length) {
            double at = length ? cx * tx + cy * ty + cz * tz : cx * sx + cy * sy + cz * sz;
            return at - Math.floor(at) + (int) (5 * unit(length ? 4 : 5));
        }

        /** De 0 en las costillas a 1 en medio del pano. */
        private static double cell(double x, int every) {
            double q = x / every, f = 2 * (q - Math.floor(q)) - 1;
            return 1 - f * f;
        }

        private double noise(double x, double y, double z, double size) {
            x = x / size + seed % 97;
            y /= size;
            z /= size;
            int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
            double fx = x - ix, fy = y - iy, fz = z - iz, out = 0;
            for (int c = 0; c < 8; c++) {
                int i = c & 1, j = c >> 1 & 1, k = c >> 2;
                out += hash(ix + i, iy + j, iz + k) * (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fy : fy) * (k == 0 ? 1 - fz : fz);
            }
            return out;
        }

        @Override
        public double[] box() {
            double k = reach(), ra = k * a + 3, rb = k * b + 3, rh = 2.5 * h;
            double ex = Math.abs(tx) * ra + Math.abs(sx) * rb + Math.abs(nx) * rh, ey = Math.abs(ty) * ra + Math.abs(sy) * rb + Math.abs(ny) * rh, ez = Math.abs(tz) * ra + Math.abs(sz) * rb + Math.abs(nz) * rh;
            return new double[]{cx - ex, cy - ey, cz - ez, cx + ex, cy + ey, cz + ez};
        }

        @Override
        public int shift() {
            return 0;
        }

        @Override
        public Entry moved(int dx, int dy, int dz) {
            return new Dent(kind, seed, cx + dx, cy + dy, cz + dz, nx, ny, nz, tx, ty, tz, a, b, h, depth);
        }

        @Override
        public void write(DataOutput out) throws IOException {
            out.writeByte(kind);
            out.writeInt(seed);
            for (float v : new float[]{(float) cx, (float) cy, (float) cz, nx, ny, nz, tx, ty, tz, a, b, h, depth}) out.writeFloat(v);
        }
    }

    /** Cuanto cambia la luz de una cara al inclinarse: mas clara la que mira arriba y mas oscura la que mira abajo. n0 es como miraba y n1 como mira. */
    public static float light(double x0, double y0, double z0, double x1, double y1, double z1) {
        double tilt = 0.75 * (y1 - y0) + 0.45 * (z1 - z0) + 0.3 * (x1 - x0), turn = 1 - (x0 * x1 + y0 * y1 + z0 * z1);
        return (float) Math.max(0.45, Math.min(1.35, 1 + tilt - 0.35 * turn));
    }

    /** De 1 en el centro a 0 en el borde, sin esquinas. */
    private static double bump(double r) {
        double k = Math.max(0, 1 - r);
        return k * k * (3 - 2 * k);
    }

    public static double hash(long x, long y, long z) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return (h >>> 40) / (double) (1 << 24);
    }
}
