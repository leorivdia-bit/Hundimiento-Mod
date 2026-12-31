package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * Todas las salas de un barco reunidas en cajas lo mas grandes posible. Un transatlantico tiene millones de celdas pero solo unos miles de
 * cajas: con ellas se calcula en cada imagen que parte del mar cae dentro del casco sin mirar celda por celda.
 */
public final class RoomBoxes {
    public final int count;
    /** Seis numeros por caja: la esquina baja y la alta, en celdas de la rejilla. */
    public final int[] at;
    /** De que sala es cada caja, y por que lados da en linea recta al mar. */
    public final int[] room;
    public final byte[] sides;

    private RoomBoxes(int count, int[] at, int[] room, byte[] sides) {
        this.count = count;
        this.at = at;
        this.room = room;
        this.sides = sides;
    }

    public static RoomBoxes of(HullLayout l, Wells wells) {
        int nx = l.nx, ny = l.ny, nz = l.nz, layer = nx * nz, count = 0;
        // Cada caja es de una sola sala: asi se puede dejar ver el mar en las que ya estan a su nivel.
        int[] left = new int[l.labels.length];
        for (int i = 0; i < left.length; i++) left[i] = l.labels[i] == 0 ? 0 : l.labels[i] & 0xFFFF | (wells.sides == null ? 0 : (wells.sides[i] & 63) << 16);
        int[] at = new int[6 * 256], room = new int[256];
        byte[] sides = new byte[256];
        for (int y = 0, i = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++, i++) {
            int key = left[i];
            if (key == 0) continue;
            int x1 = x + 1, z1 = z + 1, y1 = y + 1;
            while (x1 < nx && left[i + x1 - x] == key) x1++;
            while (z1 < nz && row(left, key, i + nx * (z1 - z), x1 - x)) z1++;
            while (y1 < ny && slab(left, key, i + layer * (y1 - y), x1 - x, z1 - z, nx)) y1++;
            for (int b = 0; b < y1 - y; b++) for (int c = 0; c < z1 - z; c++) {
                int from = i + layer * b + nx * c;
                Arrays.fill(left, from, from + x1 - x, 0);
            }
            if (count * 6 == at.length) {
                at = Arrays.copyOf(at, at.length * 2);
                room = Arrays.copyOf(room, count * 2);
                sides = Arrays.copyOf(sides, count * 2);
            }
            room[count] = key & 0xFFFF;
            sides[count] = (byte) (key >> 16);
            int k = count++ * 6;
            at[k] = x;
            at[k + 1] = y;
            at[k + 2] = z;
            at[k + 3] = x1;
            at[k + 4] = y1;
            at[k + 5] = z1;
        }
        return new RoomBoxes(count, Arrays.copyOf(at, count * 6), Arrays.copyOf(room, count), Arrays.copyOf(sides, count));
    }

    private static boolean row(int[] left, int key, int from, int length) {
        for (int k = 0; k < length; k++) if (left[from + k] != key) return false;
        return true;
    }

    private static boolean slab(int[] left, int key, int from, int lx, int lz, int nx) {
        for (int k = 0; k < lz; k++) if (!row(left, key, from + nx * k, lx)) return false;
        return true;
    }
}
