package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * Como se deforma un casco al posarse en el fondo. No arranca bloques al azar: aplasta pisos. En cada zona desaparece la misma fila, la de
 * debajo del techo de una bodega o de una cubierta, y todo lo que tiene encima baja de una pieza; asi las franjas, las ventanas y las barandillas
 * siguen siendo lineas, que se ondulan como una chapa. Lo que se aplasta queda dentro, al pie de su pared.
 */
public final class Crumple {
    /** Eje del barco mas vertical (0 x, 1 y, 2 z) y si su sentido positivo mira hacia arriba. */
    public final int axis, sense;
    /** Columnas a lo largo de los otros dos ejes, y celdas de cada columna de abajo arriba. */
    public final int nu, nv, na;
    private final int strideU, strideV, strideA, base;
    private final byte[] cell;
    /** Primera y ultima celda ocupada de cada columna, contando desde abajo; -1 si esta vacia. */
    public final int[] first, last;
    /** Cuanto se aplasta cada columna por abajo y por arriba, en bloques. */
    public final int[] bottom, top;
    /** Lo mismo con decimales: lo que de verdad tendria que moverse, para dibujar la curva. */
    private final float[] realBottom, realTop;
    /** Por columna, ya aplastada: primera y ultima fila de lo arrugado, por abajo y por arriba. */
    private final short[][] zone = new short[4][];
    private final byte[][] shifted = new byte[2][];
    public int height;

    private int[] moves = new int[4096];
    private int moveCount;
    private int[] ends = new int[256];
    private int groups;
    private final long seed;

    public Crumple(HullGrid g, double upX, double upY, double upZ, long seed) {
        this.seed = seed;
        double ax = Math.abs(upX), ay = Math.abs(upY), az = Math.abs(upZ);
        axis = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2;
        sense = (axis == 0 ? upX : axis == 1 ? upY : upZ) >= 0 ? 1 : -1;
        int[] size = {g.nx, g.ny, g.nz}, stride = {1, g.nx * g.nz, g.nx};
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        nu = size[u];
        nv = size[v];
        na = size[axis];
        strideU = stride[u];
        strideV = stride[v];
        strideA = stride[axis] * sense;
        base = sense > 0 ? 0 : (na - 1) * stride[axis];
        cell = new byte[g.mask.length];
        for (int i = 0; i < cell.length; i++) if (g.solid[i] != 0 || g.mask[i] != HullGrid.OPEN) cell[i] = 1;
        first = new int[nu * nv];
        last = new int[nu * nv];
        bottom = new int[nu * nv];
        top = new int[nu * nv];
        realBottom = new float[nu * nv];
        realTop = new float[nu * nv];
        for (int k = 0; k < 4; k++) Arrays.fill(zone[k] = new short[nu * nv], (short) -1);
        for (int k = 0; k < 2; k++) shifted[k] = new byte[nu * nv];
        int low = na, high = 0;
        for (int c = 0; c < first.length; c++) {
            first[c] = last[c] = -1;
            for (int t = 0; t < na; t++) if (cell[index(c, t)] != 0) {
                if (first[c] < 0) first[c] = t;
                last[c] = t;
            }
            if (first[c] >= 0) {
                low = Math.min(low, first[c]);
                high = Math.max(high, last[c]);
            }
        }
        height = Math.max(1, high - low + 1);
    }

    /** Indice en la rejilla de la celda t de una columna. */
    public int index(int column, int t) {
        return base + column % nu * strideU + column / nu * strideV + t * strideA;
    }

    /** Un bloque que no se puede mover. */
    public void fix(int index) {
        cell[index] = 2;
    }

    public boolean occupied(int index) {
        return cell[index] != 0;
    }

    // ---------------------------------------------------------------- cuanto cede

    /**
     * Cuanto se clava el casco: la energia del golpe se gasta en aplastar chapa y apartar terreno. gap es lo que le falta a cada
     * columna para tocar fondo (infinito si no hay) y force lo que cuesta hundir un metro cada una, en kN.
     */
    public double penetration(float[] gap, float[] force, double energy, double most) {
        double low = 0, high = most;
        for (int k = 0; k < 20; k++) {
            double p = (low + high) / 2, work = 0;
            for (int c = 0; c < gap.length; c++) if (first[c] >= 0 && gap[c] < p) work += (p - Math.max(gap[c], -0.5f)) * force[c];
            if (work > energy) high = p;
            else low = p;
        }
        return low;
    }

    /**
     * Aplasta por abajo donde golpea. Un casco es una viga: la chapa cede en el sitio que recibe el golpe, y de ahi hacia el resto se acaba en pocos metros; lo demas
     * sigue recto. Por eso no copia cada bache del fondo. start es la columna que toca primero y whole, de 0 a 1, si ha caido plano y apoya casi entero.
     */
    public void press(float[] gap, float[] share, double depth, float[] done, int start, double whole) {
        float[] field = new float[bottom.length];
        boolean alongU = nu >= nv;
        double length = Math.max(nu, nv), reach = Math.max(5, 0.13 * length), at = alongU ? start % nu : start / nu, worst = 0;
        // Lo que se clava de media en la zona del golpe: ahi cede por igual de lado a lado.
        double sum = 0, count = 0;
        for (int c = 0; c < field.length; c++) {
            if (first[c] < 0) continue;
            double far = Math.abs((alongU ? c % nu : c / nu) - at);
            if (far > reach || gap[c] >= depth) continue;
            sum += (depth - Math.max(gap[c], -0.5f)) * share[c];
            count++;
        }
        if (count == 0) return;
        worst = sum / count;
        for (int c = 0; c < field.length; c++) {
            if (first[c] < 0 || share[c] <= 0) continue;
            double far = Math.abs((alongU ? c % nu : c / nu) - at), near = Math.max(0, 1 - far / reach);
            double d = worst * Math.max(near, 0.45 * whole);
            field[c] = (float) Math.min(d / (1 + 1.5 * done[c]), Math.max(0, 0.3 * height - done[c]));
        }
        settle(field, bottom, realBottom);
    }

    /**
     * Desploma las cubiertas junto a un extremo roto, que se han quedado sin nada que las sujete: bajan en rampa recta hacia la rotura, como las del Titanic.
     * Al que ha reventado por el camino se le hunde ademas toda la obra muerta de una pieza, piso sobre piso. En ningun caso se ondulan.
     */
    public void slump(float[] near, double violence, double frail, float[] done) {
        float[] field = new float[top.length];
        int tall = roof(), pancake = frail > 1.25 ? (int) Math.round(Math.min(4, 1.2 * violence * (frail - 1))) : 0;
        for (int c = 0; c < field.length; c++) {
            if (first[c] < 0) continue;
            double open = Math.max(0, near[c] - 0.25) / 0.75 * 0.40 * height * Math.min(1, 0.45 + violence * 0.3), flat = last[c] >= 0.72 * tall ? pancake : 0;
            field[c] = (float) Math.min(Math.max(open, flat) / (1 + 1.5 * done[c]), Math.max(0, 0.42 * height - done[c]));
        }
        settle(field, top, realTop);
    }

    /** Altura a la que llega el grueso del barco, sin contar mastiles ni chimeneas. */
    private int roof() {
        int[] reach = new int[na + 1];
        int all = 0, sum = 0;
        for (int c = 0; c < last.length; c++) if (last[c] >= 0) {
            reach[last[c]]++;
            all++;
        }
        for (int t = na - 1; t > 0; t--) if ((sum += reach[t]) > 0.2 * all) return t;
        return na;
    }

    /** Suaviza para que dos columnas vecinas no se separen mas de un bloque: las chapas se doblan sin soltarse. */
    private void settle(float[] field, int[] out, float[] real) {
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < field.length; k++) {
                int c = pass == 0 ? k : field.length - 1 - k, u = c % nu, v = c / nu, step = pass == 0 ? -1 : 1;
                if (first[c] < 0) continue;
                if (u + step >= 0 && u + step < nu && first[c + step] >= 0) field[c] = Math.min(field[c], field[c + step] + 1);
                if (v + step >= 0 && v + step < nv && first[c + step * nu] >= 0) field[c] = Math.min(field[c], field[c + step * nu] + 1);
            }
        }
        for (int c = 0; c < field.length; c++) {
            out[c] = first[c] < 0 ? 0 : (int) Math.floor(field[c] + 0.5);
            real[c] = first[c] < 0 ? 0 : field[c];
        }
    }

    // ---------------------------------------------------------------- movimientos

    /** Calcula todos los traslados, empezando por la columna que toca primero. Cada grupo es una columna. */
    public void run(int start) {
        int su = start % nu, sv = start / nu;
        long[] order = new long[bottom.length * 2];
        int n = 0;
        for (int c = 0; c < bottom.length; c++) {
            if (bottom[c] == 0 && top[c] == 0) continue;
            long far = Math.round(10 * Math.hypot(c % nu - su, c / nu - sv));
            if (bottom[c] > 0) order[n++] = far << 32 | (long) c << 1;
            // Las cubiertas caen un instante despues que el fondo.
            if (top[c] > 0) order[n++] = far + 60 << 32 | (long) c << 1 | 1;
        }
        Arrays.sort(order, 0, n);
        plan();
        lid = last.clone();
        double mu = 0, mv = 0, count = 0;
        for (int c = 0; c < first.length; c++) if (first[c] >= 0) {
            mu += c % nu;
            mv += c / nu;
            count++;
        }
        for (int k = 0; k < n; k++) {
            int c = (int) (order[k] & 0xFFFFFFFFL) >> 1;
            boolean fromTop = (order[k] & 1) != 0;
            int before = moveCount;
            squeeze(c, fromTop, fromTop ? top[c] : bottom[c], mu / count, mv / count);
            if (moveCount == before) continue;
            if (groups == ends.length) ends = Arrays.copyOf(ends, groups * 2);
            ends[groups++] = moveCount;
        }
    }

    /** Lado de los cuadros en los que se mira que filas tienen hueco. */
    private static final int TILE = 8;
    /** Para cada cuadro, las filas que se van aplastando, de la primera a la ultima: por abajo y por arriba. */
    private int[][] floors, decks;
    private int tu, tv;

    /** Elige que filas ceden. Son las mismas en todo el barco, salvo donde en ese sitio no hay hueco sino una cubierta. */
    private void plan() {
        tu = (nu + TILE - 1) / TILE;
        tv = (nv + TILE - 1) / TILE;
        int[][] inside = new int[tu * tv][na], empty = new int[tu * tv][na];
        int[] allInside = new int[na], allEmpty = new int[na];
        for (int c = 0; c < first.length; c++) {
            if (first[c] < 0) continue;
            int tile = c % nu / TILE + c / nu / TILE * tu;
            for (int t = first[c]; t <= last[c]; t++) {
                inside[tile][t]++;
                allInside[t]++;
                if (cell[index(c, t)] != 0) continue;
                empty[tile][t]++;
                allEmpty[t]++;
            }
        }
        int most = 1;
        for (int n : allInside) most = Math.max(most, n);
        boolean[] hollow = new boolean[na];
        for (int t = 0; t < na; t++) hollow[t] = allInside[t] >= 0.3 * most && allEmpty[t] >= 0.4 * allInside[t];
        int[] up = sequence(hollow, false), down = sequence(hollow, true);
        floors = new int[tu * tv][];
        decks = new int[tu * tv][];
        for (int b = 0; b < tv; b++) for (int a = 0; a < tu; a++) {
            boolean[] here = new boolean[na];
            for (int t = 0; t < na; t++) {
                if (!hollow[t]) continue;
                int in = 0, free = 0;
                for (int q = Math.max(0, b - 2); q <= Math.min(tv - 1, b + 2); q++) for (int p = Math.max(0, a - 2); p <= Math.min(tu - 1, a + 2); p++) {
                    in += inside[p + q * tu][t];
                    free += empty[p + q * tu][t];
                }
                here[t] = in > 0 && free >= 0.25 * in;
            }
            floors[a + b * tu] = first(up, here);
            decks[a + b * tu] = first(down, here);
        }
    }

    /** Primero las filas que en ese sitio estan huecas; las demas, solo si hay que aplastarlo todo. */
    private static int[] first(int[] all, boolean[] here) {
        int[] out = new int[all.length];
        int n = 0;
        for (int pass = 0; pass < 2; pass++) for (int t : all) if (here[t] == (pass == 0)) out[n++] = t;
        return out;
    }

    /** En que orden ceden las filas huecas: los pisos de ese extremo primero, y en cada uno la fila de debajo del techo, que es pared lisa. */
    private int[] sequence(boolean[] hollow, boolean fromTop) {
        int[] base = new int[na], size = new int[na], out = new int[na];
        int gaps = 0, count = 0;
        for (int t = 0; t < na; t++) {
            if (!hollow[t]) continue;
            if (t == 0 || !hollow[t - 1]) {
                base[gaps] = t;
                size[gaps++] = 0;
            }
            size[gaps - 1]++;
            count++;
        }
        int[] taken = new int[gaps];
        for (int k = 0; k < count; k++) {
            int best = -1;
            double cost = Double.MAX_VALUE;
            for (int i = 0; i < gaps; i++) {
                if (taken[i] == size[i]) continue;
                double far = fromTop ? gaps - 1 - i : i, c = (taken[i] + 1.0) / Math.min(8, size[i]) * (1 + 0.5 * far);
                if (c >= cost) continue;
                cost = c;
                best = i;
            }
            out[k] = base[best] + size[best] - 1 - taken[best]++;
        }
        return Arrays.copyOf(out, count);
    }

    private final java.util.BitSet creases = new java.util.BitSet();

    /** Si ese sitio, donde ha acabado un bloque, esta justo en un pliegue. */
    public boolean crease(int index) {
        return creases.get(index);
    }

    private void squeeze(int c, boolean fromTop, int amount, double mu, double mv) {
        int u = c % nu, v = c / nu;
        int[] rows = (fromTop ? decks : floors)[u / TILE + v / TILE * tu];
        amount = Math.min(amount, rows.length);
        boolean[] gone = new boolean[na];
        int low = na, high = -1;
        for (int k = 0; k < amount; k++) {
            int t = rows[k];
            // Una fila solo cuenta en esta columna si tiene algo que bajar encima, o que subir debajo.
            if (fromTop ? t >= last[c] : t <= first[c]) continue;
            gone[t] = true;
            low = Math.min(low, t);
            high = Math.max(high, t);
        }
        if (high < 0) return;
        for (int t = fromTop ? low : 0; t < (fromTop ? na : high + 1); t++) if (cell[index(c, t)] == 2) return;
        for (int t = low; t <= high; t++) if (gone[t] && cell[index(c, t)] != 0) move(index(c, t), shelter(u, v, t, mu, mv, gone));
        int shift = 0, count = 0;
        for (boolean b : gone) if (b) count++;
        int k0 = fromTop ? 2 : 0;
        zone[k0][c] = (short) (fromTop ? low : low + count);
        zone[k0 + 1][c] = (short) (fromTop ? high + 1 - count : high + 1);
        shifted[fromTop ? 1 : 0][c] = (byte) count;
        if (fromTop) for (int t = low; t < na; t++) {
            if (gone[t]) shift++;
            else if (cell[index(c, t)] != 0) {
                move(index(c, t), index(c, t - shift));
                if (gone[t - 1]) creases.set(index(c, t - shift));
            }
        }
        else for (int t = high; t >= 0; t--) {
            if (gone[t]) shift++;
            else if (cell[index(c, t)] != 0) {
                move(index(c, t), index(c, t + shift));
                if (gone[t + 1]) creases.set(index(c, t + shift));
            }
        }
        while (lid[c] >= 0 && cell[index(c, lid[c])] == 0) lid[c]--;
    }

    /** Lo que de verdad ha subido el fondo de una columna, lo que ha bajado su techo, y la fila en la que acaba lo arrugado por abajo, ya aplastada. */
    public double pressed(int column) {
        return realBottom[column];
    }

    public double slumped(int column) {
        return realTop[column];
    }

    public int folded(int column) {
        return zone[1][column];
    }

    /** La forma con decimales de lo que se ha aplastado por ese lado, para dibujarlo en curva; null si no se ha movido nada. */
    public Strain.Fold fold(boolean fromTop, HullGrid g) {
        float[] real = fromTop ? realTop : realBottom;
        short[] low = zone[fromTop ? 2 : 0].clone(), high = zone[fromTop ? 3 : 1].clone(), field = new short[real.length];
        byte[] amount = shifted[fromTop ? 1 : 0];
        int u0 = nu, v0 = nv, u1 = -1, v1 = -1;
        for (int c = 0; c < field.length; c++) {
            field[c] = first[c] < 0 ? Short.MIN_VALUE : (short) Math.round(100 * real[c]);
            if (first[c] < 0 || real[c] < 0.02f) continue;
            // Una columna que ha cedido mas filas de las que tenia se queda en lo que ha podido.
            if (Math.abs(real[c] - amount[c]) > 0.5f) field[c] = (short) (100 * amount[c] + Math.signum(real[c] - amount[c]) * 50);
            if (low[c] < 0) {
                int[] rows = (fromTop ? decks : floors)[c % nu / TILE + c / nu / TILE * tu];
                if (rows.length == 0) continue;
                low[c] = (short) rows[0];
                high[c] = (short) (rows[0] + 1);
            }
            u0 = Math.min(u0, c % nu);
            u1 = Math.max(u1, c % nu);
            v0 = Math.min(v0, c / nu);
            v1 = Math.max(v1, c / nu);
        }
        if (u1 < 0) return null;
        // Solo el trozo que hace falta.
        int wu = u1 - u0 + 1, wv = v1 - v0 + 1;
        byte[] a = new byte[wu * wv];
        short[] f = new short[wu * wv], l = new short[wu * wv], h = new short[wu * wv];
        for (int v = 0; v < wv; v++) for (int u = 0; u < wu; u++) {
            int from = u0 + u + (v0 + v) * nu, to = u + v * wu;
            a[to] = amount[from];
            f[to] = field[from];
            l[to] = low[from];
            h[to] = high[from];
        }
        int[] o = {g.ox, g.oy, g.oz};
        return new Strain.Fold(axis, sense, wu, wv, o[(axis + 1) % 3] + u0, o[(axis + 2) % 3] + v0, o[axis] + (sense > 0 ? 0 : na - 1), fromTop, a, f, l, h);
    }

    /** Hasta donde llega ahora mismo cada columna, segun se va aplastando: por encima no hay techo que tape nada. */
    private int[] lid;

    /** Donde va a parar un trozo de pared aplastado: al suelo mas cercano hacia dentro del barco, bajo techo. -1 si no cabe en ningun sitio. */
    private int shelter(int u, int v, int t, double mu, double mv, boolean[] gone) {
        boolean wide = Math.abs(u - mu) / nu > Math.abs(v - mv) / nv;
        int du = u > mu ? -1 : 1, dv = v > mv ? -1 : 1;
        for (int way = 0; way < 2; way++) for (int s = way; s <= 30; s++) {
            int a = u + (wide == (way == 0) ? du * s : 0), b = v + (wide == (way == 0) ? 0 : dv * s);
            if (a < 0 || b < 0 || a >= nu || b >= nv) break;
            int c = a + b * nu;
            if (first[c] < 0) continue;
            for (int q = Math.min(t, lid[c] - 1); q > first[c]; q--) {
                if (cell[index(c, q)] != 0 || cell[index(c, q - 1)] == 0) continue;
                if (s == 0 && gone[q]) continue;
                return index(c, q);
            }
        }
        return -1;
    }

    private void move(int from, int to) {
        if (to >= 0) cell[to] = cell[from];
        cell[from] = 0;
        if (moveCount + 2 > moves.length) moves = Arrays.copyOf(moves, moves.length * 2);
        moves[moveCount++] = from;
        moves[moveCount++] = to;
    }

    public int groups() {
        return groups;
    }

    /** Los traslados del grupo k van de from(k) a until(k), de dos en dos: origen y destino, que es -1 si el bloque se cae al mar. */
    public int from(int k) {
        return k == 0 ? 0 : ends[k - 1];
    }

    public int until(int k) {
        return ends[k];
    }

    public int moved(int at) {
        return moves[at];
    }

    // ---------------------------------------------------------------- ruido

    /** Ruido suave de 0 a 1 con manchas de unos size bloques. */
    double noise(double u, double v, double size, int salt) {
        double x = u / size + salt * 17.3, y = v / size - salt * 9.1;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = hash(ix, iy) + (hash(ix + 1, iy) - hash(ix, iy)) * fx, b = hash(ix, iy + 1) + (hash(ix + 1, iy + 1) - hash(ix, iy + 1)) * fx;
        return a + (b - a) * fy;
    }

    private double hash(int x, int y) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return (h >>> 40) / (double) (1 << 24);
    }
}
