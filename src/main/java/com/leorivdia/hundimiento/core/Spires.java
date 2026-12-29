package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Chimeneas, mastiles y todo lo que se levanta sobre un pie estrecho. Se recorre el barco de arriba abajo, capa a capa: lo que durante muchas capas
 * es delgado y de pronto se ensancha es una torre, y ahi donde se ensancha esta su pie.
 */
public final class Spires {
    /** Celdas de una torre de arriba abajo, la capa de su pie, lo que mide de alto y de ancho en el pie, y si es un tubo hueco. */
    public record Spire(int[] cells, int foot, int height, int girth, boolean hollow) {
    }

    private static final int MAX_CELLS = 6000, MOST = 12;

    /** Lo que ocupa una torre en cada capa, desde arriba: ancho y largo, bloques y uno de ellos. */
    private static final class Column {
        int[] slim = new int[16], wide = new int[16], count = new int[16], seed = new int[16];
        int top, size;
        boolean hull;

        void add(int[] box) {
            if (size == wide.length) {
                slim = Arrays.copyOf(slim, size * 2);
                wide = Arrays.copyOf(wide, size * 2);
                count = Arrays.copyOf(count, size * 2);
                seed = Arrays.copyOf(seed, size * 2);
            }
            int a = box[1] - box[0] + 1, b = box[3] - box[2] + 1;
            slim[size] = Math.min(a, b);
            wide[size] = Math.max(a, b);
            count[size] = box[5];
            seed[size++] = box[4];
        }
    }

    private Spires() {
    }

    private static boolean matter(HullGrid g, int i) {
        return g.solid[i] != 0 || g.mask[i] != HullGrid.OPEN;
    }

    public static List<Spire> find(HullGrid g) {
        int nx = g.nx, nz = g.nz, layer = nx * nz;
        int[] above = new int[layer], here = new int[layer], queue = new int[layer];
        List<Column> columns = new ArrayList<>();
        int[] parent = new int[64];
        List<int[]> feet = new ArrayList<>();
        columns.add(null);
        for (int y = g.ny - 1; y >= 0; y--) {
            Arrays.fill(here, 0);
            // Lo que ocupa cada torre en esta capa: x0, x1, z0, z1, una celda y cuantas son.
            java.util.HashMap<Integer, int[]> boxes = new java.util.HashMap<>();
            for (int from = 0; from < layer; from++) {
                if (here[from] != 0 || !matter(g, from + layer * y)) continue;
                int head = 0, tail = 0, id = 0, x0 = nx, x1 = 0, z0 = nz, z1 = 0;
                queue[tail++] = from;
                here[from] = -1;
                while (head < tail) {
                    int i = queue[head++], x = i % nx, z = i / nx;
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    z0 = Math.min(z0, z);
                    z1 = Math.max(z1, z);
                    // Dos bloques se sujetan por una cara o una arista.
                    for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                        int u = x + dx, v = z + dz;
                        if (u < 0 || v < 0 || u >= nx || v >= nz) continue;
                        int j = u + nx * v;
                        if (dx == 0 || dz == 0) {
                            int up = above[j];
                            if (up != 0) id = join(columns, parent, feet, id, root(parent, up));
                        }
                        if (here[j] == 0 && matter(g, j + layer * y)) {
                            here[j] = -1;
                            queue[tail++] = j;
                        }
                    }
                }
                if (id == 0) {
                    id = columns.size();
                    if (id == parent.length) parent = Arrays.copyOf(parent, id * 2);
                    parent[id] = id;
                    Column c = new Column();
                    c.top = y;
                    columns.add(c);
                }
                for (int k = 0; k < tail; k++) here[queue[k]] = id;
                int[] box = boxes.get(id);
                if (box == null) boxes.put(id, new int[]{x0, x1, z0, z1, from + layer * y, tail});
                else grow(box, x0, x1, z0, z1, tail);
            }
            // Dos trozos que parecian distintos pueden haberse unido mas adelante en esta misma capa.
            java.util.HashMap<Integer, int[]> joined = new java.util.HashMap<>();
            for (var e : boxes.entrySet()) {
                int[] b = e.getValue(), old = joined.get(root(parent, e.getKey()));
                if (old == null) joined.put(root(parent, e.getKey()), b);
                else grow(old, b[0], b[1], b[2], b[3], b[5]);
            }
            for (var e : joined.entrySet()) {
                Column c = columns.get(e.getKey());
                if (!c.hull) c.add(e.getValue());
            }
            int[] swap = above;
            above = here;
            here = swap;
        }
        for (int id = 1; id < columns.size(); id++) if (parent[id] == id) measure(columns.get(id), feet);

        List<Spire> found = new ArrayList<>();
        for (int[] foot : feet) {
            Spire s = gather(g, foot);
            if (s != null) found.add(s);
        }
        // Primero las mayores: un mastil con dos puntas es una sola torre.
        found.sort(Comparator.comparingInt((Spire s) -> s.cells.length).reversed());
        java.util.BitSet taken = new java.util.BitSet();
        List<Spire> out = new ArrayList<>();
        for (Spire s : found) {
            if (out.size() >= MOST) break;
            if (taken.get(s.cells[s.cells.length - 1])) continue;
            for (int i : s.cells) taken.set(i);
            out.add(s);
        }
        return out;
    }

    private static void grow(int[] box, int x0, int x1, int z0, int z1, int count) {
        box[5] += count;
        box[0] = Math.min(box[0], x0);
        box[1] = Math.max(box[1], x1);
        box[2] = Math.min(box[2], z0);
        box[3] = Math.max(box[3], z1);
    }

    private static int root(int[] parent, int id) {
        while (parent[id] != id) id = parent[id] = parent[parent[id]];
        return id;
    }

    /** Se encuentran dos torres: las que ya eran altas acaban aqui, y lo que sigue hacia abajo empieza de cero. Un farol o un remate no cuenta. */
    private static int join(List<Column> columns, int[] parent, List<int[]> feet, int one, int two) {
        if (one == 0) return two;
        one = root(parent, one);
        if (one == two) return one;
        Column a = columns.get(one), b = columns.get(two);
        if (b.hull || !a.hull && b.size > a.size) {
            int id = one;
            one = two;
            two = id;
            Column c = a;
            a = b;
            b = c;
        }
        parent[two] = one;
        if (b.size >= 4 || a.hull) {
            measure(b, feet);
            if (!a.hull) {
                measure(a, feet);
                a.size = 0;
            }
        }
        return one;
    }

    /** Busca el pie de una torre: la ultima capa antes de que se ensanche y ya no vuelva a estrecharse. */
    private static void measure(Column c, List<int[]> feet) {
        if (c.hull || c.size < 4) return;
        // Una cofa ensancha una o dos capas nada mas; una verga, una vela o un cable son largos pero delgados.
        int[] slim = below(c.slim, c.size), wide = below(c.wide, c.size);
        int foot = 0;
        for (int k = 1; k < c.size; k++) {
            if (k >= 3 && slim[k] > 1.35 * middle(slim, k) + 1) break;
            if (k >= 3 && slim[k] > 2 && wide[k] > 1.35 * middle(wide, k) + 1) break;
            foot = k;
        }
        int height = foot + 1, girth = slim[foot];
        // Un mastil con sus cables apoya en unos pocos bloques, aunque queden lejos unos de otros.
        boolean rigged = c.count[foot] <= Math.max(4, 1 + height / 2) && height >= 5 && wide[foot] <= 64;
        if (height < Math.max(4, 1.2 * girth) || girth > 16 || !rigged && (wide[foot] > 20 || height < 1.2 * wide[foot])) return;
        feet.add(new int[]{c.seed[foot], height, girth});
    }

    private static int[] below(int[] v, int n) {
        int[] out = new int[n];
        for (int k = 0; k < n; k++) out[k] = Math.min(v[k], Math.min(k + 1 < n ? v[k + 1] : Integer.MAX_VALUE, k + 2 < n ? v[k + 2] : Integer.MAX_VALUE));
        return out;
    }

    private static int middle(int[] v, int n) {
        int[] sorted = Arrays.copyOf(v, n);
        Arrays.sort(sorted);
        return sorted[n / 2];
    }

    /** Todo lo que se sostiene sobre ese pie, de arriba abajo. */
    private static Spire gather(HullGrid g, int[] foot) {
        int layer = g.nx * g.nz, low = foot[0] / layer;
        java.util.BitSet seen = new java.util.BitSet();
        int[] cells = new int[256];
        int head = 0, tail = 0;
        cells[tail++] = foot[0];
        seen.set(foot[0]);
        while (head < tail) {
            int i = cells[head++], y = i / layer, z = i % layer / g.nx, x = i % g.nx;
            for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int s = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (s == 0 || s == 3 || y + dy < low || y + dy >= g.ny || z + dz < 0 || z + dz >= g.nz || x + dx < 0 || x + dx >= g.nx) continue;
                int j = i + dx + g.nx * dz + layer * dy;
                if (seen.get(j) || !matter(g, j)) continue;
                seen.set(j);
                if (tail >= MAX_CELLS) return null;
                if (tail == cells.length) cells = Arrays.copyOf(cells, tail * 2);
                cells[tail++] = j;
            }
        }
        if (tail < 5) return null;
        cells = Arrays.copyOf(cells, tail);
        // De arriba abajo: la numeracion ya va por capas.
        Arrays.sort(cells);
        for (int a = 0, b = tail - 1; a < b; a++, b--) {
            int t = cells[a];
            cells[a] = cells[b];
            cells[b] = t;
        }
        return new Spire(cells, low, foot[1], foot[2], hollow(g, cells, low, foot));
    }

    /** Si la mitad de sus capas son un anillo con el centro vacio. */
    private static boolean hollow(HullGrid g, int[] cells, int low, int[] foot) {
        if (foot[2] < 3) return false;
        int layer = g.nx * g.nz, empty = 0;
        for (int y = low; y < low + foot[1]; y++) {
            int x0 = Integer.MAX_VALUE, x1 = -1, z0 = Integer.MAX_VALUE, z1 = -1, n = 0;
            for (int i : cells) {
                if (i / layer != y) continue;
                n++;
                x0 = Math.min(x0, i % g.nx);
                x1 = Math.max(x1, i % g.nx);
                z0 = Math.min(z0, i % layer / g.nx);
                z1 = Math.max(z1, i % layer / g.nx);
            }
            if (n > 0 && !matter(g, (x0 + x1) / 2 + g.nx * ((z0 + z1) / 2) + layer * y)) empty++;
        }
        return empty * 2 > foot[1];
    }
}
