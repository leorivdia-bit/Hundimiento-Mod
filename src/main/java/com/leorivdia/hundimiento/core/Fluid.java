package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El agua de una sala como un fluido que corre: entra por un sitio, baja por el suelo hacia donde se inclina el barco, choca con la pared, se amontona y
 * vuelve. La sala se parte en columnas de un bloque a lo largo del eje del barco mas vertical, y el agua pasa de una a otra segun la diferencia de
 * altura y la velocidad que lleva (ecuaciones de aguas someras). En reposo queda plana y horizontal.
 */
public final class Fluid {
    private static final double GRAVITY = 9.81, FRICTION = 0.03, SQUEEZE = 12;
    /** Con mas columnas que esto, la sala se dibuja como un plano: seria demasiado calculo. */
    public static final int MOST = 24_000;

    public final int room, axis, sense, count;
    /** Rectangulo de columnas: esquina y tamano en los dos ejes que no son el vertical. */
    public final int u0, v0, nu, nv;
    /** De cada tramo de columna: donde esta, a que altura tiene el suelo y cuanto cabe. Las alturas van a lo largo del eje, creciendo hacia arriba. */
    public final int[] u, v;
    public final float[] floor, cap;
    /** Bloques de agua en cada tramo, ahora y en el paso anterior. */
    public final float[] depth, before;
    /** Primer tramo de cada columna, y el siguiente por encima; -1 si no hay mas. */
    final int[] first, next;

    /** Caras entre tramos vecinos: del a al b avanzando una columna a lo largo de u o de v. */
    private final int faces;
    private final int[] fa, fb;
    private final boolean[] alongV;
    private final float[] sill, lintel, speed, flux;
    private final float[] out;
    /** Velocidad media en cada tramo, en bloques por segundo. */
    public final float[] su, sv;
    /** Cara que sale de cada tramo hacia +u y hacia +v, y la que le llega desde -u y -v; -1 si hay pared. */
    final int[] east, south, west, north;

    /** Altura de un punto: gu por u, mas gv por v, mas gs por la altura a lo largo del eje. */
    private double gu, gv, gs;
    private double fastest;

    private Fluid(int room, int axis, int sense, int u0, int v0, int nu, int nv, int count, int[] u, int[] v, float[] floor, float[] cap, int[] first, int[] next,
                  int faces, int[] fa, int[] fb, boolean[] alongV, float[] sill, float[] lintel) {
        this.room = room;
        this.axis = axis;
        this.sense = sense;
        this.u0 = u0;
        this.v0 = v0;
        this.nu = nu;
        this.nv = nv;
        this.count = count;
        this.u = u;
        this.v = v;
        this.floor = floor;
        this.cap = cap;
        this.first = first;
        this.next = next;
        this.faces = faces;
        this.fa = fa;
        this.fb = fb;
        this.alongV = alongV;
        this.sill = sill;
        this.lintel = lintel;
        depth = new float[count];
        before = new float[count];
        out = new float[count];
        su = new float[count];
        sv = new float[count];
        speed = new float[faces];
        flux = new float[faces];
        east = new int[count];
        south = new int[count];
        west = new int[count];
        north = new int[count];
        Arrays.fill(east, -1);
        Arrays.fill(south, -1);
        Arrays.fill(west, -1);
        Arrays.fill(north, -1);
        for (int e = 0; e < faces; e++) {
            // Si dos tramos se tocan por varios sitios manda el mas bajo.
            if (alongV[e]) {
                if (south[fa[e]] < 0) south[fa[e]] = e;
                if (north[fb[e]] < 0) north[fb[e]] = e;
            } else {
                if (east[fa[e]] < 0) east[fa[e]] = e;
                if (west[fb[e]] < 0) west[fb[e]] = e;
            }
        }
    }

    /** Eje del barco mas vertical. current es el que ya se usa, para no cambiar de uno a otro sin parar; -1 si ninguno. */
    public static int upright(double ux, double uy, double uz, int current) {
        double ax = Math.abs(ux), ay = Math.abs(uy), az = Math.abs(uz);
        double now = current == 0 ? ax : current == 1 ? ay : current == 2 ? az : -1;
        int best = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2;
        return current >= 0 && now > Math.max(ax, Math.max(ay, az)) - 0.15 ? current : best;
    }

    /** Prepara una sala. Devuelve null si es demasiado grande. up es la vertical vista desde el barco. */
    public static Fluid of(HullLayout l, int room, double ux, double uy, double uz, int current) {
        int axis = upright(ux, uy, uz, current), sense = (axis == 0 ? ux : axis == 1 ? uy : uz) >= 0 ? 1 : -1;
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {0, 0, 0};
        int size = HullLayout.BRICK;
        for (int b = l.brickStart[room]; b < l.brickStart[room + 1]; b++) {
            int[] at = {(int) l.bx[b] / size * size, (int) l.by[b] / size * size, (int) l.bz[b] / size * size};
            for (int k = 0; k < 3; k++) {
                low[k] = Math.min(low[k], at[k]);
                high[k] = Math.max(high[k], at[k] + size);
            }
        }
        if (low[0] == Integer.MAX_VALUE) return null;
        high[0] = Math.min(high[0], l.nx);
        high[1] = Math.min(high[1], l.ny);
        high[2] = Math.min(high[2], l.nz);
        int au = axis == 0 ? 2 : 0, av = axis == 1 ? 2 : 1;
        int[] stride = {1, l.nx * l.nz, l.nx};
        int nu = high[au] - low[au], nv = high[av] - low[av], n = high[axis] - low[axis];
        if ((long) nu * nv > 4L * MOST) return null;
        int[] first = new int[nu * nv];
        Arrays.fill(first, -1);
        int[] u = new int[256], v = new int[256], next = new int[256];
        float[] floor = new float[256], cap = new float[256];
        int count = 0;
        for (int b = 0; b < nv; b++) for (int a = 0; a < nu; a++) {
            int base = (low[au] + a) * stride[au] + (low[av] + b) * stride[av], open = -1, tail = -1;
            // De abajo arriba segun la vertical.
            for (int k = 0; k <= n; k++) {
                int c = sense > 0 ? low[axis] + k : high[axis] - 1 - k;
                boolean free = k < n && (l.labels[base + c * stride[axis]] & 0xFFFF) == room;
                if (free) {
                    if (open < 0) open = k;
                } else if (open >= 0) {
                    if (count == MOST) return null;
                    if (count == u.length) {
                        u = Arrays.copyOf(u, count * 2);
                        v = Arrays.copyOf(v, count * 2);
                        next = Arrays.copyOf(next, count * 2);
                        floor = Arrays.copyOf(floor, count * 2);
                        cap = Arrays.copyOf(cap, count * 2);
                    }
                    u[count] = low[au] + a;
                    v[count] = low[av] + b;
                    floor[count] = sense > 0 ? low[axis] + open : open - high[axis];
                    cap[count] = k - open;
                    next[count] = -1;
                    if (tail < 0) first[a + nu * b] = count;
                    else next[tail] = count;
                    tail = count++;
                    open = -1;
                }
            }
        }
        if (count == 0) return null;
        int[] fa = new int[count * 2], fb = new int[count * 2];
        boolean[] along = new boolean[count * 2];
        float[] sill = new float[count * 2], lintel = new float[count * 2];
        int faces = 0;
        for (int i = 0; i < count; i++) for (int way = 0; way < 2; way++) {
            int a = u[i] - low[au] + (way == 0 ? 1 : 0), b = v[i] - low[av] + way;
            if (a >= nu || b >= nv) continue;
            for (int j = first[a + nu * b]; j >= 0; j = next[j]) {
                float s = Math.max(floor[i], floor[j]), t = Math.min(floor[i] + cap[i], floor[j] + cap[j]);
                if (t - s < 0.5f) continue;
                if (faces == fa.length) {
                    fa = Arrays.copyOf(fa, faces * 2);
                    fb = Arrays.copyOf(fb, faces * 2);
                    along = Arrays.copyOf(along, faces * 2);
                    sill = Arrays.copyOf(sill, faces * 2);
                    lintel = Arrays.copyOf(lintel, faces * 2);
                }
                fa[faces] = i;
                fb[faces] = j;
                along[faces] = way == 1;
                sill[faces] = s;
                lintel[faces++] = t;
            }
        }
        Fluid f = new Fluid(room, axis, sense, low[au], low[av], nu, nv, count, Arrays.copyOf(u, count), Arrays.copyOf(v, count), Arrays.copyOf(floor, count), Arrays.copyOf(cap, count),
                first, Arrays.copyOf(next, count), faces, Arrays.copyOf(fa, faces), Arrays.copyOf(fb, faces), Arrays.copyOf(along, faces), Arrays.copyOf(sill, faces), Arrays.copyOf(lintel, faces));
        f.tilt(ux, uy, uz);
        return f;
    }

    /** Cambia la vertical, vista desde el barco. Devuelve false si se ha inclinado tanto que hay que volver a repartir las columnas. */
    public boolean tilt(double ux, double uy, double uz) {
        gu = axis == 0 ? uz : ux;
        gv = axis == 1 ? uz : uy;
        gs = sense * (axis == 0 ? ux : axis == 1 ? uy : uz);
        if (gs < 0.35) {
            gs = Math.max(gs, 0.35);
            return false;
        }
        return upright(ux, uy, uz, axis) == axis;
    }

    /** Altura en el mundo, contada desde el origen de la rejilla, de un punto dado en columnas y altura a lo largo del eje. */
    public double height(double cu, double cv, double s) {
        return gu * cu + gv * cv + gs * s;
    }

    /** Al reves: a que altura del eje queda en esa columna un plano horizontal. */
    public double along(double cu, double cv, double height) {
        return (height - gu * cu - gv * cv) / gs;
    }

    public double volume() {
        double sum = 0;
        for (float d : depth) sum += d;
        return sum;
    }

    /** Coloca el agua en reposo hasta una altura del mundo. */
    public void rest(double level) {
        for (int i = 0; i < count; i++) depth[i] = before[i] = (float) Math.max(0, Math.min(cap[i], along(u[i] + 0.5, v[i] + 0.5, level) - floor[i]));
        Arrays.fill(speed, 0);
    }

    /** Un charco pequeno en el rincon mas bajo. */
    public void puddle(double amount) {
        Arrays.fill(depth, 0);
        Arrays.fill(speed, 0);
        double lowest = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) lowest = Math.min(lowest, height(u[i] + 0.5, v[i] + 0.5, floor[i]));
        // Se sube el nivel hasta que cabe.
        double low = lowest, high = lowest + 24;
        for (int turn = 0; turn < 30; turn++) {
            double level = (low + high) / 2, sum = 0;
            for (int i = 0; i < count; i++) sum += Math.max(0, Math.min(cap[i], along(u[i] + 0.5, v[i] + 0.5, level) - floor[i]));
            if (sum > amount) high = level;
            else low = level;
        }
        rest(high);
        balance(amount);
        keep();
    }

    /** Recoge el agua de otra sala de antes, cuya rejilla estaba desplazada esos bloques, si se parte igual en columnas. */
    public void inherit(Fluid old, int dx, int dy, int dz) {
        if (old.axis != axis || old.sense != sense) return;
        int du = axis == 0 ? dz : dx, dv = axis == 1 ? dz : dy, ds = sense * (axis == 0 ? dx : axis == 1 ? dy : dz);
        for (int i = 0; i < old.count; i++) {
            if (old.depth[i] < 1e-3f) continue;
            int a = old.u[i] + du - u0, b = old.v[i] + dv - v0;
            if (a < 0 || b < 0 || a >= nu || b >= nv) continue;
            float s = old.floor[i] + ds;
            for (int j = first[a + nu * b]; j >= 0; j = next[j]) if (s > floor[j] - 0.6f && s < floor[j] + cap[j]) {
                depth[j] = Math.min(cap[j], depth[j] + old.depth[i]);
                int e = old.east[i], w = old.south[i];
                if (e >= 0 && east[j] >= 0) speed[east[j]] = old.speed[e];
                if (w >= 0 && south[j] >= 0) speed[south[j]] = old.speed[w];
                break;
            }
        }
        keep();
    }

    /** Tramo que contiene un punto de la rejilla, o -1. Un poco por debajo del suelo tambien vale. */
    public int at(double x, double y, double z) {
        double cu = axis == 0 ? z : x, cv = axis == 1 ? z : y, s = sense * (axis == 0 ? x : axis == 1 ? y : z);
        int a = (int) Math.floor(cu) - u0, b = (int) Math.floor(cv) - v0;
        if (a < 0 || b < 0 || a >= nu || b >= nv) return -1;
        for (int i = first[a + nu * b]; i >= 0; i = next[i]) if (s > floor[i] - 0.6 && s < floor[i] + cap[i] + 0.4) return i;
        return -1;
    }

    /** Altura del agua en el mundo en un tramo, contada desde el origen de la rejilla. */
    public double surface(int i) {
        return height(u[i] + 0.5, v[i] + 0.5, floor[i] + Math.min(depth[i], cap[i]));
    }

    /** Echa agua en un tramo con la velocidad que trae, en bloques por segundo a lo largo de los ejes de las columnas. */
    public void pour(int i, double amount, double pushU, double pushV) {
        if (amount <= 0) return;
        depth[i] += (float) amount;
        double share = Math.min(1, amount / Math.max(1e-3, depth[i]));
        shove(east[i], pushU, share);
        shove(west[i], pushU, share);
        shove(south[i], pushV, share);
        shove(north[i], pushV, share);
    }

    private void shove(int face, double push, double share) {
        if (face >= 0) speed[face] += (float) ((push - speed[face]) * share);
    }

    /** Saca hasta esa cantidad de un tramo. Devuelve la que ha salido. */
    public double draw(int i, double amount) {
        double taken = Math.min(depth[i], amount);
        depth[i] -= (float) taken;
        return taken;
    }

    /** Iguala el total con el que lleva la cuenta el servidor, repartiendo lo que falta o sobra en proporcion a lo que hay. */
    public void balance(double wanted) {
        double sum = volume();
        if (sum < 1e-3) return;
        float k = (float) Math.max(0, wanted / sum);
        for (int i = 0; i < count; i++) depth[i] *= k;
    }

    /** Guarda como estaba, para dibujar los pasos intermedios. */
    public void keep() {
        System.arraycopy(depth, 0, before, 0, count);
    }

    /** Velocidad mayor del ultimo paso. */
    public double fastest() {
        return fastest;
    }

    private double top(int i) {
        double d = depth[i], c = cap[i];
        // Una columna llena empuja a las de al lado con fuerza en lugar de crecer.
        return floor[i] + (d <= c ? d : c + SQUEEZE * (d - c));
    }

    /** Avanza dt segundos. */
    public void step(double dt) {
        Arrays.fill(out, 0);
        double tanU = gu / gs, tanV = gv / gs, limit = 0.45 / dt;
        fastest = 0;
        for (int e = 0; e < faces; e++) {
            int i = fa[e], j = fb[e];
            if (depth[i] < 1e-4f && depth[j] < 1e-4f) {
                speed[e] = flux[e] = 0;
                continue;
            }
            double tan = alongV[e] ? tanV : tanU, along = alongV[e] ? gv : gu;
            double si = top(i), sj = top(j), sl = sill[e], li = lintel[e];
            // Altura del agua en la propia cara: dentro de cada columna la superficie tambien es horizontal.
            double hi = Math.min(si - 0.5 * tan, li + 0.5) - sl, hj = Math.min(sj + 0.5 * tan, li + 0.5) - sl;
            if (hi <= 0 && hj <= 0) {
                speed[e] = flux[e] = 0;
                continue;
            }
            double drop = gs * (si - sj) - along;
            // Por un escalon solo empuja lo que asoma por encima de el.
            if (drop > 0) drop = Math.min(drop, gs * Math.max(0, hi) + Math.max(0, -along));
            else drop = Math.max(drop, -gs * Math.max(0, hj) - Math.max(0, along));
            double w = speed[e] + GRAVITY * drop * dt;
            int from = w > 0 ? i : j;
            double h = Math.min(w > 0 ? hi : hj, li - sl);
            h = Math.min(h, depth[from] * 1.3 + 0.01);
            if (h <= 0.001) {
                speed[e] = flux[e] = 0;
                continue;
            }
            w /= 1 + dt * (FRICTION * Math.abs(w) / Math.max(h, 0.04) + 0.12);
            w = Math.max(-limit, Math.min(limit, w));
            speed[e] = (float) w;
            double q = w * h * dt;
            flux[e] = (float) q;
            out[from] += (float) Math.abs(q);
            fastest = Math.max(fastest, Math.abs(w));
        }
        for (int i = 0; i < count; i++) out[i] = out[i] > depth[i] ? depth[i] / out[i] : 1;
        for (int e = 0; e < faces; e++) {
            if (flux[e] == 0) continue;
            int from = flux[e] > 0 ? fa[e] : fb[e], to = flux[e] > 0 ? fb[e] : fa[e];
            float q = Math.abs(flux[e]) * out[from];
            depth[from] -= q;
            depth[to] += q;
        }
        for (int i = 0; i < count; i++) if (depth[i] < 0) depth[i] = 0;
    }

    /** Velocidad del agua en cada columna, para dibujarla y para lo que arrastra. */
    public void currents() {
        for (int i = 0; i < count; i++) {
            su[i] = depth[i] < 0.01f ? 0 : 0.5f * ((east[i] < 0 ? 0 : speed[east[i]]) + (west[i] < 0 ? 0 : speed[west[i]]));
            sv[i] = depth[i] < 0.01f ? 0 : 0.5f * ((south[i] < 0 ? 0 : speed[south[i]]) + (north[i] < 0 ? 0 : speed[north[i]]));
        }
    }

    /** El vecino de un tramo: 0 hacia +u, 1 hacia +v, 2 hacia -u y 3 hacia -v. */
    public int neighbor(int i, int way) {
        int e = way == 0 ? east[i] : way == 1 ? south[i] : way == 2 ? west[i] : north[i];
        return e < 0 ? -1 : way < 2 ? fb[e] : fa[e];
    }
}
