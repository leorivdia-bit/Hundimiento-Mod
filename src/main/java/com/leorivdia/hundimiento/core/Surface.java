package com.leorivdia.hundimiento.core;

/**
 * La superficie del agua que corre, lista para dibujar. Cada esquina de la cuadricula tiene una sola altura, la misma para todas las columnas que se tocan en ella: asi dos
 * trozos seguidos encajan siempre. Donde el agua salta de un nivel a otro, el escalon se cierra con una cortina que va justo de un borde al otro. No queda
 * ninguna rendija por construccion, y las pruebas lo comprueban con miles de salas al azar.
 */
public final class Surface {
    /** Por debajo de esto un tramo se da por seco. */
    public static final float THIN = 0.03f;
    /** Lo que lleva cada punto: sitio a lo largo de los dos ejes, altura, hondura ahi mismo, espuma y corriente. */
    public static final int SIZE = 7;

    /** Quien recibe las caras. room es la sala de la columna; curtain dice si es una cortina de agua que cae. */
    public interface Sink {
        void face(int column, int points, double[][] p, boolean curtain);
    }

    private Fluid f;
    private float[] d = new float[0], h = new float[0];
    private boolean[] wet = new boolean[0], brim = new boolean[0], live = new boolean[0], shown = new boolean[0];
    /** Alturas de las cuatro esquinas de cada columna, y lo demas que llevan. */
    private double[] edge = new double[0], more = new double[0];
    private double[][] a = new double[12][SIZE], b = new double[12][SIZE];

    public float depth(int i) {
        return d[i];
    }

    public float height(int i) {
        return h[i];
    }

    /** Si por esa cara hay un salto: el paso queda por encima del agua de la de abajo. */
    private boolean drops(int e) {
        int i = f.near(e), j = f.far(e);
        if (brim[i] && brim[j]) return false;
        int high = h[i] >= h[j] ? i : j, low = high == i ? j : i;
        return h[high] - h[low] > 0.35 && f.height(f.u[low] + 0.5, f.v[low] + 0.5, f.sillOf(e)) > h[low] + 0.12;
    }

    /** partial, de 0 a 1, es lo que va del paso anterior a este. churn, lo revuelta que esta cada sala. */
    public void build(Fluid fluid, float partial, float[] churn, Sink out) {
        f = fluid;
        int n = f.count;
        if (d.length < n) {
            int m = n + n / 4;
            d = new float[m];
            h = new float[m];
            wet = new boolean[m];
            brim = new boolean[m];
            live = new boolean[m];
            shown = new boolean[m];
            edge = new double[4 * m];
            more = new double[16 * m];
        }
        for (int i = 0; i < n; i++) {
            d[i] = Math.max(0, Math.min(f.cap[i], f.before[i] + (f.depth[i] - f.before[i]) * partial));
            h[i] = (float) f.height(f.u[i] + 0.5, f.v[i] + 0.5, f.floor[i] + d[i]);
            wet[i] = d[i] > THIN;
            brim[i] = d[i] > f.cap[i] - 0.02f;
        }
        // Llena hasta el techo no tiene superficie que ver, salvo que a su lado el agua quede mas baja que ese techo.
        for (int i = 0; i < n; i++) {
            live[i] = wet[i];
            shown[i] = wet[i];
            if (!brim[i]) continue;
            boolean open = false;
            for (int w = 0; w < 4 && !open; w++) for (int e = f.side(i, w); e >= 0 && !open; e = f.also(e, i)) {
                int j = f.other(e, i);
                open = !brim[j] && h[j] < h[i] - 0.03;
            }
            live[i] = shown[i] = open;
        }
        // Lo seco se dibuja solo si toca agua: ahi el borde de la lamina baja hasta el suelo.
        for (int i = 0; i < n; i++) {
            if (wet[i]) continue;
            for (int w = 0; w < 4 && !shown[i]; w++) for (int e = f.side(i, w); e >= 0 && !shown[i]; e = f.also(e, i)) shown[i] = live[f.other(e, i)] && !drops(e);
        }
        for (int i = 0; i < n; i++) if (shown[i]) for (int c = 0; c < 4; c++) corner(i, c, churn);
        for (int i = 0; i < n; i++) if (shown[i]) top(i, out);
        for (int e = 0; e < f.faces(); e++) step(e, out);
    }

    private final int[] ring = new int[4];

    /** El tramo de la columna de al lado que sigue la misma agua, o -1. */
    private int beside(int i, int w) {
        int best = -1;
        double close = 1e9;
        for (int e = f.side(i, w); e >= 0; e = f.also(e, i)) {
            int j = f.other(e, i);
            if (brim[j] && !live[j] || drops(e)) continue;
            double off = Math.abs(h[j] - h[i]);
            if (off < close) {
                close = off;
                best = j;
            }
        }
        return best;
    }

    private void corner(int i, int c, float[] churn) {
        int cu = c == 1 || c == 2 ? 1 : 0, cv = c > 1 ? 1 : 0, wa = cu == 1 ? 0 : 2, wb = cv == 1 ? 1 : 3;
        // Las cuatro columnas que comparten la esquina, dando la vuelta por los dos lados: las que se alcanzan sin saltar ningun escalon.
        ring[0] = i;
        ring[1] = beside(i, wa);
        ring[3] = beside(i, wb);
        ring[2] = ring[1] >= 0 ? beside(ring[1], wb) : -1;
        if (ring[2] < 0 && ring[3] >= 0) ring[2] = beside(ring[3], wa);
        if (ring[2] >= 0) {
            if (ring[1] < 0) ring[1] = beside(ring[2], wb ^ 2);
            if (ring[3] < 0) ring[3] = beside(ring[2], wa ^ 2);
        }
        double sumH = 0, sumD = 0, sumF = 0, vu = 0, vv = 0, froth = 0, rough = 0;
        int n = 0, all = 0;
        for (int j : ring) {
            if (j < 0) continue;
            all++;
            sumF += f.floor[j];
            rough += churn[f.room[j]];
            if (!live[j]) continue;
            n++;
            sumH += h[j];
            sumD += d[j];
            vu += f.su[j];
            vv += f.sv[j];
            froth += f.foam[j];
        }
        double pu = f.u[i] + cu, pv = f.v[i] + cv, here = n > 0 ? sumD / n : 0, steep = 0.7 * (Math.abs(f.along(1, 0, 0)) + Math.abs(f.along(0, 1, 0))) + 0.03;
        // Honda, busca la horizontal; fina, se pega al suelo.
        double w = Math.max(0, Math.min(1, here / steep));
        w = w * w * (3 - 2 * w);
        // El suelo seco tira de la lamina hacia abajo, cada esquina un poco distinta: el frente avanza en lenguas y no por cuadros.
        double dry = 0.025 + 0.05 * uneven((int) pu, (int) pv), film = (sumF + sumD - (all - n) * dry) / all, flat = n > 0 ? f.along(pu, pv, sumH / n) : film;
        edge[4 * i + c] = film + (flat - film) * w;
        if (n > 0) {
            vu /= n;
            vv /= n;
            froth /= n;
        }
        double fast = Math.hypot(vu, vv);
        // La espuma nace donde el agua rompe, cae o choca, y se va con la corriente. Una pelicula fina no hace espuma: se veria una sabana blanca.
        double white = 0.70 * Math.sqrt(froth) + (n < all ? 0.25 * Math.min(1, fast / 2) : 0) + (all < 4 ? 0.02 + 0.12 * Math.min(1, fast / 2) : 0) + 0.10 * rough / all;
        int m = 16 * i + 4 * c;
        more[m] = here;
        more[m + 1] = Math.min(0.72, white) * Math.max(0, Math.min(1, (here - 0.03) / 0.22));
        more[m + 2] = vu;
        more[m + 3] = vv;
    }

    private void fill(double[] p, int i, int c) {
        p[0] = f.u[i] + (c == 1 || c == 2 ? 1 : 0);
        p[1] = f.v[i] + (c > 1 ? 1 : 0);
        p[2] = edge[4 * i + c];
        // Lo hondo que es justo ahi, y no de media: en la orilla llega a cero y la lamina se funde con el suelo.
        p[3] = Math.min(more[16 * i + 4 * c], Math.max(0, p[2] - f.floor[i]));
        p[4] = more[16 * i + 4 * c + 1];
        p[5] = more[16 * i + 4 * c + 2];
        p[6] = more[16 * i + 4 * c + 3];
    }

    private void top(int i, Sink out) {
        for (int c = 0; c < 4; c++) fill(a[c], i, c);
        int n = trim(4, f.floor[i] + LIFT, 1);
        n = trim(n, f.floor[i] + f.cap[i], -1);
        if (n >= 3) out.face(i, n, a, false);
    }

    /** Lo que se separa el agua de un suelo para no pelearse con el. */
    static final double LIFT = 0.012;

    /** Altura del agua de ese tramo en esa esquina. Si ahi no se dibuja, su suelo, o su techo si esta llena. */
    private double seen(int i, int c) {
        return shown[i] ? edge[4 * i + c] : brim[i] ? f.floor[i] + f.cap[i] : f.floor[i] + LIFT;
    }

    /** Para las pruebas: hasta donde llega el agua de un tramo en un punto del borde que da a esa cara, entre su suelo y su techo. */
    double reach(int e, boolean near, double t) {
        int i = near ? f.near(e) : f.far(e);
        boolean along = f.alongV(e);
        int c0 = near ? along ? 3 : 1 : 0, c1 = near ? 2 : along ? 1 : 3;
        double y = seen(i, c0) + (seen(i, c1) - seen(i, c0)) * t;
        return Math.max(f.floor[i] + LIFT, Math.min(f.floor[i] + f.cap[i], y));
    }

    String corners(int i) {
        return String.format(java.util.Locale.ROOT, "%s[%.2f %.2f %.2f %.2f]", (shown[i] ? "v" : "-") + (live[i] ? "a" : "-") + (brim[i] ? "ll" : ""), edge[4 * i], edge[4 * i + 1], edge[4 * i + 2], edge[4 * i + 3]);
    }

    /** Si dos tramos vecinos no acaban a la misma altura, la cortina de agua que va de un borde al otro. */
    private void step(int e, Sink out) {
        int i = f.near(e), j = f.far(e);
        if (!shown[i] && !shown[j]) return;
        boolean along = f.alongV(e);
        // Las dos esquinas de la cara, vistas desde cada lado.
        int i0 = along ? 3 : 1, i1 = 2, j0 = 0, j1 = along ? 1 : 3;
        double a0 = seen(i, i0), a1 = seen(i, i1), b0 = seen(j, j0), b1 = seen(j, j1), d0 = a0 - b0, d1 = a1 - b1;
        if (Math.abs(d0) < 0.004 && Math.abs(d1) < 0.004) return;
        double sill = f.sillOf(e), lintel = f.lintelOf(e);
        if (Math.max(Math.max(a0, a1), Math.max(b0, b1)) <= sill || Math.min(Math.min(a0, a1), Math.min(b0, b1)) >= lintel) return;
        int high = d0 + d1 >= 0 ? i : j, low = high == i ? j : i;
        double fall = Math.max(Math.abs(d0), Math.abs(d1));
        // Por delante del escalon cae el agua hasta la de abajo.
        if (live[high] && drops(e)) spill(out, e, high, low, high == i ? i0 : j0, high == i ? i1 : j1, high == i ? b0 : a0, high == i ? b1 : a1, sill, fall);
        if (d0 * d1 >= 0) {
            drape(out, high, i, i0, i1, j, j0, j1, 0, 1, a0, a1, b0, b1, sill, lintel, fall);
            return;
        }
        // Los dos bordes se cruzan: un triangulo a cada lado del cruce.
        double t = d0 / (d0 - d1), x = a0 + (a1 - a0) * t;
        drape(out, high, i, i0, i1, j, j0, j1, 0, t, a0, x, b0, x, sill, lintel, fall);
        drape(out, high, i, i0, i1, j, j0, j1, t, 1, x, a1, x, b1, sill, lintel, fall);
    }

    /** El agua que salta un escalon: baja por delante de el, un poco separada, desde el borde hasta el agua o el suelo de abajo. */
    private void spill(Sink out, int e, int high, int low, int c0, int c1, double foot0, double foot1, double sill, double fall) {
        if (sill - Math.max(foot0, foot1) < 0.08) return;
        double away = (0.05 + 0.2 * Math.min(1, d[high])) * (high == f.near(e) ? 1 : -1);
        fill(a[0], high, c0);
        fill(a[1], high, c1);
        for (int q = 0; q < SIZE; q++) {
            a[2][q] = a[1][q];
            a[3][q] = a[0][q];
        }
        // Empieza justo donde acaba la cortina del borde.
        a[0][2] = a[1][2] = sill;
        a[2][2] = Math.max(foot1, f.floor[low] + LIFT);
        a[3][2] = Math.max(foot0, f.floor[low] + LIFT);
        a[2][f.alongV(e) ? 1 : 0] += away;
        a[3][f.alongV(e) ? 1 : 0] += away;
        for (int k = 0; k < 4; k++) {
            a[k][3] = 0.5;
            a[k][4] = Math.min(0.75, 0.25 + 0.25 * Math.min(2, fall));
        }
        out.face(high, 4, a, true);
    }

    private void drape(Sink out, int high, int i, int i0, int i1, int j, int j0, int j1, double t0, double t1, double a0, double a1, double b0, double b1, double sill, double lintel, double fall) {
        boolean first = high == i;
        fill(b[0], high, first ? i0 : j0);
        fill(b[1], high, first ? i1 : j1);
        for (int k = 0; k < 4; k++) {
            double t = k == 0 || k == 3 ? t0 : t1;
            for (int q = 0; q < SIZE; q++) a[k][q] = b[0][q] + (b[1][q] - b[0][q]) * t;
            a[k][2] = k == 0 ? a0 : k == 1 ? a1 : k == 2 ? b1 : b0;
            a[k][3] = 0.5;
            if (fall >= 0.12) a[k][4] = Math.min(0.75, 0.25 + 0.25 * Math.min(2, fall));
        }
        int n = trim(4, sill, 1);
        n = trim(n, lintel, -1);
        if (n >= 3) out.face(high, n, a, fall >= 0.12);
    }

    /** Un numero de 0 a 1 siempre igual para la misma esquina. */
    private static double uneven(int u, int v) {
        int k = u * 0x27D4EB2D ^ v * 0x165667B1;
        k = (k ^ k >>> 15) * 0x2C1B3C6D;
        return ((k ^ k >>> 13) & 1023) / 1023.0;
    }

    /** Recorta la superficie de una columna por su suelo o por su techo. */
    private int trim(int count, double limit, int sign) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            double[] p = a[i], q = a[i + 1 == count ? 0 : i + 1];
            double di = (p[2] - limit) * sign, dj = (q[2] - limit) * sign;
            if (di >= 0) System.arraycopy(p, 0, b[n++], 0, SIZE);
            if (di >= 0 != dj >= 0) {
                double t = di / (di - dj);
                for (int k = 0; k < SIZE; k++) b[n][k] = p[k] + (q[k] - p[k]) * t;
                n++;
            }
        }
        double[][] swap = a;
        a = b;
        b = swap;
        return n;
    }
}
