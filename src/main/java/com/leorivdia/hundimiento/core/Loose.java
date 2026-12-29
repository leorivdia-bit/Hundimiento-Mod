package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Trozos que se han quedado en el aire al arrugarse el casco, como el remate de una chimenea cuya base se ha aplastado. Caen enteros
 * hasta apoyarse en lo que tengan debajo; si no hay nada, se van al fondo.
 */
public final class Loose {
    /** Celdas de un trozo y cuantos bloques baja; -1 si no tiene nada debajo. */
    public record Drop(int[] cells, int steps) {
    }

    private Loose() {
    }

    /** down es el salto de indice que baja un bloque, y axis y sense el eje vertical del barco. Dos bloques se sujetan por una cara o una arista. */
    public static List<Drop> find(HullGrid g, int axis, int sense) {
        int nx = g.nx, ny = g.ny, nz = g.nz, layer = nx * nz;
        int[] part = new int[g.mask.length];
        for (int i = 0; i < part.length; i++) part[i] = g.solid[i] != 0 || g.mask[i] != HullGrid.OPEN ? -1 : 0;
        int[] near = new int[18];
        int n = 0;
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int s = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
            if (s == 1 || s == 2) near[n++] = dx + nx * dz + layer * dy;
        }
        // La rejilla lleva margen vacio alrededor, asi que ningun vecino se sale.
        List<int[]> loose = split(part, near, -1, 1);
        // Lo que solo cuelga de una esquina tampoco se sostiene: primero se separa por caras y luego se cuentan las aristas.
        int[] faces = part.clone();
        for (int[] cells : loose) for (int i : cells) faces[i] = 0;
        for (int i = 0; i < faces.length; i++) if (faces[i] != 0) faces[i] = -1;
        List<int[]> bits = new ArrayList<>();
        for (int[] cells : split(faces, new int[]{1, -1, nx, -nx, layer, -layer}, -1, 1)) if (cells.length <= 24) bits.add(cells);
        // Una pluma de carga o un cable hechos de tramos en diagonal solo se sujetan por sus puntas: si una queda al aire, caen todos, uno detras de otro.
        for (boolean again = true; again; ) {
            again = false;
            for (var it = bits.iterator(); it.hasNext(); ) {
                int[] cells = it.next();
                int mine = faces[cells[0]], other = 0, links = 0;
                boolean two = false;
                for (int i : cells) for (int d : near) {
                    int j = i + d;
                    if (j < 0 || j >= faces.length || faces[j] == 0 || faces[j] == mine) continue;
                    links++;
                    two |= other != 0 && other != faces[j];
                    other = faces[j];
                }
                if (two || links > 3) continue;
                loose.add(cells);
                for (int i : cells) faces[i] = 0;
                it.remove();
                again = true;
            }
        }
        List<Drop> out = new ArrayList<>();
        if (loose.isEmpty()) return out;
        int hull = 1, down = -sense * (axis == 0 ? 1 : axis == 1 ? layer : nx);
        // Primero los de mas abajo: los de arriba pueden apoyarse en ellos.
        loose.sort(Comparator.comparingInt(cells -> lowest(cells, axis, sense, nx, layer)));
        for (int[] cells : loose) {
            for (int i : cells) part[i] = 0;
            int steps = 0;
            boolean held = false, lost = false;
            while (!held && !lost) {
                for (int i : cells) {
                    int next = i + down * (steps + 1), t = axis == 0 ? next % nx : axis == 1 ? next / layer : next % layer / nx, size = axis == 0 ? nx : axis == 1 ? ny : nz;
                    if (next < 0 || next >= part.length || sense > 0 && t <= 0 || sense < 0 && t >= size - 1) lost = true;
                    else if (part[next] != 0) held = true;
                    if (held) break;
                }
                if (!held && !lost) steps++;
            }
            if (!held) steps = -1;
            else for (int i : cells) part[i + down * steps] = hull;
            out.add(new Drop(cells, steps));
        }
        return out;
    }

    /** Separa las celdas marcadas en trozos unidos y los numera desde first. Devuelve todos menos el mayor. */
    private static List<int[]> split(int[] part, int[] near, int mark, int first) {
        List<int[]> parts = new ArrayList<>();
        int[] queue = new int[1024];
        int largest = 0;
        for (int from = 0; from < part.length; from++) {
            if (part[from] != mark) continue;
            int id = first + parts.size(), head = 0, tail = 0;
            part[from] = id;
            queue[tail++] = from;
            while (head < tail) {
                int i = queue[head++];
                for (int d : near) {
                    int j = i + d;
                    if (j < 0 || j >= part.length || part[j] != mark) continue;
                    part[j] = id;
                    if (tail == queue.length) queue = Arrays.copyOf(queue, tail * 2);
                    queue[tail++] = j;
                }
            }
            parts.add(Arrays.copyOf(queue, tail));
            if (tail > parts.get(largest).length) largest = parts.size() - 1;
        }
        if (!parts.isEmpty()) parts.remove(largest);
        return parts;
    }

    private static int lowest(int[] cells, int axis, int sense, int nx, int layer) {
        int low = Integer.MAX_VALUE;
        for (int i : cells) low = Math.min(low, sense * (axis == 0 ? i % nx : axis == 1 ? i / layer : i % layer / nx));
        return low;
    }
}
