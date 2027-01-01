package com.leorivdia.hundimiento.core;

/**
 * El alisado: de un casco hecho a escalones, con cubos, a la chapa en curva que los une. De cada cubo que da a la calle se mira por donde anda la pared alrededor, se le ajusta una superficie
 * suave y de ella salen las cuatro esquinas de su plancha. Java puro, sin Minecraft.
 */
public final class Fair {
    /** Hasta donde se mira alrededor, y como va pesando menos. */
    private static final int REACH = 4;
    private static final double WIDE = 2.0;
    /** Lo que puede entrar o salir la pared en ese trecho sin dejar de ser la misma. */
    private static final int DEEP = 4;
    /** Hasta donde se busca otra pared del barco enfrente, para saber si una cara da a la calle o a una bodega. */
    private final int far;
    private final Skin.Cells cells;

    /** Lo ya contestado de cada cara: 1 si da a la calle, 2 si no. */
    private final java.util.HashMap<Long, Byte> known = new java.util.HashMap<>();

    public Fair(Skin.Cells cells, int far) {
        this.cells = cells;
        this.far = far;
    }

    private boolean hull(int x, int y, int z) {
        return Corners.hull(cells.at(x, y, z));
    }

    /** Si desde esa cara se sale a la calle sin encontrar mas barco. */
    private boolean outside(int x, int y, int z, int f) {
        long key = (x & 0xFFFFFL) << 3 | f | (z & 0xFFFFFL) << 23 | (long) (y & 0xFFFFF) << 43;
        Byte k = known.get(key);
        if (k == null) known.put(key, k = (byte) (free(x, y, z, f) ? 1 : 2));
        return k == 1;
    }

    private boolean free(int x, int y, int z, int f) {
        int dx = Corners.AXIS[f] == 0 ? Corners.SIGN[f] : 0, dy = Corners.AXIS[f] == 1 ? Corners.SIGN[f] : 0, dz = Corners.AXIS[f] == 2 ? Corners.SIGN[f] : 0;
        for (int k = 1; k <= far; k++) {
            int c = cells.at(x + k * dx, y + k * dy, z + k * dz);
            if (Corners.hull(c) || c == Corners.SOLID) return false;
        }
        return true;
    }

    /** Hacia donde mira ese cubo: la cara de la calle que mas va con la pared de alrededor. -1 si no da a la calle, o si solo da por arriba. */
    private int facing(int x, int y, int z) {
        boolean[] open = new boolean[6];
        int many = 0;
        for (int f = 0; f < 6; f++) if (f != 1 && Corners.open(cells, x, y, z, f) && outside(x, y, z, f)) {
            open[f] = true;
            many++;
        }
        if (many == 0) return -1;
        double[] n = new double[3];
        for (int dy = -2; dy <= 2; dy++) for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
            int cx = x + dx, cy = y + dy, cz = z + dz;
            if (!hull(cx, cy, cz)) continue;
            double w = Math.exp(-(dx * dx + dy * dy + dz * dz) / 5.0);
            for (int f = 0; f < 6; f++) if (f != 1 && Corners.open(cells, cx, cy, cz, f) && outside(cx, cy, cz, f)) n[Corners.AXIS[f]] += Corners.SIGN[f] * w;
        }
        int best = -1;
        double most = 0;
        for (int f = 0; f < 6; f++) if (open[f]) {
            double v = Corners.SIGN[f] * n[Corners.AXIS[f]];
            // La quilla y el pantoque cuentan como costado mientras puedan: asi las tracas siguen a nivel.
            if (f == 0) v *= 0.8;
            if (v > most) {
                most = v;
                best = f;
            }
        }
        return best;
    }

    /** La plancha que le toca a ese cubo (ver Skin.plate), o 0 si se queda en cubo. */
    public int plate(int x, int y, int z) {
        if (!hull(x, y, z)) return 0;
        int face = facing(x, y, z);
        if (face < 0) return 0;
        int axis = Corners.AXIS[face], sign = Corners.SIGN[face];
        double[][] m = new double[6][7];
        double sum = 0;
        boolean step = false;
        for (int i = -REACH; i <= REACH; i++) for (int j = -REACH; j <= REACH; j++) {
            int h = height(x, y, z, face, axis, sign, i, j);
            if (h == Integer.MIN_VALUE) continue;
            if (h != 0) step = true;
            double w = Math.exp(-(i * i + j * j) / (2 * WIDE * WIDE));
            double[] q = {1, i, j, i * i, i * j, j * j};
            sum += w;
            for (int r = 0; r < 6; r++) {
                for (int c = 0; c < 6; c++) m[r][c] += w * q[r] * q[c];
                m[r][6] += w * q[r] * h;
            }
        }
        if (!step) return 0;
        for (int r = 1; r < 6; r++) m[r][r] += (r < 3 ? 0.02 : 0.6) * sum;
        double[] s = Skin.solve(m);
        if (s == null) return 0;
        int[] v = new int[4];
        boolean flat = true;
        for (int k = 0; k < 4; k++) {
            double a = k == 1 || k == 2 ? 0.5 : -0.5, b = k >= 2 ? 0.5 : -0.5;
            double out = s[0] + s[1] * a + s[2] * b + s[3] * a * a + s[4] * a * b + s[5] * b * b;
            v[k] = (int) Math.max(0, Math.min(4, Math.round(2 + 4 * out)));
            flat &= v[k] == 2;
        }
        return flat ? 0 : Skin.plate(face, v[0], v[1], v[2], v[3]);
    }

    /** Lo que sale la pared en la columna que esta a i a lo largo y j a lo alto, contado desde la cara del cubo. */
    private int height(int x, int y, int z, int face, int axis, int sign, int i, int j) {
        int px = x + (Corners.U[face] == 0 ? i : 0), py = y + (Corners.V[face] == 1 ? j : 0), pz = z + (Corners.U[face] == 2 ? i : 0) + (Corners.V[face] == 2 ? j : 0);
        int lean = Math.max(Math.abs(i), Math.abs(j)), most = Math.min(DEEP, lean + 1);
        for (int h = most; h >= -most; h--) {
            int cx = px + (axis == 0 ? sign * h : 0), cy = py + (axis == 1 ? sign * h : 0), cz = pz + (axis == 2 ? sign * h : 0);
            if (!hull(cx, cy, cz)) continue;
            // La de mas afuera de la columna tiene que dar a la calle: si sigue el barco por delante, es otra pared.
            return Corners.open(cells, cx, cy, cz, face) && outside(cx, cy, cz, face) ? h : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }
}
