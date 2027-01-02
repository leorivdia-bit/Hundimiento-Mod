package com.leorivdia.hundimiento.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * El agua que cae, hecha de pegotes de agua y espuma que vuelan cada uno por su cuenta: salen del hueco juntos, se abren al caer, se estiran con la velocidad, revientan al llegar abajo y dejan
 * la espuma en el agua. Ninguno se guarda: donde esta cada uno sale de cuando nacio, asi que no cuesta nada por tick y nunca hay tirones. Uno por hilo.
 */
final class Torrent {
    private static final double GRAVITY = 9.81;
    /** Velocidad que cabe en un color: lo que el sombreado los adelanta entre malla y malla. */
    static final double FASTEST = 25;
    private final Vector3d P = new Vector3d(), V = new Vector3d(), A = new Vector3d(), N = new Vector3d();

    static double now() {
        return System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0;
    }

    /** De 0 a 1, siempre el mismo para los mismos numeros. */
    private static double dice(long a, long b, int salt) {
        long k = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        k = (k ^ k >>> 31) * 0xBF58476D1CE4E5B9L;
        k = (k ^ k >>> 29) * 0x94D049BB133111EBL;
        return ((k ^ k >>> 32) & 0xFFFFFF) / (double) 0x1000000;
    }

    private static double coarse(double distance) {
        return distance < 12 ? 1 : distance < 24 ? 1.5 : distance < 48 ? 2.4 : 4;
    }

    /** Lo que se le suma a lo ancho para decirle al sombreado que eso es lamina y no pegote. */
    private static final float SHEET = 100;

    /** Un ruido suave, el mismo para los mismos sitios: las arrugas de la lamina. De -1 a 1. */
    private static double wrinkle(double a, double b, int salt) {
        long i = (long) Math.floor(a), j = (long) Math.floor(b);
        double f = a - i, g = b - j;
        f = f * f * (3 - 2 * f);
        g = g * g * (3 - 2 * g);
        double low = dice(i, j, salt) * (1 - f) + dice(i + 1, j, salt) * f, high = dice(i, j + 1, salt) * (1 - f) + dice(i + 1, j + 1, salt) * f;
        return 2 * (low * (1 - g) + high * g) - 1;
    }

    /** El cuerpo del chorro: una lamina cerrada, con sus dos caras y sus dos cantos, que sale llenando el hueco, se estrecha, y se arruga segun cae. El dibujo lo pone el sombreado, y viaja con el agua. */
    private void body(BufferBuilder out, Stream s, Vec3 camera, double distance, int light, long salt, double now) {
        int step = distance < 20 ? 1 : distance < 44 ? 2 : 4, n = s.columns;
        int most = 0;
        for (int i = 0; i <= n; i++) most = Math.max(most, s.last[i]);
        if (most < 1) return;
        int levels = (most + step - 1) / step + 1;
        double[] px = new double[2 * levels * (n + 1)], py = new double[px.length], pz = new double[px.length], age = new double[levels * (n + 1)];
        double wide = Math.max(0.05, s.width), shift = (salt & 1023) * 0.37;
        for (int i = 0; i <= n; i++) {
            double walked = 0, share = s.share(i), across = share * wide;
            int before = i * Stream.ROWS;
            for (int k = 0; k < levels; k++) {
                int row = Math.min(s.last[i], k * step), at = i * Stream.ROWS + row, up = i * Stream.ROWS + Math.max(0, row - 1), down = i * Stream.ROWS + Math.min(s.last[i], row + 1);
                walked += Math.sqrt(Math.pow(s.x[at] - s.x[before], 2) + Math.pow(s.y[at] - s.y[before], 2) + Math.pow(s.z[at] - s.z[before], 2));
                before = at;
                V.set(s.x[down] - s.x[up], s.y[down] - s.y[up], s.z[down] - s.z[up]);
                double t = s.time[row];
                V.cross(s.side, N);
                if (N.lengthSquared() > 1e-12) N.normalize();
                double h, sunk = 0;
                if (s.tongue) {
                    h = s.thick[at];
                    N.set(0, 1, 0);
                } else {
                    double f = Math.min(1, walked / s.neck), fast = s.speed + 0.8 * GRAVITY * t;
                    f = f * f * (3 - 2 * f);
                    h = (s.mouth[i] + (s.half[i] - s.mouth[i]) * f) * (1 - f + f * Math.sqrt(Math.max(0.5, s.speed) / Math.max(0.5, fast)));
                    sunk = s.above[i] * (1 - f);
                }
                // Cuanto mas lleva cayendo, mas revuelta va.
                double rough = s.tongue ? 0 : Math.min(0.16, 0.02 + 0.28 * t) * Math.min(1, t * 8), born = now - t;
                for (int face = 0; face < 2; face++) {
                    double off = (face == 0 ? h : -h) + rough * (0.7 * wrinkle(across * 2.2 + shift, born * 4.5, 7 + face) + 0.5 * wrinkle(across * 5.1 + shift, born * 11, 9 + face)) * (face == 0 ? 1 : -1);
                    int to = 2 * (i * levels + k) + face;
                    px[to] = s.x[at] + N.x * off + s.down.x * -sunk - camera.x;
                    py[to] = s.y[at] + N.y * off + s.down.y * -sunk - camera.y;
                    pz[to] = s.z[at] + N.z * off + s.down.z * -sunk - camera.z;
                }
                age[i * levels + k] = s.tongue ? 0.04 * t : t;
            }
        }
        float alpha = s.strength;
        for (int i = 0; i < n; i++) for (int k = 0; k + 1 < levels; k++) {
            int a = i * levels + k, b = a + levels;
            // Donde las dos columnas ya han llegado abajo no queda nada que dibujar.
            if (k * step >= s.last[i] && k * step >= s.last[i + 1]) break;
            for (int face = 0; face < (s.tongue ? 1 : 2); face++) {
                skin(out, px, py, pz, age, 2 * a + face, a, s, i, wide, shift, alpha, light);
                skin(out, px, py, pz, age, 2 * b + face, b, s, i + 1, wide, shift, alpha, light);
                skin(out, px, py, pz, age, 2 * (b + 1) + face, b + 1, s, i + 1, wide, shift, alpha, light);
                skin(out, px, py, pz, age, 2 * (a + 1) + face, a + 1, s, i, wide, shift, alpha, light);
            }
        }
        if (s.tongue || distance > 44) return;
        for (int i = 0; i <= n; i += n) for (int k = 0; k + 1 < levels && k * step < s.last[i]; k++) {
            int a = i * levels + k;
            skin(out, px, py, pz, age, 2 * a, a, s, i, wide, shift, alpha, light);
            skin(out, px, py, pz, age, 2 * a + 1, a, s, i, wide, shift + 0.4, alpha, light);
            skin(out, px, py, pz, age, 2 * a + 3, a + 1, s, i, wide, shift + 0.4, alpha, light);
            skin(out, px, py, pz, age, 2 * a + 2, a + 1, s, i, wide, shift, alpha, light);
        }
    }

    private static void skin(BufferBuilder out, double[] x, double[] y, double[] z, double[] age, int at, int when, Stream s, int column, double wide, double shift, float alpha, int light) {
        double share = s.share(column), edge = Math.min(1, 2.5 * Math.min(share, 1 - share) * wide);
        out.addVertex((float) x[at], (float) y[at], (float) z[at]).setColor(channel(alpha) << 24 | channel(Math.min(1, 2 * s.half[column])) << 16 | channel(edge) << 8).setUv(SHEET + (float) (share * wide + shift), (float) age[when]).setLight(light).setNormal(0, 1, 0);
    }

    /** El chorro entero de un hueco. */
    void pour(BufferBuilder out, Stream s, Vec3 camera, double distance, int light, long salt) {
        double now = now();
        body(out, s, camera, distance, light, salt, now);
        if (s.tongue) return;
        double lod = coarse(distance), wide = Math.max(0.05, s.width), lane = Math.min(0.24 * lod, wide / Math.ceil(wide / (0.24 * lod)));
        double beat = Math.max(0.014, Math.min(0.09, 0.17 / Math.max(1, s.speed))) * lod;
        int lanes = (int) Math.max(1, Math.round(wide / lane));
        double longest = 0;
        for (int i = 0; i <= s.columns; i++) longest = Math.max(longest, s.time[Math.max(0, s.last[i])]);
        double after = 1.1;
        long newest = (long) Math.floor(now / beat), oldest = (long) Math.floor((now - longest - after) / beat);
        for (int lay = 0; lay < lanes; lay++) for (long k = oldest; k <= newest; k++) {
            long id = salt * 31 + lay;
            double share = (lay + dice(id, k, 1)) / lanes, t = now - (k + dice(id, k, 2)) * beat;
            if (t < 0) continue;
            int c = 0;
            while (c < s.columns - 1 && s.share(c + 1) < share) c++;
            double a0 = s.share(c), a1 = s.share(c + 1), f = Math.max(0, Math.min(1, (share - a0) / Math.max(1e-6, a1 - a0)));
            int near = f < 0.5 ? c : c + 1, last = s.last[near];
            if (last < 1) continue;
            double end = s.time[last], thick = 2 * (s.half[c] + (s.half[c + 1] - s.half[c]) * f);
            int deep = (int) Math.max(1, Math.min(4, Math.ceil(thick / (0.3 * lod))));
            for (int m = 0; m < deep; m++) {
                int salted = 10 * m;
                double h = dice(id, k, 3 + salted), q = dice(id, k, 4 + salted), r = dice(id, k, 5 + salted);
                if (t < end) {
                    // Del cuerpo solo se sueltan unas gotas, mas cuanto mas lleva cayendo.
                    if (m > 0 || t < 0.12 || dice(id, k, 9) > 0.35 * Math.min(1, t * 1.8)) continue;
                    int row = 0;
                    while (row < last - 1 && s.time[row + 1] < t) row++;
                    double b = (t - s.time[row]) / Math.max(1e-4, s.time[row + 1] - s.time[row]), dt = Math.max(1e-3, s.time[row + 1] - s.time[row]);
                    boolean both = s.last[c] >= row + 1 && s.last[c + 1] >= row + 1;
                    double g = both ? f : near == c ? 0 : 1;
                    int u = c * Stream.ROWS + row, v = (c + 1) * Stream.ROWS + row;
                    P.set(mix(s.x, u, v, g, b), mix(s.y, u, v, g, b), mix(s.z, u, v, g, b));
                    V.set(step(s.x, u, v, g), step(s.y, u, v, g), step(s.z, u, v, g)).div(dt);
                    // Se abre segun cae: primero es un cuerpo macizo y abajo ya son pegotes sueltos.
                    double loose = Math.min(1, t * 1.6), part = (m + h) / deep - 0.5, fast = V.length();
                    double slim = thick * Math.sqrt(Math.min(1, Math.max(0.5, s.speed) / Math.max(0.5, fast)));
                    V.cross(s.side, N);
                    if (N.lengthSquared() > 1e-9) N.normalize();
                    double in = (q < 0.5 ? -1 : 1) * (0.5 * slim + 0.22 * loose * q), to = (r - 0.5) * (0.06 + 0.7 * loose);
                    P.fma(in, N).fma(to, s.side);
                    double size = 0.022 + 0.035 * h * lod;
                    clump(out, P, V, camera, size, size + 0.006 * fast, s.strength, Math.min(1, 0.30 + 0.25 * h + 0.9 * t + 0.25 * Math.min(1, thick)), q, light);
                } else if (s.wet[near] || s.jet.room() != 0) burst(out, s, camera, near, t - end, h, q, r, m, lod, light);
            }
        }
    }

    private static double mix(double[] v, int u, int w, double f, double b) {
        double a = v[u] + (v[u + 1] - v[u]) * b, c = v[w] + (v[w + 1] - v[w]) * b;
        return a + (c - a) * f;
    }

    private static double step(double[] v, int u, int w, double f) {
        return (v[u + 1] - v[u]) * (1 - f) + (v[w + 1] - v[w]) * f;
    }

    /** Lo que hace un pegote al llegar abajo: salta hecho gotas, o se queda de espuma y se va abriendo. */
    private void burst(BufferBuilder out, Stream s, Vec3 camera, int column, double t, double h, double q, double r, int m, double lod, int light) {
        if (lod > 2) return;
        s.end(column, P);
        s.heading(column, V);
        double hit = Math.min(14, V.length()), angle = 2 * Math.PI * q;
        if (m == 0 && h < 0.45 && s.wet[column]) {
            double life = 0.55 + 0.5 * r;
            if (t > life) return;
            double way = (0.10 + 0.09 * hit) * (0.35 + 0.65 * r) * Math.sqrt(t / life + 0.1);
            P.add(Math.cos(angle) * way + V.x * 0.05 * t, 0.03 + 0.02 * r, Math.sin(angle) * way + V.z * 0.05 * t);
            patch(out, P, camera, 0.10 + (0.12 + 0.02 * hit) * Math.sqrt(t / life), s.strength * (1 - t / life), q, light);
            return;
        }
        double up = hit * (0.10 + 0.20 * h * h), life = Math.min(0.8, 2 * up / GRAVITY);
        if (t > life) return;
        double out_ = hit * (0.05 + 0.14 * r);
        V.set(Math.cos(angle) * out_ + 0.12 * V.x, up - GRAVITY * t, Math.sin(angle) * out_ + 0.12 * V.z);
        P.add(V.x * t, up * t - GRAVITY * t * t / 2 + 0.04, V.z * t);
        double size = (0.025 + 0.05 * q) * lod;
        clump(out, P, V, camera, size, size + 0.012 * V.length(), s.strength, 0.9, r, light);
    }

    /** Un pegote: un cuadro que mira a la camara, tumbado a lo largo de por donde va. */
    void clump(BufferBuilder out, Vector3d at, Vector3d way, Vec3 camera, double half, double along, float alpha, double white, double seed, int light) {
        double x = at.x - camera.x, y = at.y - camera.y, z = at.z - camera.z, fast = way.length();
        double wx = fast < 1e-3 ? 0 : way.x / fast, wy = fast < 1e-3 ? 1 : way.y / fast, wz = fast < 1e-3 ? 0 : way.z / fast;
        A.set(wy * z - wz * y, wz * x - wx * z, wx * y - wy * x);
        double l = A.length();
        if (l < 1e-6) return;
        A.mul(half / l);
        int color = color(alpha, white, seed, fast);
        float nx = (float) wx, ny = (float) wy, nz = (float) wz;
        for (int k = 0; k < 4; k++) {
            int u = k == 0 || k == 3 ? -1 : 1, v = k < 2 ? -1 : 1;
            out.addVertex((float) (x + u * A.x + v * along * wx), (float) (y + u * A.y + v * along * wy), (float) (z + u * A.z + v * along * wz)).setColor(color).setUv(u, v).setLight(light).setNormal(nx, ny, nz);
        }
    }

    /** Espuma tumbada en el agua. */
    private void patch(BufferBuilder out, Vector3d at, Vec3 camera, double half, double alpha, double seed, int light) {
        int color = color((float) alpha, 0.95, seed, 0);
        for (int k = 0; k < 4; k++) {
            int u = k == 0 || k == 3 ? -1 : 1, v = k < 2 ? -1 : 1;
            out.addVertex((float) (at.x - camera.x + u * half), (float) (at.y - camera.y), (float) (at.z - camera.z + v * half)).setColor(color).setUv(u, v).setLight(light).setNormal(0, 1, 0);
        }
    }

    /** Hacia donde queda el frente de ese tramo, en x o en z. */
    private static double bulge(double[][] c, int axis) {
        double x = c[1][0] - c[0][0], z = c[1][2] - c[0][2], l = Math.max(1e-6, Math.sqrt(x * x + z * z));
        return axis == 0 ? z / l : -x / l;
    }

    private static int color(float alpha, double white, double seed, double fast) {
        return channel(alpha) << 24 | channel(white) << 16 | channel(seed) << 8 | channel(fast / FASTEST);
    }

    private static int channel(double v) {
        return (int) Math.round(Math.max(0, Math.min(1, v)) * 255);
    }

    /**
     * Un tramo de lo que cae por un borde de dentro del barco. c, las cuatro esquinas respecto a la camara, en vuelta; u, lo que hay a lo largo del borde en cada una; t, los segundos que lleva
     * cayendo; way, hacia donde cae, en bloques por segundo. Los pegotes van por instantes de nacimiento, asi que siguen de un tramo al siguiente.
     */
    void sheet(BufferBuilder out, double[][] c, double[] u, double[] t, double thick, float alpha, int light, int salt, double now) {
        double u0 = Math.min(u[0], u[1]), u1 = Math.max(u[0], u[1]), t0 = t[0], t1 = t[3];
        if (u1 - u0 < 1e-3 || t1 - t0 < 1e-4) return;
        double far = Math.sqrt(c[0][0] * c[0][0] + c[0][1] * c[0][1] + c[0][2] * c[0][2]), lod = coarse(far), lane = 0.25 * lod, beat = 0.045 * lod;
        boolean turned = u[1] < u[0];
        // El cuerpo es una sola lamina, que sigue de un tramo al siguiente porque el dibujo va por el borde y por el tiempo de caida.
        double inside = Math.min(0.30, 2 * thick);
        for (int q = 0; q < 4; q++) {
            double rough = Math.min(0.10, 0.25 * t[q]) * wrinkle(u[q] * 2.2, (now - t[q]) * 4.5, 20 + salt);
            out.addVertex((float) (c[q][0] + rough * bulge(c, 0)), (float) c[q][1], (float) (c[q][2] + rough * bulge(c, 2))).setColor(channel(alpha) << 24 | channel(inside) << 16 | 255 << 8).setUv(SHEET + (float) Math.floorMod((long) Math.floor(u[q]), 64L) + (float) (u[q] - Math.floor(u[q])), (float) (0.22 + 1.5 * t[q])).setLight(light).setNormal(0, 1, 0);
        }
        V.set((c[3][0] + c[2][0] - c[0][0] - c[1][0]) / 2, (c[3][1] + c[2][1] - c[0][1] - c[1][1]) / 2, (c[3][2] + c[2][2] - c[0][2] - c[1][2]) / 2).div(t1 - t0);
        double fast = V.length();
        for (long i = (long) Math.floor(u0 / lane) - 1; i <= (long) Math.floor(u1 / lane); i++) for (long k = (long) Math.floor((now - t1) / beat) - 1; k <= (long) Math.floor((now - t0) / beat); k++) {
            double s = (i + dice(i, k, 1 + salt)) * lane, age = now - (k + dice(i, k, 2 + salt)) * beat;
            if (s < u0 || s >= u1 || age < t0 || age >= t1 || age < 0.12 || dice(i, k, 9 + salt) > 0.25) continue;
            double a = (s - u0) / (u1 - u0), b = (age - t0) / (t1 - t0), h = dice(i, k, 3 + salt), q = dice(i, k, 4 + salt), r = dice(i, k, 5 + salt), loose = Math.min(1, 1.6 * age);
            if (turned) a = 1 - a;
            for (int m = 0; m < 3; m++) {
                double top = c[0][m] + (c[1][m] - c[0][m]) * a, low = c[3][m] + (c[2][m] - c[3][m]) * a;
                P.setComponent(m, top + (low - top) * b + (m == 1 ? 0 : 0.30 * loose * ((m == 0 ? q : r) - 0.5)));
            }
            double size = 0.02 + 0.03 * h * lod;
            clump(out, P, V, Vec3.ZERO, size, size + 0.006 * fast, alpha, Math.min(1, 0.30 + 0.25 * h + 0.9 * age + 0.25 * Math.min(1, thick)), q, light);
        }
    }
}
