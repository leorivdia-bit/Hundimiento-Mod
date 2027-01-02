package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;

/** Que bloques estan en el borde de una rotura, que plancha son y hacia donde se abre el hueco. Lo usan el dibujo y las pruebas. */
public final class Torn {
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /** Un canto roto: face es hacia donde mira la chapa y leaves lo que asoma hacia el hueco. */
    public record Edge(int face, int toward, List<Fringe.Leaf> leaves) {
    }

    private static final int[][] STEP = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    private static final List<Edge> NONE = List.of();

    private Torn() {
    }

    private static int side(double x, double y, double z) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        return ay >= ax && ay >= az ? y > 0 ? 1 : 0 : az >= ax ? z > 0 ? 3 : 2 : x > 0 ? 5 : 4;
    }

    private static boolean open(Solid s, int x, int y, int z, int side, int far) {
        return !s.at(x + far * STEP[side][0], y + far * STEP[side][1], z + far * STEP[side][2]);
    }

    /** Hacia donde mira la chapa de la que forma parte ese bloque: hacia fuera del barco si es costado, y hacia arriba si es cubierta. -1 si no es chapa. */
    private static int face(Strain.Dent d, Solid s, int x, int y, int z, int skip) {
        if (d.kind == Strain.CURL) return side(d.nx, d.ny, d.nz);
        // El costado primero: la cara que da al mar es la que se aleja del centro de la rotura.
        double dx = x + 0.5 - d.cx, dy = y + 0.5 - d.cy, dz = z + 0.5 - d.cz;
        int best = -1;
        double far = 0;
        for (int side = 0; side < 6; side++) {
            if (side >> 1 == skip >> 1 || !open(s, x, y, z, side, 1)) continue;
            double out = (dx * STEP[side][0] + dy * STEP[side][1] + dz * STEP[side][2]) * (side < 2 ? 0.8 : 1), inside = open(s, x, y, z, side ^ 1, 1) ? 1 : 0.6;
            double score = 0.2 + Math.max(0, out) * inside;
            if (score > far) {
                far = score;
                best = side;
            }
        }
        return best;
    }

    /** Los lados por los que ese bloque da al hueco. */
    private static int[] gaps(Strain.Dent d, int x, int y, int z) {
        if (d.kind == Strain.TEAR) {
            int n = side(d.nx, d.ny, d.nz);
            return new int[]{n, n ^ 1};
        }
        int face = side(d.nx, d.ny, d.nz), n = 0;
        int[] all = new int[4];
        double dx = d.cx - x - 0.5, dy = d.cy - y - 0.5, dz = d.cz - z - 0.5;
        for (int side = 0; side < 6; side++) if (side >> 1 != face >> 1 && dx * STEP[side][0] + dy * STEP[side][1] + dz * STEP[side][2] > 0.3) all[n++] = side;
        return java.util.Arrays.copyOf(all, n);
    }

    /** Los pedazos que quedan de un bloque junto a la rotura: ahi la chapa se ve fina, como es. */
    public static long cells(Strain.Entry[] near, Solid s, int x, int y, int z) {
        Strain.Dent d = Strain.tear(near, x + 0.5, y + 0.5, z + 0.5);
        if (d == null) return Wear.WHOLE;
        int edge = 9, gap = -1;
        for (int side : gaps(d, x, y, z)) for (int k = 1; k <= 3 && k <= edge; k++) if (open(s, x, y, z, side, k)) {
            edge = k - 1;
            gap = side;
            break;
        }
        if (gap < 0) return Wear.WHOLE;
        int face = face(d, s, x, y, z, gap);
        return face < 0 || !open(s, x, y, z, face, 1) ? Wear.WHOLE : Fringe.plate(face, gap, edge, Math.floorMod(gap < 2 ? y : gap < 4 ? z : x, 2) == 0);
    }

    public static List<Edge> edges(Strain.Entry[] near, Solid s, int x, int y, int z) {
        Strain.Dent d = Strain.tear(near, x + 0.5, y + 0.5, z + 0.5);
        if (d == null) return NONE;
        List<Edge> out = null;
        for (int side : gaps(d, x, y, z)) {
            if (!open(s, x, y, z, side, 1)) continue;
            int face = face(d, s, x, y, z, side);
            if (face < 0 || !open(s, x, y, z, face, 1)) continue;
            int o = side >> 1 == 0 ? 1 : side >> 1 == 1 ? 2 : 0, n = face >> 1 == 0 ? 1 : face >> 1 == 1 ? 2 : 0, w = 3 - o - n;
            double[] origin = new double[3], wide = new double[3];
            origin[o] = side & 1;
            origin[n] = (face & 1) == 1 ? 0.995 : 0.005;
            wide[w] = 1;
            double[] to = {STEP[side][0], STEP[side][1], STEP[side][2]}, normal = {STEP[face][0], STEP[face][1], STEP[face][2]};
            // La cara de delante tiene que mirar hacia fuera.
            double[] c = {to[1] * wide[2] - to[2] * wide[1], to[2] * wide[0] - to[0] * wide[2], to[0] * wide[1] - to[1] * wide[0]};
            if (c[0] * normal[0] + c[1] * normal[1] + c[2] * normal[2] > 0) {
                origin[w] = 1;
                wide[w] = -1;
            }
            int at = w == 0 ? x : w == 1 ? y : z;
            if (out == null) out = new ArrayList<>();
            double most = d.kind == Strain.TEAR ? d.depth : Math.min(1.2, 0.4 + 0.5 * d.depth);
            out.add(new Edge(face, side, Fringe.leaves(origin, wide, to, normal, wide[w] > 0 ? at : -at - 1, 31L * face + 7L * side, d.seed, most)));
        }
        return out == null ? NONE : out;
    }
}
