package com.leorivdia.hundimiento.core;

/**
 * El arrufo. En un barco la cubierta, la borda y las filas de chapa suben hacia las puntas en una sola curva; los bloques la suben a saltos de uno. Del filete, que recorre el casco de punta
 * a punta, se saca la curva de la que salieron esos saltos, y cada rebanada del barco se sube o se baja lo que le falta para ir por ella. Java puro, sin Minecraft.
 */
public final class Rise {
    private static final double WIDE = 9;
    private static final int LONG = 26;
    /** Por debajo del filete, hasta donde se nota: la obra viva no sube. El cambio se hace en una sola fila, que se estira o se encoge; en mas, las filas de una rebanada y otra no casarian. */
    private static final int LOW = 10, FADE = 1;

    public final boolean alongX;
    private final int first, base;
    private final int[] level;
    private final double[] edge;

    /** level, la altura del filete en cada rebanada desde first; Integer.MIN_VALUE donde no hay. Devuelve null si con eso no hay curva que sacar. */
    public static Rise of(boolean alongX, int first, int[] level) {
        int a = 0, b = level.length - 1;
        while (a <= b && level[a] == Integer.MIN_VALUE) a++;
        while (b >= a && level[b] == Integer.MIN_VALUE) b--;
        if (b - a < 12) return null;
        int[] full = new int[b - a + 1];
        int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE;
        for (int k = a; k <= b; k++) {
            full[k - a] = level[k] == Integer.MIN_VALUE ? full[k - a - 1] : level[k];
            least = Math.min(least, full[k - a]);
            most = Math.max(most, full[k - a]);
        }
        return least == most || most - least > 12 ? null : new Rise(alongX, first + a, full, least - LOW);
    }

    private Rise(boolean alongX, int first, int[] level, int base) {
        this.alongX = alongX;
        this.first = first;
        this.level = level;
        this.base = base;
        int n = level.length;
        edge = new double[n + 1];
        for (int e = 0; e <= n; e++) {
            double[] s = new double[5], t = new double[3];
            for (int k = Math.max(0, e - LONG); k < Math.min(n, e + LONG); k++) {
                double x = k + 0.5 - e, w = Math.exp(-x * x / (2 * WIDE * WIDE)), p = w;
                for (int i = 0; i < 5; i++, p *= x) {
                    s[i] += p;
                    if (i < 3) t[i] += p * level[k];
                }
            }
            s[2] += 1e-3;
            s[4] += 1e-1;
            double a = s[2] * s[4] - s[3] * s[3], b = s[1] * s[4] - s[3] * s[2], c = s[1] * s[3] - s[2] * s[2], det = s[0] * a - s[1] * b + s[2] * c;
            edge[e] = Math.abs(det) < 1e-9 ? t[0] / s[0] : (t[0] * a - s[1] * (t[1] * s[4] - s[3] * t[2]) + s[2] * (t[1] * s[3] - s[2] * t[2])) / det;
        }
    }

    private int slot(int plane) {
        return Math.max(0, Math.min(level.length - 1, plane - first));
    }

    /** Lo que sube un punto a la altura y en la rebanada plane, a un tanto t de ella. */
    public double lift(double y, int plane, double t) {
        int k = slot(plane);
        double f = Math.min(1, (y - base) / FADE);
        if (f <= 0) return 0;
        if (plane < first) t = 0;
        else if (plane >= first + level.length) t = 1;
        return f * (edge[k] + t * (edge[k + 1] - edge[k]) - level[k]);
    }

    /** La fila de chapa a la que pertenece un bloque, contada desde el filete hacia abajo: asi cada hilada sigue de una rebanada a otra aunque suba de bloque. */
    public int row(int y, int plane) {
        return y < base ? 101 + base - y : level[slot(plane)] - y;
    }
}
