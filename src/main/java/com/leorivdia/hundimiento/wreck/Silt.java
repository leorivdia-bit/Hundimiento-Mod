package com.leorivdia.hundimiento.wreck;

import com.leorivdia.hundimiento.core.Furrow;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * El fondo blando del mar, una altura de arena por columna. Un casco que se hunde en el ocupa su sitio y la arena que habia ahi sale por los lados;
 * donde la pendiente es demasiada, resbala hasta que se sostiene. No se crea ni desaparece arena, solo se aprieta un poco, y las laderas que ya
 * eran empinadas antes de llegar el barco no se tocan.
 */
public final class Silt {
    /** Lee una columna del mundo: la altura del fondo y hasta donde se puede cavar. Devuelve false si no se sabe. */
    public interface Ground {
        boolean read(int x, int z, double[] out);
    }

    /** Las columnas que ocupa un casco. */
    public static final class Print {
        private LongOpenHashSet held = new LongOpenHashSet(), fresh = new LongOpenHashSet();

        public int size() {
            return held.size();
        }

        public LongOpenHashSet columns() {
            return held;
        }
    }

    private static final byte KNOWN = 1, QUEUED = 2, DIRTY = 4, MISSING = 8;
    private static final float OPEN = 1e9f;

    private static final class Tile {
        /** Altura de ahora, la que tenia al principio, hasta donde baja lo blando, lo mas que cabe debajo de un casco, lo que hay encima de uno enterrado, la altura que ya se ve en el mundo, y lo mas alto del casco si la arena podria taparlo. */
        final float[] now = new float[256], first = new float[256], firm = new float[256], cap = new float[256], deck = new float[256], under = new float[256], inner = new float[256], shown = new float[256], crown = new float[256], extra = new float[256];
        final byte[] state = new byte[256];
        long used;
    }

    private final Ground ground;
    private final Long2ObjectOpenHashMap<Tile> tiles = new Long2ObjectOpenHashMap<>();
    private LongArrayList queue = new LongArrayList(), next = new LongArrayList();
    private final LongArrayList dirty = new LongArrayList();
    private final double[] read = new double[2];
    private long lastKey = Long.MIN_VALUE, clock;
    private Tile last;
    private int seed = 17;

    public Silt(Ground ground) {
        this.ground = ground;
    }

    private static long tileKey(int x, int z) {
        return Furrow.key(x >> 4, z >> 4);
    }

    private static int slot(int x, int z) {
        return (x & 15) | (z & 15) << 4;
    }

    private Tile tile(int x, int z) {
        long key = tileKey(x, z);
        if (key == lastKey) return last;
        Tile t = tiles.get(key);
        if (t == null) tiles.put(key, t = new Tile());
        t.used = clock;
        lastKey = key;
        return last = t;
    }

    private boolean known(Tile t, int i, int x, int z) {
        byte s = t.state[i];
        if ((s & KNOWN) != 0) return true;
        if ((s & MISSING) != 0) return false;
        if (!ground.read(x, z, read)) {
            t.state[i] |= MISSING;
            return false;
        }
        t.now[i] = t.first[i] = t.shown[i] = (float) read[0];
        t.firm[i] = (float) Math.min(read[0], read[1]);
        t.cap[i] = OPEN;
        t.deck[i] = -OPEN;
        t.under[i] = OPEN;
        t.crown[i] = OPEN;
        t.state[i] |= KNOWN;
        return true;
    }

    /** Si en esa columna hay casco con arena por encima. Se puede preguntar desde varios hilos mientras nadie lo cambie. */
    public boolean covers(int x, int z) {
        Tile t = tiles.get(tileKey(x, z));
        return t != null && t.deck[slot(x, z)] > -OPEN;
    }

    /** Altura del fondo ahora, o NaN. */
    public double top(int x, int z) {
        Tile t = tile(x, z);
        int i = slot(x, z);
        return known(t, i, x, z) ? t.now[i] : Double.NaN;
    }

    /** Altura que tenia el fondo antes de que nada lo tocara, o NaN. */
    public double first(int x, int z) {
        Tile t = tile(x, z);
        int i = slot(x, z);
        return known(t, i, x, z) ? t.first[i] : Double.NaN;
    }

    /** Hasta donde es blando. */
    public double firm(int x, int z) {
        Tile t = tile(x, z);
        int i = slot(x, z);
        return known(t, i, x, z) ? t.firm[i] : Double.NaN;
    }

    private void touch(Tile t, int i, int x, int z) {
        byte s = t.state[i];
        if ((s & QUEUED) == 0) {
            t.state[i] |= QUEUED;
            next.add(Furrow.key(x, z));
        }
        if (Math.abs(t.now[i] - t.shown[i]) > 0.06f) stain(t, i, x, z);
    }

    private void stain(Tile t, int i, int x, int z) {
        if ((t.state[i] & DIRTY) != 0) return;
        t.state[i] |= DIRTY;
        dirty.add(Furrow.key(x, z));
    }

    private void around(int x, int z) {
        for (int d = 0; d < 4; d++) {
            int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
            Tile t = tile(nx, nz);
            int i = slot(nx, nz);
            if (known(t, i, nx, nz)) touch(t, i, nx, nz);
        }
    }

    /** Si esa columna ya sobresale de todo lo que tiene cerca: esta encerrada entre cascos, no puede resbalar, y si se le echa mas arena se hace una torre. */
    private boolean boxed(int x, int z, float height) {
        // Con una sola vecina igual de alta no vale: dos columnas encerradas a cuatro bloques una de otra se daban permiso para subir las dos sin fin.
        int level = 0, open = 0;
        for (int k = 0; k < 16; k++) {
            int far = k < 8 ? 3 : 7, dx = (k & 7) % 3 - 1, dz = (k & 7) / 3 - 1;
            if (dx == 0 && dz == 0) dx = dz = 1;
            Tile o = tile(x + far * dx, z + far * dz);
            int j = slot(x + far * dx, z + far * dz);
            if (!known(o, j, x + far * dx, z + far * dz) || o.cap[j] < OPEN) continue;
            open++;
            if (o.now[j] > height - 3) level++;
        }
        return level < 3 || 4 * level < open;
    }

    /** Echa arena en una columna. Devuelve false si ahi no se puede. */
    public boolean add(int x, int z, double volume) {
        Tile t = tile(x, z);
        int i = slot(x, z);
        if (!known(t, i, x, z) || t.cap[i] < OPEN) return false;
        if (t.now[i] - t.first[i] > 2 && boxed(x, z, t.now[i])) return false;
        t = tile(x, z);
        t.now[i] += (float) volume;
        tame(t, i);
        touch(t, i, x, z);
        return true;
    }

    /** Ningun fondo de verdad se levanta mas que esto, ni por encima de como estaba ni por encima de lo que tiene enterrado. */
    private static final float HEAP = 15, COVER = 6;
    /** Lo mas que se ha amontonado la arena en algun sitio: hasta ahi hay que mirar si un casco la corta. */
    private float heap;

    public double heap() {
        return heap;
    }

    /** Lo que se salga de toda medida, por dos cascos que se disputan la misma columna o por un hueco sin salida, se lo lleva la corriente: antes que una torre de arena de cien metros. */
    private void tame(Tile t, int i) {
        heap = Math.max(heap, t.now[i] - t.first[i]);
        float most = Math.max(t.first[i] + HEAP, t.deck[i] > -OPEN ? t.deck[i] + COVER : -OPEN);
        if (t.now[i] > most) t.now[i] = most;
    }

    private int[] rim = new int[0], line = new int[0];

    /**
     * El casco esta aqui. low es su punto mas bajo en cada columna de un rectangulo, NaN donde no llega a la arena; high, el mas alto si la arena lo cubre
     * por encima, NaN si asoma; crown, lo mas alto del casco aunque no haya arena encima, NaN si sobresale del fondo. El rectangulo debe tener un borde libre. Lo que ocupa el casco sale por el borde mas cercano, y algo mas hacia donde se
     * mueve. keep es la parte que no se queda apretada debajo. Devuelve el volumen apartado.
     */
    public double press(Print print, int x0, int z0, int w, int d, float[] low, float[] high, float[] crown, double moveX, double moveZ, double keep, boolean resting) {
        LongOpenHashSet fresh = print.fresh;
        fresh.clear();
        int n = w * d, tail = 0;
        if (rim.length < n) {
            rim = new int[n];
            line = new int[n];
        }
        // Un hueco rodeado de casco, como el de una chimenea o una escalera, no es un borde: la arena que sale se va por fuera. Si no, subiria por el
        // como una columna. Se marca con -2 lo que de verdad da al mar.
        for (int k = 0; k < n; k++) {
            int x = k % w, z = k / w;
            rim[k] = -1;
            if ((x == 0 || z == 0 || x == w - 1 || z == d - 1) && Float.isNaN(low[k])) {
                rim[k] = -2;
                line[tail++] = k;
            }
        }
        for (int head = 0; head < tail; head++) {
            int k = line[head], x = k % w, z = k / w;
            for (int e = 0; e < 4; e++) {
                int nx = x + (e == 0 ? 1 : e == 1 ? -1 : 0), nz = z + (e == 2 ? 1 : e == 3 ? -1 : 0), m = nx + w * nz;
                if (nx < 0 || nz < 0 || nx >= w || nz >= d || rim[m] == -2 || !Float.isNaN(low[m])) continue;
                rim[m] = -2;
                line[tail++] = m;
            }
        }
        tail = 0;
        for (int k = 0; k < n; k++) {
            if (Float.isNaN(low[k])) continue;
            int x = k % w, z = k / w;
            for (int e = 0; e < 4 && rim[k] < 0; e++) {
                int nx = x + (e == 0 ? 1 : e == 1 ? -1 : 0), nz = z + (e == 2 ? 1 : e == 3 ? -1 : 0);
                if (nx >= 0 && nz >= 0 && nx < w && nz < d && rim[nx + w * nz] == -2) rim[k] = nx + w * nz;
            }
            if (rim[k] >= 0) line[tail++] = k;
        }
        for (int head = 0; head < tail; head++) {
            int k = line[head], x = k % w, z = k / w;
            for (int e = 0; e < 4; e++) {
                int nx = x + (e == 0 ? 1 : e == 1 ? -1 : 0), nz = z + (e == 2 ? 1 : e == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= w || nz >= d) continue;
                int m = nx + w * nz;
                if (Float.isNaN(low[m]) || rim[m] >= 0) continue;
                rim[m] = rim[k];
                line[tail++] = m;
            }
        }
        double moved = 0;
        part = (float) keep;
        for (int k = 0; k < n; k++) {
            if (Float.isNaN(low[k])) continue;
            int x = x0 + k % w, z = z0 + k / w;
            Tile t = tile(x, z);
            int i = slot(x, z);
            if (!known(t, i, x, z)) continue;
            fresh.add(Furrow.key(x, z));
            float before = t.now[i];
            if (!Float.isNaN(high[k])) {
                // Enterrado del todo: la arena de encima sube lo que ocupa.
                float inside = Math.max(0, high[k] - low[k]) * (float) keep;
                t.now[i] += inside - t.inner[i];
                t.inner[i] = inside;
                t.cap[i] = OPEN;
                if (Math.abs(t.deck[i] - high[k]) + Math.abs(t.under[i] - low[k]) > 0.2f) stain(t, i, x, z);
                t.deck[i] = high[k];
                t.under[i] = low[k];
                t.crown[i] = OPEN;
            } else {
                t.crown[i] = Float.isNaN(crown[k]) ? OPEN : crown[k];
                t.now[i] -= t.inner[i] + t.extra[i];
                t.inner[i] = t.extra[i] = 0;
                t.deck[i] = -OPEN;
                t.under[i] = OPEN;
                float cap = t.cap[i];
                t.cap[i] = Math.max(low[k], t.firm[i]);
                // El fondo del casco se ha levantado, porque se ha hundido la chapa o porque se ha asentado de otra forma: el fango no deja ese hueco, sube detras y entra por los lados.
                if (cap < OPEN && t.cap[i] > cap + 0.05f) around(x, z);
                if (resting) {
                    float fill = Math.min(t.cap[i], t.first[i] + 1.5f);
                    if (t.now[i] < fill) t.now[i] = Math.min(fill, t.now[i] + 0.8f);
                }
                double out = t.now[i] - t.cap[i];
                if (out > 0) {
                    t.now[i] = t.cap[i];
                    moved += out;
                    spill(x, z, x0 + (rim[k] < 0 ? k : rim[k]) % w, z0 + (rim[k] < 0 ? k : rim[k]) / w, out * keep, moveX, moveZ);
                    t = tile(x, z);
                }
            }
            tame(t, i);
            if (Math.abs(t.now[i] - before) > 1e-4f) {
                touch(t, i, x, z);
                if (t.now[i] < before) around(x, z);
            }
        }
        // Las columnas que el casco ha dejado libres.
        for (long key : print.held) if (!fresh.contains(key)) free(key);
        print.fresh = print.held;
        print.held = fresh;
        return moved;
    }

    private void free(long key) {
        int x = Furrow.x(key), z = Furrow.z(key);
        Tile t = tile(x, z);
        int i = slot(x, z);
        if ((t.state[i] & KNOWN) == 0) return;
        t.now[i] = Math.max(t.firm[i], t.now[i] - t.inner[i] - t.extra[i]);
        t.inner[i] = t.extra[i] = 0;
        t.cap[i] = OPEN;
        if (t.under[i] < OPEN) stain(t, i, x, z);
        t.deck[i] = -OPEN;
        t.under[i] = OPEN;
        t.crown[i] = OPEN;
        touch(t, i, x, z);
        around(x, z);
    }

    /** Lo que de verdad aparta un casco enterrado, contando lo que se aprieta. */
    private float part = 1;

    /** La arena de al lado ha pasado por encima del casco: esa columna deja de ser una pared y pasa a tener arena arriba. */
    private void bury(Tile o, int j) {
        float low = o.cap[j], top = o.crown[j];
        // Lo que ocupa el casco no es arena: si la columna se destapa se le quita entero. Si no, cada vez que se tapaba y se destapaba salia arena de la nada.
        o.inner[j] = Math.max(0, top - low) * part;
        o.extra[j] = Math.max(0, top - low) - o.inner[j];
        o.cap[j] = OPEN;
        o.deck[j] = top;
        o.under[j] = low;
        o.crown[j] = OPEN;
        o.now[j] = top;
    }

    /** El casco ya no esta. */
    public void lift(Print print) {
        for (long key : print.held) free(key);
        print.held.clear();
    }

    private double random() {
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return (seed >>> 1) / (double) Integer.MAX_VALUE;
    }

    private void spill(int x, int z, int rx, int rz, double volume, double moveX, double moveZ) {
        double dx = rx - x, dz = rz - z, size = Math.hypot(dx, dz);
        if (size > 0) {
            dx /= size;
            dz /= size;
        }
        dx += moveX;
        dz += moveZ;
        double far = 2.6 * random();
        if (add((int) Math.floor(rx + 0.5 + dx * far), (int) Math.floor(rz + 0.5 + dz * far), volume)) return;
        if (add(rx, rz, volume)) return;
        for (int k = 1; k < 5; k++) if (add((int) Math.floor(rx + 0.5 + dx * k), (int) Math.floor(rz + 0.5 + dz * k), volume)) return;
    }

    /** Pendiente que aguanta la arena en cada sitio: un poco distinta, para que el monton no salga a compas. */
    private static float slope(int x, int z) {
        return (float) (0.40 + 0.05 * Math.sin(x * 0.37 + z * 0.23) + 0.05 * Math.sin(z * 0.41 - x * 0.19 + 1.3));
    }

    /** Un paso de corrimiento. Devuelve cuantas columnas siguen moviendose. */
    public int slide(long until) {
        clock++;
        if (queue.isEmpty()) {
            LongArrayList swap = queue;
            queue = next;
            next = swap;
        }
        int done = 0, n = queue.size();
        for (; done < n; done++) {
            if ((done & 255) == 255 && System.nanoTime() > until) break;
            long key = queue.getLong(done);
            int x = Furrow.x(key), z = Furrow.z(key);
            Tile t = tile(x, z);
            int i = slot(x, z);
            t.state[i] &= ~QUEUED;
            float here = t.now[i], start = here, least = Math.max(t.firm[i], t.deck[i]), limit = slope(x, z);
            for (int e = 0; e < 4 && here > least + 0.01f; e++) {
                int nx = x + (e == 0 ? 1 : e == 1 ? -1 : 0), nz = z + (e == 2 ? 1 : e == 3 ? -1 : 0);
                Tile o = tile(nx, nz);
                int j = slot(nx, nz);
                if (!known(o, j, nx, nz)) continue;
                // Junto a un casco mas bajo que ella, la arena no se queda de pie como una pared: se derrumba sobre la cubierta.
                if (o.crown[j] < OPEN && o.cap[j] < OPEN && here > o.crown[j] + limit + 0.1f) bury(o, j);
                float over = here - o.now[j] - Math.max(limit, t.first[i] - o.first[j]);
                if (over < 0.03f) continue;
                float flow = Math.min(Math.min(over * 0.3f, here - least), o.cap[j] - o.now[j]);
                if (flow <= 0.002f) continue;
                here -= flow;
                o.now[j] += flow;
                tame(o, j);
                touch(o, j, nx, nz);
            }
            // Un pilar que no tiene por donde resbalar se deshace solo.
            if (here == start && here - t.first[i] > 3 && here > t.deck[i] + 1 && boxed(x, z, here)) {
                here = Math.max(Math.max(t.first[i] + 1, t.deck[i]), here - 1);
                t = tile(x, z);
            }
            if (here == start) continue;
            t.now[i] = here;
            touch(t, i, x, z);
            around(x, z);
        }
        if (done == n) queue.clear();
        else queue.removeElements(0, done);
        return queue.size() + next.size();
    }

    /** Lo que hay que cambiar en el mundo. */
    public interface Writer {
        /** Pone una columna a su altura nueva, sin contar lo que ocupa un casco enterrado entre low y high. Devuelve false si ahora no puede. */
        boolean write(int x, int z, double before, double now, double first, double low, double high);
    }

    public int moving() {
        return queue.size() + next.size();
    }

    public int waiting() {
        return dirty.size();
    }

    /** Lleva al mundo las columnas que han cambiado, como mucho count de una vez. */
    public int show(Writer writer, int count, long until) {
        int n = Math.min(count, dirty.size()), done = 0;
        for (; done < n; done++) {
            if ((done & 15) == 15 && System.nanoTime() > until) break;
            long key = dirty.getLong(done);
            int x = Furrow.x(key), z = Furrow.z(key);
            Tile t = tile(x, z);
            int i = slot(x, z);
            t.state[i] &= ~DIRTY;
            if (writer.write(x, z, t.shown[i], t.now[i], t.first[i], t.under[i], t.deck[i])) t.shown[i] = t.now[i];
        }
        dirty.removeElements(0, done);
        return done;
    }

    public boolean idle() {
        return queue.isEmpty() && next.isEmpty() && dirty.isEmpty();
    }

    /** Olvida las zonas que nadie toca desde hace rato. Solo cuando no queda nada pendiente ni casco dentro. */
    public void forget() {
        tiles.clear();
        heap = 0;
        lastKey = Long.MIN_VALUE;
        last = null;
    }

    public int size() {
        return tiles.size() * 256;
    }
}
