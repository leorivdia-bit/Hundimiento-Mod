package com.leorivdia.hundimiento.core;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Posa un barco en el fondo y dibuja como queda, para ver la deformacion sin abrir el juego. */
public final class Pecio {
    static int blocks(HullGrid g) {
        int n = 0;
        for (byte b : g.solid) if (b != 0) n++;
        return n;
    }

    public static void main(String[] a) throws Exception {
        double pitch = Double.parseDouble(a[0]), speed = Double.parseDouble(a[1]);
        boolean cut = a[2].equals("roto");
        Naufragios.Hull h = new Naufragios.Hull(110, 15, 12);
        for (int x = 12; x < 110; x += 12) h.bulkhead(x, 9);
        h.deck(4, 12);
        h.deck(8, 12);
        // Superestructura con dos pisos y chimeneas.
        for (int x = 30; x < 85; x++) for (int z = -4; z <= 4; z++) for (int y = 12; y < 14; y++) {
            boolean shell = x == 30 || x == 84 || Math.abs(z) == 4 || y == 13;
            if (shell) h.set(x, y, z, true);
        }
        // Chimeneas huecas con un remate mas ancho.
        for (int k = 0; k < 3; k++) for (int y = 14; y < 24; y++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int ring = Math.max(Math.abs(dx), Math.abs(dz));
            if (ring == 2 && y < 23 || ring == 3 && y == 22) h.set(42 + 17 * k + dx, y, dz, true);
        }
        HullGrid g = h.g;
        if (cut) for (int i = 0; i < g.mask.length; i++) if (i % g.nx < 40) {
            g.mask[i] = HullGrid.OPEN;
            g.solid[i] = 0;
        }
        int before = blocks(g);
        double r = Math.toRadians(pitch), ux = -Math.sin(r), uy = Math.cos(r);
        long t = System.nanoTime();
        Crumple c = new Crumple(g, ux, uy, 0, 5);
        // El fondo del mar, con ondulaciones.
        int n = c.first.length;
        float[] gap = new float[n], share = new float[n], force = new float[n], done = new float[n], near = new float[n];
        double lowest = 1e9;
        double[] wx = new double[n], wy = new double[n], wz = new double[n];
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0) continue;
            int i = c.index(k, c.first[k]), y = i / (g.nx * g.nz), rest = i % (g.nx * g.nz), z = rest / g.nx, x = rest % g.nx;
            wx[k] = (x + 0.5) * uy + y * -ux * -1 + y * ux * 0;
            wx[k] = (x + 0.5) * uy - y * ux;
            wy[k] = (x + 0.5) * ux + y * uy;
            wz[k] = z + 0.5;
            lowest = Math.min(lowest, wy[k] - ground(wx[k], wz[k]));
        }
        int start = 0;
        double mass = before * 0.62;
        for (int k = 0; k < n; k++) {
            gap[k] = c.first[k] < 0 ? Float.MAX_VALUE : (float) (wy[k] - ground(wx[k], wz[k]) - lowest);
            if (c.first[k] >= 0 && gap[k] < 0.01) start = k;
            share[k] = 0.5f;
            force[k] = 95;
            double x = k % c.nu;
            int axisX = c.axis == 1 ? k / c.nu : k % c.nu;
            near[k] = cut ? (float) Math.max(0, 1 - Math.abs(axisX - 40) / 15.0) : 0;
        }
        double p = c.penetration(gap, force, mass * speed * speed, 0.8 + 1.1 * speed);
        p = Math.max(p, 0.45 * speed);
        c.press(gap, share, p, done, start, 0.3);
        c.slump(near, Math.max(0, speed - 1), 1, done);
        c.run(start);
        StringBuilder line = new StringBuilder("arriba:");
        for (int x = 40; x < c.nv; x += 2) line.append(' ').append(c.top[c.nu / 2 + x * c.nu]).append('/').append(c.bottom[c.nu / 2 + x * c.nu]);
        System.out.println(line);
        System.out.printf("se clava %.2f, columnas %d, masa %.0f, %d ms%n", p, c.groups(), mass, (System.nanoTime() - t) / 1_000_000);
        // Aplica los traslados.
        int moved = 0, lost = 0;
        for (int k = 0; k < c.groups(); k++) for (int q = c.from(k); q < c.until(k); q += 2) {
            int from = c.moved(q), to = c.moved(q + 1);
            if (to < 0) {
                g.solid[from] = 0;
                lost++;
                continue;
            }
            CoreCheck.check2(g.solid[to] == 0 && g.solid[from] != 0, "traslado a un sitio ocupado");
            g.solid[to] = g.solid[from];
            g.solid[from] = 0;
            moved++;
        }
        CoreCheck.check(before == blocks(g) + lost, "no se pierde ningun bloque: " + before + ", movidos " + moved + ", trozos sueltos " + islands(g));
        java.util.List<Loose.Drop> loose = Loose.find(g, c.axis, c.sense);
        int down = -c.sense * (c.axis == 0 ? 1 : c.axis == 1 ? g.nx * g.nz : g.nx);
        for (Loose.Drop d : loose) {
            System.out.println("trozo suelto de " + d.cells().length + " baja " + d.steps());
            byte[] kept = new byte[d.cells().length];
            for (int q = 0; q < kept.length; q++) {
                kept[q] = g.solid[d.cells()[q]];
                g.solid[d.cells()[q]] = 0;
            }
            if (d.steps() >= 0) for (int q = 0; q < kept.length; q++) g.solid[d.cells()[q] + down * d.steps()] = kept[q];
        }
        CoreCheck.check(islands(g) == 0, "nada queda flotando sobre el casco");
        // Surco.
        Map<Long, Integer> dug = new HashMap<>();
        Map<Long, Double> covered = new HashMap<>();
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0) continue;
            long key = Furrow.key((int) Math.floor(wx[k]), (int) Math.floor(wz[k]));
            if (gap[k] < p + 2) covered.merge(key, wy[k] - lowest - p + c.bottom[k] * uy, Math::min);
            int d = (int) Math.floor(Math.max(0, p - gap[k]) * (1.25 - share[k]) + 0.6);
            if (d > 0) dug.merge(key, d, Math::max);
        }
        int out = 0, up = 0;
        for (int d : dug.values()) out += d;
        long clock = System.nanoTime();
        Map<Long, Integer> rim = Furrow.bank(covered.keySet().stream().mapToLong(k -> k).toArray(), (x, z) -> ground(x + 0.5, z + 0.5) - dug.getOrDefault(Furrow.key(x, z), 0), (int) (out * 1.25), 3, 3);
        System.out.println("monton en " + (System.nanoTime() - clock) / 1_000_000 + " ms");
        for (int d : rim.values()) up += d;
        System.out.println("excavado " + out + ", amontonado " + up);
        draw(g, a[3], ux, uy, -lowest - p, dug, rim);
    }

    static int islands(HullGrid g) {
        int[] seen = new int[g.solid.length];
        int n = 0, layer = g.nx * g.nz, small = 0;
        int[] stack = new int[g.solid.length];
        StringBuilder sizes = new StringBuilder();
        for (int i = 0; i < seen.length; i++) {
            if (g.solid[i] == 0 || seen[i] != 0) continue;
            n++;
            int top = 0, size = 0;
            stack[top++] = i;
            seen[i] = n;
            while (top > 0) {
                int k = stack[--top];
                size++;
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    int s = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (s == 0 || s == 3) continue;
                    int m = k + dx + dz * g.nx + dy * layer;
                    if (m < 0 || m >= seen.length || g.solid[m] == 0 || seen[m] != 0) continue;
                    seen[m] = n;
                    stack[top++] = m;
                }
            }
            sizes.append(size).append(' ');
        }
        System.out.println("tamanos: " + (sizes.length() > 200 ? sizes.substring(0, 200) : sizes));
        return n - 1;
    }

    static double ground(double x, double z) {
        return Math.round(0.8 * Math.sin(x * 0.07) + 0.7 * Math.cos(z * 0.11 + x * 0.03));
    }

    /** Arriba, de costado desde fuera; en medio, cortado por la mitad; abajo, el terreno visto desde arriba. */
    static void draw(HullGrid g, String file, double ux, double uy, double lift, Map<Long, Integer> dug, Map<Long, Integer> rim) throws Exception {
        int s = 8, w = 150 * s, h = 34 * s, plan = 44 * s;
        BufferedImage img = new BufferedImage(w, h * 2 + plan, BufferedImage.TYPE_INT_RGB);
        int mid = g.nz / 2;
        for (int view = 0; view < 2; view++) for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) {
            double wx = (px + 0.5) / s - 15, wy = 26 - (py + 0.5) / s;
            int rgb = 0x2A4E78;
            int zs = view == 0 ? 0 : mid;
            search:
            for (int z = zs; z < (view == 0 ? g.nz : mid + 1); z++) {
                // Terreno en ese corte.
                double top = ground(Math.floor(wx) + 0.5, z + 0.5);
                long key = Furrow.key((int) Math.floor(wx), z);
                top += rim.getOrDefault(key, 0) - dug.getOrDefault(key, 0);
                double y = wy - lift, lx = wx * uy + y * ux, ly = -wx * ux + y * uy;
                int ix = (int) Math.floor(lx), iy = (int) Math.floor(ly);
                boolean in = ix >= 0 && iy >= 0 && ix < g.nx && iy < g.ny;
                if (in && g.solid[g.index(ix, iy, z)] != 0) {
                    double shade = view == 0 ? 1 - 0.035 * z : 1;
                    boolean edge = lx - ix < 0.12 || ly - iy < 0.12;
                    int c = (iy < 5 ? 0x8A3B32 : iy < 14 ? 0x3E3A3A : 0xC9B98F);
                    rgb = mul(c, shade * (edge ? 0.8 : 1));
                    break search;
                }
                if (wy < top) {
                    boolean up = rim.getOrDefault(key, 0) > 0 && wy > top - rim.get(key);
                    rgb = mul(up ? 0xE6CF92 : 0xCDB57A, view == 0 ? 1 - 0.02 * z : 1);
                    break search;
                }
            }
            img.setRGB(px, py + view * h, rgb);
        }
        for (int py = 0; py < plan; py++) for (int px = 0; px < w; px++) {
            int x = (int) Math.floor((double) px / s - 15), z = (int) Math.floor((double) py / s - 11);
            long key = Furrow.key(x, z);
            int v = rim.getOrDefault(key, 0) - dug.getOrDefault(key, 0);
            double shade = 0.62 + 0.13 * v;
            img.setRGB(px, py + 2 * h, mul(v < 0 ? 0x9A8455 : 0xE6CF92, Math.max(0.15, Math.min(1.1, shade))));
        }
        javax.imageio.ImageIO.write(img, "png", new java.io.File(file));
    }

    static int mul(int c, double k) {
        int r = (int) Math.min(255, (c >> 16 & 255) * k), g = (int) Math.min(255, (c >> 8 & 255) * k), b = (int) Math.min(255, (c & 255) * k);
        return new Color(Math.max(0, r), Math.max(0, g), Math.max(0, b)).getRGB();
    }
}
