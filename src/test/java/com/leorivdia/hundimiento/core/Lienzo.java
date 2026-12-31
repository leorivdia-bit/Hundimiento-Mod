package com.leorivdia.hundimiento.core;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Una camara y un pintor de caras con textura, luz y sombras, para ver un pecio sin arrancar el juego. */
final class Lienzo {
    final int w, h;
    private final double[] eye, right, up, front;
    private final double zoom;
    double[] fog = {24, 74, 98}, tint = {0.70, 0.98, 1.0}, sun = unit(new double[]{0.45, 1, 0.38});
    double far = 190;
    /** Con luz y sombras, como con shaders; si no, la luz de siempre del juego. */
    boolean lit = true;
    static final Map<String, int[][]> TEX = new HashMap<>();
    static String dir = "src/main/resources/assets/hundimiento/textures/block/", bumps = "/tmp/normales/";

    private record Quad(double[][] p, int[][] tex, int[][] bump, boolean back) {
    }

    private final List<Quad> quads = new ArrayList<>();

    Lienzo(int w, int h, double[] eye, double[] look, double fov) {
        this.w = w;
        this.h = h;
        this.eye = eye;
        front = unit(new double[]{look[0] - eye[0], look[1] - eye[1], look[2] - eye[2]});
        right = unit(cross(front, new double[]{0, 1, 0}));
        up = cross(right, front);
        zoom = h / 2.0 / Math.tan(Math.toRadians(fov) / 2);
    }

    static double[] unit(double[] a) {
        double n = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / n, a[1] / n, a[2] / n};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static int[][] tex(String name) {
        return TEX.computeIfAbsent(name, n -> load(new File(dir + n + ".png")));
    }

    static int[][] bump(String name) {
        int[][] t = TEX.computeIfAbsent("n:" + name, n -> {
            File f = new File(bumps + name + ".png");
            return f.exists() ? load(f) : new int[0][];
        });
        return t.length == 0 ? null : t;
    }

    private static int[][] load(File f) {
        try {
            BufferedImage i = ImageIO.read(f);
            int[][] out = new int[i.getHeight()][i.getWidth()];
            for (int y = 0; y < i.getHeight(); y++) for (int x = 0; x < i.getWidth(); x++) out[y][x] = i.getRGB(x, y);
            return out;
        } catch (Exception e) {
            throw new RuntimeException(f.toString(), e);
        }
    }

    /** Cuatro esquinas: x, y, z, u, v (de 0 a 1), rojo, verde, azul (de 0 a 1), y luz del sitio. */
    void quad(double[][] p, int[][] tex, int[][] bump, boolean back) {
        quads.add(new Quad(p, tex, bump, back));
    }

    /** Lo que se guarda de cada pixel antes de iluminarlo. */
    private float[] depth, nx, ny, nz, red, green, blue, open;

    private interface View {
        double[] see(double[] p);
    }

    private double[] camera(double[] p) {
        double[] d = {p[0] - eye[0], p[1] - eye[1], p[2] - eye[2]};
        double z = dot(d, front);
        return new double[]{w / 2.0 + zoom * dot(d, right) / z, h / 2.0 - zoom * dot(d, up) / z, z};
    }

    private static final int SM = 3000;
    private float[] shadow;
    private double[] sr, su;
    private double sx0, sy0, sk;

    private double[] light(double[] p) {
        return new double[]{(dot(p, sr) - sx0) * sk, (dot(p, su) - sy0) * sk, -dot(p, sun)};
    }

    void finish() {
        // Mapa de sombras.
        sr = unit(cross(sun, new double[]{0, 0, 1}));
        su = cross(sr, sun);
        double x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
        for (Quad q : quads) {
            if (q.bump == null && q.tex == null) continue;
            for (double[] p : q.p) {
                double a = dot(p, sr), b = dot(p, su);
                x0 = Math.min(x0, a);
                x1 = Math.max(x1, a);
                y0 = Math.min(y0, b);
                y1 = Math.max(y1, b);
            }
        }
        sx0 = x0;
        sy0 = y0;
        sk = (SM - 1) / Math.max(x1 - x0, y1 - y0);
        shadow = new float[SM * SM];
        java.util.Arrays.fill(shadow, Float.MAX_VALUE);
        if (lit) for (Quad q : quads) {
            raster(q, 0, 1, 2, false);
            raster(q, 0, 2, 3, false);
        }
        int n = w * h;
        depth = new float[n];
        java.util.Arrays.fill(depth, Float.MAX_VALUE);
        nx = new float[n];
        ny = new float[n];
        nz = new float[n];
        red = new float[n];
        green = new float[n];
        blue = new float[n];
        open = new float[n];
        for (Quad q : quads) {
            raster(q, 0, 1, 2, true);
            raster(q, 0, 2, 3, true);
        }
    }

    private void raster(Quad q, int i0, int i1, int i2, boolean view) {
        double[] a = q.p[i0], b = q.p[i1], c = q.p[i2], A = view ? camera(a) : light(a), B = view ? camera(b) : light(b), C = view ? camera(c) : light(c);
        if (view && (A[2] < 0.2 || B[2] < 0.2 || C[2] < 0.2)) return;
        double area = (B[0] - A[0]) * (C[1] - A[1]) - (B[1] - A[1]) * (C[0] - A[0]);
        if (Math.abs(area) < 1e-9 || view && !q.back && area > 0) return;
        int W = view ? w : SM, H = view ? h : SM;
        int x0 = (int) Math.max(0, Math.floor(Math.min(A[0], Math.min(B[0], C[0])))), x1 = (int) Math.min(W - 1, Math.ceil(Math.max(A[0], Math.max(B[0], C[0]))));
        int y0 = (int) Math.max(0, Math.floor(Math.min(A[1], Math.min(B[1], C[1])))), y1 = (int) Math.min(H - 1, Math.ceil(Math.max(A[1], Math.max(B[1], C[1]))));
        double ia = view ? 1 / A[2] : 1, ib = view ? 1 / B[2] : 1, ic = view ? 1 / C[2] : 1;
        double[] n = null, tu = null, tv = null;
        if (view) {
            double[] e1 = {b[0] - a[0], b[1] - a[1], b[2] - a[2]}, e2 = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
            n = unit(cross(e1, e2));
            double[] eye2 = {eye[0] - a[0], eye[1] - a[1], eye[2] - a[2]};
            if (dot(n, eye2) < 0) n = new double[]{-n[0], -n[1], -n[2]};
            double du1 = b[3] - a[3], dv1 = b[4] - a[4], du2 = c[3] - a[3], dv2 = c[4] - a[4], det = du1 * dv2 - du2 * dv1;
            if (q.bump != null && Math.abs(det) > 1e-9) {
                tu = new double[3];
                tv = new double[3];
                for (int k = 0; k < 3; k++) {
                    tu[k] = (dv2 * e1[k] - dv1 * e2[k]) / det;
                    tv[k] = (du1 * e2[k] - du2 * e1[k]) / det;
                }
                tu = unit(tu);
                tv = unit(tv);
            }
        }
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            double px = x + 0.5, py = y + 0.5;
            double wa = ((B[0] - px) * (C[1] - py) - (B[1] - py) * (C[0] - px)) / area, wb = ((C[0] - px) * (A[1] - py) - (C[1] - py) * (A[0] - px)) / area, wc = 1 - wa - wb;
            if (wa < -1e-6 || wb < -1e-6 || wc < -1e-6) continue;
            double z, ka, kb, kc;
            if (view) {
                z = 1 / (wa * ia + wb * ib + wc * ic);
                ka = wa * ia * z;
                kb = wb * ib * z;
                kc = wc * ic * z;
            } else {
                z = wa * A[2] + wb * B[2] + wc * C[2];
                ka = wa;
                kb = wb;
                kc = wc;
            }
            int at = x + y * W;
            if (z >= (view ? depth[at] : shadow[at])) continue;
            double r = 0, g = 0, l = 0, m = 1;
            int t = -1, tx = 0, ty = 0;
            if (q.tex != null) {
                double u = ka * a[3] + kb * b[3] + kc * c[3], v = ka * a[4] + kb * b[4] + kc * c[4];
                int hh = q.tex.length, ww = q.tex[0].length;
                ty = Math.floorMod((int) Math.floor(v * hh - (v >= 1 ? 1e-7 : 0)), hh);
                tx = Math.floorMod((int) Math.floor(u * ww - (u >= 1 ? 1e-7 : 0)), ww);
                t = q.tex[ty][tx];
                if (t >>> 24 < 128) continue;
            }
            if (!view) {
                shadow[at] = (float) z;
                continue;
            }
            r = (ka * a[5] + kb * b[5] + kc * c[5]) * (t >> 16 & 255);
            g = (ka * a[6] + kb * b[6] + kc * c[6]) * (t >> 8 & 255);
            l = (ka * a[7] + kb * b[7] + kc * c[7]) * (t & 255);
            m = ka * a[8] + kb * b[8] + kc * c[8];
            depth[at] = (float) z;
            red[at] = (float) r;
            green[at] = (float) g;
            blue[at] = (float) l;
            open[at] = (float) m;
            double[] nn = n;
            if (tu != null) {
                int b0 = q.bump[ty * q.bump.length / q.tex.length][tx * q.bump[0].length / q.tex[0].length];
                double bx = (b0 >> 16 & 255) / 127.5 - 1, by = (b0 >> 8 & 255) / 127.5 - 1, bz = Math.sqrt(Math.max(0.05, 1 - bx * bx - by * by));
                nn = unit(new double[]{bx * tu[0] + by * tv[0] + bz * n[0], bx * tu[1] + by * tv[1] + bz * n[1], bx * tu[2] + by * tv[2] + bz * n[2]});
            }
            nx[at] = (float) nn[0];
            ny[at] = (float) nn[1];
            nz[at] = (float) nn[2];
        }
    }

    private double shade(double[] p, double[] n) {
        double[] q = {p[0] + 0.12 * n[0], p[1] + 0.12 * n[1], p[2] + 0.12 * n[2]}, s = light(q);
        double sum = 0;
        for (int j = -2; j <= 2; j++) for (int i = -2; i <= 2; i++) {
            int x = (int) (s[0] + 1.6 * i), y = (int) (s[1] + 1.6 * j);
            if (x < 0 || y < 0 || x >= SM || y >= SM || shadow[x + y * SM] > s[2] - 0.08) sum++;
        }
        return sum / 25;
    }

    void save(String file, int shrink) throws Exception {
        finish();
        double[][] rgb = new double[3][w * h];
        double[][] kernel = new double[24][];
        for (int i = 0; i < kernel.length; i++) {
            double a = 2.399963 * i, r = Math.sqrt((i + 0.5) / kernel.length);
            kernel[i] = new double[]{Math.cos(a) * r, Math.sin(a) * r};
        }
        IntStream.range(0, h).parallel().forEach(y -> {
            for (int x = 0; x < w; x++) {
                int at = x + y * w;
                double k = 0.72 + 0.55 * (1 - (double) y / h);
                double[] back = {fog[0] * k, fog[1] * k, fog[2] * k};
                if (depth[at] == Float.MAX_VALUE) {
                    for (int c = 0; c < 3; c++) rgb[c][at] = back[c];
                    continue;
                }
                double z = depth[at], cx = (x + 0.5 - w / 2.0) / zoom, cy = -(y + 0.5 - h / 2.0) / zoom;
                double[] p = new double[3], n = {nx[at], ny[at], nz[at]};
                for (int c = 0; c < 3; c++) p[c] = eye[c] + z * (front[c] + cx * right[c] + cy * up[c]);
                double lr, lg, lb;
                if (lit) {
                    double facing = Math.max(0, dot(n, sun)), s = facing > 0 ? shade(p, n) : 0;
                    // Rincones: lo que tapa el cielo alrededor, a medio metro y a dos.
                    double shut = 0;
                    for (int ring = 0; ring < 2; ring++) {
                        double radius = (ring == 0 ? 0.7 : 3.2) * zoom / z;
                        for (double[] q : kernel) {
                            int sx = (int) (x + q[0] * radius), sy = (int) (y + q[1] * radius);
                            if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
                            double d = z - depth[sx + sy * w], reach = ring == 0 ? 0.9 : 4;
                            if (d > 0.04 * (1 + ring * 3) && d < 3 * reach) shut += Math.min(1, d / reach * 2) * (1 - d / (3 * reach));
                        }
                    }
                    double corner = Math.max(0.22, 1 - 1.25 * shut / (2 * kernel.length)), sky = 0.30 + 0.24 * n[1], amb = open[at] * corner * sky, direct = 1.05 * facing * s * Math.min(1, open[at] * 1.4);
                    // Lo que rebota en la arena.
                    double bounce = 0.10 * Math.max(0, -n[1] + 0.35) * open[at] * corner;
                    lr = amb * 0.86 + direct + bounce;
                    lg = amb * 1.0 + direct * 0.98 + bounce * 0.95;
                    lb = amb * 1.12 + direct * 0.92 + bounce * 0.8;
                } else {
                    double s = Estudio.shade(n) * open[at];
                    lr = lg = lb = s;
                }
                double f = 1 - Math.exp(-z * z / (far * far));
                rgb[0][at] = red[at] * lr * tint[0] * (1 - f) + back[0] * f;
                rgb[1][at] = green[at] * lg * tint[1] * (1 - f) + back[1] * f;
                rgb[2][at] = blue[at] * lb * tint[2] * (1 - f) + back[2] * f;
            }
        });
        BufferedImage out = new BufferedImage(w / shrink, h / shrink, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h / shrink; y++) for (int x = 0; x < w / shrink; x++) {
            int v = 0;
            for (int c = 0; c < 3; c++) {
                double s = 0;
                for (int j = 0; j < shrink; j++) for (int i = 0; i < shrink; i++) s += rgb[c][x * shrink + i + (y * shrink + j) * w];
                v = v << 8 | (int) Math.max(0, Math.min(255, 1.12 * s / (shrink * shrink)));
            }
            out.setRGB(x, y, v);
        }
        ImageIO.write(out, "png", new File(file));
    }
}
