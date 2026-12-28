package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * Como se deforma un casco al posarse en el fondo. No arranca bloques: los recoloca, columna a columna, igual que se arruga una
 * chapa. El fondo se mete hacia dentro comiendose el hueco de las bodegas, los costados se abren hacia fuera y las cubiertas se
 * desploman unas sobre otras, sobre todo junto al extremo por el que se partio el barco.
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

    /** Aplasta por abajo segun lo que se ha clavado cada columna. share es la parte que se lleva el casco y done lo ya aplastado antes. */
    public void press(float[] gap, float[] share, double depth, float[] done) {
        float[] field = new float[bottom.length];
        for (int c = 0; c < field.length; c++) {
            if (first[c] < 0 || gap[c] >= depth) continue;
            double d = (depth - Math.max(gap[c], -0.5f)) * share[c] * (0.65 + 0.7 * noise(c % nu, c / nu, 7, 1));
            field[c] = (float) Math.min(d / (1 + 1.5 * done[c]), Math.max(0, 0.35 * height - done[c]));
        }
        settle(field, bottom);
    }

    /**
     * Desploma las cubiertas. near va de 0 a 1 segun lo cerca que este la columna del extremo roto, y violence crece con la
     * velocidad del golpe.
     */
    public void slump(float[] near, double violence, float[] done) {
        float[] field = new float[top.length];
        for (int c = 0; c < field.length; c++) {
            if (first[c] < 0) continue;
            int u = c % nu, v = c / nu;
            double open = near[c] * near[c] * 0.38 * height * Math.min(1, 0.45 + violence * 0.3) * (0.7 + 0.6 * noise(u, v, 9, 2));
            double patch = Math.max(0, noise(u, v, 11, 3) - 0.52) * 7 * Math.min(1.4, violence * 0.45);
            field[c] = (float) Math.min((open + patch) / (1 + 1.5 * done[c]), Math.max(0, 0.42 * height - done[c]));
        }
        settle(field, top);
    }

    /** Suaviza para que dos columnas vecinas no se separen mas de un bloque: las chapas se doblan sin soltarse. */
    private void settle(float[] field, int[] out) {
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < field.length; k++) {
                int c = pass == 0 ? k : field.length - 1 - k, u = c % nu, v = c / nu, step = pass == 0 ? -1 : 1;
                if (first[c] < 0) continue;
                if (u + step >= 0 && u + step < nu && first[c + step] >= 0) field[c] = Math.min(field[c], field[c + step] + 1);
                if (v + step >= 0 && v + step < nv && first[c + step * nu] >= 0) field[c] = Math.min(field[c], field[c + step * nu] + 1);
            }
        }
        for (int c = 0; c < field.length; c++) out[c] = first[c] < 0 ? 0 : (int) Math.floor(field[c] + 0.5);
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

    private void squeeze(int c, boolean fromTop, int amount, double mu, double mv) {
        int dir = fromTop ? -1 : 1, t0 = fromTop ? na - 1 : 0;
        while (t0 >= 0 && t0 < na && cell[index(c, t0)] == 0) t0 += dir;
        if (t0 < 0 || t0 >= na) return;
        int reach = Math.min(amount * 4 + 5, Math.max(3, height * 2 / 3)), empties = 0, n = 0, t = t0;
        int[] solids = new int[reach + 1];
        for (; empties < amount && n + empties < reach; t += dir) {
            if (t < 0 || t >= na) break;
            byte b = cell[index(c, t)];
            if (b == 2) break;
            if (b == 0) empties++;
            else solids[n++] = t;
        }
        // Se quitan los huecos: los bloques se apilan hacia dentro, en el mismo orden.
        int to = t - dir;
        for (int k = n - 1; k >= 0; k--, to -= dir) if (solids[k] != to) move(index(c, solids[k]), index(c, to));
        int left = amount - empties;
        if (left <= 0 || n < 2) return;
        // Una pared maciza no tiene hueco que comerse: su borde se dobla y queda pegado por fuera.
        int edge = t0 + dir * empties, u = c % nu, v = c / nu;
        int bend = fromTop ? (left + 1) / 2 : left;
        for (int k = 0; k < Math.min(bend, 4); k++) {
            int from = edge + dir * k, land = edge + dir * (bend + k);
            if (from < 1 || from >= na - 1 || land < 1 || land >= na - 1 || cell[index(c, from)] != 1 || cell[index(c, land)] == 0) return;
            int side = side(u, v, u - mu, v - mv, land);
            if (side < 0) return;
            move(index(c, from), index(side, land));
        }
    }

    /** Columna vecina con sitio libre a esa altura, mejor cuanto mas hacia fuera del barco. */
    private int side(int u, int v, double du, double dv, int t) {
        int[][] ways = Math.abs(du) / nu > Math.abs(dv) / nv
                ? new int[][]{{du >= 0 ? 1 : -1, 0}, {0, dv >= 0 ? 1 : -1}, {0, dv >= 0 ? -1 : 1}, {du >= 0 ? -1 : 1, 0}}
                : new int[][]{{0, dv >= 0 ? 1 : -1}, {du >= 0 ? 1 : -1, 0}, {du >= 0 ? -1 : 1, 0}, {0, dv >= 0 ? -1 : 1}};
        for (int[] w : ways) {
            int a = u + w[0], b = v + w[1];
            if (a < 1 || b < 1 || a >= nu - 1 || b >= nv - 1) continue;
            int c = a + b * nu;
            if (cell[index(c, t)] == 0) return c;
        }
        return -1;
    }

    private void move(int from, int to) {
        cell[to] = cell[from];
        cell[from] = 0;
        if (moveCount + 2 > moves.length) moves = Arrays.copyOf(moves, moves.length * 2);
        moves[moveCount++] = from;
        moves[moveCount++] = to;
    }

    public int groups() {
        return groups;
    }

    /** Los traslados del grupo k van de from(k) a until(k), de dos en dos: origen y destino. */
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
