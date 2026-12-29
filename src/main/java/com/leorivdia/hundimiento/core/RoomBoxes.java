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

    private RoomBoxes(int count, int[] at) {
        this.count = count;
        this.at = at;
    }

    public static RoomBoxes of(HullLayout l) {
        int nx = l.nx, ny = l.ny, nz = l.nz, layer = nx * nz, count = 0;
        boolean[] left = new boolean[l.labels.length];
        for (int i = 0; i < left.length; i++) left[i] = l.labels[i] != 0;
        int[] at = new int[6 * 256];
        for (int y = 0, i = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++, i++) {
            if (!left[i]) continue;
            int x1 = x + 1, z1 = z + 1, y1 = y + 1;
            while (x1 < nx && left[i + x1 - x]) x1++;
            while (z1 < nz && row(left, i + nx * (z1 - z), x1 - x)) z1++;
            while (y1 < ny && slab(left, i + layer * (y1 - y), x1 - x, z1 - z, nx)) y1++;
            for (int b = 0; b < y1 - y; b++) for (int c = 0; c < z1 - z; c++) {
                int from = i + layer * b + nx * c;
                Arrays.fill(left, from, from + x1 - x, false);
            }
            if (count * 6 == at.length) at = Arrays.copyOf(at, at.length * 2);
            int k = count++ * 6;
            at[k] = x;
            at[k + 1] = y;
            at[k + 2] = z;
            at[k + 3] = x1;
            at[k + 4] = y1;
            at[k + 5] = z1;
        }
        return new RoomBoxes(count, Arrays.copyOf(at, count * 6));
    }

    private static boolean row(boolean[] left, int from, int length) {
        for (int k = 0; k < length; k++) if (!left[from + k]) return false;
        return true;
    }

    private static boolean slab(boolean[] left, int from, int lx, int lz, int nx) {
        for (int k = 0; k < lz; k++) if (!row(left, from + nx * k, lx)) return false;
        return true;
    }
}
