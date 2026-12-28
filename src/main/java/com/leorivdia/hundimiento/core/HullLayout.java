package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.BitSet;

/** Resultado del analisis: que celdas forman cada sala y por donde se comunican. Inmutable. */
public final class HullLayout {
    public static final int BRICK = 8;
    /** Tope de celdas de la caja que envuelve al barco, para no agotar la memoria. */
    public static final int MAX_CELLS = 150_000_000;

    public final int ox, oy, oz, nx, ny, nz;
    /** Sala de cada celda (sin signo); 0 es exterior o bloque macizo. */
    public final short[] labels;
    /** Numero de salas; sus identificadores van de 1 a roomCount. */
    public final int roomCount;
    public final int[] roomCells;
    /** Una celda cualquiera de cada sala, para reconocerla al guardar y cargar. */
    public final int[] sample;

    // Salas resumidas en grupos de 8x8x8: celdas, centro y dispersion. Van ordenados por sala.
    public final int brickCount;
    /** Los grupos de la sala r estan entre brickStart[r] y brickStart[r + 1]. */
    public final int[] brickStart;
    public final float[] bn, bx, by, bz, cxx, cyy, czz, cxy, cxz, cyz;

    // Huecos, ordenados por pareja de salas. La sala 0 es el mar.
    public final int openingCount;
    public final int[] oa, ob;
    public final float[] area, px, py, pz, ex, ey, ez;
    /** Eje del hueco (0 x, 1 y, 2 z) y sentido desde la sala a hacia la b. */
    public final byte[] axis, dir;
    /** Si es una grieta y no un hueco abierto. */
    public final boolean[] crack;

    /** Material del casco; null en el cliente, que no lo necesita. */
    public final SolidBricks solids;

    /** Huecos del casco que siguen separando dos zonas; los demas ya no cuentan. */
    public final BitSet liveBreaches;

    HullLayout(int ox, int oy, int oz, int nx, int ny, int nz, short[] labels, int rooms,
               int[] oa, int[] ob, float[][] op, byte[] axis, byte[] dir, boolean[] crack, BitSet liveBreaches, SolidBricks solids) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.labels = labels;
        this.roomCount = rooms;
        this.oa = oa;
        this.ob = ob;
        this.openingCount = oa.length;
        this.area = op[0];
        this.px = op[1];
        this.py = op[2];
        this.pz = op[3];
        this.ex = op[4];
        this.ey = op[5];
        this.ez = op[6];
        this.axis = axis;
        this.dir = dir;
        this.crack = crack;
        this.liveBreaches = liveBreaches;
        this.solids = solids;
        this.roomCells = new int[rooms + 1];
        this.sample = new int[rooms + 1];

        int size = BRICK;
        int[] owner = new int[1024];
        double[][] acc = new double[1024][];
        int count = 0;
        int[] found = new int[size * size * size];
        double[][] slot = new double[rooms + 1][];
        for (int y0 = 0; y0 < ny; y0 += size) {
            for (int z0 = 0; z0 < nz; z0 += size) {
                for (int x0 = 0; x0 < nx; x0 += size) {
                    int foundCount = 0;
                    int y1 = Math.min(ny, y0 + size), z1 = Math.min(nz, z0 + size), x1 = Math.min(nx, x0 + size);
                    for (int y = y0; y < y1; y++) {
                        for (int z = z0; z < z1; z++) {
                            int i = nx * (z + nz * y) + x0;
                            for (int x = x0; x < x1; x++, i++) {
                                int r = labels[i] & 0xFFFF;
                                if (r == 0) continue;
                                if (roomCells[r]++ == 0) sample[r] = i;
                                double[] m = slot[r];
                                if (m == null) {
                                    slot[r] = m = new double[10];
                                    found[foundCount++] = r;
                                }
                                double fx = x + 0.5, fy = y + 0.5, fz = z + 0.5;
                                m[0]++;
                                m[1] += fx;
                                m[2] += fy;
                                m[3] += fz;
                                m[4] += fx * fx;
                                m[5] += fy * fy;
                                m[6] += fz * fz;
                                m[7] += fx * fy;
                                m[8] += fx * fz;
                                m[9] += fy * fz;
                            }
                        }
                    }
                    for (int k = 0; k < foundCount; k++) {
                        if (count == owner.length) {
                            owner = Arrays.copyOf(owner, count * 2);
                            acc = Arrays.copyOf(acc, count * 2);
                        }
                        owner[count] = found[k];
                        acc[count++] = slot[found[k]];
                        slot[found[k]] = null;
                    }
                }
            }
        }
        int[] start = new int[rooms + 2];
        for (int i = 0; i < count; i++) start[owner[i] + 1]++;
        for (int r = 1; r < start.length; r++) start[r] += start[r - 1];
        int[] next = start.clone();
        float[][] b = new float[10][count];
        for (int i = 0; i < count; i++) {
            int at = next[owner[i]]++;
            double[] m = acc[i];
            double n = m[0], x = m[1] / n, y = m[2] / n, z = m[3] / n;
            b[0][at] = (float) n;
            b[1][at] = (float) x;
            b[2][at] = (float) y;
            b[3][at] = (float) z;
            b[4][at] = (float) (m[4] / n - x * x + 1.0 / 12);
            b[5][at] = (float) (m[5] / n - y * y + 1.0 / 12);
            b[6][at] = (float) (m[6] / n - z * z + 1.0 / 12);
            b[7][at] = (float) (m[7] / n - x * y);
            b[8][at] = (float) (m[8] / n - x * z);
            b[9][at] = (float) (m[9] / n - y * z);
        }
        this.brickStart = start;
        this.brickCount = count;
        this.bn = b[0];
        this.bx = b[1];
        this.by = b[2];
        this.bz = b[3];
        this.cxx = b[4];
        this.cyy = b[5];
        this.czz = b[6];
        this.cxy = b[7];
        this.cxz = b[8];
        this.cyz = b[9];
    }

    // ---------------------------------------------------------------- envio al cliente

    /** Comprime la forma de las salas: tramos de celdas iguales, y despues deflate. */
    public byte[] encode() {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(4096);
        java.util.zip.Deflater deflater = new java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED);
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(
                new java.util.zip.DeflaterOutputStream(bytes, deflater, 8192), 8192))) {
            for (int v : new int[]{ox, oy, oz, nx, ny, nz, roomCount}) out.writeInt(v);
            for (int i = 0; i < labels.length; ) {
                int j = i + 1;
                while (j < labels.length && labels[j] == labels[i]) j++;
                out.writeShort(labels[i]);
                for (int run = j - i; ; run >>>= 7) {
                    if (run < 128) {
                        out.writeByte(run);
                        break;
                    }
                    out.writeByte(run & 127 | 128);
                }
                i = j;
            }
            out.writeInt(openingCount);
            for (int o = 0; o < openingCount; o++) {
                out.writeShort(oa[o]);
                out.writeShort(ob[o]);
                out.writeByte(axis[o]);
                out.writeByte(dir[o]);
                out.writeBoolean(crack[o]);
                for (float f : new float[]{area[o], px[o], py[o], pz[o], ex[o], ey[o], ez[o]}) out.writeFloat(f);
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            deflater.end();
        }
        return bytes.toByteArray();
    }

    /** Reconstruye las salas en el cliente, con los huecos que las unen. */
    public static HullLayout decode(byte[] data) {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(data)), 8192))) {
            int[] v = new int[7];
            for (int i = 0; i < 7; i++) v[i] = in.readInt();
            long size = (long) v[3] * v[4] * v[5];
            if (v[3] < 1 || v[4] < 1 || v[5] < 1 || size > MAX_CELLS || v[6] < 0 || v[6] > 65535) {
                throw new java.io.IOException("tamano no valido");
            }
            short[] labels = new short[(int) size];
            for (int i = 0; i < labels.length; ) {
                short label = in.readShort();
                int run = 0, shift = 0, part;
                do {
                    part = in.readUnsignedByte();
                    run |= (part & 127) << shift;
                    shift += 7;
                } while (part >= 128 && shift < 35);
                if (run <= 0 || run > labels.length - i || (label & 0xFFFF) > v[6]) throw new java.io.IOException("tramo no valido");
                Arrays.fill(labels, i, i + run, label);
                i += run;
            }
            int n = in.readInt();
            if (n < 0 || n > 4_000_000) throw new java.io.IOException("huecos no validos");
            int[] a = new int[n], b = new int[n];
            float[][] shape = new float[7][n];
            byte[] axis = new byte[n], dir = new byte[n];
            boolean[] crack = new boolean[n];
            for (int o = 0; o < n; o++) {
                a[o] = in.readUnsignedShort();
                b[o] = in.readUnsignedShort();
                axis[o] = in.readByte();
                dir[o] = in.readByte();
                crack[o] = in.readBoolean();
                for (int k = 0; k < 7; k++) shape[k][o] = in.readFloat();
                if (a[o] > v[6] || b[o] > v[6]) throw new java.io.IOException("hueco no valido");
            }
            return new HullLayout(v[0], v[1], v[2], v[3], v[4], v[5], labels, v[6], a, b, shape, axis, dir, crack, new BitSet(), null);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Sala del bloque indicado, o 0. */
    public int roomAtBlock(int bx, int by, int bz) {
        int x = bx - ox, y = by - oy, z = bz - oz;
        if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) return 0;
        return labels[x + nx * (z + nz * y)] & 0xFFFF;
    }

    public long totalRoomCells() {
        long sum = 0;
        for (int c : roomCells) sum += c;
        return sum;
    }
}
