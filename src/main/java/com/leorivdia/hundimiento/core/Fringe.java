package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;

/**
 * El borde de una chapa rota. Una plancha no se parte en cubos: queda en dientes y lenguas, cortadas por las costuras, unas largas y otras cortas, unas dobladas
 * hacia dentro y otras hacia fuera, como en la rotura del Britannic. Cada cuarto de bloque del borde es una tira que sigue la chapa hacia el hueco; las tiras
 * de una misma lengua se doblan juntas, y entre lengua y lengua queda el corte.
 */
public final class Fringe {
    /**
     * Una carita del borde: cuatro puntos en coordenadas del bloque; u, de 0 a 1 a lo ancho del bloque; v, bloques que se ha alejado del borde. origin, wide y out dicen donde
     * estaria cada punto si la chapa siguiera plana: de ahi sale su color.
     */
    public record Leaf(double[][] p, double u0, double u1, double v0, double v1, boolean front, double[] origin, double[] wide, double[] out) {
        private int corner(int i) {
            return front ? i : 3 - i;
        }

        public double u(int i) {
            int c = corner(i);
            return c == 0 || c == 3 ? u0 : u1;
        }

        public double v(int i) {
            return corner(i) < 2 ? v0 : v1;
        }

        public double[] flat(int i) {
            double[] q = new double[3];
            for (int k = 0; k < 3; k++) q[k] = origin[k] + u(i) * wide[k] + v(i) * out[k];
            return q;
        }
    }

    private Fringe() {
    }

    /**
     * Las lenguas de un borde. origin y wide son la esquina y el ancho del canto en coordenadas del bloque, out hacia el hueco y normal hacia fuera del casco, los tres de
     * un bloque de largo. at es el sitio del canto a lo largo del borde, en bloques, y line distingue un borde de otro. most es lo que puede medir una lengua.
     */
    public static List<Leaf> leaves(double[] origin, double[] wide, double[] out, double[] normal, long at, long line, int seed, double most) {
        List<Leaf> list = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            long strip = 4 * at + k;
            // La lengua a la que pertenece: de tres a once cuartos de ancho, cortadas casi siempre donde hay costura.
            long tongue = tongue(strip, line, seed);
            double from = start(tongue), to = start(tongue + 1), mid = (from + to) / 2, broad = Math.min(1, (to - from) / 6);
            // Una tira estrecha no se sostiene: las largas son las anchas.
            double lot = Strain.hash(tongue, line, seed + 1), long_ = lot < 0.2 ? 0.14 : (lot < 0.6 ? 0.3 + 0.5 * Strain.hash(tongue, line, seed + 2) : 0.8 + 0.9 * Strain.hash(tongue, line, seed + 3)) * broad, part = (strip + 0.5 - mid) / Math.max(1, to - from) * 2;
            // Acaban en punta torcida: un lado llega mas lejos que el otro.
            double lean = 0.8 * (Strain.hash(tongue, line, seed + 4) - 0.5), tip = Math.max(0.12, 1 - 0.75 * Math.pow(Math.abs(part - lean), 1.3));
            double length = Math.min(most, long_ * tip * most / 1.4) * (0.85 + 0.3 * Strain.hash(strip, line, seed + 5));
            // Hacia donde se dobla: la mayoria hacia fuera, algunas hacia dentro, y unas pocas ni se inmutan.
            double way = Strain.hash(tongue, line, seed + 6), curl = way < 0.25 ? 0.1 : way < 0.72 ? 0.25 + 0.95 * Strain.hash(tongue, line, seed + 7) : -0.25 - 0.75 * Strain.hash(tongue, line, seed + 7);
            int steps = Math.max(1, (int) Math.ceil(length / 0.25));
            double[][] prev = edge(origin, wide, normal, k, 0, 0, out, 0);
            double angle = 0, along = 0, lift = 0, done = 0;
            for (int s = 0; s < steps; s++) {
                double d = Math.min(0.25, length - done);
                angle += curl * d;
                along += d * Math.cos(angle);
                lift += d * Math.sin(angle);
                // Se estrecha hacia la punta.
                double slim = s == steps - 1 ? 0.35 : 0;
                double[][] next = edge(origin, wide, normal, k, along, lift, out, slim);
                double[][] p = {prev[0], prev[1], next[1], next[0]};
                list.add(new Leaf(p, k / 4.0, (k + 1) / 4.0, done, done + d, true, origin, wide, out));
                list.add(new Leaf(new double[][]{p[3], p[2], p[1], p[0]}, k / 4.0, (k + 1) / 4.0, done, done + d, false, origin, wide, out));
                prev = next;
                done += d;
            }
        }
        return list;
    }

    private static double[][] edge(double[] origin, double[] wide, double[] normal, int k, double along, double lift, double[] out, double slim) {
        double a = (k + 0.5 * slim) / 4, b = (k + 1 - 0.5 * slim) / 4;
        double[] p = new double[3], q = new double[3];
        for (int i = 0; i < 3; i++) {
            double base = origin[i] + along * out[i] + lift * normal[i];
            p[i] = base + a * wide[i];
            q[i] = base + b * wide[i];
        }
        return new double[][]{p, q};
    }

    /** Donde empieza una lengua, en cuartos de bloque. */
    private static double start(long tongue) {
        return 7 * tongue + Math.floor(4.99 * Strain.hash(tongue, 7, 13)) - 2;
    }

    private static long tongue(long strip, long line, int seed) {
        long t = Math.floorDiv(strip, 7L);
        while (start(t) > strip) t--;
        while (start(t + 1) <= strip) t++;
        return t;
    }

    /**
     * Los pedazos que le quedan a un bloque de chapa junto a una rotura: la plancha de fuera, de un cuarto de bloque, y por detras una cuaderna de vez en cuando. face es
     * hacia donde mira la chapa, gap hacia donde queda el hueco, edge los bloques que hay hasta el borde, y rib si en ese bloque hay cuaderna.
     */
    public static long plate(int face, int gap, int edge, boolean rib) {
        if (edge > 2) return Wear.WHOLE;
        int axis = face < 2 ? 1 : face < 4 ? 2 : 0, row = gap < 2 ? 1 : gap < 4 ? 2 : 0, keep = edge < 2 ? 1 : 2;
        long out = 0;
        int[] c = new int[3];
        for (int i = 0; i < 64; i++) {
            c[0] = i & 3;
            c[2] = i >> 2 & 3;
            c[1] = i >> 4;
            int deep = (face & 1) == 1 ? 3 - c[axis] : c[axis];
            if (deep < keep || rib && c[row] == 1) out |= 1L << i;
        }
        return out;
    }
}
