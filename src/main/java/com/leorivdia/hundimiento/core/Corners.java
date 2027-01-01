package com.leorivdia.hundimiento.core;

/**
 * Las esquinas del casco. Cada cara que da a la calle es un cuadro entre cuatro esquinas de la reja de bloques, y cada esquina se lleva a la curva del casco una sola vez, la mire quien la
 * mire: las caras que la comparten acaban en el mismo punto, asi que entre dos chapas no puede quedar hueco ni sobrar un trozo. Los frentes de los escalones se quedan en nada.
 * Java puro, sin Minecraft.
 */
public final class Corners {
    /** Ejes y sentido de cada cara, en el orden de Minecraft: abajo, arriba, norte (-z), sur, oeste (-x), este. */
    public static final int[] AXIS = {1, 1, 2, 2, 0, 0}, SIGN = {-1, 1, -1, 1, -1, 1};
    /** El eje a lo largo y a lo alto de cada cara. */
    public static final int[] U = {0, 0, 0, 0, 2, 2}, V = {2, 2, 1, 1, 1, 1};
    /** Medio grueso de la roda y del canto del codaste: una chapa de canto, no un bloque. */
    private static final double EDGE = 0.11;

    private Corners() {
    }

    /** Un bloque macizo que no es chapa: tapa, pero no se mueve. */
    public static final int SOLID = 3;

    /** Si esa celda es casco: cubo de chapa o plancha conformada. */
    public static boolean hull(int cell) {
        return (cell & 3) == Skin.CUBE || (cell & 3) == 2;
    }

    /** Lo que sale la chapa desde el fondo de su celda, en bloques, con ese numero en la esquina: de medio a uno y medio. Con dos es un cubo. */
    public static double reach(int v) {
        return 0.5 + v / 4.0;
    }

    /** Si la cara de esa celda da a la calle. */
    public static boolean open(Skin.Cells cells, int x, int y, int z, int face) {
        int d = SIGN[face];
        return cells.at(x + (AXIS[face] == 0 ? d : 0), y + (AXIS[face] == 1 ? d : 0), z + (AXIS[face] == 2 ? d : 0)) == Skin.EMPTY;
    }

    /** Hasta donde se mira alrededor de una esquina, en bloques, y como va pesando menos. */
    public static final int REACH = 4;
    /** Sitio para todos los puntos de alrededor: si no cupiesen, la mitad de un frente se ajustaria con unos y la otra con otros, y saldria torcido. */
    private static final ThreadLocal<double[]> POINTS = ThreadLocal.withInitial(() -> new double[7 * 4096]);
    private static final double WIDE = 1.9, FAR = (REACH + 0.5) * (REACH + 0.5);

    /**
     * Donde va la esquina (x, y, z) de la reja: lo que se mueve en cada eje y hacia donde mira el casco ahi, seis numeros. null si no se mueve. Alrededor se busca por donde pasa la chapa de
     * verdad, que lo dicen las planchas en cuartos de bloque, y por esos puntos se ajusta una superficie curva. up, lo que sube la esquina por el arrufo antes de buscar la chapa.
     */
    public static float[] at(Skin.Cells cells, int x, int y, int z, double up) {
        // Un cubo que no toca ninguna plancha conformada es un cubo: la pared de una caseta no se tuerce porque el costado ande cerca.
        boolean plated = false;
        for (int k = 0; k < 8 && !plated; k++) plated = (cells.at(x - 1 + (k & 1), y - 1 + (k >> 1 & 1), z - 1 + (k >> 2)) & 3) == 2;
        if (!plated) return null;
        double[] pts = POINTS.get();
        int count = gather(cells, x, y, z, pts);
        // Hacia donde miran las planchas de alrededor: una cara de cubo que mire a otro lado es de dentro del barco, o el frente de un escalon.
        double[] looks = new double[6];
        for (int k = 0; k < count; k++) if (pts[7 * k + 6] > 1) {
            int i = 7 * k, f = pts[i + 4] < 0 ? 0 : pts[i + 5] < 0 ? 2 : pts[i + 5] > 0 ? 3 : pts[i + 3] < 0 ? 4 : 5;
            looks[f] += Math.exp(-(pts[i] * pts[i] + pts[i + 1] * pts[i + 1] + pts[i + 2] * pts[i + 2]) / 4);
        }
        double nx = 0, ny = 0, nz = 0;
        // Lo que dicen las caras que no son la de su plancha: en el rincon donde se pasa de un costado a otro no hay mas que esas.
        double[] spare = new double[3];
        boolean top = false;
        int stem = 0;
        for (int k = 0; k < 8; k++) {
            int cx = x - 1 + (k & 1), cy = y - 1 + (k >> 1 & 1), cz = z - 1 + (k >> 2), cell = cells.at(cx, cy, cz);
            if (!hull(cell)) continue;
            for (int f = 0; f < 6; f++) {
                int a = AXIS[f], s = SIGN[f], p0 = a == 0 ? cx : a == 1 ? cy : cz, p = a == 0 ? x : a == 1 ? y : z;
                if ((s > 0 ? p0 + 1 : p0) != p || !open(cells, cx, cy, cz, f)) continue;
                if (f == 1) {
                    top = true;
                    continue;
                }
                double w = (cell & 3) == 2 ? (cell >> 2 & 7) == f ? 1 : 0 : 0.05 * Math.min(1, looks[f]);
                if (w == 0) spare[a] += s * Math.min(1, looks[f]);
                if (a == 0) nx += s * w;
                else if (a == 1) ny += s * w;
                else nz += s * w;
                // El frente de una fila de un bloque de ancho: la roda.
                if (a == 2 && (cell & 3) == 2 && (cell >> 2 & 7) == f && cells.at(cx + 1, cy, cz) == Skin.EMPTY && cells.at(cx - 1, cy, cz) == Skin.EMPTY && hull(cells.at(cx, cy, cz - s))) stem = s;
            }
        }
        double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-9 && stem == 0) {
            nx = spare[0];
            ny = spare[1];
            nz = spare[2];
            l = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (l < 0.3) return null;
        }
        double[] n = stem != 0 ? new double[]{0, 0, stem} : new double[]{nx / l, ny / l, nz / l};
        float[] out = new float[6];
        out[1] = (float) up;
        for (int k = 0; k < count; k++) pts[7 * k + 1] -= up;
        if (count > 0) {
            double[] h = null;
            for (int turn = 0; turn < 3; turn++) {
                h = fit(pts, count, n, stem != 0);
                if (h == null) break;
                if (stem != 0) break;
                // La superficie dice hacia donde mira: se vuelve a ajustar desde ahi.
                double[] m = {n[0] - h[1] * h[4] - h[2] * h[7], n[1] - h[1] * h[5] - h[2] * h[8], n[2] - h[1] * h[6] - h[2] * h[9]};
                double q = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
                for (int k = 0; k < 3; k++) n[k] = m[k] / q;
            }
            if (h != null) {
                // Se mueve casi por el eje al que mas mira, para que las filas de chapa sigan a nivel; la borda no sube ni baja.
                double[] d = new double[3];
                double dot = 0;
                for (int k = 0; k < 3; k++) {
                    d[k] = top && k == 1 ? 0 : n[k] * n[k] * n[k];
                    dot += d[k] * n[k];
                }
                if (dot > 1e-6) for (int k = 0; k < 3; k++) out[k] += (float) Math.max(-1.6, Math.min(1.6, h[0] * d[k] / dot));
            }
        }
        for (int k = 0; k < 3; k++) out[3 + k] = (float) n[k];
        sharpen(cells, x, y, z, out);
        return out;
    }

    /** Los puntos por los que pasa la chapa alrededor de la esquina, contados desde ella, y la cara por la que se ven: x, y, z, nx, ny, nz y lo que pesa. */
    private static int gather(Skin.Cells cells, int x, int y, int z, double[] out) {
        int n = 0;
        for (int dz = -REACH; dz < REACH; dz++) for (int dy = -REACH; dy < REACH; dy++) for (int dx = -REACH; dx < REACH; dx++) {
            int cx = x + dx, cy = y + dy, cz = z + dz, cell = cells.at(cx, cy, cz);
            if (!hull(cell)) continue;
            boolean plate = (cell & 3) == 2;
            for (int f = plate ? cell >> 2 & 7 : 0; f < 6; f = plate ? 6 : f + 1) {
                if (f == 1) continue;
                int s = SIGN[f], ax = AXIS[f] == 0 ? s : 0, ay = AXIS[f] == 1 ? s : 0, az = AXIS[f] == 2 ? s : 0;
                if (!plate && cells.at(cx + ax, cy + ay, cz + az) != Skin.EMPTY) continue;
                for (int k = 0; k < 4; k++) {
                    int v = plate ? cell >> 5 + 3 * k & 7 : 2;
                    int u = k == 1 || k == 2 ? 1 : 0, w = k >= 2 ? 1 : 0;
                    double high = reach(v), o = s > 0 ? high : 1 - high;
                    double px = dx + (AXIS[f] == 0 ? o : u), py = dy + (AXIS[f] == 1 ? o : V[f] == 1 ? w : 0), pz = dz + (AXIS[f] == 2 ? o : U[f] == 2 ? u : V[f] == 2 ? w : 0);
                    if (px * px + py * py + pz * pz > FAR || 7 * n + 7 > out.length) continue;
                    int i = 7 * n++;
                    out[i] = px;
                    out[i + 1] = py;
                    out[i + 2] = pz;
                    out[i + 3] = ax;
                    out[i + 4] = ay;
                    out[i + 5] = az;
                    // En el tope, puede que la chapa pase mas alla: se le hace menos caso.
                    out[i + 6] = !plate ? 0.35 : v == 0 || v == 4 ? 0.15 : 1;
                    out[i + 6] += plate ? 1 : 0;
                }
            }
        }
        return n;
    }

    /** Ajusta h(a, b) de segundo grado a los puntos, mirando por n: la altura en la esquina, las dos pendientes, un hueco y los dos ejes de la cara. */
    private static double[] fit(double[] p, int count, double[] n, boolean strict) {
        // Los ejes de la cara: uno a nivel, y el otro hacia arriba.
        double tx = n[2], tz = -n[0], l = Math.sqrt(tx * tx + tz * tz);
        if (l < 0.05) {
            tx = 1;
            tz = 0;
        } else {
            tx /= l;
            tz /= l;
        }
        double ux = n[1] * tz, uy = n[2] * tx - n[0] * tz, uz = -n[1] * tx;
        double[][] m = new double[6][7];
        double sum = 0, shaped = 0;
        for (int k = 0; k < count; k++) {
            int i = 7 * k;
            double look = p[i + 3] * n[0] + p[i + 4] * n[1] + p[i + 5] * n[2];
            // Lo que mira casi de lado es otra pared: el costado que llega a la esquina de un frente no tira de el.
            if (look < (strict ? 0.9 : p[i + 6] > 1 ? 0.38 : 0.7)) continue;
            double a = p[i] * tx + p[i + 2] * tz, b = p[i] * ux + p[i + 1] * uy + p[i + 2] * uz, h = p[i] * n[0] + p[i + 1] * n[1] + p[i + 2] * n[2];
            // Un cubo solo cuenta si esta al lado: mas lejos puede ser la cara de dentro del otro costado.
            // Y una plancha que queda mucho mas adelante o mas atras es de otra pared: la del balcon de abajo, o la de la cubierta de arriba.
            if (Math.abs(h) > (p[i + 6] < 1 ? 1.2 : 1.6)) continue;
            double w = (p[i + 6] > 1 ? p[i + 6] - 1 : p[i + 6]) * look * Math.exp(-(a * a + b * b + 0.5 * h * h) / (2 * WIDE * WIDE));
            double[] q = {1, a, b, a * a, a * b, b * b};
            sum += w;
            if (p[i + 6] > 1) shaped += w;
            for (int r = 0; r < 6; r++) {
                for (int c = 0; c < 6; c++) m[r][c] += w * q[r] * q[c];
                m[r][6] += w * q[r] * h;
            }
        }
        // Sin planchas que miren hacia ahi es una pared de dentro, o un costado plano: se queda como esta.
        if (shaped < 1e-3) return null;
        for (int r = 1; r < 6; r++) m[r][r] += (r < 3 ? 0.02 : 0.5) * sum;
        double[] f = Skin.solve(m);
        return f == null ? null : new double[]{f[0], f[1], f[2], 0, tx, 0, tz, ux, uy, uz};
    }

    /** La roda y el codaste: una fila de un bloque de ancho que se acaba ahi se cierra en canto. */
    private static void sharpen(Skin.Cells cells, int x, int y, int z, float[] out) {
        for (int along = 0; along < 3; along += 2) {
            int across = 2 - along;
            for (int back = -1; back <= 1; back += 2) {
                // back, hacia donde queda el barco. La fila esta a un lado o al otro de la esquina.
                for (int side = -1; side <= 0; side++) for (int down = -1; down <= 0; down++) {
                    int ax = along == 0 ? (back > 0 ? x : x - 1) : x + side, az = along == 2 ? (back > 0 ? z : z - 1) : z + side, ay = y + down;
                    int sx = along == 0 ? back : 0, sz = along == 2 ? back : 0, tx = across == 0 ? 1 : 0, tz = across == 2 ? 1 : 0;
                    int cell = cells.at(ax, ay, az), f = along == 0 ? back > 0 ? 4 : 5 : back > 0 ? 2 : 3;
                    // La roda lleva su plancha mirando hacia delante: un costado de una sola chapa, no.
                    if ((cell & 3) != 2 || (cell >> 2 & 7) != f || cells.at(ax - sx, ay, az - sz) != 0 || cells.at(ax + tx, ay, az + tz) != 0 || cells.at(ax - tx, ay, az - tz) != 0) continue;
                    if (!hull(cells.at(ax + sx, ay, az + sz))) continue;
                    // side -1: la fila queda por el lado de menos, y la esquina es su borde de mas.
                    out[across] = (float) (side < 0 ? EDGE - 0.5 : 0.5 - EDGE);
                    return;
                }
            }
        }
    }
}
