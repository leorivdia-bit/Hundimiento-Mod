package com.leorivdia.hundimiento.core;

import java.util.HashMap;

/** Las caras del casco ya en su sitio: lo que dibuja el mod y lo que mide el banco de pruebas salen de aqui. Java puro, sin Minecraft. */
public final class Plates {
    /** Lo que monta una hilada de chapa sobre la de al lado, en bloques: el doble que en un barco de verdad, para que se note con pixeles de este tamano. */
    public static final float LAP = 0.055f;

    private final Skin.Cells cells;
    /** El casco como estaba antes de romperse: la curva se ajusta con el, para que al faltar un bloque no salten los de al lado. */
    private final Skin.Cells whole;
    private final Rise rise;
    /** Si la chapa va en curva, o con los bloques a la vista. */
    private final boolean curved;
    private final HashMap<Long, float[]> known = new HashMap<>();
    private static final float[] STILL = new float[6];

    public Plates(Skin.Cells cells, Rise rise) {
        this(cells, rise, true);
    }

    public Plates(Skin.Cells cells, Rise rise, boolean curved) {
        this(cells, cells, rise, curved);
    }

    public Plates(Skin.Cells cells, Skin.Cells whole, Rise rise, boolean curved) {
        this.cells = cells;
        this.whole = whole;
        this.rise = curved ? rise : null;
        this.curved = curved;
    }

    public boolean hull(int x, int y, int z) {
        return Corners.hull(cells.at(x, y, z));
    }

    /** En un casco alisado a mano, si esa cara da a la mar (1) o al interior (0). -1 si no es de esos. */
    public int sea(int x, int y, int z, int f) {
        int c = whole.at(x, y, z);
        return Skin.faired(c) ? Corners.sea(whole, x, y, z, c, f) ? 1 : 0 : -1;
    }

    private int plane(int x, int z) {
        return rise.alongX ? x : z;
    }

    /** Lo que sube la esquina (x, y, z) vista desde la rebanada de la celda (cx, cz). */
    private double lift(int x, int y, int z, int cx, int cz) {
        return rise == null ? 0 : rise.lift(y, plane(cx, cz), plane(x, z) - plane(cx, cz));
    }

    private float[] corner(int x, int y, int z, int cx, int cz) {
        int end = rise == null ? 0 : plane(x, z) - plane(cx, cz);
        long key = (x & 0xFFFFFL) << 1 | end & 1L | (z & 0xFFFFFL) << 21 | (long) (y & 0xFFFFF) << 41;
        if (!curved) return STILL;
        float[] v = known.get(key);
        if (v == null) {
            double up = lift(x, y, z, cx, cz);
            v = Corners.at(whole, x, y, z, up);
            if (v == null) v = up == 0 ? STILL : new float[]{0, (float) up, 0, 0, 0, 0};
            known.put(key, v);
        }
        return v;
    }

    /** Lo que se mueven en x y en z las cuatro esquinas de un bloque de cubierta que da al costado por una esquina, a la altura y: si no fueran con la chapa quedaria un triangulo de aire. */
    public float[] hem(int x, int y, int z, int floor) {
        if (!curved) return null;
        float[] out = null;
        for (int k = 0; k < 4; k++) {
            int vx = x + (k & 1), vz = z + (k >> 1);
            boolean bare = false;
            int hulls = 0;
            for (int i = 0; i < 4; i++) {
                int c = whole.at(vx - 1 + (i & 1), floor, vz - 1 + (i >> 1));
                bare |= c == Skin.EMPTY;
                if (Corners.hull(c)) hulls++;
            }
            if (!bare || hulls < 2) continue;
            float[] c = corner(vx, y, vz, x, z);
            if (out == null) out = new float[8];
            out[2 * k] = c[0];
            out[2 * k + 1] = c[2];
        }
        return out;
    }

    /**
     * Las cuatro esquinas de esa cara del bloque, en bloques desde su esquina de abajo, cada una con hacia donde mira el casco ahi: seis numeros por esquina, en el orden de ShapedPlate (A, B,
     * C, D). null si la cara no da a la calle.
     */
    public float[] face(int x, int y, int z, int f) {
        if (!Corners.open(cells, x, y, z, f)) return null;
        float[] out = new float[24];
        int a = Corners.AXIS[f], s = Corners.SIGN[f];
        for (int k = 0; k < 4; k++) {
            int u = k == 1 || k == 2 ? 1 : 0, v = k >= 2 ? 1 : 0;
            int dx = (a == 0 ? s > 0 ? 1 : 0 : 0) + (Corners.U[f] == 0 ? u : 0), dy = (a == 1 ? s > 0 ? 1 : 0 : 0) + (Corners.V[f] == 1 ? v : 0),
                    dz = (a == 2 ? s > 0 ? 1 : 0 : 0) + (Corners.U[f] == 2 ? u : 0) + (Corners.V[f] == 2 ? v : 0);
            float[] c = corner(x + dx, y + dy, z + dz, x, z);
            out[6 * k] = dx + c[0];
            out[6 * k + 1] = dy + c[1];
            out[6 * k + 2] = dz + c[2];
            System.arraycopy(c, 3, out, 6 * k + 3, 3);
        }
        return out;
    }

    /** Si esa cara de ese bloque da a la calle. */
    public boolean open(int x, int y, int z, int f) {
        return Corners.open(cells, x, y, z, f);
    }

    /** La hilada en la que cae un bloque: dos bloques de alto cada una. */
    public int strake(int y, int plane) {
        return rise == null ? y >> 1 : -Math.floorDiv(rise.row(y, plane), 2);
    }

    /** Si es el bloque de abajo de su hilada, y no el de arriba. */
    public boolean low(int y, int plane) {
        return rise == null ? (y & 1) == 0 : Math.floorMod(rise.row(y, plane), 2) == 1;
    }

    /** Si esa hilada va por fuera: una si y otra no. */
    public boolean outer(int y, int plane) {
        return (strake(y, plane) & 1) == 0;
    }

    /** Hacia donde mira la cara en conjunto, o null si se ha quedado en nada. */
    public static float[] normal(float[] c) {
        float ax = c[12] - c[0], ay = c[13] - c[1], az = c[14] - c[2], bx = c[18] - c[6], by = c[19] - c[7], bz = c[20] - c[8];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return l < 4e-3f ? null : new float[]{nx / l, ny / l, nz / l, l / 2};
    }
}
