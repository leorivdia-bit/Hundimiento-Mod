package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Divide el interior de un barco en salas.
 * <p>
 * Trabaja cubierta a cubierta: en cada capa, lo que el exterior no alcanza en horizontal esta encerrado por el casco,
 * asi que un casco sin techo tambien cuenta. Despues une capas en vertical, salvo donde un mamparo termina o donde solo
 * hay una escotilla; alli quedan salas distintas comunicadas por un hueco. El coste es lineal en el numero de celdas.
 */
public final class HullAnalyzer {
    private static final int EXT = 0;
    private static final int NONE = -1;
    private static final int PORTAL = -2;
    /** Un hueco de hasta este ancho en una pared separa dos salas. */
    private static final int MAX_DOORWAY = 3;
    private static final int MAX_ROOMS = 65000;

    private final HullGrid g;
    private final byte[] mask;
    private final int nx, ny, nz, layer;
    private final BitSet portals = new BitSet();
    private final int[] comp;
    private int[] parent = new int[1024];
    private int[] compArea = new int[1024];
    private int comps = 1;

    private HullAnalyzer(HullGrid grid) {
        this.g = grid;
        this.mask = grid.mask;
        this.nx = grid.nx;
        this.ny = grid.ny;
        this.nz = grid.nz;
        this.layer = nx * nz;
        this.comp = new int[mask.length];
    }

    public static HullLayout analyze(HullGrid grid) {
        return new HullAnalyzer(grid).run();
    }

    private boolean open(int a, int b, int d) {
        return (mask[a] >> d & 1) != 0 && (mask[b] >> (d ^ 1) & 1) != 0;
    }

    private HullLayout run() {
        findPortals();
        Arrays.fill(comp, NONE);
        int[] queue = new int[layer];
        for (int y = 0; y < ny; y++) labelLayer(y, queue);
        for (int i = portals.nextSetBit(0); i >= 0; i = portals.nextSetBit(i + 1)) comp[i] = PORTAL;
        airOut();

        HashMap<Long, int[]> contacts = verticalContacts();
        mergeLayers(contacts);
        absorbTinyRooms(contacts);

        // Identificadores definitivos.
        int[] id = new int[comps];
        int rooms = 0;
        // Todo lo que no es exterior recibe sala, por pequeno que sea: un rincon sin sala pasaria por mar abierto
        // e inundaria a sus vecinas sin que hubiera ningun hueco.
        for (int c = 1; c < comps; c++) {
            int root = find(c);
            if (id[root] == 0) id[root] = rooms < MAX_ROOMS ? ++rooms : MAX_ROOMS;
        }
        short[] labels = new short[mask.length];
        int[] roomCells = new int[rooms + 1];
        for (int i = 0; i < comp.length; i++) {
            if (comp[i] > 0) {
                int r = id[find(comp[i])];
                labels[i] = (short) r;
                if (r != 0) roomCells[r]++;
            }
        }

        Openings openings = new Openings();
        BitSet live = resolvePortals(labels, roomCells, openings);
        directOpenings(labels, openings);
        crackOpenings(labels, openings);
        return build(labels, roomCells, openings, live);
    }

    // ---------------------------------------------------------------- puertas y huecos

    private void findPortals() {
        portals.or(g.breaches);
        for (int i = 0; i < mask.length; i++) {
            if ((mask[i] & HullGrid.DOOR) != 0) portals.set(i);
        }
        for (int i = portals.nextSetBit(0); i >= 0; i = portals.nextSetBit(i + 1)) {
            if (mask[i] == 0) portals.clear(i);
        }
        for (int y = 1; y < ny - 1; y++) {
            for (int z = 1; z < nz - 1; z++) scanDoorways(g.index(1, y, z), nx - 2, 1, nx);
            for (int x = 1; x < nx - 1; x++) scanDoorways(g.index(x, y, 1), nz - 2, nx, 1);
        }
    }

    /** Busca pasos estrechos: tramos cortos entre dos bloques, en una pared de un bloque de grosor. */
    private void scanDoorways(int start, int length, int step, int across) {
        int runStart = -1;
        for (int k = 0; k < length; k++) {
            int i = start + k * step;
            boolean solid = mask[i] == 0;
            if (solid) {
                if (runStart >= 0) {
                    int width = k - runStart;
                    if (width > 0 && width <= MAX_DOORWAY) markDoorway(start + runStart * step, width, step, across);
                }
                runStart = k + 1;
            } else if (runStart < 0) {
                continue;
            }
        }
    }

    private void markDoorway(int first, int width, int step, int across) {
        int left = first - step, right = first + width * step;
        for (int side = -1; side <= 1; side += 2) {
            int o = side * across;
            for (int k = 0; k < width; k++) {
                if (mask[first + k * step + o] == 0) return;
            }
            // A los dos lados del paso, el espacio debe ensancharse; si no, es un pasillo o el final de la proa.
            if (mask[left + o] == 0 || mask[right + o] == 0) return;
        }
        for (int k = 0; k < width; k++) portals.set(first + k * step);
    }

    // ---------------------------------------------------------------- capas

    private void labelLayer(int y, int[] queue) {
        int base = y * layer;
        // El margen de la rejilla es siempre exterior.
        comp[base] = EXT;
        flood(base, EXT, queue);
        for (int i = base; i < base + layer; i++) {
            if (comp[i] != NONE || mask[i] == 0 || portals.get(i)) continue;
            int c = newComp();
            comp[i] = c;
            compArea[c] = flood(i, c, queue);
        }
    }

    /**
     * Un sitio al que ya le falta mas pared de la que le queda no es una sala con un boquete, es mar abierto: el hueco que deja una
     * chimenea caida o un camarote reventado. Si se tomara por sala, el mar se veria cortado con la forma de lo que hubo ahi.
     */
    private void airOut() {
        // Solo cuentan los boquetes a los que de verdad llega el mar.
        BitSet sea = new BitSet();
        int[] offsets = {-1, 1, -layer, layer, -nx, nx};
        int[] stack = new int[64];
        int top = 0;
        for (int i = g.breaches.nextSetBit(0); i >= 0; i = g.breaches.nextSetBit(i + 1)) {
            if (comp[i] != PORTAL) continue;
            for (int d = 0; d < 6; d++) {
                int j = i + offsets[d];
                if (j < 0 || j >= comp.length || comp[j] != EXT || !open(i, j, d)) continue;
                sea.set(i);
                if (top == stack.length) stack = Arrays.copyOf(stack, top * 2);
                stack[top++] = i;
                break;
            }
        }
        while (top > 0) {
            int i = stack[--top];
            for (int d = 0; d < 6; d++) {
                int j = i + offsets[d];
                if (j < 0 || j >= comp.length || comp[j] != PORTAL || sea.get(j) || !g.breaches.get(j) || !open(i, j, d)) continue;
                sea.set(j);
                if (top == stack.length) stack = Arrays.copyOf(stack, top * 2);
                stack[top++] = j;
            }
        }
        int[] wall = new int[comps], gap = new int[comps];
        int[] flat = {0, 1, 4, 5};
        boolean any = false;
        for (int i = sea.nextSetBit(0); i >= 0; i = sea.nextSetBit(i + 1)) {
            for (int d : flat) {
                int j = i + offsets[d];
                if (j >= 0 && j < comp.length && comp[j] > EXT && open(i, j, d)) any |= ++gap[comp[j]] > 3;
            }
        }
        if (!any) return;
        for (int i = nx; i < comp.length - nx; i++) {
            if (comp[i] > EXT && gap[comp[i]] > 3) for (int d : flat) if (mask[i + offsets[d]] == 0) wall[comp[i]]++;
        }
        for (int i = 0; i < comp.length; i++) {
            int c = comp[i];
            if (c > EXT && gap[c] > 3 && gap[c] > 1.3 * wall[c]) comp[i] = EXT;
        }
    }

    private int flood(int start, int c, int[] queue) {
        int head = 0, tail = 0, base = start / layer * layer;
        queue[tail++] = start;
        while (head < tail) {
            int i = queue[head++];
            int local = i - base;
            int x = local % nx, z = local / nx;
            if (x > 0) tail = visit(i, i - 1, 0, c, queue, tail);
            if (x < nx - 1) tail = visit(i, i + 1, 1, c, queue, tail);
            if (z > 0) tail = visit(i, i - nx, 4, c, queue, tail);
            if (z < nz - 1) tail = visit(i, i + nx, 5, c, queue, tail);
        }
        return tail;
    }

    private int visit(int from, int to, int d, int c, int[] queue, int tail) {
        if (comp[to] != NONE || !open(from, to, d) || portals.get(to)) return tail;
        comp[to] = c;
        queue[tail] = to;
        return tail + 1;
    }

    private int newComp() {
        if (comps == parent.length) {
            parent = Arrays.copyOf(parent, comps * 2);
            compArea = Arrays.copyOf(compArea, comps * 2);
        }
        parent[comps] = comps;
        return comps++;
    }

    private int find(int c) {
        while (parent[c] != c) {
            parent[c] = parent[parent[c]];
            c = parent[c];
        }
        return c;
    }

    // ---------------------------------------------------------------- union vertical

    private static long key(int lower, int upper) {
        return (long) lower << 32 | upper;
    }

    private HashMap<Long, int[]> verticalContacts() {
        HashMap<Long, int[]> map = new HashMap<>();
        long lastKey = -1;
        int run = 0;
        for (int i = 0; i + layer < comp.length; i++) {
            int a = comp[i], b = comp[i + layer];
            if (a < 0 || b < 0 || a == EXT && b == EXT || !open(i, i + layer, 3)) continue;
            long k = key(a, b);
            if (k != lastKey) {
                if (run > 0) map.computeIfAbsent(lastKey, q -> new int[1])[0] += run;
                lastKey = k;
                run = 0;
            }
            run++;
        }
        if (run > 0) map.computeIfAbsent(lastKey, q -> new int[1])[0] += run;
        return map;
    }

    private void mergeLayers(HashMap<Long, int[]> contacts) {
        // Para cada componente, cuantos inferiores importantes tiene: dos o mas significa que ahi acaba un mamparo.
        int[] important = new int[comps];
        for (Map.Entry<Long, int[]> e : contacts.entrySet()) {
            int lower = (int) (e.getKey() >> 32), upper = (int) (long) e.getKey();
            if (lower != EXT && upper != EXT && isImportant(lower, upper)) important[upper]++;
        }
        for (Map.Entry<Long, int[]> e : contacts.entrySet()) {
            int lower = (int) (e.getKey() >> 32), upper = (int) (long) e.getKey();
            if (lower == EXT || upper == EXT) continue;
            // Si casi todo el techo de la capa inferior es macizo, lo que las une es una escotilla.
            if (e.getValue()[0] * 2 < compArea[lower]) continue;
            if (important[upper] <= 1 || !isImportant(lower, upper)) parent[find(lower)] = find(upper);
        }
    }

    private boolean isImportant(int lower, int upper) {
        return compArea[lower] >= 9 || compArea[lower] * 10 >= compArea[upper];
    }

    private void absorbTinyRooms(HashMap<Long, int[]> contacts) {
        int[] cells = new int[comps];
        for (int c = 1; c < comps; c++) cells[find(c)] += compArea[c];
        for (Map.Entry<Long, int[]> e : contacts.entrySet()) {
            int lower = (int) (e.getKey() >> 32), upper = (int) (long) e.getKey();
            if (lower == EXT || upper == EXT) continue;
            int a = find(lower), b = find(upper);
            if (a == b) continue;
            int small = cells[a] <= cells[b] ? a : b, big = small == a ? b : a;
            if (cells[small] < 8 && cells[big] >= cells[small] * 2) {
                parent[small] = big;
                cells[big] += cells[small];
            }
        }
    }

    // ---------------------------------------------------------------- huecos

    /** Agrupa los pasos contiguos, los asigna a una sala y crea los huecos que unen las zonas que tocan. */
    private BitSet resolvePortals(short[] labels, int[] roomCells, Openings openings) {
        BitSet live = new BitSet();
        BitSet seen = new BitSet();
        int[] stack = new int[64];
        int[] offsets = {-1, 1, -layer, layer, -nx, nx};
        for (int s = portals.nextSetBit(0); s >= 0; s = portals.nextSetBit(s + 1)) {
            if (seen.get(s)) continue;
            int top = 0, count = 0;
            int[] cluster = new int[16];
            stack[top++] = s;
            seen.set(s);
            TreeMap<Integer, int[]> touch = new TreeMap<>(); // sala -> {caras, cara0, dir0, ...}
            while (top > 0) {
                int i = stack[--top];
                if (count == cluster.length) cluster = Arrays.copyOf(cluster, count * 2);
                cluster[count++] = i;
                for (int d = 0; d < 6; d++) {
                    int n = i + offsets[d];
                    if (n < 0 || n >= mask.length || !open(i, n, d)) continue;
                    if (portals.get(n)) {
                        if (!seen.get(n)) {
                            seen.set(n);
                            if (top == stack.length) stack = Arrays.copyOf(stack, top * 2);
                            stack[top++] = n;
                        }
                        continue;
                    }
                    int room = labels[n] & 0xFFFF;
                    int[] list = touch.get(room);
                    if (list == null) list = new int[]{0, 0, 0, 0, 0, 0, 0};
                    int at = 1 + list[0] * 2;
                    if (at + 1 >= list.length) list = Arrays.copyOf(list, list.length * 2 + 1);
                    list[at] = i;
                    list[at + 1] = d;
                    list[0]++;
                    touch.put(room, list);
                }
            }
            int owner = 0, best = 0;
            for (Map.Entry<Integer, int[]> e : touch.entrySet()) {
                if (e.getKey() != 0 && e.getValue()[0] > best) {
                    best = e.getValue()[0];
                    owner = e.getKey();
                }
            }
            if (owner != 0) {
                for (int k = 0; k < count; k++) labels[cluster[k]] = (short) owner;
                roomCells[owner] += count;
            }
            if (touch.size() < 2) continue;
            for (int k = 0; k < count; k++) live.set(cluster[k]);
            Integer[] ids = touch.keySet().toArray(new Integer[0]);
            for (int a = 0; a < ids.length; a++) {
                for (int b = a + 1; b < ids.length; b++) {
                    // Con muchas salas alrededor basta con unirlas todas a la primera.
                    if (ids.length > 5 && a > 0) break;
                    int[] la = touch.get(ids[a]), lb = touch.get(ids[b]);
                    boolean useA = la[0] <= lb[0];
                    int[] faces = useA ? la : lb;
                    for (int k = 0; k < faces[0]; k++) {
                        int cell = faces[1 + k * 2], d = faces[2 + k * 2];
                        // La direccion apunta hacia la sala cuyas caras se usan.
                        int toB = ((d & 1) == 1 ? 1 : -1) * (useA ? -1 : 1);
                        openings.add(ids[a], ids[b], cell, d, toB, 4);
                    }
                }
            }
        }
        live.and(g.breaches);
        return live;
    }

    /** Contactos directos entre salas de distinta altura, o de una sala abierta con el exterior. */
    private void directOpenings(short[] labels, Openings openings) {
        for (int i = 0; i + layer < labels.length; i++) {
            int a = labels[i] & 0xFFFF, b = labels[i + layer] & 0xFFFF;
            if (a == b || portals.get(i) || portals.get(i + layer) || !open(i, i + layer, 3)) continue;
            if (a < b) openings.add(a, b, i, 3, 1, 8);
            else openings.add(b, a, i, 3, -1, 8);
        }
    }

    /** Una chapa agrietada comunica lo que tenga a sus dos lados por una rendija. Con doble casco no entra agua. */
    private void crackOpenings(short[] labels, Openings openings) {
        int[] offsets = {1, layer, nx};
        for (Map.Entry<Integer, Float> e : g.cracks.entrySet()) {
            int i = e.getKey();
            if (mask[i] != 0) {
                doorLeak(labels, openings, i, e.getValue());
                continue;
            }
            for (int ax = 0; ax < 3; ax++) {
                int before = i - offsets[ax], after = i + offsets[ax];
                if (before < 0 || after >= mask.length || mask[before] == 0 || mask[after] == 0) continue;
                int a = labels[before] & 0xFFFF, b = labels[after] & 0xFFFF;
                if (a == b) continue;
                openings.add(Math.min(a, b), Math.max(a, b), i, ax * 2, a < b ? 1 : -1, 4, e.getValue());
            }
        }
    }

    /** Una puerta cerrada que ya cede deja pasar agua por las juntas de su hoja. */
    private void doorLeak(short[] labels, Openings openings, int i, float area) {
        int[] offsets = {-1, 1, -layer, layer, -nx, nx};
        int a = labels[i] & 0xFFFF;
        for (int d = 0; d < 6; d++) {
            int n = i + offsets[d];
            if (n < 0 || n >= mask.length || mask[n] == 0 || open(i, n, d)) continue;
            int b = labels[n] & 0xFFFF;
            if (a != b) openings.add(Math.min(a, b), Math.max(a, b), i, d, (d & 1) == 1 == a < b ? 1 : -1, 4, area);
        }
    }

    /** Junta las caras de cada hueco en grupos pequenos con su area, centro y tamano. */
    private final class Openings {
        final HashMap<OpeningKey, double[]> groups = new HashMap<>();

        void add(int a, int b, int cell, int d, int dir, int group) {
            add(a, b, cell, d, dir, group, 0);
        }

        /** Con crack > 0 es una grieta de esa area en mitad del bloque; si no, una cara abierta entera. */
        void add(int a, int b, int cell, int d, int dir, int group, float crack) {
            int y = cell / layer, rest = cell % layer;
            int z = rest / nx, x = rest % nx;
            int ax = d == 0 || d == 1 ? 0 : d == 2 || d == 3 ? 1 : 2;
            double fx = x + 0.5, fy = y + 0.5, fz = z + 0.5;
            double half = crack > 0 ? 0 : (d & 1) == 1 ? 0.5 : -0.5;
            if (ax == 0) fx += half;
            else if (ax == 1) fy += half;
            else fz += half;
            double[] m = groups.computeIfAbsent(
                    new OpeningKey(a, b, ax, dir, x / group, y / group, z / group, crack > 0), k -> new double[8]);
            m[0]++;
            m[7] += crack > 0 ? crack : 1;
            m[1] += fx;
            m[2] += fy;
            m[3] += fz;
            m[4] += fx * fx;
            m[5] += fy * fy;
            m[6] += fz * fz;
        }
    }

    private record OpeningKey(int a, int b, int axis, int dir, int x, int y, int z, boolean crack) implements Comparable<OpeningKey> {
        @Override
        public int compareTo(OpeningKey o) {
            int c = Integer.compare(a, o.a);
            if (c == 0) c = Integer.compare(b, o.b);
            if (c == 0) c = Integer.compare(axis, o.axis);
            if (c == 0) c = Integer.compare(dir, o.dir);
            if (c == 0) c = Integer.compare(y, o.y);
            if (c == 0) c = Integer.compare(z, o.z);
            if (c == 0) c = Integer.compare(x, o.x);
            return c != 0 ? c : Boolean.compare(crack, o.crack);
        }
    }

    // ---------------------------------------------------------------- resumen

    private HullLayout build(short[] labels, int[] roomCells, Openings openings, BitSet live) {
        TreeMap<OpeningKey, double[]> sorted = new TreeMap<>(openings.groups);
        int n = sorted.size(), k = 0;
        int[] oa = new int[n], ob = new int[n];
        byte[] axis = new byte[n], dir = new byte[n];
        boolean[] crack = new boolean[n];
        float[][] o = new float[7][n];
        for (Map.Entry<OpeningKey, double[]> e : sorted.entrySet()) {
            OpeningKey key = e.getKey();
            double[] m = e.getValue();
            oa[k] = key.a;
            ob[k] = key.b;
            axis[k] = (byte) key.axis;
            dir[k] = (byte) key.dir;
            crack[k] = key.crack;
            o[0][k] = (float) m[7];
            for (int d = 0; d < 3; d++) {
                double mean = m[1 + d] / m[0];
                double var = m[4 + d] / m[0] - mean * mean + (key.axis == d ? 0 : 1.0 / 12);
                o[1 + d][k] = (float) mean;
                o[4 + d][k] = (float) Math.sqrt(3 * Math.max(0, var));
            }
            k++;
        }
        return new HullLayout(g.ox, g.oy, g.oz, nx, ny, nz, labels, roomCells.length - 1, oa, ob, o, axis, dir, crack, live, new SolidBricks(g));
    }
}
