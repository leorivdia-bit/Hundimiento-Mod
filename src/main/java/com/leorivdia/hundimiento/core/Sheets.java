package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * La chapa de un armazon, dibujada como lo que es: una lamina con su espesor, y no un bloque. La forma sale entera del calculo: cada punto se coloca con el sitio y el giro de los
 * nudos que tiene alrededor y a los que sigue unido. Donde una union se ha partido, cada lado se queda con los suyos y aparecen los dos bordes, con el grueso de la chapa a la vista.
 */
public final class Sheets {
    /** Que cara es cada trozo: la de fuera, la de dentro, el canto sano y el canto roto. */
    public static final int FRONT = 0, BACK = 1, EDGE = 2, TORN = 3;

    /** Quien recibe la malla: cuatro esquinas por tres, la normal, y cuatro esquinas por dos con el sitio en la chapa, en metros y sin deformar. */
    public interface Sink {
        void quad(int node, int kind, double[] at, double[] normal, double[] map);
    }

    /** Lo que dice de cada nudo quien monta la estructura. */
    public interface Looks {
        /** El eje al que mira su chapa. */
        int normal(int node);

        /** Su espesor, en metros. */
        double thick(int node);
    }

    private final Frame f;
    private final Looks looks;
    private final int fine;
    private final double size;
    /** Lo fina que esta la chapa de cada nudo, en veces su espesor. */
    private double[] slim, grown;
    /** Volumen de acero dibujado, y el que tenia sin deformar, en metros cubicos. */
    public double volume, first;
    /** Balance de la malla. */
    public int quads, bad;
    public double thinnest = 9, thickest;

    public Sheets(Frame f, Looks looks, int fine) {
        this.f = f;
        this.looks = looks;
        this.fine = fine;
        size = f.size;
        grown = new double[f.n];
    }

    /** Lo que le queda de espesor a la chapa de un nudo, en veces el suyo, despues de build. */
    public double slim(int i) {
        return slim[i];
    }

    public void build(Sink out) {
        // El acero no cambia de volumen: donde la chapa ocupa mas sitio que antes, es mas fina en la misma proporcion, y donde se ha recalcado, mas gorda.
        slim = new double[f.n];
        Arrays.fill(slim, 1);
        for (int i = 0; i < f.n; i++) tile(i, null);
        double[] own = grown;
        slim = own;
        grown = new double[f.n];
        for (int i = 0; i < f.n; i++) tile(i, out);
    }

    private int next(int i, int axis, int way) {
        int[] c = {f.cx[i], f.cy[i], f.cz[i]};
        c[axis] += way;
        return f.find(c[0], c[1], c[2]);
    }

    /** Si dos vecinos siguen unidos. */
    private boolean tied(int i, int axis, int way) {
        int bond = way > 0 ? f.up[3 * i + axis] : f.down[3 * i + axis];
        return bond >= 0 && !f.cut[bond];
    }

    private static double spline(double t) {
        t = Math.abs(t);
        return t <= 0.5 ? 0.75 - t * t : t < 1.5 ? 0.5 * (1.5 - t) * (1.5 - t) : 0;
    }

    /** Los nueve nudos de alrededor en el plano de la chapa, y a cuales se llega desde el del centro sin cruzar ninguna rotura. */
    private final int[] near = new int[9];

    private void around(int i, int p, int q) {
        int[] all = new int[9];
        boolean[] seen = new boolean[9];
        Arrays.fill(near, -1);
        all[4] = i;
        for (int k = 0; k < 9; k++) if (k != 4) {
            int[] c = {f.cx[i], f.cy[i], f.cz[i]};
            c[p] += k % 3 - 1;
            c[q] += k / 3 - 1;
            all[k] = f.find(c[0], c[1], c[2]);
        }
        int[] queue = new int[9];
        int head = 0, tail = 0;
        queue[tail++] = 4;
        seen[4] = true;
        while (head < tail) {
            int k = queue[head++], a = k % 3, b = k / 3;
            near[k] = all[k];
            for (int s = 0; s < 4; s++) {
                int da = s == 0 ? 1 : s == 1 ? -1 : 0, db = s == 2 ? 1 : s == 3 ? -1 : 0, x = a + da, y = b + db;
                if (x < 0 || y < 0 || x > 2 || y > 2) continue;
                int o = x + 3 * y;
                if (seen[o] || all[o] < 0 || !tied(all[k], da != 0 ? p : q, da + db)) continue;
                seen[o] = true;
                queue[tail++] = o;
            }
        }
    }

    /** Donde esta un punto de la chapa del nudo i, y hacia donde mira alli: u y v, en bloques desde su centro. El grueso va siempre a escuadra: doblada mide lo mismo que recta. */
    private void point(int i, int k, int p, int q, double u, double v, double h, double[] top, double[] low) {
        double all = 0, x = 0, y = 0, z = 0, nx = 0, ny = 0, nz = 0, thin = 0;
        for (int o = 0; o < 9; o++) {
            int j = near[o];
            if (j < 0) continue;
            double a = u - (o % 3 - 1), b = v - (o / 3 - 1), w = spline(a) * spline(b);
            if (w <= 0) continue;
            int r = 9 * j;
            double lp = a * size, lq = b * size;
            x += w * (f.x[3 * j] + f.turn[r + p] * lp + f.turn[r + q] * lq);
            y += w * (f.x[3 * j + 1] + f.turn[r + 3 + p] * lp + f.turn[r + 3 + q] * lq);
            z += w * (f.x[3 * j + 2] + f.turn[r + 6 + p] * lp + f.turn[r + 6 + q] * lq);
            thin += w * slim[j];
            nx += w * f.turn[r + k];
            ny += w * f.turn[r + 3 + k];
            nz += w * f.turn[r + 6 + k];
            all += w;
        }
        double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-6) {
            // Doblada del todo sobre si misma entre dos nudos: manda el del centro.
            nx = f.turn[9 * i + k];
            ny = f.turn[9 * i + 3 + k];
            nz = f.turn[9 * i + 6 + k];
            l = 1;
        }
        h *= thin / all / l;
        top[0] = x / all + nx * h;
        top[1] = y / all + ny * h;
        top[2] = z / all + nz * h;
        low[0] = x / all - nx * h;
        low[1] = y / all - ny * h;
        low[2] = z / all - nz * h;
    }

    private static double noise(long a, long b, long c) {
        return 2 * Strain.hash(a, b, c) - 1;
    }

    /** Lo que se aparta una esquina de la cuadricula por la que pasa una grieta: la rotura no va en escalera. Vale lo mismo mirada desde cualquiera de los cuatro nudos. */
    private void corner(int i, int k, int p, int q, int sp, int sq, double[] out) {
        out[0] = out[1] = 0;
        int a = next(i, p, sp), b = next(i, q, sq);
        if (a < 0 || b < 0) return;
        int d = next(a, q, sq);
        if (d < 0) return;
        // Cada union rota es un tramo de grieta que sale de la esquina.
        boolean[] cut = {!tied(i, p, sp), !tied(i, q, sq), !tied(b, p, sp), !tied(a, q, sq)};
        int count = 0;
        double dp = 0, dq = 0;
        if (cut[0]) {
            count++;
            dq -= sq;
        }
        if (cut[2]) {
            count++;
            dq += sq;
        }
        if (cut[1]) {
            count++;
            dp -= sp;
        }
        if (cut[3]) {
            count++;
            dp += sp;
        }
        if (count < 2) return;
        int[] c = {f.cx[i], f.cy[i], f.cz[i]};
        if (sp > 0) c[p]++;
        if (sq > 0) c[q]++;
        long key = c[0] * 7919L + c[1] * 104729L + c[2];
        out[0] = (count == 2 ? 0.25 * dp : 0) + 0.13 * noise(key, k, 1);
        out[1] = (count == 2 ? 0.25 * dq : 0) + 0.13 * noise(key, k, 2);
    }

    private void tile(int i, Sink out) {
        int k = looks.normal(i), p = (k + 1) % 3, q = (k + 2) % 3, n = fine;
        around(i, p, q);
        // Hasta donde llega por cada lado, y como acaba: 0 sigue, 1 canto sano, 2 rota, 3 se mete en otra chapa.
        double[] reach = new double[4];
        int[] ends = new int[4];
        for (int s = 0; s < 4; s++) {
            int axis = s < 2 ? p : q, way = (s & 1) == 0 ? 1 : -1, j = next(i, axis, way);
            boolean tied = tied(i, axis, way);
            if (j < 0) {
                reach[s] = 0.5;
                ends[s] = 1;
            } else if (looks.normal(j) != k) {
                reach[s] = tied ? 1 : 0.92;
                ends[s] = tied ? 3 : 2;
            } else {
                reach[s] = 0.5;
                ends[s] = tied ? 0 : 2;
            }
        }
        double[][] c = new double[4][2];
        for (int s = 0; s < 4; s++) corner(i, k, p, q, (s & 1) == 0 ? -1 : 1, (s & 2) == 0 ? -1 : 1, c[s]);
        double half = looks.thick(i) / 2;
        int[] id = {f.cx[i], f.cy[i], f.cz[i]};
        // Los puntos de la rejilla, en la chapa sin deformar.
        int w = n + 1;
        double[][] flat = new double[w * w][2];
        double[][] top = new double[w * w][3], low = new double[w * w][3];
        for (int b = 0; b <= n; b++) for (int a = 0; a <= n; a++) {
            double s = a / (double) n, t = b / (double) n, u = -reach[1] + s * (reach[0] + reach[1]), v = -reach[3] + t * (reach[2] + reach[3]);
            for (int e = 0; e < 4; e++) {
                double m = ((e & 1) == 0 ? 1 - s : s) * ((e & 2) == 0 ? 1 - t : t);
                u += m * c[e][0];
                v += m * c[e][1];
            }
            // El borde de una rotura tiene dientes, los mismos vistos desde los dos lados.
            if (a > 0 && b > 0 || a < n && b < n) {
                if (b > 0 && b < n) {
                    if (ends[0] == 2) u += s * jag(id, p, k, 1, b, n);
                    if (ends[1] == 2) u += (1 - s) * jag(id, p, k, 0, b, n);
                }
                if (a > 0 && a < n) {
                    if (ends[2] == 2) v += t * jag(id, q, k, 1, a, n);
                    if (ends[3] == 2) v += (1 - t) * jag(id, q, k, 0, a, n);
                }
            }
            flat[a + w * b][0] = u;
            flat[a + w * b][1] = v;
            point(i, k, p, q, u, v, half * neck(i, p, q, ends, s, t), top[a + w * b], low[a + w * b]);
            double d = Math.sqrt(sq(top[a + w * b][0] - low[a + w * b][0]) + sq(top[a + w * b][1] - low[a + w * b][1]) + sq(top[a + w * b][2] - low[a + w * b][2]));
            if (out != null) {
                thinnest = Math.min(thinnest, d / looks.thick(i));
                thickest = Math.max(thickest, d / looks.thick(i));
            }
        }
        // Superficie de antes y de ahora, por la mitad del grueso.
        double was = 0, is = 0, steel = 0;
        for (int b = 0; b < n; b++) for (int a = 0; a < n; a++) {
            int e = a + w * b, e1 = e + 1, e2 = e + 1 + w, e3 = e + w;
            was += 0.5 * Math.abs((flat[e2][0] - flat[e][0]) * (flat[e3][1] - flat[e1][1]) - (flat[e2][1] - flat[e][1]) * (flat[e3][0] - flat[e1][0])) * size * size;
            double area = area(top, low, e, e1, e2) + area(top, low, e, e2, e3), t = 0;
            for (int o : new int[]{e, e1, e2, e3}) t += Math.sqrt(sq(top[o][0] - low[o][0]) + sq(top[o][1] - low[o][1]) + sq(top[o][2] - low[o][2])) / 4;
            is += area;
            steel += area * t;
        }
        grown[i] = Math.max(0.3, Math.min(3, was / Math.max(1e-12, is)));
        if (out == null) return;
        volume += steel;
        first += was * looks.thick(i);
        double ox = (id[p] + 0.5) * size, oy = (id[q] + 0.5) * size;
        for (int b = 0; b < n; b++) for (int a = 0; a < n; a++) {
            int e = a + w * b;
            // Con (p, q, k) a derechas, esta vuelta mira hacia la normal.
            emit(out, i, FRONT, top, top, new int[]{e, e + 1, e + 1 + w, e + w}, flat, ox, oy);
            emit(out, i, BACK, low, low, new int[]{e, e + w, e + 1 + w, e + 1}, flat, ox, oy);
        }
        for (int s = 0; s < 4; s++) {
            if (ends[s] != 1 && ends[s] != 2) continue;
            for (int a = 0; a < n; a++) {
                int e0 = s == 0 ? n + w * a : s == 1 ? w * (a + 1) : s == 2 ? a + 1 + w * n : a, e1 = s == 0 ? n + w * (a + 1) : s == 1 ? w * a : s == 2 ? a + w * n : a + 1;
                rim(out, i, ends[s] == 2 ? TORN : EDGE, low[e0], low[e1], top[e1], top[e0], flat[e0], flat[e1], ox, oy);
            }
        }
    }

    /** Junto a una rotura cuenta ademas la estriccion: mide mas o menos un espesor, y en ella el acero se estira lo que dice su ley de rotura. */
    private double neck(int i, int p, int q, int[] ends, double s, double t) {
        double out = 1;
        for (int k = 0; k < 4; k++) if (ends[k] == 2 && (k == 0 ? s == 1 : k == 1 ? s == 0 : k == 2 ? t == 1 : t == 0)) {
            int axis = k < 2 ? p : q, bond = (k & 1) == 0 ? f.up[3 * i + axis] : f.down[3 * i + axis];
            if (bond >= 0) out = Math.min(out, 1 / (1 + f.neck(bond)));
        }
        return out;
    }

    private static double jag(int[] id, int axis, int k, int far, int step, int n) {
        long[] c = {id[0], id[1], id[2]};
        c[axis] += far;
        return 0.11 * noise(c[0] * 7919 + c[1] * 104729 + c[2], 10 + k * 3 + axis, 20 + step * 64 / n);
    }

    private static double area(double[][] top, double[][] low, int a, int b, int c) {
        double ux = mid(top, low, b, 0) - mid(top, low, a, 0), uy = mid(top, low, b, 1) - mid(top, low, a, 1), uz = mid(top, low, b, 2) - mid(top, low, a, 2), vx = mid(top, low, c, 0) - mid(top, low, a, 0), vy = mid(top, low, c, 1) - mid(top, low, a, 1), vz = mid(top, low, c, 2) - mid(top, low, a, 2);
        return 0.5 * Math.sqrt(sq(uy * vz - uz * vy) + sq(uz * vx - ux * vz) + sq(ux * vy - uy * vx));
    }

    private static double mid(double[][] top, double[][] low, int i, int k) {
        return (top[i][k] + low[i][k]) / 2;
    }

    private static double sq(double v) {
        return v * v;
    }

    private void emit(Sink out, int i, int kind, double[][] at, double[][] same, int[] e, double[][] flat, double ox, double oy) {
        double[] quad = new double[12], map = new double[8];
        for (int c = 0; c < 4; c++) {
            System.arraycopy(at[e[c]], 0, quad, 3 * c, 3);
            map[2 * c] = ox + flat[e[c]][0] * size;
            map[2 * c + 1] = oy + flat[e[c]][1] * size;
        }
        send(out, i, kind, quad, map);
    }

    private void rim(Sink out, int i, int kind, double[] a, double[] b, double[] c, double[] d, double[] f0, double[] f1, double ox, double oy) {
        double[] quad = {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]}, map = {ox + f0[0] * size, oy + f0[1] * size, ox + f1[0] * size, oy + f1[1] * size, ox + f1[0] * size, oy + f1[1] * size, ox + f0[0] * size, oy + f0[1] * size};
        send(out, i, kind, quad, map);
    }

    private void send(Sink out, int i, int kind, double[] q, double[] map) {
        double ax = q[6] - q[0], ay = q[7] - q[1], az = q[8] - q[2], bx = q[9] - q[3], by = q[10] - q[4], bz = q[11] - q[5], nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        quads++;
        // Un cuadrado sin superficie seria un triangulo degenerado.
        if (!(l > 1e-9 * size * size)) {
            bad++;
            return;
        }
        out.quad(i, kind, q, new double[]{nx / l, ny / l, nz / l}, map);
    }
}
