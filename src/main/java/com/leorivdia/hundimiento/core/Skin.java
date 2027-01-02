package com.leorivdia.hundimiento.core;

/**
 * La piel del casco. Las planchas conformadas guardan por donde pasa la chapa en cuartos de bloque, y dibujada tal cual sale arrugada: cada plancha con su inclinacion. Aqui se busca
 * la curva suave de la que salieron esos cuartos, como hace un trazador de gradas con su junquillo: por cada esquina se ajusta una superficie de segundo grado a las de alrededor.
 * Java puro, sin Minecraft.
 */
public final class Skin {
    /** Lo que hay en una celda: EMPTY, CUBE o una plancha hecha con plate. */
    public interface Cells {
        int at(int x, int y, int z);
    }

    public static final int EMPTY = 0, CUBE = 1;
    /** Caras, en el orden de Minecraft: abajo, arriba, norte (-z), sur, oeste (-x), este. */
    private static final int[] AXIS = {1, 1, 2, 2, 0, 0}, SIGN = {-1, 1, -1, 1, -1, 1};
    /** Hasta donde se mira, en esquinas a lo largo y a lo alto, y como va pesando menos. */
    private static final int LONG = 7, TALL = 3;
    private static final double WIDE = 3.4, HIGH = 1.5;
    /** Un cuarto redondeado nunca queda a mas de un octavo de donde iba; algo mas, por las esquinas que el casco no llega a llenar. */
    private static final double MOST = 0.2;

    public static int plate(int face, int a, int b, int c, int d) {
        return 2 | face << 2 | a << 5 | b << 8 | c << 11 | d << 14;
    }

    /** La plancha de un casco alisado a mano. Sus cuatro numeros no son una forma (ninguna chapa va en silla de montar): dicen que su sitio sale de los escalones de alrededor. */
    public static int faired(int face, boolean yes) {
        return yes ? plate(face, 0, 4, 0, 4) : plate(face, 2, 2, 2, 2);
    }

    public static boolean faired(int cell) {
        return (cell & 3) == 2 && cell >> 5 == (4 << 3 | 4 << 9);
    }

    private static int corner(int plate, int k) {
        return plate >> 5 + 3 * k & 7;
    }

    private static boolean faces(int cell, int face) {
        return (cell & 3) == 2 && (cell >> 2 & 7) == face;
    }

    private final Cells cells;
    private final int face, axis, sign, x0, y0, z0;
    /** Columnas ya miradas: las cuatro esquinas de la chapa, en cuartos desde el fondo de la celda de la que se parte; o null. */
    private final int[][][] seen = new int[2 * LONG + 3][2 * TALL + 3][];
    private final boolean[][] asked = new boolean[2 * LONG + 3][2 * TALL + 3];

    private Skin(Cells cells, int x, int y, int z, int face) {
        this.cells = cells;
        this.face = face;
        axis = AXIS[face];
        sign = SIGN[face];
        x0 = x;
        y0 = y;
        z0 = z;
    }

    /** La celda a du y dv de la de partida, y a dw hacia fuera. */
    private int look(int du, int dv, int dw) {
        int w = sign * dw;
        return switch (axis) {
            case 0 -> cells.at(x0 + w, y0 + dv, z0 + du);
            case 1 -> cells.at(x0 + du, y0 + w, z0 + dv);
            default -> cells.at(x0 + du, y0 + dv, z0 + w);
        };
    }

    /** Por donde pasa la chapa en una esquina de esa celda: si ahi la plancha esta vacia o llena, sigue en la de dentro o en la de fuera. */
    private int reach(int du, int dv, int dw, int k) {
        int cell = look(du, dv, dw), v = corner(cell, k), way = v == 0 ? -1 : 1;
        if (v > 0 && v < 4) return 4 * dw + v;
        for (int n = 1; n < 14; n++) {
            int next = look(du, dv, dw + way * n);
            if (!faces(next, face)) return 4 * (dw + way * (n - 1)) + v;
            int w = corner(next, k);
            if (v == 0 ? w > 0 : w < 4) return 4 * (dw + way * n) + w;
        }
        return 4 * dw + v;
    }

    /** Las cuatro esquinas de la chapa si en esa celda da a la calle, o null. */
    private int[] surface(int du, int dv, int dw) {
        int cell = look(du, dv, dw);
        if (cell == EMPTY) return null;
        if (faces(cell, face)) return new int[]{reach(du, dv, dw, 0), reach(du, dv, dw, 1), reach(du, dv, dw, 2), reach(du, dv, dw, 3)};
        if (cell != CUBE) return null;
        int front = look(du, dv, dw + 1);
        if (front != EMPTY && !((front & 3) == 2 && !faces(front, face))) return null;
        int plane = 4 * dw + 4;
        return new int[]{plane, plane, plane, plane};
    }

    /** La columna de al lado: la chapa tiene que seguir por ella sin saltos. from y las dos esquinas que comparten dicen por donde va. */
    private int[] column(int du, int dv, int[] from, int i0, int i1, int j0, int j1) {
        int a = du + LONG + 1, b = dv + TALL + 1;
        if (asked[a][b]) {
            int[] s = seen[a][b];
            return s != null && from != null && (s[j0] != from[i0] || s[j1] != from[i1]) ? null : s;
        }
        int middle = Math.floorDiv(from[i0] + from[i1], 8);
        for (int k = 0; k < 7; k++) {
            int dw = middle + (k == 0 ? 0 : (k & 1) == 1 ? -(k + 1) / 2 : k / 2);
            int[] s = surface(du, dv, dw);
            if (s == null || s[j0] != from[i0] || s[j1] != from[i1]) continue;
            asked[a][b] = true;
            seen[a][b] = s;
            return s;
        }
        // Por ahi no sigue: no se vuelve a buscar.
        asked[a][b] = true;
        return null;
    }

    /**
     * La chapa en las cuatro esquinas de esa celda, contada hacia fuera desde su fondo y en bloques, y luego lo que se inclina en cada una a lo largo y a lo alto: doce numeros.
     * null si ahi no hay chapa que de a la calle.
     */
    public static double[] of(Cells cells, int x, int y, int z, int face) {
        Skin s = new Skin(cells, x, y, z, face);
        int[] own = s.surface(0, 0, 0);
        if (own == null) return null;
        s.asked[LONG + 1][TALL + 1] = true;
        s.seen[LONG + 1][TALL + 1] = own;
        double[] out = new double[12];
        if (s.flat(own)) {
            for (int k = 0; k < 4; k++) out[k] = own[k] / 4.0;
            return out;
        }
        for (int k = 0; k < 4; k++) s.fit(k == 1 || k == 2 ? 1 : 0, k >= 2 ? 1 : 0, own[k], out, k);
        return out;
    }

    /** Lo mismo para una sola esquina: por donde pasa la chapa, y lo que se inclina a lo largo y a lo alto. */
    public static double[] corner(Cells cells, int x, int y, int z, int face, int k) {
        Skin s = new Skin(cells, x, y, z, face);
        int[] own = s.surface(0, 0, 0);
        if (own == null) return null;
        s.asked[LONG + 1][TALL + 1] = true;
        s.seen[LONG + 1][TALL + 1] = own;
        double[] out = new double[12];
        s.fit(k == 1 || k == 2 ? 1 : 0, k >= 2 ? 1 : 0, own[k], out, k);
        return new double[]{out[k], out[4 + k], out[8 + k]};
    }

    /** Recorre todo lo que pueden mirar las cuatro esquinas. Si es plano, no hay nada que alisar, y ademas ya queda mirado. */
    private boolean flat(int[] own) {
        int w = 2 * LONG + 1, h = 2 * TALL + 1, head = 0, tail = 0;
        int[] queue = new int[w * h];
        boolean[] in = new boolean[w * h];
        queue[tail++] = LONG + w * TALL;
        in[queue[0]] = true;
        boolean flat = own[0] == own[1] && own[1] == own[2] && own[2] == own[3];
        while (head < tail) {
            int q = queue[head++], i = q % w, j = q / w, du = i - LONG, dv = j - TALL;
            int[] s = seen[i + 1][j + 1];
            for (int v : s) flat &= v == own[0];
            for (int n = 0; n < 4; n++) {
                int ni = i + (n == 0 ? -1 : n == 1 ? 1 : 0), nj = j + (n == 2 ? -1 : n == 3 ? 1 : 0);
                if (ni < 0 || nj < 0 || ni >= w || nj >= h || in[ni + w * nj] || beside(du, dv, s, n) == null) continue;
                in[ni + w * nj] = true;
                queue[tail++] = ni + w * nj;
            }
        }
        return flat;
    }

    private int[] beside(int du, int dv, int[] s, int n) {
        return switch (n) {
            case 0 -> column(du - 1, dv, s, 0, 3, 1, 2);
            case 1 -> column(du + 1, dv, s, 1, 2, 0, 3);
            case 2 -> column(du, dv - 1, s, 0, 1, 3, 2);
            default -> column(du, dv + 1, s, 3, 2, 0, 1);
        };
    }

    /** Lo que pesa cada esquina de la ventana en las cuentas: siempre lo mismo. */
    private static final double[][] WEIGHTS = new double[(2 * LONG + 1) * (2 * TALL + 1)][];

    static {
        for (int j = 0; j <= 2 * TALL; j++) for (int i = 0; i <= 2 * LONG; i++) {
            double x = i - LONG, y = j - TALL, w = Math.exp(-x * x / (2 * WIDE * WIDE) - y * y / (2 * HIGH * HIGH));
            double[] p = {1, x, y, x * x, x * y, y * y}, t = new double[27];
            int n = 0;
            for (int r = 0; r < 6; r++) for (int c = r; c < 6; c++) t[n++] = w * p[r] * p[c];
            for (int r = 0; r < 6; r++) t[n++] = w * p[r];
            WEIGHTS[i + (2 * LONG + 1) * j] = t;
        }
    }

    /** Ajusta la superficie alrededor de la esquina (u, v), y deja en out por donde pasa y lo que se inclina. */
    private void fit(int u, int v, int raw, double[] out, int k) {
        int w = 2 * LONG, h = 2 * TALL;
        boolean[] in = new boolean[w * h];
        int[] queue = new int[w * h];
        int head = 0, tail = 0, start = (LONG - u) + w * (TALL - v);
        in[start] = true;
        queue[tail++] = start;
        double[] sum = new double[27];
        boolean[] used = new boolean[(w + 1) * (h + 1)];
        boolean bent = false;
        while (head < tail) {
            int q = queue[head++], i = q % w, j = q / w, du = u + i - LONG, dv = v + j - TALL;
            int[] s = seen[du + LONG + 1][dv + TALL + 1];
            for (int c = 0; c < 4; c++) {
                int pi = i + (c == 1 || c == 2 ? 1 : 0), pj = j + (c >= 2 ? 1 : 0), at = pi + (w + 1) * pj;
                if (used[at]) continue;
                used[at] = true;
                double d = s[c] - raw;
                if (d != 0) bent = true;
                double[] t = WEIGHTS[at];
                for (int n = 0; n < 21; n++) sum[n] += t[n];
                if (d != 0) for (int n = 0; n < 6; n++) sum[21 + n] += t[21 + n] * d;
            }
            for (int n = 0; n < 4; n++) {
                int ni = i + (n == 0 ? -1 : n == 1 ? 1 : 0), nj = j + (n == 2 ? -1 : n == 3 ? 1 : 0);
                if (ni < 0 || nj < 0 || ni >= w || nj >= h || in[ni + w * nj]) continue;
                int[] t = beside(du, dv, s, n);
                if (t == null) continue;
                in[ni + w * nj] = true;
                queue[tail++] = ni + w * nj;
            }
        }
        out[k] = raw / 4.0;
        if (!bent) return;
        double[][] m = new double[6][7];
        for (int r = 0, n = 0; r < 6; r++) {
            for (int c = r; c < 6; c++, n++) m[r][c] = m[c][r] = sum[n];
            m[r][6] = sum[21 + r];
        }
        double[] fit = solve(m);
        if (fit == null) return;
        out[k] += Math.max(-MOST, Math.min(MOST, fit[0] / 4));
        out[4 + k] = fit[1] / 4;
        out[8 + k] = fit[2] / 4;
    }

    /** Sistema de seis por eliminacion. Un pellizco en la diagonal evita que una tira de una sola fila, que no dice nada de como se inclina a lo alto, no tenga solucion. */
    static double[] solve(double[][] m) {
        for (int r = 1; r < 6; r++) m[r][r] += 1e-3 + 1e-6 * m[0][0];
        for (int c = 0; c < 6; c++) {
            int best = c;
            for (int r = c + 1; r < 6; r++) if (Math.abs(m[r][c]) > Math.abs(m[best][c])) best = r;
            if (Math.abs(m[best][c]) < 1e-9) return null;
            double[] swap = m[c];
            m[c] = m[best];
            m[best] = swap;
            for (int r = 0; r < 6; r++) {
                if (r == c) continue;
                double f = m[r][c] / m[c][c];
                if (f != 0) for (int t = c; t < 7; t++) m[r][t] -= f * m[c][t];
            }
        }
        double[] out = new double[6];
        for (int r = 0; r < 6; r++) out[r] = m[r][6] / m[r][r];
        return out;
    }
}
