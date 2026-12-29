package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El agua de todas las salas cercanas como un solo fluido que corre: entra por un sitio, baja por el suelo hacia donde se inclina el barco, cruza puertas,
 * cae por escaleras y rejillas, choca con la pared, se amontona y vuelve. El espacio se parte en columnas de un bloque a lo largo del eje del barco mas
 * vertical, y el agua pasa de una a otra segun la diferencia de altura y la velocidad que lleva (ecuaciones de aguas someras).
 *
 * El paso de tiempo es semiimplicito, como en los programas de inundaciones y alcantarillado (Casulli y Stelling, 2013): la altura nueva se busca a la vez
 * en todas las columnas. Asi no tiembla ni se dispara, vale igual para suelo seco, agua libre y tramos llenos a presion, y no se pierde ni una gota.
 */
public final class Fluid {
    private static final double GRAVITY = 9.81, FRICTION = 0.03, DRAG = 0.22;
    /** Cuanto mas dura es de llenar una columna que ya no tiene sitio: un metro de presion son cinco centesimas de bloque. */
    private static final double SQUEEZE = 20;
    /** Con mas columnas que esto seria demasiado calculo. */
    public static final int MOST = 24_000;
    private static final int SWEEPS = 7;

    public final int axis, sense, count;
    /** Rectangulo de columnas: esquina y tamano en los dos ejes que no son el vertical. */
    public final int u0, v0, nu, nv;
    /** De cada tramo de columna: donde esta, de que sala es, a que altura tiene el suelo y cuanto cabe. Las alturas van a lo largo del eje, creciendo hacia arriba. */
    public final int[] u, v, room;
    public final float[] floor, cap;
    /** Bloques de agua en cada tramo, ahora y en el paso anterior. */
    public final float[] depth, before;
    /** Primer tramo de cada columna, y el siguiente por encima; -1 si no hay mas. */
    final int[] first, next;

    /** Caras entre tramos vecinos: del a al b avanzando una columna a lo largo de u o de v, y que parte de su ancho esta abierta. */
    private final int faces;
    private final int[] fa, fb;
    private final boolean[] alongV;
    private final float[] sill, lintel, wide, speed;
    /** De cada cara en este paso: altura de agua que pasa, freno, y si cae libre por el escalon hacia a (1) o hacia b (2). */
    private final float[] high, slow, pull;
    private final byte[] free;
    /** Agujeros en el suelo: tramo de arriba, tramo de abajo y area. */
    private final int holes;
    private final int[] ha, hb;
    private final float[] hole;
    private final double[] level, change, stiff, diagonal, push;
    private final float[] out;
    /** Los tramos ordenados por sala, y donde empieza cada una. */
    private final int[] sorted, start;
    /** Velocidad media en cada tramo, en bloques por segundo. */
    public final float[] su, sv;
    /** Cara que sale de cada tramo hacia +u y hacia +v, y la que le llega desde -u y -v; -1 si hay pared. */
    final int[] east, south, west, north;

    /** Altura de un punto: gu por u, mas gv por v, mas gs por la altura a lo largo del eje. */
    private double gu, gv, gs;
    private double fastest;

    private Fluid(int axis, int sense, int u0, int v0, int nu, int nv, int count, int[] u, int[] v, int[] room, float[] floor, float[] cap, int[] first, int[] next, Links side, Links down) {
        this.axis = axis;
        this.sense = sense;
        this.u0 = u0;
        this.v0 = v0;
        this.nu = nu;
        this.nv = nv;
        this.count = count;
        this.u = u;
        this.v = v;
        this.room = room;
        this.floor = floor;
        this.cap = cap;
        this.first = first;
        this.next = next;
        faces = side.n;
        fa = Arrays.copyOf(side.a, faces);
        fb = Arrays.copyOf(side.b, faces);
        alongV = new boolean[faces];
        for (int e = 0; e < faces; e++) alongV[e] = side.way[e] == 1;
        sill = Arrays.copyOf(side.low, faces);
        lintel = Arrays.copyOf(side.high, faces);
        wide = Arrays.copyOf(side.wide, faces);
        holes = down.n;
        ha = Arrays.copyOf(down.a, holes);
        hb = Arrays.copyOf(down.b, holes);
        hole = Arrays.copyOf(down.wide, holes);
        depth = new float[count];
        before = new float[count];
        out = new float[count];
        su = new float[count];
        sv = new float[count];
        level = new double[count];
        change = new double[count];
        stiff = new double[count];
        diagonal = new double[count];
        push = new double[count];
        speed = new float[faces];
        high = new float[faces];
        slow = new float[faces];
        pull = new float[faces];
        free = new byte[faces];
        int most = 0;
        for (int r : room) most = Math.max(most, r);
        start = new int[most + 2];
        for (int r : room) start[r + 1]++;
        for (int r = 0; r <= most; r++) start[r + 1] += start[r];
        int[] at = start.clone();
        sorted = new int[count];
        for (int i = 0; i < count; i++) sorted[at[room[i]]++] = i;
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

    /** Lista de uniones entre tramos mientras se construye. */
    private static final class Links {
        int n;
        int[] a = new int[1024], b = new int[1024];
        byte[] way = new byte[1024];
        float[] low = new float[1024], high = new float[1024], wide = new float[1024];

        void add(int i, int j, int along, float s, float t, float open) {
            if (n == a.length) {
                a = Arrays.copyOf(a, n * 2);
                b = Arrays.copyOf(b, n * 2);
                way = Arrays.copyOf(way, n * 2);
                low = Arrays.copyOf(low, n * 2);
                high = Arrays.copyOf(high, n * 2);
                wide = Arrays.copyOf(wide, n * 2);
            }
            a[n] = i;
            b[n] = j;
            way[n] = (byte) along;
            low[n] = s;
            high[n] = t;
            wide[n++] = open;
        }
    }

    /** Eje del barco mas vertical. current es el que ya se usa, para no cambiar de uno a otro sin parar; -1 si ninguno. */
    public static int upright(double ux, double uy, double uz, int current) {
        double ax = Math.abs(ux), ay = Math.abs(uy), az = Math.abs(uz);
        double now = current == 0 ? ax : current == 1 ? ay : current == 2 ? az : -1;
        int best = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2;
        return current >= 0 && now > Math.max(ax, Math.max(ay, az)) - 0.15 ? current : best;
    }

    /** Prepara una sala sola. */
    public static Fluid of(HullLayout l, int room, double ux, double uy, double uz, int current) {
        return of(l, new int[]{room}, ux, uy, uz, current);
    }

    /** Prepara unas cuantas salas, unidas por los huecos que hay entre ellas. Devuelve null si son demasiado grandes. up es la vertical vista desde el barco. */
    public static Fluid of(HullLayout l, int[] rooms, double ux, double uy, double uz, int current) {
        int axis = upright(ux, uy, uz, current), sense = (axis == 0 ? ux : axis == 1 ? uy : uz) >= 0 ? 1 : -1;
        boolean[] in = new boolean[l.roomCount + 1];
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, top = {0, 0, 0};
        int size = HullLayout.BRICK;
        for (int room : rooms) {
            in[room] = true;
            for (int b = l.brickStart[room]; b < l.brickStart[room + 1]; b++) {
                int[] at = {(int) l.bx[b] / size * size, (int) l.by[b] / size * size, (int) l.bz[b] / size * size};
                for (int k = 0; k < 3; k++) {
                    low[k] = Math.min(low[k], at[k]);
                    top[k] = Math.max(top[k], at[k] + size);
                }
            }
        }
        if (low[0] == Integer.MAX_VALUE) return null;
        top[0] = Math.min(top[0], l.nx);
        top[1] = Math.min(top[1], l.ny);
        top[2] = Math.min(top[2], l.nz);
        int au = axis == 0 ? 2 : 0, av = axis == 1 ? 2 : 1;
        int[] stride = {1, l.nx * l.nz, l.nx};
        int nu = top[au] - low[au], nv = top[av] - low[av], n = top[axis] - low[axis];
        if ((long) nu * nv > 8L * MOST) return null;
        int[] first = new int[nu * nv];
        Arrays.fill(first, -1);
        int[] u = new int[1024], v = new int[1024], room = new int[1024], next = new int[1024];
        float[] floor = new float[1024], cap = new float[1024];
        int count = 0;
        for (int b = 0; b < nv; b++) for (int a = 0; a < nu; a++) {
            int base = (low[au] + a) * stride[au] + (low[av] + b) * stride[av], open = -1, tail = -1, mine = 0;
            // De abajo arriba segun la vertical.
            for (int k = 0; k <= n; k++) {
                int c = sense > 0 ? low[axis] + k : top[axis] - 1 - k, label = k < n ? l.labels[base + c * stride[axis]] & 0xFFFF : 0;
                if (label != 0 && !in[label]) label = 0;
                if (label == mine) continue;
                if (mine != 0) {
                    if (count == MOST) return null;
                    if (count == u.length) {
                        u = Arrays.copyOf(u, count * 2);
                        v = Arrays.copyOf(v, count * 2);
                        room = Arrays.copyOf(room, count * 2);
                        next = Arrays.copyOf(next, count * 2);
                        floor = Arrays.copyOf(floor, count * 2);
                        cap = Arrays.copyOf(cap, count * 2);
                    }
                    u[count] = low[au] + a;
                    v[count] = low[av] + b;
                    room[count] = mine;
                    floor[count] = sense > 0 ? low[axis] + open : open - top[axis];
                    cap[count] = k - open;
                    next[count] = -1;
                    if (tail < 0) first[a + nu * b] = count;
                    else next[tail] = count;
                    tail = count++;
                }
                mine = label;
                open = k;
            }
        }
        if (count == 0) return null;
        Links side = new Links(), down = new Links();
        for (int i = 0; i < count; i++) for (int way = 0; way < 2; way++) {
            int a = u[i] - low[au] + (way == 0 ? 1 : 0), b = v[i] - low[av] + way;
            if (a >= nu || b >= nv) continue;
            for (int j = first[a + nu * b]; j >= 0; j = next[j]) {
                if (room[j] != room[i]) continue;
                float s = Math.max(floor[i], floor[j]), t = Math.min(floor[i] + cap[i], floor[j] + cap[j]);
                if (t - s >= 0.5f) side.add(i, j, way, s, t, 1);
            }
        }
        // De una sala a otra solo se pasa por donde hay un hueco.
        for (int o = 0; o < l.openingCount; o++) {
            if (l.crack[o] || l.oa[o] == 0 || l.ob[o] == 0 || !in[l.oa[o]] || !in[l.ob[o]]) continue;
            float[] p = {l.px[o], l.py[o], l.pz[o]}, e = {l.ex[o], l.ey[o], l.ez[o]};
            if (l.axis[o] == axis) {
                // Un agujero en el suelo. El tramo de arriba empieza justo donde acaba el de abajo.
                for (int b = (int) Math.floor(p[av] - e[av] + 0.01f); b < p[av] + e[av] - 0.01f; b++) for (int a = (int) Math.floor(p[au] - e[au] + 0.01f); a < p[au] + e[au] - 0.01f; a++) {
                    if (a < low[au] || b < low[av] || a >= top[au] || b >= top[av]) continue;
                    int under = -1, over = -1;
                    double close = 2.6;
                    for (int i = first[a - low[au] + nu * (b - low[av])]; i >= 0 && next[i] >= 0; i = next[i]) {
                        int j = next[i];
                        double far = Math.abs(floor[j] - sense * p[axis]);
                        if (floor[j] - floor[i] - cap[i] > 0.1f || far > close || !joins(l, o, room[i], room[j])) continue;
                        close = far;
                        under = i;
                        over = j;
                    }
                    if (under >= 0) down.add(over, under, 2, 0, 0, Math.min(1, 2 * e[au]) * Math.min(1, 2 * e[av]));
                }
                continue;
            }
            int way = l.axis[o] == au ? 0 : 1, across = way == 0 ? av : au, plane = Math.round(p[l.axis[o]]);
            float s0 = sense * p[axis] - e[axis], t0 = sense * p[axis] + e[axis];
            for (int q = (int) Math.floor(p[across] - e[across] + 0.01f); q < p[across] + e[across] - 0.01f; q++) {
                float open = Math.min(1, 2 * e[across]);
                boolean found = false;
                // El hueco de una puerta tiene un bloque de fondo, y es de una de las dos salas: el limite puede estar a un lado o al otro.
                for (int turn = 0; turn < 5 && !found; turn++) {
                    int at = plane + (turn % 2 == 0 ? turn / 2 : -(turn + 1) / 2), a = way == 0 ? at - 1 : q, b = way == 0 ? q : at - 1, a1 = way == 0 ? at : q, b1 = way == 0 ? q : at;
                    if (a < low[au] || b < low[av] || a1 >= top[au] || b1 >= top[av] || a1 < low[au] || b1 < low[av] || a >= top[au] || b >= top[av]) continue;
                    for (int i = first[a - low[au] + nu * (b - low[av])]; i >= 0; i = next[i]) for (int j = first[a1 - low[au] + nu * (b1 - low[av])]; j >= 0; j = next[j]) {
                        if (!joins(l, o, room[i], room[j])) continue;
                        float s = Math.max(s0, Math.max(floor[i], floor[j])), t = Math.min(t0, Math.min(floor[i] + cap[i], floor[j] + cap[j]));
                        if (t - s < 0.2f) continue;
                        side.add(i, j, way, s, t, open);
                        found = true;
                    }
                }
            }
        }
        Fluid f = new Fluid(axis, sense, low[au], low[av], nu, nv, count, Arrays.copyOf(u, count), Arrays.copyOf(v, count), Arrays.copyOf(room, count), Arrays.copyOf(floor, count),
                Arrays.copyOf(cap, count), first, Arrays.copyOf(next, count), side, down);
        f.tilt(ux, uy, uz);
        return f;
    }

    private static boolean joins(HullLayout l, int o, int a, int b) {
        return a == l.oa[o] && b == l.ob[o] || a == l.ob[o] && b == l.oa[o];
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

    /** Agua que hay en cada sala. */
    public void volumes(double[] sum) {
        Arrays.fill(sum, 0);
        for (int i = 0; i < count; i++) sum[room[i]] += depth[i];
    }

    /** Coloca el agua de una sala en reposo hasta una altura del mundo. */
    public void rest(int which, double level) {
        if (which < 0 || which + 1 >= start.length) return;
        for (int k = start[which]; k < start[which + 1]; k++) {
            int i = sorted[k];
            depth[i] = before[i] = (float) Math.max(0, Math.min(cap[i], along(u[i] + 0.5, v[i] + 0.5, level) - floor[i]));
        }
    }

    /** Todas a la vez. */
    public void rest(double level) {
        for (int r = 0; r + 1 < start.length; r++) rest(r, level);
        Arrays.fill(speed, 0);
    }

    /** Coloca en reposo, plana y en lo mas bajo, esa cantidad de agua en una sala. */
    public void fill(int which, double amount) {
        if (which < 0 || which + 1 >= start.length || start[which] == start[which + 1]) return;
        double low = Double.MAX_VALUE, top = -Double.MAX_VALUE;
        for (int k = start[which]; k < start[which + 1]; k++) {
            int i = sorted[k];
            low = Math.min(low, height(u[i] + 0.5, v[i] + 0.5, floor[i]));
            top = Math.max(top, height(u[i] + 0.5, v[i] + 0.5, floor[i] + cap[i]));
        }
        // Se sube el nivel hasta que cabe.
        for (int turn = 0; turn < 26 && amount > 0; turn++) {
            double level = (low + top) / 2, sum = 0;
            for (int k = start[which]; k < start[which + 1]; k++) {
                int i = sorted[k];
                sum += Math.max(0, Math.min(cap[i], along(u[i] + 0.5, v[i] + 0.5, level) - floor[i]));
            }
            if (sum > amount) top = level;
            else low = level;
        }
        rest(which, amount > 0 ? top : low - 1);
    }

    /** Recoge el agua de antes, cuya rejilla estaba desplazada esos bloques, si se parte igual en columnas. Marca las salas que ya tenian agua corriendo. */
    public void inherit(Fluid old, int dx, int dy, int dz, boolean[] known) {
        if (old.axis != axis || old.sense != sense) return;
        int du = axis == 0 ? dz : dx, dv = axis == 1 ? dz : dy, ds = sense * (axis == 0 ? dx : axis == 1 ? dy : dz);
        for (int i = 0; i < old.count; i++) {
            int a = old.u[i] + du - u0, b = old.v[i] + dv - v0;
            if (a < 0 || b < 0 || a >= nu || b >= nv) continue;
            float s = old.floor[i] + ds;
            for (int j = first[a + nu * b]; j >= 0; j = next[j]) if (s > floor[j] - 0.6f && s < floor[j] + cap[j]) {
                known[room[j]] = true;
                if (old.depth[i] < 1e-4f) break;
                depth[j] = Math.min(cap[j] + 0.2f, depth[j] + old.depth[i]);
                int e = old.east[i], w = old.south[i];
                if (e >= 0 && east[j] >= 0) speed[east[j]] = old.speed[e];
                if (w >= 0 && south[j] >= 0) speed[south[j]] = old.speed[w];
                su[j] = old.su[i];
                sv[j] = old.sv[i];
                break;
            }
        }
        keep();
    }

    /** Tramo que contiene un punto de la rejilla, o -1. Un poco por debajo del suelo tambien vale. */
    public int at(double x, double y, double z) {
        double cu = axis == 0 ? z : x, cv = axis == 1 ? z : y, s = sense * (axis == 0 ? x : axis == 1 ? y : z);
        int a = (int) Math.floor(cu) - u0, b = (int) Math.floor(cv) - v0, near = -1;
        if (a < 0 || b < 0 || a >= nu || b >= nv) return -1;
        for (int i = first[a + nu * b]; i >= 0; i = next[i]) {
            if (s >= floor[i] && s < floor[i] + cap[i]) return i;
            if (near < 0 && s > floor[i] - 0.6 && s < floor[i] + cap[i] + 0.4) near = i;
        }
        return near;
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

    /** Algo que se mueve dentro del agua la arrastra consigo, y si cae de golpe la aparta hacia los lados. */
    public void stir(int i, double withU, double withV, double apart, double share) {
        shove(east[i], withU + apart, share);
        shove(west[i], withU - apart, share);
        shove(south[i], withV + apart, share);
        shove(north[i], withV - apart, share);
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

    /**
     * Sube o baja el agua de cada sala lo que le falta o le sobra, por igual en toda la que ya tiene agua: asi no se levantan olas de la nada, y una pelicula
     * fina no crece sola. most es lo mas que puede cambiar la altura. Lo que no cabe se queda apuntado en missing.
     */
    public void adjust(double[] missing, double most) {
        double[] weight = new double[missing.length];
        for (int i = 0; i < count; i++) if (missing[room[i]] != 0) weight[room[i]] += share(i, missing[room[i]] > 0);
        for (int i = 0; i < count; i++) {
            int r = room[i];
            if (missing[r] == 0 || weight[r] < 1e-6) continue;
            double add = Math.max(-most, Math.min(most, missing[r] / Math.max(1, weight[r]))) * share(i, missing[r] > 0);
            depth[i] = (float) Math.max(0, depth[i] + add);
        }
    }

    private double share(int i, boolean more) {
        return depth[i] < 0.02f ? 0 : more && depth[i] >= cap[i] ? 0.02 : Math.min(1, depth[i] / 0.2);
    }

    /** Guarda como estaba, para dibujar los pasos intermedios. */
    public void keep() {
        System.arraycopy(depth, 0, before, 0, count);
    }

    /** Velocidad mayor del ultimo paso. */
    public double fastest() {
        return fastest;
    }

    /** Avanza dt segundos. */
    public void step(double dt) {
        fall(dt);
        double tanU = gu / gs, tanV = gv / gs;
        fastest = 0;
        // Altura del agua en cada columna; una columna llena empuja a las de al lado con fuerza en lugar de crecer.
        for (int i = 0; i < count; i++) {
            double d = depth[i], c = cap[i];
            level[i] = height(u[i], v[i], floor[i] + (d <= c ? d : c + SQUEEZE * (d - c)));
            stiff[i] = 1 / (gs * (d < c ? 1 : SQUEEZE));
            diagonal[i] = stiff[i];
            push[i] = 0;
            change[i] = 0;
            out[i] = 0;
        }
        for (int e = 0; e < faces; e++) {
            int i = fa[e], j = fb[e];
            high[e] = 0;
            if (depth[i] < 1e-4f && depth[j] < 1e-4f) {
                speed[e] = 0;
                continue;
            }
            double tan = alongV[e] ? tanV : tanU, along = alongV[e] ? gv : gu, sl = sill[e], room = lintel[e] - sl;
            double si = (level[i] - height(u[i], v[i], 0)) / gs, sj = (level[j] - height(u[j], v[j], 0)) / gs;
            // Altura del agua en la propia cara: dentro de cada columna la superficie tambien es horizontal.
            double hi = depth[i] < 1e-4f ? 0 : si - 0.5 * tan - sl, hj = depth[j] < 1e-4f ? 0 : sj + 0.5 * tan - sl;
            if (hi <= 0 && hj <= 0) {
                speed[e] = 0;
                continue;
            }
            double drive = level[i] - level[j];
            byte kind = 0;
            // Por un escalon solo empuja lo que asoma por encima de el, y cae igual de deprisa haya lo que haya debajo.
            if (hj <= 0 && drive > 0) {
                drive = Math.min(drive, gs * hi + Math.max(0, -along));
                kind = 2;
            } else if (hi <= 0 && drive < 0) {
                drive = Math.max(drive, -gs * hj - Math.max(0, along));
                kind = 1;
            }
            boolean forward = drive != 0 ? drive > 0 : speed[e] > 0;
            int from = forward ? i : j;
            double h = Math.min(Math.min(forward ? hi : hj, room), depth[from] * 1.3 + 0.01);
            if (h <= 0.001) {
                speed[e] = 0;
                continue;
            }
            double w = speed[e], brake = 1 / (1 + dt * (FRICTION * Math.abs(w) / Math.max(h, 0.04) + DRAG)), c = GRAVITY * dt * dt * h * wide[e] * brake;
            high[e] = (float) h;
            slow[e] = (float) brake;
            free[e] = kind;
            pull[e] = (float) drive;
            double q = dt * h * wide[e] * brake * (w + GRAVITY * dt * drive);
            push[i] -= q;
            push[j] += q;
            if (kind != 1) diagonal[i] += c;
            if (kind != 2) diagonal[j] += c;
        }
        // Las alturas nuevas, todas a la vez. Converge en pocas vueltas: lo que se mueve en un paso es poco comparado con lo que cabe.
        for (int turn = 0; turn < SWEEPS; turn++) {
            boolean up = (turn & 1) == 0;
            for (int k = 0; k < count; k++) {
                int i = up ? k : count - 1 - k;
                double sum = push[i];
                if (diagonal[i] == stiff[i] && sum == 0) continue;
                int e = east[i];
                if (e >= 0 && high[e] > 0 && free[e] == 0) sum += GRAVITY * dt * dt * high[e] * wide[e] * slow[e] * change[fb[e]];
                e = south[i];
                if (e >= 0 && high[e] > 0 && free[e] == 0) sum += GRAVITY * dt * dt * high[e] * wide[e] * slow[e] * change[fb[e]];
                e = west[i];
                if (e >= 0 && high[e] > 0 && free[e] == 0) sum += GRAVITY * dt * dt * high[e] * wide[e] * slow[e] * change[fa[e]];
                e = north[i];
                if (e >= 0 && high[e] > 0 && free[e] == 0) sum += GRAVITY * dt * dt * high[e] * wide[e] * slow[e] * change[fa[e]];
                change[i] = sum / diagonal[i];
            }
        }
        for (int e = 0; e < faces; e++) {
            if (high[e] <= 0) continue;
            int i = fa[e], j = fb[e];
            double drive = pull[e] + (free[e] == 1 ? 0 : change[i]) - (free[e] == 2 ? 0 : change[j]), h = high[e];
            double w = slow[e] * (speed[e] + GRAVITY * dt * drive), limit = 1 + 2.2 * Math.sqrt(GRAVITY * h);
            w = Math.max(-limit, Math.min(limit, w));
            speed[e] = (float) w;
            pull[e] = (float) (w * h * wide[e] * dt);
            out[w > 0 ? i : j] += (float) Math.abs(pull[e]);
            fastest = Math.max(fastest, Math.abs(w));
        }
        for (int i = 0; i < count; i++) out[i] = out[i] > depth[i] ? depth[i] / out[i] : 1;
        for (int e = 0; e < faces; e++) {
            if (high[e] <= 0 || pull[e] == 0) continue;
            int from = pull[e] > 0 ? fa[e] : fb[e], to = pull[e] > 0 ? fb[e] : fa[e];
            float q = Math.abs(pull[e]) * out[from];
            depth[from] -= q;
            depth[to] += q;
        }
        for (int i = 0; i < count; i++) if (depth[i] < 0) depth[i] = 0;
    }

    /** Por los agujeros del suelo el agua cae a la sala de abajo, o sube desde ella cuando ya esta llena. */
    private void fall(double dt) {
        for (int k = 0; k < holes; k++) {
            int a = ha[k], b = hb[k];
            float room = cap[b] - depth[b];
            if (room > 0) {
                if (depth[a] < 1e-4f) continue;
                double q = Math.min(hole[k] * 0.6 * Math.sqrt(2 * GRAVITY * (depth[a] + 0.02)) * dt, Math.min(0.7 * depth[a], room + 0.01));
                depth[a] -= (float) q;
                depth[b] += (float) q;
                continue;
            }
            // Llena por abajo: manda la presion. Se reparte la diferencia sin pasarse.
            double lift = SQUEEZE * -room, over = Math.min(depth[a], cap[a]), gap = lift - over;
            double q = Math.min(Math.abs(gap) / (SQUEEZE + 1), hole[k] * 0.6 * Math.sqrt(2 * GRAVITY * Math.abs(gap)) * dt);
            if (gap > 0) q = Math.min(q, -room);
            else q = -Math.min(q, depth[a]);
            depth[a] += (float) q;
            depth[b] -= (float) q;
        }
    }

    /** Velocidad del agua en cada columna, para dibujarla y para lo que arrastra. Sigue a la de verdad sin temblar. */
    public void currents() {
        for (int i = 0; i < count; i++) {
            if (depth[i] < 0.01f) {
                su[i] = sv[i] = 0;
                continue;
            }
            float a = 0.5f * ((east[i] < 0 ? 0 : speed[east[i]]) + (west[i] < 0 ? 0 : speed[west[i]]));
            float b = 0.5f * ((south[i] < 0 ? 0 : speed[south[i]]) + (north[i] < 0 ? 0 : speed[north[i]]));
            su[i] += (a - su[i]) * 0.35f;
            sv[i] += (b - sv[i]) * 0.35f;
        }
    }

    /** El vecino de un tramo: 0 hacia +u, 1 hacia +v, 2 hacia -u y 3 hacia -v. */
    public int neighbor(int i, int way) {
        int e = way == 0 ? east[i] : way == 1 ? south[i] : way == 2 ? west[i] : north[i];
        return e < 0 ? -1 : way < 2 ? fb[e] : fa[e];
    }

    /** Altura a la que empieza el paso hacia ese vecino. */
    public float sill(int i, int way) {
        return sill[way == 0 ? east[i] : way == 1 ? south[i] : way == 2 ? west[i] : north[i]];
    }
}
