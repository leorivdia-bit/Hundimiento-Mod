package com.leorivdia.hundimiento.core;

/**
 * El alisado: de un casco hecho a escalones, con cubos, a la chapa en curva que los une. De cada cubo que da a la calle se mira por donde anda la pared alrededor, se le ajusta una superficie
 * suave y de ella salen las cuatro esquinas de su plancha. Java puro, sin Minecraft.
 */
public final class Fair {
    /** Hasta donde se mira alrededor, y como va pesando menos. */
    private static final int REACH = 3;
    /** Lo que puede entrar o salir la pared en ese trecho sin dejar de ser la misma. */
    private static final int DEEP = 4;
    /** Hasta donde se busca otra pared del barco enfrente, para saber si una cara da a la calle o a una bodega. */
    private final int far;
    private final Skin.Cells cells;

    /** Lo ya contestado de cada cara: 1 si da a la calle, 2 si no. */
    private final java.util.HashMap<Long, Byte> known = new java.util.HashMap<>();

    /** El centro de lo que hay construido, o null. En un casco a medio hacer las dos caras de la pared dan al aire, y la de fuera es la que queda mas lejos de el. */
    public double[] middle;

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
        if (middle != null) for (int a = 2; a < 6; a += 2) if (open[a] && open[a + 1]) {
            double off = a == 4 ? x + 0.5 - middle[0] : z + 0.5 - middle[2];
            // La punta de una fila de un bloque de ancho es la roda, y esa si da a los dos lados.
            if (Math.abs(off) < 0.75) continue;
            open[off > 0 ? a : a + 1] = false;
        }
        // La roda: una fila de un bloque de ancho, con mar a los dos lados, mira hacia delante y se cierra en canto.
        for (int a = 2; a < 5; a += 2) for (int b = 0; b < 2; b++) if (open[a] && open[a + 1] && open[(a ^ 6) + b] && !open[(a ^ 6) + 1 - b]) return (a ^ 6) + b;
        // Una esquina viva, con una pared larga a cada lado, no es una curva: manda la mas larga, que es la del costado, para que sus filas de abajo arriba sigan seguidas.
        for (int a = 4; a < 6; a++) for (int b = 2; b < 4; b++) if (open[a] && open[b]) {
            int along = run(x, y, z, a, 2, -Corners.SIGN[b]), across = run(x, y, z, b, 0, -Corners.SIGN[a]);
            if (along >= 3 && across >= 3) return along >= across ? a : b;
        }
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

    /** Cuantos cubos seguidos, por ese eje y hacia ese lado, ensenan la misma cara sin escalon. */
    private int run(int x, int y, int z, int face, int axis, int way) {
        int k = 0;
        while (k < 8) {
            int cx = x + (axis == 0 ? way * (k + 1) : 0), cz = z + (axis == 2 ? way * (k + 1) : 0);
            if (!hull(cx, y, cz) || !Corners.open(cells, cx, y, cz, face)) break;
            k++;
        }
        return k + 1;
    }

    /** La plancha que le toca a ese cubo (ver Skin.plate), o 0 si se queda en cubo porque no da a la calle. */
    public int plate(int x, int y, int z) {
        if (!hull(x, y, z)) return 0;
        int face = facing(x, y, z);
        if (face < 0) return 0;
        for (int f = 0; f < 6; f++) if (f != 1 && Corners.open(cells, x, y, z, f) && outside(x, y, z, f) && !level(x, y, z, f)) return Skin.faired(face, true);
        return Skin.faired(face, false);
    }

    /** Si esa cara esta en mitad de una pared plana: el costado de una caseta, el espejo de popa. Esa no se mueve, y sus esquinas siguen vivas. */
    private boolean level(int x, int y, int z, int f) {
        for (int i = -REACH; i <= REACH; i++) for (int j = -REACH; j <= REACH; j++) {
            int h = height(x, y, z, f, Corners.AXIS[f], Corners.SIGN[f], i, j);
            if (h != 0 && h != Integer.MIN_VALUE) return false;
        }
        return true;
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
