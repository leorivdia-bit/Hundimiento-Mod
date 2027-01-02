package com.leorivdia.hundimiento.core;

/**
 * Lo que se ve de una chapa calculada con Shell: sus dos caras, sus cantos y sus bordes rotos, con el espesor que tiene en ese momento. Todo sale de donde estan los nudos: aqui no se dobla ni se rompe nada, y
 * dibujarla no cambia el calculo.
 */
public final class Hide {
    public interface Sink {
        /** Una cara de cuatro esquinas: de que elemento es, si es de delante, de detras, canto o rotura (los numeros de Sheets), su sitio, hacia donde mira y su sitio en el dibujo, en metros. */
        void quad(int element, int kind, double[] at, double[] normal, double[] map);
    }

    private final Shell s;
    /** En cuantos trozos se parte cada elemento por lado, para que se vea curvo. */
    private final int fine;

    public Hide(Shell s, int fine) {
        this.s = s;
        this.fine = fine;
    }

    public void build(Sink out) {
        int m = s.m;
        double[] f = new double[32], normal = new double[3 * m];
        for (int e = 0; e < m; e++) {
            s.now(e, f);
            System.arraycopy(f, 6, normal, 3 * e, 3);
        }
        double[] corner = new double[12], up = new double[12], thick = new double[4], was = new double[12];
        boolean[] torn = new boolean[4], open = new boolean[4], frayed = new boolean[4];
        int side = fine + 1;
        double[] grid = new double[3 * side * side], lift = new double[3 * side * side], half = new double[side * side], map = new double[2 * side * side];
        for (int e = 0; e < m; e++) {
            int axis = 0;
            for (int c = 0; c < 4; c++) {
                int i = s.at[4 * e + c];
                System.arraycopy(s.x, 3 * i, corner, 3 * c, 3);
                System.arraycopy(s.start, 3 * i, was, 3 * c, 3);
                double nx = 0, ny = 0, nz = 0, t = 0;
                int seen = 0;
                for (int k = s.first(i); k < s.first(i + 1); k++) {
                    int o = s.corner(k) / 4;
                    double dot = normal[3 * o] * normal[3 * e] + normal[3 * o + 1] * normal[3 * e + 1] + normal[3 * o + 2] * normal[3 * e + 2];
                    // Un alma y su ala se encuentran en angulo recto: ahi la arista tiene que verse.
                    if (Math.abs(dot) < 0.6) continue;
                    double w = Math.signum(dot);
                    nx += w * normal[3 * o];
                    ny += w * normal[3 * o + 1];
                    nz += w * normal[3 * o + 2];
                    t += s.thick[o];
                    seen++;
                }
                double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
                up[3 * c] = nx / l;
                up[3 * c + 1] = ny / l;
                up[3 * c + 2] = nz / l;
                thick[c] = t / seen;
            }
            for (int c = 0; c < 4; c++) {
                int now = s.sharing(s.at[4 * e + c], s.at[4 * e + (c + 1) % 4]);
                open[c] = now == 1;
                torn[c] = now == 1 && s.whole(e, c) > 1;
            }
            for (int c = 0; c < 4; c++) frayed[c] = torn[c] || torn[(c + 3) % 4];
            // A que eje miraba de nueva: por los otros dos corre el dibujo.
            double ax = 0, ay = 0, az = 0;
            for (int c = 0; c < 4; c++) {
                int d = (c + 1) % 4;
                ax += was[3 * c + 1] * was[3 * d + 2] - was[3 * c + 2] * was[3 * d + 1];
                ay += was[3 * c + 2] * was[3 * d] - was[3 * c] * was[3 * d + 2];
                az += was[3 * c] * was[3 * d + 1] - was[3 * c + 1] * was[3 * d];
            }
            axis = Math.abs(ax) > Math.abs(ay) && Math.abs(ax) > Math.abs(az) ? 0 : Math.abs(ay) > Math.abs(az) ? 1 : 2;
            int p = axis == 0 ? 2 : 0, q = axis == 1 ? 2 : 1;
            for (int b = 0; b < side; b++) for (int a = 0; a < side; a++) {
                double u = a / (double) fine, v = b / (double) fine;
                double[] w = {(1 - u) * (1 - v), u * (1 - v), u * v, (1 - u) * v};
                int g = a + b * side;
                double x = 0, y = 0, z = 0, nx = 0, ny = 0, nz = 0, t = 0, mu = 0, mv = 0;
                for (int c = 0; c < 4; c++) {
                    x += w[c] * corner[3 * c];
                    y += w[c] * corner[3 * c + 1];
                    z += w[c] * corner[3 * c + 2];
                    nx += w[c] * up[3 * c];
                    ny += w[c] * up[3 * c + 1];
                    nz += w[c] * up[3 * c + 2];
                    t += w[c] * thick[c];
                    mu += w[c] * was[3 * c + p];
                    mv += w[c] * was[3 * c + q];
                }
                // El borde roto va en dientes: el sitio de cada punto se decide por donde estaba en la chapa nueva, y asi los dos labios encajan.
                int edge = b == 0 ? 0 : a == fine ? 1 : b == fine ? 2 : a == 0 ? 3 : -1;
                boolean mid = a > 0 && a < fine || b > 0 && b < fine;
                if (edge >= 0 && mid && torn[edge]) {
                    int c = edge == 0 ? 3 : edge == 1 ? 0 : edge == 2 ? 1 : 2, from = edge;
                    double jag = 0.34 * (Strain.hash(Math.round(2000 * mu), Math.round(2000 * mv), 11) - 0.5);
                    // Hacia dentro o hacia fuera del elemento, segun un lado fijo en la chapa.
                    double ix = corner[3 * c] - corner[3 * from], iy = corner[3 * c + 1] - corner[3 * from + 1], iz = corner[3 * c + 2] - corner[3 * from + 2], way = Math.signum(was[3 * c + p] - was[3 * from + p] + 1.7 * (was[3 * c + q] - was[3 * from + q]));
                    x += jag * way * ix;
                    y += jag * way * iy;
                    z += jag * way * iz;
                }
                double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
                grid[3 * g] = x;
                grid[3 * g + 1] = y;
                grid[3 * g + 2] = z;
                lift[3 * g] = nx / l;
                lift[3 * g + 1] = ny / l;
                lift[3 * g + 2] = nz / l;
                // Junto a la rotura esta estriccionada.
                half[g] = t / 2 * (edge >= 0 && torn[edge] ? 1 / (1 + s.steel[e].neck) : 1);
                map[2 * g] = mu;
                map[2 * g + 1] = mv;
            }
            for (int b = 0; b < fine; b++) for (int a = 0; a < fine; a++) {
                int g = a + b * side;
                int[] c = {g, g + 1, g + 1 + side, g + side};
                face(out, e, Sheets.FRONT, c, 1, grid, lift, half, map);
                face(out, e, Sheets.BACK, new int[]{c[3], c[2], c[1], c[0]}, -1, grid, lift, half, map);
            }
            for (int k = 0; k < 4; k++) {
                if (!open[k]) continue;
                for (int a = 0; a < fine; a++) {
                    int g = k == 0 ? a : k == 1 ? fine + a * side : k == 2 ? fine - a + fine * side : (fine - a) * side, h = k == 0 ? a + 1 : k == 1 ? fine + (a + 1) * side : k == 2 ? fine - a - 1 + fine * side : (fine - a - 1) * side;
                    double[] at = new double[12], n = new double[3], uv = new double[8];
                    for (int d = 0; d < 3; d++) {
                        at[d] = grid[3 * g + d] - half[g] * lift[3 * g + d];
                        at[3 + d] = grid[3 * h + d] - half[h] * lift[3 * h + d];
                        at[6 + d] = grid[3 * h + d] + half[h] * lift[3 * h + d];
                        at[9 + d] = grid[3 * g + d] + half[g] * lift[3 * g + d];
                    }
                    cross(at, n);
                    uv[0] = uv[6] = map[2 * g];
                    uv[1] = uv[7] = map[2 * g + 1];
                    uv[2] = uv[4] = map[2 * h];
                    uv[3] = uv[5] = map[2 * h + 1];
                    out.quad(e, torn[k] ? Sheets.TORN : Sheets.EDGE, at, n, uv);
                }
            }
        }
    }

    private void face(Sink out, int e, int kind, int[] c, int way, double[] grid, double[] lift, double[] half, double[] map) {
        double[] at = new double[12], n = new double[3], uv = new double[8];
        for (int k = 0; k < 4; k++) {
            for (int d = 0; d < 3; d++) {
                at[3 * k + d] = grid[3 * c[k] + d] + way * half[c[k]] * lift[3 * c[k] + d];
                n[d] += way * lift[3 * c[k] + d] / 4;
            }
            uv[2 * k] = map[2 * c[k]];
            uv[2 * k + 1] = map[2 * c[k] + 1];
        }
        double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        for (int d = 0; d < 3; d++) n[d] /= l;
        out.quad(e, kind, at, n, uv);
    }

    private static void cross(double[] a, double[] n) {
        double ux = a[6] - a[0], uy = a[7] - a[1], uz = a[8] - a[2], vx = a[9] - a[3], vy = a[10] - a[4], vz = a[11] - a[5];
        n[0] = uy * vz - uz * vy;
        n[1] = uz * vx - ux * vz;
        n[2] = ux * vy - uy * vx;
        double l = Math.max(1e-12, Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]));
        for (int d = 0; d < 3; d++) n[d] /= l;
    }
}
