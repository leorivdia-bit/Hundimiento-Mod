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
        /** El ultimo golpe que ya se ha contado aqui: un golpe grande va en varios moldes, y a cada bloque solo le toca uno. */
        int blow;

        public Probe at(int bx, int by, int bz, double x, double y, double z) {
            this.bx = bx;
            this.by = by;
            this.bz = bz;
            this.x = x;
            this.y = y;
            this.z = z;
            dx = dy = dz = 0;
            blow = 0;
            return this;
        }
    }

    public sealed interface Entry permits Fold, Dent, Shove, Cast {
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
        if (kind == Shove.MARK) {
            int side = in.readByte(), x = in.readInt(), y = in.readInt(), z = in.readInt(), nx = in.readUnsignedByte() + 1, ny = in.readUnsignedByte() + 1, nz = in.readUnsignedByte() + 1;
            long[] bits = new long[(nx * ny * nz + 63) / 64];
            for (int i = 0; i < bits.length; i++) bits[i] = in.readLong();
            return new Shove(side, x, y, z, nx, ny, nz, java.util.BitSet.valueOf(bits));
        }
        if (kind == Cast.MARK || kind == Cast.DRAWN) return Cast.load(in, kind == Cast.DRAWN);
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

    /** Si entre ellas hay alguna rotura o algun agujero. */
    public static boolean tears(Entry[] entries) {
        for (Entry e : entries) if (e instanceof Dent d && (d.kind == TEAR || d.kind == CURL)) return true;
        return false;
    }

    /** La rotura o el agujero en cuyo borde cae ese bloque, o null. */
    public static Dent tear(Entry[] entries, double x, double y, double z) {
        for (int i = entries.length - 1; i >= 0; i--) {
            if (!(entries[i] instanceof Dent d) || d.kind != TEAR && d.kind != CURL) continue;
            double dx = x - d.cx, dy = y - d.cy, dz = z - d.cz, w = dx * d.nx + dy * d.ny + dz * d.nz, u = dx * d.tx + dy * d.ty + dz * d.tz, v = dx * d.sx + dy * d.sy + dz * d.sz;
            if (Math.abs(w) > (d.kind == TEAR ? d.h : 1.3) || Math.abs(u) > d.a + 2 || Math.abs(v) > d.b + 2) continue;
            return d;
        }
        return null;
    }

    /** Si la cara de un bloque y la de su vecino siguen pegadas. Si no, por la rendija se ve el canto y hay que dibujarlo. Lados: -y, +y, -z, +z, -x, +x, como en el juego. */
    public static boolean joined(Entry[] entries, Probe p, int bx, int by, int bz, int side) {
        int nx = bx + (side == 4 ? -1 : side == 5 ? 1 : 0), ny = by + (side == 0 ? -1 : side == 1 ? 1 : 0), nz = bz + (side == 2 ? -1 : side == 3 ? 1 : 0);
        for (double[] c : CORNERS[side]) {
            apply(entries, p.at(bx, by, bz, bx + c[0], by + c[1], bz + c[2]));
            double dx = p.dx, dy = p.dy, dz = p.dz;
            apply(entries, p.at(nx, ny, nz, bx + c[0], by + c[1], bz + c[2]));
            if (Math.abs(p.dx - dx) + Math.abs(p.dy - dy) + Math.abs(p.dz - dz) > 0.006) return false;
        }
        // Con las esquinas en su sitio, un borde curvado puede separarse por el medio de otro que sigue recto: se miran el centro de la cara y el de sus cuatro bordes.
        double[] lo = CORNERS[side][0];
        int axis = side < 2 ? 1 : side < 4 ? 2 : 0, u = (axis + 1) % 3;
        for (int k = 0; k < 5; k++) {
            double mu = k == 1 ? 0 : k == 2 ? 1 : 0.5, mv = k == 3 ? 0 : k == 4 ? 1 : 0.5;
            double x = bx + (axis == 0 ? lo[0] : u == 0 ? mu : mv), y = by + (axis == 1 ? lo[1] : u == 1 ? mu : mv), z = bz + (axis == 2 ? lo[2] : u == 2 ? mu : mv);
            apply(entries, p.at(bx, by, bz, x, y, z));
            double dx = p.dx, dy = p.dy, dz = p.dz;
            apply(entries, p.at(nx, ny, nz, x, y, z));
            if (Math.abs(p.dx - dx) + Math.abs(p.dy - dy) + Math.abs(p.dz - dz) > 0.03) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- pliegues

    /**
     * Un aplastamiento de Crumple. Los bloques de cada columna se han movido un numero entero; field es lo que de verdad habia que
     * moverlos. La diferencia se le da al dibujo, y la quilla o la cubierta quedan en curva y no a escalones.
     */
    /** Sin los labios que se levantan de costado: a un suelo no lo dobla hacia fuera lo que revienta la chapa de al lado. Con el, sus cubos asomaban por el agujero. */
    public static Entry[] flat(Entry[] entries) {
        int n = 0;
        for (Entry e : entries) if (e instanceof Dent d && d.kind == CURL && Math.abs(d.ny) < 0.6) n++;
        if (n == 0) return entries;
        if (n == entries.length) return null;
        Entry[] out = new Entry[entries.length - n];
        n = 0;
        for (Entry e : entries) if (!(e instanceof Dent d && d.kind == CURL && Math.abs(d.ny) < 0.6)) out[n++] = e;
        return out;
    }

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

    // ---------------------------------------------------------------- chapas metidas hacia dentro

    /**
     * Bloques que un golpe ha metido una celda hacia dentro. Se dibujan contando desde donde estaban: asi la chapa hundida sigue unida a la de alrededor y lo que se ve es
     * la abolladura, y no un escalon.
     */
    public static final class Shove implements Entry {
        private static final int MARK = -2;
        /** Hacia donde, con los lados del juego: abajo, arriba, norte, sur, oeste, este. */
        public final int side;
        private final int x0, y0, z0, nx, ny, nz;
        private final java.util.BitSet cells;

        Shove(int side, int x0, int y0, int z0, int nx, int ny, int nz, java.util.BitSet cells) {
            this.side = side;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.cells = cells;
        }

        /** cells, las celdas en las que han quedado: x, y, z seguidas. Devuelve null si estan demasiado repartidas. */
        public static Shove of(int side, int[] cells) {
            int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int i = 0; i < cells.length; i++) {
                low[i % 3] = Math.min(low[i % 3], cells[i]);
                high[i % 3] = Math.max(high[i % 3], cells[i]);
            }
            int nx = high[0] - low[0] + 1, ny = high[1] - low[1] + 1, nz = high[2] - low[2] + 1;
            if (cells.length < 3 || nx > 256 || ny > 256 || nz > 256 || (long) nx * ny * nz > 400_000) return null;
            java.util.BitSet bits = new java.util.BitSet();
            for (int i = 0; i < cells.length; i += 3) bits.set(cells[i] - low[0] + nx * (cells[i + 2] - low[2] + nz * (cells[i + 1] - low[1])));
            return new Shove(side, low[0], low[1], low[2], nx, ny, nz, bits);
        }

        boolean has(int bx, int by, int bz) {
            int x = bx - x0, y = by - y0, z = bz - z0;
            return x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz && cells.get(x + nx * (z + nz * y));
        }

        @Override
        public void apply(Probe p) {
            if (!has(p.bx, p.by, p.bz)) return;
            int back = (side & 1) == 1 ? -1 : 1;
            if (side < 2) {
                p.dy += back;
                p.y += back;
                p.by += back;
            } else if (side < 4) {
                p.dz += back;
                p.z += back;
                p.bz += back;
            } else {
                p.dx += back;
                p.x += back;
                p.bx += back;
            }
        }

        @Override
        public double[] box() {
            return new double[]{x0 - 1, y0 - 1, z0 - 1, x0 + nx + 1, y0 + ny + 1, z0 + nz + 1};
        }

        @Override
        public int shift() {
            return 1;
        }

        @Override
        public Entry moved(int dx, int dy, int dz) {
            return new Shove(side, x0 + dx, y0 + dy, z0 + dz, nx, ny, nz, cells);
        }

        @Override
        public void write(DataOutput out) throws IOException {
            out.writeByte(MARK);
            out.writeByte(side);
            out.writeInt(x0);
            out.writeInt(y0);
            out.writeInt(z0);
            out.writeByte(nx - 1);
            out.writeByte(ny - 1);
            out.writeByte(nz - 1);
            long[] bits = java.util.Arrays.copyOf(cells.toLongArray(), (nx * ny * nz + 63) / 64);
            for (long b : bits) out.writeLong(b);
        }
    }

    // ---------------------------------------------------------------- lo que ha salido del armazon

    /** Hacia que lado ha metido un golpe el bloque de esa celda (ver Shove.side), o -1. Se dibuja donde estaba, asi que para la forma del casco sigue alli. */
    public static int shoved(Entry[] entries, int x, int y, int z) {
        if (entries != null) for (Entry e : entries) if (e instanceof Shove s && s.has(x, y, z)) return s.side;
        return -1;
    }

    private static final int[][] WAYS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /** Lo que se ve en esa celda es lo que hay en ella. */
    public static final int[] HERE = {};

    /** De que celda viene lo que se ve en esa: HERE, la misma; la de al lado, si un golpe lo ha metido alli; o null si lo que hay en ella se ve en otra. */
    public static int[] source(Entry[] entries, int x, int y, int z) {
        boolean away = false;
        if (entries != null) for (Entry e : entries) if (e instanceof Shove s) {
            int[] w = WAYS[s.side];
            if (s.has(x + w[0], y + w[1], z + w[2])) return new int[]{x + w[0], y + w[1], z + w[2]};
            away |= s.has(x, y, z);
        }
        return away ? null : HERE;
    }

    /** Si entre todas esas deformaciones han tumbado ese bloque. */
    public static boolean laid(Entry[] entries, int bx, int by, int bz) {
        boolean any = false;
        if (entries != null) for (Entry e : entries) any |= e instanceof Cast c && c.find(bx, by, bz) >= 0;
        if (!any) return false;
        // Puede haberse tumbado en varias veces, cada una apuntada aparte: cuenta donde acaban su pie y su punta.
        Probe p = new Probe().at(bx, by, bz, bx + 0.5, by, bz + 0.5);
        apply(entries, p);
        double x = p.dx, z = p.dz;
        p.at(bx, by, bz, bx + 0.5, by + 1, bz + 0.5);
        apply(entries, p);
        return Math.abs(p.dx - x) + Math.abs(p.dz - z) > 0.25;
    }

    /**
     * La forma que han dejado las cuentas del armazon: donde ha quedado cada una de las ocho esquinas de cada bloque, y los bloques enteros que se ha movido. Aqui no hay ninguna
     * formula. Dos bloques que siguen unidos tienen la misma esquina; si su union se ha partido, cada uno la suya, y entre los dos se ve el hueco.
     */
    public static final class Cast implements Entry {
        static final int MARK = -3, DRAWN = -4;
        /** Lo mas lejos de su celda que se puede dibujar un bloque: mas alla no le cabe al juego en su trozo de mundo. */
        static final int LEASH = 7;
        /** Si los bloques siguen en su celda y solo se dibujan en otro sitio: asi se ve arrugarse un barco enorme sin mover cien mil bloques en cada paso. */
        private final boolean drawn;
        /** Partes en que se divide un bloque para apuntar cuanto se ha movido una esquina. */
        public static final int PARTS = 60;
        private final int x0, y0, z0, nx, ny, nz;
        /** Celda en la que ha quedado cada bloque, por orden; lo que se ha movido, tres por bloque; y sus ocho esquinas por tres ejes, contando desde esa celda. */
        private final int[] cell;
        private final byte[] step, by;
        private final int[] table;
        private final int far, blow;

        private Cast(int blow, int x0, int y0, int z0, int nx, int ny, int nz, int[] cell, byte[] step, byte[] by, int[] table, int far, boolean drawn) {
            this.drawn = drawn;
            this.blow = blow;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.cell = cell;
            this.step = step;
            this.by = by;
            if (table == null) {
                table = new int[Integer.highestOneBit(Math.max(4, cell.length)) * 4];
                for (int i = 0; i < cell.length; i++) {
                    int h = slot(cell[i], table.length);
                    while (table[h] != 0) h = h + 1 & table.length - 1;
                    table[h] = i + 1;
                }
                if (!drawn) for (byte b : step) far = Math.max(far, Math.abs(b));
            }
            this.table = table;
            this.far = far;
        }

        private static int slot(int cell, int size) {
            int h = cell * 0x9E3779B9;
            return (h ^ h >>> 15) & size - 1;
        }

        /**
         * cells, donde ha quedado cada bloque: x, y, z seguidas; step, lo que se ha movido cada uno, en bloques enteros; by, sus esquinas en partes de bloque contando desde donde
         * ha quedado. count, cuantos hay; blow, de que golpe es: los moldes del mismo golpe llevan el mismo numero, y no se suman.
         */
        public static Cast of(int blow, int[] cells, byte[] step, byte[] by, int count) {
            return of(blow, cells, step, by, count, false);
        }

        public static Cast of(int blow, int[] cells, byte[] step, byte[] by, int count, boolean drawn) {
            if (count == 0) return null;
            int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (int i = 0; i < 3 * count; i++) {
                low[i % 3] = Math.min(low[i % 3], cells[i]);
                high[i % 3] = Math.max(high[i % 3], cells[i]);
            }
            int nx = high[0] - low[0] + 1, nz = high[2] - low[2] + 1;
            int[] cell = new int[count];
            for (int i = 0; i < count; i++) cell[i] = cells[3 * i] - low[0] + nx * (cells[3 * i + 2] - low[2] + nz * (cells[3 * i + 1] - low[1]));
            return new Cast(blow, low[0], low[1], low[2], nx, high[1] - low[1] + 1, nz, cell, java.util.Arrays.copyOf(step, 3 * count), java.util.Arrays.copyOf(by, 24 * count), null, 0, drawn);
        }

        public int count() {
            return cell.length;
        }

        /** Si los dos son de la misma pieza y del mismo golpe. */
        public boolean sameBlow(Cast other) {
            return blow == other.blow;
        }

        private int find(int bx, int by, int bz) {
            int x = bx - x0, y = by - y0, z = bz - z0;
            if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) return -1;
            int c = x + nx * (z + nz * y), h = slot(c, table.length);
            while (table[h] != 0) {
                if (cell[table[h] - 1] == c) return table[h] - 1;
                h = h + 1 & table.length - 1;
            }
            return -1;
        }

        @Override
        public void apply(Probe p) {
            if (p.blow == blow) return;
            int i = find(p.bx, p.by, p.bz);
            if (i < 0) return;
            p.blow = blow;
            double fx = p.x - p.bx, fy = p.y - p.by, fz = p.z - p.bz, dx = 0, dy = 0, dz = 0;
            for (int c = 0; c < 8; c++) {
                double w = ((c & 1) == 0 ? 1 - fx : fx) * ((c & 2) == 0 ? 1 - fy : fy) * ((c & 4) == 0 ? 1 - fz : fz);
                if (w == 0) continue;
                int o = 24 * i + 3 * c;
                dx += w * by[o];
                dy += w * by[o + 1];
                dz += w * by[o + 2];
            }
            p.dx += dx / PARTS;
            p.dy += dy / PARTS;
            p.dz += dz / PARTS;
            // Lo de antes de este golpe esta medido donde estaba el bloque entonces.
            int sx = step[3 * i], sy = step[3 * i + 1], sz = step[3 * i + 2];
            if (drawn) {
                p.dx += sx;
                p.dy += sy;
                p.dz += sz;
                return;
            }
            p.bx -= sx;
            p.by -= sy;
            p.bz -= sz;
            p.x -= sx;
            p.y -= sy;
            p.z -= sz;
        }

        @Override
        public double[] box() {
            return new double[]{x0, y0, z0, x0 + nx, y0 + ny, z0 + nz};
        }

        @Override
        public int shift() {
            return far;
        }

        @Override
        public Entry moved(int dx, int dy, int dz) {
            Cast copy = new Cast(blow, x0 + dx, y0 + dy, z0 + dz, nx, ny, nz, cell, step, by, table, far, drawn);
            copy.packed = packed;
            return copy;
        }

        /** Ya comprimido: nunca cambia, y apretarlo otra vez cada vez que se guarda o se manda a alguien se notaba en el juego. */
        private byte[] packed;

        /** Si todavia esta sin comprimir, lo hace aparte, para que al guardar o al mandarlo ya este hecho. */
        public void ready() {
            if (packed == null) java.util.concurrent.CompletableFuture.runAsync(this::press);
        }

        /** Lo comprime ya, en el hilo que lo ha calculado, para que no tenga que hacerlo el del juego. */
        public Cast press() {
            try {
                pack();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return this;
        }

        private synchronized byte[] pack() throws IOException {
            if (packed != null) return packed;
            // Por filas y restando lo del bloque de antes: casi todo son ceros, y ocupa la decima parte. Primero todo junto y luego se comprime de una vez: byte a byte tardaba veinte veces mas.
            int n = cell.length, o = 0;
            byte[] raw = new byte[31 * n];
            for (int i = 0; i < n; i++) {
                int d = cell[i] - (i == 0 ? 0 : cell[i - 1]);
                raw[o++] = (byte) (d >> 24);
                raw[o++] = (byte) (d >> 16);
                raw[o++] = (byte) (d >> 8);
                raw[o++] = (byte) d;
            }
            for (int k = 0; k < 3; k++) for (int i = 0; i < n; i++) raw[o++] = (byte) (step[3 * i + k] - (i == 0 ? 0 : step[3 * i + k - 3]));
            for (int k = 0; k < 24; k++) for (int i = 0; i < n; i++) raw[o++] = (byte) (by[24 * i + k] - (i == 0 ? 0 : by[24 * i + k - 24]));
            java.util.zip.Deflater press = new java.util.zip.Deflater(3);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(raw.length / 6 + 64);
            try {
                press.setInput(raw);
                press.finish();
                byte[] part = new byte[1 << 16];
                while (!press.finished()) bytes.write(part, 0, press.deflate(part));
            } finally {
                press.end();
            }
            return packed = bytes.toByteArray();
        }

        @Override
        public void write(DataOutput out) throws IOException {
            byte[] bytes = pack();
            out.writeByte(drawn ? DRAWN : MARK);
            for (int i : new int[]{blow, x0, y0, z0, nx, ny, nz, cell.length, bytes.length}) out.writeInt(i);
            out.write(bytes);
        }

        static Cast load(DataInput in, boolean drawn) throws IOException {
            int blow = in.readInt(), x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), nx = in.readInt(), ny = in.readInt(), nz = in.readInt(), n = in.readInt(), size = in.readInt();
            if (n < 1 || n > 500_000 || nx < 1 || ny < 1 || nz < 1 || size < 1 || size > 40_000_000) throw new IOException("molde de " + n);
            byte[] bytes = new byte[size];
            in.readFully(bytes);
            int[] cell = new int[n];
            byte[] step = new byte[3 * n], by = new byte[24 * n];
            try (java.io.DataInputStream z = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(bytes))))) {
                for (int i = 0; i < n; i++) cell[i] = z.readInt() + (i == 0 ? 0 : cell[i - 1]);
                for (int k = 0; k < 3; k++) for (int i = 0; i < n; i++) step[3 * i + k] = (byte) (z.readByte() + (i == 0 ? 0 : step[3 * i + k - 3]));
                for (int k = 0; k < 24; k++) for (int i = 0; i < n; i++) by[24 * i + k] = (byte) (z.readByte() + (i == 0 ? 0 : by[24 * i + k - 24]));
            }
            Cast made = new Cast(blow, x0, y0, z0, nx, ny, nz, cell, step, by, null, 0, drawn);
            made.packed = bytes;
            return made;
        }
    }

    // ---------------------------------------------------------------- abolladuras, arrugas, bordes y grietas

    /** Las formas que puede tomar una chapa. */
    public static final int DISH = 0, WRINKLE = 1, CURL = 2, CRACK = 3, SAG = 4,
            // Vistas en pecios de verdad: pliegue seco de quilla a cubierta (Lusitania), rollos de chapa donde apoya la proa (Britannic), costado abombado junto a la
            // rotura, cubiertas partidas en panos planos y techos hundidos como una sabana (Titanic), rotura con dientes (Britannic) y costura abierta.
            CREASE = 5, ROLL = 6, BELLY = 7, SLAB = 8, SHEET = 9, TEAR = 10, SEAM = 11,
            // La raja que deja un golpe en mitad de una chapa: abierta en el centro y cerrada en las dos puntas.
            GASH = 12,
            // Un pano de cubierta que cede entre sus cuatro apoyos: cuatro faldones planos hasta una arista recta, como rompe una losa.
            HIP = 13;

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
            return kind == CURL ? 2.6 : kind == CRACK || kind >= CREASE ? 1.05 : 1.5;
        }

        @Override
        public void apply(Probe p) {
            double x = p.x - cx, y = p.y - cy, z = p.z - cz;
            double w = x * nx + y * ny + z * nz;
            if (kind == TEAR || Math.abs(w) > 2.5 * h) return;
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
                case HIP -> {
                    // Lo que baja depende solo de lo lejos que este el apoyo mas cercano: por eso las caras son planas y las aristas, rectas. Entre bao y bao la tabla cuelga un poco mas.
                    double e = Math.min(a - Math.abs(u), b - Math.abs(v));
                    if (e <= 0) return;
                    double f = Math.min(1, e / Math.min(a, b));
                    push(p, depth * f * (0.93 + 0.07 * cell(a > b ? u + off(true) : v + off(false), 4)) * thick, 0, 0);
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
                case CRACK, GASH -> crack(p, u, v, thick);
                case CREASE -> {
                    // Un doblez seco de un lado a otro del costado: dos caras planas que se encuentran en una arista, y cada canto levanta un poco la chapa de al lado. Mas
                    // hondo por un extremo, donde ademas se abre en dos.
                    double q = (u + a) / (2 * a);
                    if (q < 0 || q > 1) return;
                    double deep = 0.35 + 0.65 * q, wide = b * (0.35 + 0.65 * q), line = 0.10 * a * (unit(1) - 0.5) * Math.sin(3 * q + 6 * unit(2)), fork = Math.max(0, q - 0.55) * 1.7 * b;
                    double end = Math.min(1, Math.min(6 * q, 5 * (1 - q) + 0.25)), one = Math.abs(v - line - fork) / wide, two = Math.abs(v - line + fork) / wide, near = Math.min(one, two);
                    double f = near < 1 ? -(1 - near) : near < 1.6 ? 0.22 * (1 - Math.abs(near - 1.3) / 0.3) : 0;
                    push(p, depth * deep * end * f * thick, 0, 0);
                }
                case ROLL -> {
                    // La chapa apretada contra el fondo se enrolla en uno o dos rulos gordos, con un valle estrecho entre ellos y pellizcos cada pocos metros.
                    double q = (v / b + 1) / 2;
                    if (Math.abs(u) > a || q <= 0 || q >= 1) return;
                    int rolls = b > 2.6 ? 2 : 1;
                    double at = q * rolls, x1 = 2 * (at - Math.floor(at)) - 1, bulge = Math.sqrt(Math.max(0, 1 - x1 * x1)), row = Math.floor(at);
                    double cell = (u + 90) / (4.2 + 2 * unit(3)) + 0.4 * row, pinch = Math.abs(cell - Math.rint(cell)), ends = Math.min(1, 3 * (1 - Math.abs(u) / a));
                    double much = (0.6 + 0.6 * hash(Math.round(Math.floor(cell + 0.5)), seed, 41 + (int) row)) * (0.35 + 0.65 * Math.min(1, 5.5 * pinch));
                    push(p, depth * ends * (bulge * much - 0.18) * thick, 0, 0.18 * depth * ends * x1 * bulge * thick);
                }
                case BELLY -> {
                    // El costado se hincha entero, como un barril. Lo mas gordo, junto a la rotura; de ahi se va quedando recto.
                    double q = (u + a) / (2 * a), side = Math.abs(v) / b;
                    if (q < 0 || q > 1 || side >= 1) return;
                    double round = Math.cos(Math.PI / 2 * side);
                    push(p, depth * round * round * (1 - q) * (1 - q) * (1 + 0.8 * q) * thick, 0, 0);
                }
                case SLAB -> {
                    // Una cubierta que pierde sus apoyos se parte en panos planos, y cada uno queda a su aire. El bloque es del pano en el que cae su centro.
                    double mx = p.bx + 0.5 - cx, my = p.by + 0.5 - cy, mz = p.bz + 0.5 - cz, mu = mx * tx + my * ty + mz * tz, mv = mx * sx + my * sy + mz * sz;
                    double lu = 5.2 + 2 * unit(1), lv = 4.4 + 2 * unit(2);
                    int j = (int) Math.floor(mv / lv + unit(3)), i = (int) Math.floor(mu / lu + 0.5 * hash(j, seed, 51));
                    double cu = (i + 0.5 - 0.5 * hash(j, seed, 51)) * lu, cv = (j + 0.5 - unit(3)) * lv, far = Math.max(Math.abs(cu) / a, Math.abs(cv) / b);
                    if (far >= 1) return;
                    double k0 = Math.min(1, 1.8 * (1 - far)), drop = 0.35 + 0.65 * hash(i, j, seed + 52), su = 0.34 * (hash(i, j, seed + 53) - 0.5) + 0.10 * Math.signum(cu), sv = 0.34 * (hash(i, j, seed + 54) - 0.5);
                    push(p, depth * k0 * (drop + su * (u - cu) + sv * (v - cv)) * thick, 0, 0);
                }
                case SHEET -> {
                    // Chapa fina sin nada debajo: cae como una sabana, con arrugas largas y los bordes vueltos.
                    double far = Math.max(Math.abs(u) / a, Math.abs(v) / b);
                    if (far >= 1) return;
                    double hang = Math.min(1, 2.4 * (1 - far)), fold = 1 - Math.abs(2 * noise(u + 0.5 * v, 0.6 * v - 0.2 * u, 3, 3.4) - 1), low = noise(u, v, 9, 6.5);
                    push(p, depth * hang * (0.35 + 0.75 * low - 0.55 * fold * fold) * thick, 0, 0);
                }
                case SEAM -> {
                    // La costura de remaches cede y las dos planchas se separan: un corte recto, con un labio levantado, que se cierra hacia dentro del barco.
                    double q = (u + a) / (2 * a);
                    if (q > 1) return;
                    double open = 0.5 * depth * (1 - Math.max(0, q)), side = (p.bx + 0.5 - cx) * sx + (p.by + 0.5 - cy) * sy + (p.bz + 0.5 - cz) * sz > 0 ? 1 : -1, f = Math.exp(-Math.abs(v) / Math.max(1, b));
                    push(p, (side > 0 ? 1.1 : -0.3) * open * f * f * thick, 0, side * open * f * thick);
                }
                default -> {
                }
            }
        }

        /** La grieta va de -a a a por t, haciendo zigzag; cada bloque se aparta hacia su lado y los bordes encajan como un papel roto. */
        private void crack(Probe p, double u, double v, double thick) {
            double x = p.bx + 0.5 - cx, y = p.by + 0.5 - cy, z = p.bz + 0.5 - cz;
            double bu = x * tx + y * ty + z * tz, bv = x * sx + y * sy + z * sz;
            double s = Math.max(-1, Math.min(1, u / a));
            // Ancha en la boca y cada vez mas fina hacia la punta.
            double open = kind == GASH ? 0.5 * depth * Math.sqrt(Math.max(0, 1 - s * s)) : u < -a - 1 ? 0 : 0.5 * depth * Math.pow(Math.max(0, 1 - Math.max(0, (u + a) / (2 * a))), 0.8);
            if (open < 0.01) return;
            double line = path(bu), side = bv >= line ? 1 : -1, far = Math.abs(v - path(u));
            double f = open * Math.exp(-far / Math.max(1.2, 0.5 * b)) * thick;
            // Un labio de la grieta se levanta y el otro se hunde.
            double strong = Math.min(1, 2.5 * open), lip = (kind == GASH ? 0.6 : side > 0 ? 0.75 : -0.45) * (0.3 + 1.2 * noise(u + 40 * side, 0, 0, 2.5)) * Math.exp(-far / 1.1) * strong * thick;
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
            double x = n * nx + t * tx + s * sx, y = n * ny + t * ty + s * sy, z = n * nz + t * tz + s * sz;
            p.dx += x;
            p.dy += y;
            p.dz += z;
            // La siguiente parte de donde ha quedado la chapa, no de donde estaba: sumadas sin mas, varias abolladuras juntas meterian la chapa de fuera por detras de la de dentro.
            p.x += x;
            p.y += y;
            p.z += z;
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
