package com.leorivdia.hundimiento.core;

/**
 * La superficie del agua que corre, lista para dibujar. Cada esquina de la cuadricula tiene una sola altura, la misma para todas las columnas que se tocan en ella: asi dos
 * trozos seguidos encajan siempre. Donde el agua salta de un nivel a otro, el escalon se cierra con una cortina que va justo de un borde al otro. No queda
 * ninguna rendija por construccion, y las pruebas lo comprueban con miles de salas al azar.
 */
public final class Surface {
    /** Por debajo de esto un tramo se da por seco. */
    public static final float THIN = 0.03f;
    /** Lo que lleva cada punto: sitio a lo largo de los dos ejes, altura, hondura ahi mismo, espuma, corriente y cuesta de la superficie a lo largo de los dos ejes. */
    public static final int SIZE = 9;

    /** Quien recibe las caras. room es la sala de la columna; curtain dice si es una cortina de agua que cae. */
    public interface Sink {
        void face(int column, int points, double[][] p, boolean curtain);

        /** Un trozo de la lamina que cae por un borde: cuatro puntos con su sitio y altura, lo que hay a lo largo del borde, lo recorrido, los segundos de caida y la rapidez. */
        default void fall(int column, double[][] p) {
        }

        /** En cuantos trozos por lado se parte el dibujo de una columna: 1, 2 o 4. */
        default int detail(int column) {
            return 4;
        }
    }

    private Fluid f;
    private float[] d = new float[0], h = new float[0];
    private boolean[] wet = new boolean[0], brim = new boolean[0], live = new boolean[0], shown = new boolean[0];
    /** Alturas de las cuatro esquinas de cada columna, y lo demas que llevan. */
    private double[] edge = new double[0], more = new double[0], slope = new double[0];
    private byte[] fine = new byte[0];
    /** Cuantas columnas se asoman a cada esquina por un borde por el que cae el agua, y hacia donde. */
    private double time;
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
        build(fluid, partial, churn, 0, out);
    }

    /** seconds, para que la lamina que cae no este quieta. */
    public void build(Fluid fluid, float partial, float[] churn, double seconds, Sink out) {
        time = seconds;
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
            slope = new double[8 * m];
            fine = new byte[m];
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
        for (int i = 0; i < n; i++) if (shown[i]) {
            fine[i] = (byte) out.detail(i);
            for (int c = 0; c < 4; c++) corner(i, c, churn);
        }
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
        double highU = 0, lowU = 0, highV = 0, lowV = 0, lipU = 0, lipV = 0;
        int nHighU = 0, nLowU = 0, nHighV = 0, nLowV = 0;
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
            // De que lado de la esquina queda cada una.
            boolean pastU = f.u[j] >= f.u[i] + cu, pastV = f.v[j] >= f.v[i] + cv;
            if (pastU) {
                highU += h[j];
                nHighU++;
            } else {
                lowU += h[j];
                nLowU++;
            }
            if (pastV) {
                highV += h[j];
                nHighV++;
            } else {
                lowV += h[j];
                nLowV++;
            }
            if (falls(j, pastU ? 2 : 0)) lipU += pastU ? -1 : 1;
            if (falls(j, pastV ? 3 : 1)) lipV += pastV ? -1 : 1;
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
        // Cuesta de la superficie en la esquina: la del agua quieta, que es horizontal, mas lo que cambia de una columna a la de al lado. Con pared a un lado llega recta.
        double levelU = f.along(1, 0, 0) - f.along(0, 0, 0), levelV = f.along(0, 1, 0) - f.along(0, 0, 0), rise = f.along(0, 0, 1) - f.along(0, 0, 0);
        double su = levelU + (nHighU > 0 && nLowU > 0 ? 0.8 * rise * (highU / nHighU - lowU / nLowU) : 0), sv = levelV + (nHighV > 0 && nLowV > 0 ? 0.8 * rise * (highV / nHighV - lowV / nLowV) : 0);
        // En el borde por el que cae, el agua ya viene acelerando: baja a tres cuartos de su altura y se dobla hacia abajo.
        if ((lipU != 0 || lipV != 0) && n > 0) {
            edge[4 * i + c] -= (1 - BRINK) * here;
            double bend = 0.75 * Math.min(1, here) + 0.10;
            if (lipU != 0) su -= Math.signum(lipU) * bend;
            if (lipV != 0) sv -= Math.signum(lipV) * bend;
        }
        slope[8 * i + 2 * c] = Math.max(-1.6, Math.min(1.6, su));
        slope[8 * i + 2 * c + 1] = Math.max(-1.6, Math.min(1.6, sv));
        double fast = Math.hypot(vu, vv);
        // La espuma nace donde el agua rompe, cae o choca, y se va con la corriente. Una pelicula fina no hace espuma: se veria una sabana blanca.
        double white = 0.70 * Math.sqrt(froth) + (n < all ? 0.25 * Math.min(1, fast / 2) : 0) + (all < 4 ? 0.02 + 0.12 * Math.min(1, fast / 2) : 0) + 0.10 * rough / all;
        int m = 16 * i + 4 * c;
        more[m] = here;
        more[m + 1] = Math.min(0.72, white) * Math.max(0, Math.min(1, (here - 0.03) / 0.22));
        more[m + 2] = vu;
        more[m + 3] = vv;
    }

    /** Lo que le queda de altura al agua justo en el borde por el que cae, de cada metro que trae: Rouse, 1936. */
    static final double BRINK = 0.75;

    /** Si por ese lado de la columna el agua cae a otra mas baja. */
    private boolean falls(int i, int w) {
        for (int e = f.side(i, w); e >= 0; e = f.also(e, i)) if (drops(e) && h[i] >= h[f.other(e, i)]) return true;
        return false;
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
        p[7] = slope[8 * i + 2 * c];
        p[8] = slope[8 * i + 2 * c + 1];
    }

    /** Curva que sale de a con cuesta ga y llega a b con cuesta gb. */
    private static double bend(double a, double ga, double b, double gb, double t) {
        double q = t * t, r = q * t;
        return a * (2 * r - 3 * q + 1) + ga * (r - 2 * q + t) + b * (3 * q - 2 * r) + gb * (r - q);
    }

    private static double lean(double a, double ga, double b, double gb, double t) {
        double q = t * t;
        return (b - a) * 6 * (t - q) + ga * (3 * q - 4 * t + 1) + gb * (3 * q - 2 * t);
    }

    /** Altura en el borde que va de la esquina c0 a la c1, que son vecinas. */
    private double rim(int i, int c0, int c1, double t) {
        if (!shown[i]) return seen(i, c0);
        int k = c0 == 0 && c1 == 1 || c0 == 3 && c1 == 2 ? 0 : 1;
        return bend(edge[4 * i + c0], slope[8 * i + 2 * c0 + k], edge[4 * i + c1], slope[8 * i + 2 * c1 + k], t);
    }

    /** Trozos en los que se parte un borde: los de la columna con menos detalle de las dos que se tocan en el, para que casen. */
    private int split(int i, int w) {
        int k = fine[i];
        for (int e = f.side(i, w); e >= 0; e = f.also(e, i)) {
            int j = f.other(e, i);
            if (shown[j]) k = Math.min(k, fine[j]);
        }
        return k;
    }

    private final double[][][] net = new double[5][5][SIZE];
    private final double[][] end = new double[4][SIZE];

    /** La superficie de una columna: un trozo de curva suave que sigue sin arista en las de al lado. */
    private void top(int i, Sink out) {
        for (int c = 0; c < 4; c++) fill(end[c], i, c);
        int k = fine[i], e = 4 * i, g = 8 * i;
        double low = f.floor[i] + LIFT, top = f.floor[i] + f.cap[i];
        for (int y = 0; y <= k; y++) for (int x = 0; x <= k; x++) {
            double u = (double) x / k, v = (double) y / k;
            double[] p = net[y][x];
            for (int q = 3; q < 7; q++) p[q] = (end[0][q] * (1 - u) + end[1][q] * u) * (1 - v) + (end[3][q] * (1 - u) + end[2][q] * u) * v;
            p[0] = f.u[i] + u;
            p[1] = f.v[i] + v;
            // Los dos bordes a lo largo de u, y entre ellos.
            double a = bend(edge[e], slope[g], edge[e + 1], slope[g + 2], u), b = bend(edge[e + 3], slope[g + 6], edge[e + 2], slope[g + 4], u);
            double ga = slope[g + 1] + (slope[g + 3] - slope[g + 1]) * (3 * u * u - 2 * u * u * u), gb = slope[g + 7] + (slope[g + 5] - slope[g + 7]) * (3 * u * u - 2 * u * u * u);
            p[2] = bend(a, ga, b, gb, v);
            p[8] = lean(a, ga, b, gb, v);
            double c = bend(edge[e], slope[g + 1], edge[e + 3], slope[g + 7], v), d = bend(edge[e + 1], slope[g + 3], edge[e + 2], slope[g + 5], v);
            double gc = slope[g] + (slope[g + 6] - slope[g]) * (3 * v * v - 2 * v * v * v), gd = slope[g + 2] + (slope[g + 4] - slope[g + 2]) * (3 * v * v - 2 * v * v * v);
            p[7] = lean(c, gc, d, gd, u);
        }
        if (k > 1) {
            int n = split(i, 3), s = split(i, 1), w = split(i, 2), o = split(i, 0);
            for (int q = 1; q < k; q++) {
                snap(net[0], q, k, n, false);
                snap(net[k], q, k, s, false);
                snap(null, q, k, w, true);
                snap(net[0], q, k, o, true);
            }
        }
        for (int y = 0; y < k; y++) for (int x = 0; x < k; x++) {
            double[] p0 = net[y][x], p1 = net[y][x + 1], p2 = net[y + 1][x + 1], p3 = net[y + 1][x];
            System.arraycopy(p0, 0, a[0], 0, SIZE);
            System.arraycopy(p1, 0, a[1], 0, SIZE);
            System.arraycopy(p2, 0, a[2], 0, SIZE);
            System.arraycopy(p3, 0, a[3], 0, SIZE);
            double least = Math.min(Math.min(p0[2], p1[2]), Math.min(p2[2], p3[2])), most = Math.max(Math.max(p0[2], p1[2]), Math.max(p2[2], p3[2]));
            int n = 4;
            if (least < low) n = trim(n, low, 1);
            if (most > top && n >= 3) n = trim(n, top, -1);
            if (n < 3) continue;
            for (int q = 0; q < n; q++) a[q][3] = Math.min(a[q][3], Math.max(0, a[q][2] - f.floor[i]));
            out.face(i, n, a, false);
        }
    }

    /** Un punto del borde se pone en la recta entre los dos que tambien tiene la columna de al lado. */
    private void snap(double[][] row, int q, int k, int coarse, boolean down) {
        int each = k / Math.max(1, coarse);
        if (each <= 1 || q % each == 0) return;
        int a = q / each * each, b = a + each;
        double t = (double) (q - a) / each;
        double[] p, pa, pb;
        if (!down) {
            p = row[q];
            pa = row[a];
            pb = row[b];
        } else {
            int x = row == null ? 0 : k;
            p = net[q][x];
            pa = net[a][x];
            pb = net[b][x];
        }
        p[2] = pa[2] + (pb[2] - pa[2]) * t;
    }

    /** Lo que se separa el agua de un suelo para no pelearse con el. */
    static final double LIFT = 0.012;

    /** Altura del agua de ese tramo en esa esquina. Si ahi no se dibuja, su suelo, o su techo si esta llena. */
    private double seen(int i, int c) {
        return shown[i] ? edge[4 * i + c] : brim[i] ? f.floor[i] + f.cap[i] : f.floor[i] + LIFT;
    }

    /** Para las pruebas: si por esa cara el agua cae en lamina. */
    boolean pours(int e) {
        return drops(e) && live[h[f.near(e)] >= h[f.far(e)] ? f.near(e) : f.far(e)];
    }

    /** Para las pruebas: hasta donde llega el agua de un tramo en un punto del borde que da a esa cara, entre su suelo y su techo. */
    double reach(int e, boolean near, double t) {
        int i = near ? f.near(e) : f.far(e);
        boolean along = f.alongV(e);
        int c0 = near ? along ? 3 : 1 : 0, c1 = near ? 2 : along ? 1 : 3;
        double y = rimAt(i, near ? along ? 1 : 0 : along ? 3 : 2, c0, c1, t);
        return Math.max(f.floor[i] + LIFT, Math.min(f.floor[i] + f.cap[i], y));
    }

    /** El borde tal como se dibuja: en trozos rectos. */
    private double rimAt(int i, int w, int c0, int c1, double t) {
        int k = shown[i] ? split(i, w) : 1, q = Math.min(k - 1, (int) (t * k));
        double a = rim(i, c0, c1, (double) q / k), b = rim(i, c0, c1, (q + 1.0) / k);
        return a + (b - a) * (t * k - q);
    }

    String corners(int i) {
        return String.format(java.util.Locale.ROOT, "%s[%.2f %.2f %.2f %.2f]", (shown[i] ? "v" : "-") + (live[i] ? "a" : "-") + (brim[i] ? "ll" : ""), edge[4 * i], edge[4 * i + 1], edge[4 * i + 2], edge[4 * i + 3]);
    }

    /** Si dos tramos vecinos no acaban a la misma altura, la cortina de agua que va de un borde al otro. Si el de abajo queda por debajo del paso, el agua cae en lamina. */
    private void step(int e, Sink out) {
        int i = f.near(e), j = f.far(e);
        if (!shown[i] && !shown[j]) return;
        boolean along = f.alongV(e);
        // Las dos esquinas de la cara, vistas desde cada lado.
        int i0 = along ? 3 : 1, i1 = 2, j0 = 0, j1 = along ? 1 : 3;
        double sill = f.sillOf(e), lintel = f.lintelOf(e);
        if (drops(e)) {
            int high = h[i] >= h[j] ? i : j;
            if (live[high]) {
                pour(out, e, high, high == i ? j : i, high == i ? i0 : j0, high == i ? i1 : j1, sill);
                return;
            }
        }
        int k = Math.min(shown[i] ? split(i, along ? 1 : 0) : 4, shown[j] ? split(j, along ? 3 : 2) : 4);
        // Lo que queda bajo el suelo no se ve.
        double low = f.floor[i] + LIFT, under = f.floor[j] + LIFT, a0 = Math.max(low, rim(i, i0, i1, 0)), b0 = Math.max(under, rim(j, j0, j1, 0));
        for (int q = 1; q <= k; q++) {
            double t0 = (q - 1.0) / k, t1 = (double) q / k, a1 = Math.max(low, rim(i, i0, i1, t1)), b1 = Math.max(under, rim(j, j0, j1, t1)), d0 = a0 - b0, d1 = a1 - b1;
            if ((Math.abs(d0) >= 0.004 || Math.abs(d1) >= 0.004) && Math.max(Math.max(a0, a1), Math.max(b0, b1)) > sill && Math.min(Math.min(a0, a1), Math.min(b0, b1)) < lintel) {
                int high = d0 + d1 >= 0 ? i : j;
                double fall = Math.max(Math.abs(d0), Math.abs(d1));
                if (d0 * d1 >= 0) drape(out, high, i, i0, i1, j, j0, j1, t0, t1, a0, a1, b0, b1, sill, lintel, fall);
                else {
                    // Los dos bordes se cruzan: un triangulo a cada lado del cruce.
                    double t = d0 / (d0 - d1), x = a0 + (a1 - a0) * t, m = t0 + (t1 - t0) * t;
                    drape(out, high, i, i0, i1, j, j0, j1, t0, m, a0, x, b0, x, sill, lintel, fall);
                    drape(out, high, i, i0, i1, j, j0, j1, m, t1, x, a1, x, b1, sill, lintel, fall);
                }
            }
            a0 = a1;
            b0 = b1;
        }
    }

    private static final double GRAVITY = 9.81;
    private static final int FLIGHT = 14;
    private final double[][] last = new double[4][12], now = new double[4][12], quad = new double[4][];

    /**
     * El agua que cae por un borde. Sale con la velocidad que hace falta para que pase la que trae, se curva como cualquier cosa que cae y adelgaza al acelerar: arriba es lisa y
     * abajo baja deshecha. Se dibujan la cara de fuera y la de dentro.
     */
    private void pour(Sink out, int e, int high, int low, int c0, int c1, double sill) {
        boolean along = f.alongV(e);
        double way = high == f.near(e) ? 1 : -1, foot = Math.max(f.floor[low] + LIFT, wet[low] ? f.floor[low] + d[low] - 0.06 : 0), base = f.floor[high];
        int k = split(high, along ? way > 0 ? 1 : 3 : way > 0 ? 0 : 2);
        double[] p0 = end[0], p1 = end[1];
        fill(p0, high, c0);
        fill(p1, high, c1);
        double drop = Math.min(sill - foot, 14);
        if (drop < 0.05) return;
        // Donde el borde se acaba, la lamina se cierra en redondo; donde sigue en la columna de al lado, sigue.
        int here = along ? way > 0 ? 1 : 3 : way > 0 ? 0 : 2;
        boolean open0 = !goes(high, along ? 2 : 3, here), open1 = !goes(high, along ? 0 : 1, here);
        for (int q = 0; q < k; q++) {
            for (int s = 0; s <= FLIGHT; s++) {
                for (int side = 0; side < 2; side++) {
                    double t = (q + side) / (double) k, top = Math.max(sill + 0.015, rim(high, c0, c1, t)), deep = top - sill, x = p0[0] + (p1[0] - p0[0]) * t, y = p0[1] + (p1[1] - p0[1]) * t, line = along ? x : y;
                    // Ni quieta ni igual a lo largo del borde.
                    double live = 1 + 0.16 * wave(line * 1.9 + 3.1 * high % 1, time * 1.7) + 0.10 * wave(line * 5.3, time * 3.1), v = Math.max(0.5, 1.15 * Math.sqrt(GRAVITY * deep / BRINK)) * live;
                    double tau = Math.sqrt(2 * (drop + deep) / GRAVITY) * Math.pow(s / (double) FLIGHT, 1.25), fast = Math.hypot(v, GRAVITY * tau), thick = deep * Math.min(1, v / fast), nx = GRAVITY * tau / fast, ny = v / fast;
                    double cx = v * tau, cy = sill + deep / 2 - 0.5 * GRAVITY * tau * tau;
                    double near = Math.min(open0 ? t : 1, open1 ? 1 - t : 1) / 0.3, round = near >= 1 ? 1 : Math.sqrt(1 - (1 - near) * (1 - near)), bank = near >= 1 ? 0 : (1 - near) * (open0 && t < 0.5 ? -1 : 1);
                    for (int face = 0; face < 2; face++) {
                        double[] p = now[side + 2 * face];
                        double off = (face == 0 ? 0.5 : -0.5) * thick * round, ahead = cx + nx * off, up = Math.max(foot, cy + ny * off);
                        p[0] = x + (along ? 0 : way * ahead);
                        p[1] = y + (along ? way * ahead : 0);
                        p[2] = up;
                        p[3] = line;
                        p[4] = v * tau + 0.5 * GRAVITY * tau * tau;
                        p[5] = tau;
                        p[6] = fast;
                        p[7] = Math.min(1, deep / 0.12);
                        p[8] = thick * Math.max(0.15, round);
                        double out0 = face == 0 ? 1 : -1;
                        p[9] = along ? bank : out0 * way * nx * Math.max(0.05, round);
                        p[10] = along ? out0 * way * nx * Math.max(0.05, round) : bank;
                        p[11] = out0 * ny * Math.max(0.05, round);
                    }
                }
                if (s > 0) for (int face = 0; face < 2; face++) {
                    if (Math.min(Math.min(last[2 * face][2], last[1 + 2 * face][2]), Math.min(now[2 * face][2], now[1 + 2 * face][2])) <= foot && Math.max(last[2 * face][2], last[1 + 2 * face][2]) <= foot) continue;
                    quad[0] = last[2 * face];
                    quad[1] = last[1 + 2 * face];
                    quad[2] = now[1 + 2 * face];
                    quad[3] = now[2 * face];
                    out.fall(low, quad);
                }
                for (int m = 0; m < 4; m++) System.arraycopy(now[m], 0, last[m], 0, 12);
            }
        }
    }

    /** Si en la columna de al lado el agua tambien cae por el mismo lado. */
    private boolean goes(int i, int beside, int way) {
        int j = f.neighbor(i, beside);
        return j >= 0 && live[j] && falls(j, way);
    }

    /** Un vaiven suave e irregular, entre -1 y 1. */
    public static double wave(double x, double t) {
        return 0.5 * Math.sin(x * 2.1 + t) + 0.3 * Math.sin(x * 4.7 - 1.3 * t + 1.9) + 0.2 * Math.sin(x * 9.1 + 2.1 * t + 4.2);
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
