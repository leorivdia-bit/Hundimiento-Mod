package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** El astillero: junta chapas de cualquier forma, planas o curvas, en una estructura. Donde dos chapas pasan por el mismo punto quedan unidas ahi, y se reparten la carga. */
public final class Yard {
    public static final int SHELL = 0, FRAME = 1, WEB = 2, STRINGER = 3, DECK = 4, BEAM = 5, PILLAR = 6, WALL = 7, FLOOR = 8;

    /** Un punto de una chapa, con sus dos coordenadas de 0 a 1. */
    public interface Form {
        double[] at(double u, double v);
    }

    private final List<double[]> points = new ArrayList<>();
    private final HashMap<List<Long>, Integer> known = new HashMap<>();
    private final List<int[]> quads = new ArrayList<>();
    private final List<Double> thick = new ArrayList<>();
    private final List<Steel> steel = new ArrayList<>();
    private final List<Integer> parts = new ArrayList<>();
    /** De que hace cada elemento. */
    public int[] part;

    private int point(double[] p) {
        // A la decima de milimetro.
        List<Long> key = List.of(Math.round(p[0] * 1e4), Math.round(p[1] * 1e4), Math.round(p[2] * 1e4));
        Integer i = known.get(key);
        if (i != null) return i;
        known.put(key, points.size());
        points.add(p);
        return points.size() - 1;
    }

    /** Una chapa de nu por nv elementos. */
    public Yard sheet(int part, Steel steel, double thick, int nu, int nv, Form form) {
        int[][] at = new int[nu + 1][nv + 1];
        for (int u = 0; u <= nu; u++) for (int v = 0; v <= nv; v++) at[u][v] = point(form.at(u / (double) nu, v / (double) nv));
        for (int v = 0; v < nv; v++) for (int u = 0; u < nu; u++) {
            quads.add(new int[]{at[u][v], at[u + 1][v], at[u + 1][v + 1], at[u][v + 1]});
            this.thick.add(thick);
            this.steel.add(steel);
            parts.add(part);
        }
        return this;
    }

    /** Una chapa plana entre cuatro numeros: el eje al que mira, donde esta, y desde donde hasta donde llega por los otros dos, en el orden x, y, z. */
    public Yard flat(int part, Steel steel, double thick, int normal, double at, double a0, double a1, double b0, double b1, int na, int nb) {
        return sheet(part, steel, thick, na, nb, (u, v) -> {
            double a = a0 + (a1 - a0) * u, b = b0 + (b1 - b0) * v;
            return normal == 0 ? new double[]{at, a, b} : normal == 1 ? new double[]{a, at, b} : new double[]{a, b, at};
        });
    }

    public Shell build() {
        double[] p = new double[3 * points.size()], t = new double[quads.size()];
        int[] q = new int[4 * quads.size()];
        part = new int[quads.size()];
        for (int i = 0; i < points.size(); i++) System.arraycopy(points.get(i), 0, p, 3 * i, 3);
        for (int e = 0; e < quads.size(); e++) {
            System.arraycopy(quads.get(e), 0, q, 4 * e, 4);
            t[e] = thick.get(e);
            part[e] = parts.get(e);
        }
        return new Shell(p, q, t, steel.toArray(new Steel[0]));
    }

    /** El costado de 3,6 x 2,4 m de Banco.patch, con las mismas chapas: cinco cuadernas en L cada 60 cm y un palmejar. size, lo que mide un elemento. */
    public static Yard patch(Steel s, double size) {
        Yard y = new Yard();
        int one = (int) Math.max(1, Math.round(0.15 / size)), nx = 24 * one, ny = 16 * one;
        y.flat(SHELL, s, 0.012, 2, 0, 0, 3.6, 0, 2.4, nx, ny);
        y.flat(STRINGER, s, 0.010, 1, 0.75, 0, 3.6, 0, 0.45, nx, 3 * one).flat(STRINGER, s, 0.014, 2, 0.45, 0, 3.6, 0.60, 0.75, nx, one);
        for (int k = 1; k < 6; k++) y.flat(FRAME, s, 0.010, 0, 0.6 * k, 0, 2.4, 0, 0.30, ny, 2 * one).flat(FRAME, s, 0.012, 2, 0.30, 0.6 * k, 0.6 * k + 0.15, 0, 2.4, one, ny);
        return y;
    }

    /** El costado grande de Banco.side: 7,2 x 4,8 m, con cuadernas en L cada 60 cm, un bularcama en T, dos palmejares y media cubierta. */
    public static Yard side(Steel s, double size) {
        Yard y = new Yard();
        int one = (int) Math.max(1, Math.round(0.15 / size)), nx = 48 * one, ny = 32 * one;
        y.flat(SHELL, s, 0.012, 2, 0, 0, 7.2, 0, 4.8, nx, ny);
        y.flat(WEB, s, 0.012, 0, 3.6, 0, 4.8, 0, 0.75, ny, 5 * one).flat(WEB, s, 0.016, 2, 0.75, 3.45, 3.75, 0, 4.8, 2 * one, ny);
        y.flat(DECK, s, 0.010, 1, 3.6, 0, 7.2, 0, 1.35, nx, 9 * one);
        for (double at : new double[]{1.2, 2.4}) y.flat(STRINGER, s, 0.010, 1, at, 0, 7.2, 0, 0.45, nx, 3 * one).flat(STRINGER, s, 0.014, 2, 0.45, 0, 7.2, at - 0.15, at, nx, one);
        for (int k = 1; k < 12; k++) if (k != 6) y.flat(FRAME, s, 0.010, 0, 0.6 * k, 0, 4.8, 0, 0.30, ny, 2 * one).flat(FRAME, s, 0.012, 2, 0.30, 0.6 * k, 0.6 * k + 0.15, 0, 4.8, one, ny);
        return y;
    }

    /** Lo deja empotrado por los bordes: sigue el barco. */
    public static void fasten(Shell s, double wide, double high, double deep) {
        for (int i = 0; i < s.n; i++) if (s.x[3 * i] < 1e-6 || s.x[3 * i] > wide - 1e-6 || s.x[3 * i + 1] < 1e-6 || s.x[3 * i + 1] > high - 1e-6 || deep > 0 && s.x[3 * i + 2] > deep - 1e-6) s.hold(i, 63);
    }
}
