package com.leorivdia.hundimiento.core;

/**
 * El casco alisado. Un barco de bloques tiene la proa y el pantoque a escalones; uno de verdad es una curva seguida. Aqui se mide donde esta la piel del casco vista de
 * costado, se alisa sin tocar los cambios bruscos (una caseta, una cubierta), y de la diferencia sale lo que hay que apartar cada esquina. Los bloques no se
 * mueven: es solo su dibujo.
 */
public final class Fair {
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    private static final int PASSES = 40;
    /** Bloques hacia dentro del casco en los que se va perdiendo lo que se mueve la piel. */
    private static final double SKIN = 3;

    private final boolean alongX;
    private final int a0, y0, na, ny;
    /** Por banda: donde esta la piel de cada columna, y donde deberia estar cada esquina. NONE si no hay casco. */
    private final int[][] face = new int[2][];
    private final float[][] line = new float[2][];
    private static final int NONE = Integer.MIN_VALUE;

    /** La caja va en coordenadas de bloque, con los extremos incluidos. curve es como esta doblado ya el casco, o null: lo que ella mueve no se alisa otra vez. */
    public Fair(Solid solid, Curve curve, boolean alongX, int x0, int y0, int z0, int x1, int y1, int z1) {
        this.alongX = alongX;
        this.y0 = y0;
        a0 = alongX ? x0 : z0;
        int c0 = alongX ? z0 : x0, c1 = alongX ? z1 : x1;
        na = (alongX ? x1 : z1) - a0 + 1;
        ny = y1 - y0 + 1;
        for (int side = 0; side < 2; side++) {
            int[] f = face[side] = new int[na * ny];
            for (int y = 0; y < ny; y++) for (int a = 0; a < na; a++) {
                int found = NONE;
                for (int c = side == 0 ? c0 : c1; c >= c0 && c <= c1; c += side == 0 ? 1 : -1) if (alongX ? solid.at(a0 + a, y0 + y, c) : solid.at(c, y0 + y, a0 + a)) {
                    found = side == 0 ? c : c + 1;
                    break;
                }
                f[a + y * na] = found;
            }
            // Una ventana o un agujero no es una curva: ahi la piel sigue por donde sus vecinas.
            int[] whole = f.clone();
            for (int pass = 0; pass < 3; pass++) {
                int[] old = whole.clone();
                for (int y = 0; y < ny; y++) for (int a = 0; a < na; a++) {
                    int i = a + y * na, l = a > 0 ? old[i - 1] : NONE, r = a < na - 1 ? old[i + 1] : NONE, d = y > 0 ? old[i - na] : NONE, u = y < ny - 1 ? old[i + na] : NONE;
                    if (deeper(old[i], l, side) && deeper(old[i], r, side) && Math.abs(l - r) <= 1) whole[i] = l;
                    else if (deeper(old[i], d, side) && deeper(old[i], u, side) && Math.abs(d - u) <= 1) whole[i] = u;
                }
            }
            // Contando desde el borde de la caja: las parcelas estan a decenas de millones de bloques, y ahi un float ya no distingue uno del siguiente.
            float[] h = new float[f.length], base = new float[f.length];
            for (int i = 0; i < h.length; i++) h[i] = base[i] = whole[i] == NONE ? 0 : whole[i] - c0 + (curve == null || curve.alongX != alongX ? 0 : curve.swerve(a0 + i % na, 0.5));
            for (int pass = 0; pass < PASSES; pass++) {
                float[] n = h.clone();
                for (int y = 0; y < ny; y++) for (int a = 0; a < na; a++) {
                    int i = a + y * na;
                    if (whole[i] == NONE) continue;
                    float sum = 2 * h[i], w = 2;
                    for (int k = 0; k < 4; k++) {
                        int b = a + (k == 0 ? -1 : k == 1 ? 1 : 0), v = y + (k == 2 ? -1 : k == 3 ? 1 : 0), j = b + v * na;
                        if (b < 0 || v < 0 || b >= na || v >= ny || whole[j] == NONE || Math.abs(base[j] - base[i]) > (k > 1 && y > 0.4 * ny ? 1.4 : 2.6)) continue;
                        sum += h[j];
                        w++;
                    }
                    n[i] = Math.max(base[i] - 1.6f, Math.min(base[i] + 1.6f, sum / w));
                }
                h = n;
            }
            // Cada esquina, la media de las columnas que la comparten y siguen la misma chapa. Se guarda por columna: donde hay un salto, cada lado tiene la suya.
            float[] out = line[side] = new float[4 * f.length];
            for (int y = 0; y < ny; y++) for (int a = 0; a < na; a++) {
                int i = a + y * na;
                if (whole[i] == NONE) continue;
                for (int c = 0; c < 4; c++) {
                    float sum = 0;
                    int w = 0;
                    for (int q = 0; q < 4; q++) {
                        int b = a + (c & 1) - 1 + (q & 1), v = y + (c >> 1) - 1 + (q >> 1), j = b + v * na;
                        if (b < 0 || v < 0 || b >= na || v >= ny || whole[j] == NONE || Math.abs(base[j] - base[i]) > (y > 0.4 * ny && v != y ? 1.4 : 2.6)) continue;
                        sum += h[j];
                        w++;
                    }
                    out[4 * i + c] = w == 0 ? 0 : sum / w - (whole[i] - c0) - (curve == null || curve.alongX != alongX ? 0 : curve.swerve(a0 + a, c & 1));
                }
            }
            face[side] = whole;
        }
    }

    public boolean alongX() {
        return alongX;
    }

    /** Si ha salido lo mismo que la otra vez: entonces no hace falta volver a dibujar nada. */
    public boolean same(Fair o) {
        return a0 == o.a0 && y0 == o.y0 && na == o.na && ny == o.ny && java.util.Arrays.deepEquals(face, o.face) && java.util.Arrays.deepEquals(line, o.line);
    }

    private static boolean deeper(int here, int there, int side) {
        return there != NONE && (here == NONE || (side == 0 ? here > there : here < there));
    }

    /** Lo que hay que apartar ese punto de ese bloque hacia las coordenadas altas de la manga. x, y, z, de 0 a 1, son su sitio dentro del bloque. */
    public double shift(int bx, int by, int bz, double x, double y, double z) {
        int a = (alongX ? bx : bz) - a0, row = by - y0;
        if (a < 0 || row < 0 || a >= na || row >= ny) return 0;
        int i = a + row * na;
        double u = alongX ? x : z, c = alongX ? bz + z : bx + x, best = 0, near = SKIN + 1;
        for (int side = 0; side < 2; side++) {
            int f = face[side][i];
            if (f == NONE) continue;
            // Se mide en el punto y no en el bloque: asi dos bloques seguidos no se separan.
            double deep = side == 0 ? c - f : f - c;
            if (deep < -4 || deep >= near) continue;
            near = Math.max(0, deep);
            float[] l = line[side];
            double k = deep <= 1 ? 1 : 1 - (deep - 1) / SKIN;
            best = k * ((1 - y) * ((1 - u) * l[4 * i] + u * l[4 * i + 1]) + y * ((1 - u) * l[4 * i + 2] + u * l[4 * i + 3]));
        }
        return best;
    }
}
