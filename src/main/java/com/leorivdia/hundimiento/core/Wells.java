package com.leorivdia.hundimiento.core;

/**
 * Las columnas que dan al mar. Encima de un boquete en el fondo no hay suelo: el mar sube por el en un instante y ahi se ve el propio mar, no una sala seca con el cielo
 * asomando por debajo. Para cada celda dice hacia que lados se sale al mar en linea recta.
 */
public final class Wells {
    /** Un bit por lado: -x, +x, -y, +y, -z, +z. Null si no hay ninguna. */
    public final byte[] sides;
    private final int nx, ny, nz;

    public Wells(HullLayout l) {
        nx = l.nx;
        ny = l.ny;
        nz = l.nz;
        int[] stride = {1, nx * nz, nx}, size = {nx, ny, nz};
        byte[] out = null;
        for (int o = 0; o < l.openingCount; o++) {
            boolean a = l.oa[o] == 0, b = l.ob[o] == 0;
            if (l.crack[o] || a == b) continue;
            int axis = l.axis[o], u = (axis + 1) % 3, v = (axis + 2) % 3;
            float[] p = {l.px[o], l.py[o], l.pz[o]}, e = {l.ex[o], l.ey[o], l.ez[o]};
            // De costado solo cuentan los boquetes: con las ventanas saldrian miles de rayas.
            if (axis != 1 && Math.min(e[u], e[v]) < 1.4) continue;
            // dir va de la sala a a la b: hacia donde queda la sala vista desde el hueco.
            int in = a ? l.dir[o] : -l.dir[o], bit = 1 << (2 * axis + (in > 0 ? 0 : 1)), plane = Math.round(p[axis]);
            for (int q = (int) Math.floor(p[u] - e[u] + 0.01f); q < p[u] + e[u] - 0.01f; q++) for (int w = (int) Math.floor(p[v] - e[v] + 0.01f); w < p[v] + e[v] - 0.01f; w++) {
                if (q < 0 || w < 0 || q >= size[u] || w >= size[v]) continue;
                int base = q * stride[u] + w * stride[v], c = in > 0 ? plane : plane - 1;
                // El limite puede caer a un lado o a otro del bloque del hueco.
                for (int t = 0; t < 3 && inside(c, size[axis]) && l.labels[base + c * stride[axis]] == 0; t++) c += in;
                for (; inside(c, size[axis]) && l.labels[base + c * stride[axis]] != 0; c += in) {
                    if (out == null) out = new byte[l.labels.length];
                    out[base + c * stride[axis]] |= (byte) bit;
                }
            }
        }
        sides = out;
    }

    private static boolean inside(int c, int size) {
        return c >= 0 && c < size;
    }

    /** El lado del barco que mira hacia abajo, o -1 si esta demasiado de esquina. */
    public static int down(double ux, double uy, double uz) {
        double ax = Math.abs(ux), ay = Math.abs(uy), az = Math.abs(uz), most = Math.max(ax, Math.max(ay, az));
        if (most < 0.8) return -1;
        return most == ax ? ux > 0 ? 0 : 1 : most == ay ? uy > 0 ? 2 : 3 : uz > 0 ? 4 : 5;
    }

    public boolean open(int x, int y, int z, int side) {
        return sides != null && side >= 0 && x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz && (sides[x + nx * (z + nz * y)] >> side & 1) != 0;
    }
}
