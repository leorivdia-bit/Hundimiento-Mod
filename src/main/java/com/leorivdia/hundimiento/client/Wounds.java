package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.core.Wear;
import com.leorivdia.hundimiento.net.WoundsPayload;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Los danos de los bloques de cada barco: aranazos, abolladuras, trozos que faltan y hollin. Llegan del servidor segun van pasando y se guardan por trozos
 * de 16 bloques; los hilos que preparan el dibujo leen copias que ya no cambian. Aqui no se dibuja nada: lo hace Warp con cada cara.
 */
public final class Wounds {
    /** Los danos de una parcela: por cada trozo, posicion y dano. En los 32 bits de abajo va la huella; en los de arriba, la gravedad. */
    private static final class Hull {
        final long plot;
        volatile Long2ObjectOpenHashMap<Long2LongOpenHashMap> sections = new Long2ObjectOpenHashMap<>();

        Hull(long plot) {
            this.plot = plot;
        }
    }

    private static final Map<UUID, Hull> HULLS = new HashMap<>();
    /** Lo que ha llegado antes de que el barco aparezca en el cliente. */
    private static final Map<UUID, Long2LongOpenHashMap> EARLY = new HashMap<>();
    private static final LongLinkedOpenHashSet DIRTY = new LongLinkedOpenHashSet();
    private static final Map<Block, Integer> KINDS = new ConcurrentHashMap<>();
    private static final int BUDGET = 6, AGE_EVERY = 200;
    private static volatile Hull[] all = {};
    private static volatile long time;

    private Wounds() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    public static boolean any() {
        return all.length > 0;
    }

    static int kind(BlockState state) {
        return KINDS.computeIfAbsent(state.getBlock(), b -> Toughness.kind(state));
    }

    // ---------------------------------------------------------------- lo que llega

    static void receive(WoundsPayload p) {
        Long2LongOpenHashMap fresh = p.whole() ? new Long2LongOpenHashMap() : EARLY.computeIfAbsent(p.ship(), k -> new Long2LongOpenHashMap());
        fresh.defaultReturnValue(Long.MIN_VALUE);
        for (int i = 0; i < p.at().length; i++) fresh.put(p.at()[i], p.how()[i] < 0 ? 0 : (long) (p.smears()[i] & 63) << 40 | (long) p.how()[i] << 32 | p.marks()[i] & 0xFFFFFFFFL);
        if (p.whole()) {
            // Lo que ya no viene es que se ha reparado.
            Hull old = HULLS.get(p.ship());
            if (old != null) for (Long2LongOpenHashMap m : old.sections.values()) for (long at : m.keySet()) if (!fresh.containsKey(at)) fresh.put(at, 0);
            EARLY.put(p.ship(), fresh);
        }
        settle();
    }

    private static void settle() {
        for (var it = EARLY.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null) continue;
            it.remove();
            Hull hull = HULLS.get(e.getKey());
            if (hull == null) {
                BlockPos center = body.getPlot().getCenterBlock();
                HULLS.put(e.getKey(), hull = new Hull(key(center.getX(), center.getZ())));
                all = HULLS.values().toArray(new Hull[0]);
            }
            merge(hull, e.getValue());
        }
    }

    private static void merge(Hull hull, Long2LongOpenHashMap fresh) {
        Long2ObjectOpenHashMap<Long2LongOpenHashMap> next = hull.sections.clone();
        LongOpenHashSet copied = new LongOpenHashSet();
        for (Long2LongMap.Entry e : fresh.long2LongEntrySet()) {
            long at = e.getLongKey(), value = e.getLongValue();
            int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
            long section = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            Long2LongOpenHashMap here = next.get(section);
            if (here != null && here.get(at) == value) continue;
            // Los hilos pueden estar leyendo la copia de antes: se cambia una nueva.
            if (copied.add(section)) next.put(section, here = here == null ? new Long2LongOpenHashMap() : here.clone());
            if (value == 0) here.remove(at);
            else here.put(at, value);
            // Lo que se hunde un bloque tira tambien de los de al lado.
            for (int sx = x - 1 >> 4; sx <= x + 1 >> 4; sx++) for (int sy = y - 1 >> 4; sy <= y + 1 >> 4; sy++) for (int sz = z - 1 >> 4; sz <= z + 1 >> 4; sz++) DIRTY.add(SectionPos.asLong(sx, sy, sz));
        }
        next.values().removeIf(Long2LongOpenHashMap::isEmpty);
        hull.sections = next;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        time = mc.level.getGameTime();
        if (!EARLY.isEmpty()) settle();
        if (time % AGE_EVERY == 0) for (Hull hull : all) for (var e : hull.sections.long2ObjectEntrySet()) {
            // El metal que quedo al aire cambia de color poco a poco.
            for (long v : e.getValue().values()) {
                if (Traces.age((int) v, time) == Traces.age((int) v, time - AGE_EVERY)) continue;
                DIRTY.add(e.getLongKey());
                break;
            }
        }
        for (int k = 0; k < BUDGET && !DIRTY.isEmpty(); k++) {
            long s = DIRTY.removeFirstLong();
            mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s));
        }
    }

    /** Vuelve a dibujar un trozo cuando le toque. */
    static void redraw(int x, int y, int z) {
        DIRTY.add(SectionPos.asLong(x, y, z));
    }

    static void forget(UUID ship) {
        if (HULLS.remove(ship) != null) all = HULLS.values().toArray(new Hull[0]);
        EARLY.remove(ship);
    }

    static void clear() {
        HULLS.clear();
        EARLY.clear();
        DIRTY.clear();
        all = new Hull[0];
    }

    // ---------------------------------------------------------------- lo que se lee al dibujar

    /** Los danos del trozo que se esta dibujando y dos bloques mas alla, a mano. Uno por hilo. */
    static final class Near implements Wear.Map {
        private static final int N = 20;
        private final int[] cells = new int[N * N * N];
        private final byte[] near = new byte[N * N * N];
        private WeakReference<BlockGetter> from = new WeakReference<>(null);
        private BlockGetter level;
        private Object shape;
        private long section = Long.MIN_VALUE;
        private int ox, oy, oz;
        private boolean empty;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

        /** Si ese bloque o alguno de los que lo tocan tiene algo. */
        boolean start(BlockGetter level, BlockPos pos) {
            Hull[] list = all;
            if (list.length == 0) return false;
            long key = key(pos.getX(), pos.getZ());
            Hull hull = null;
            for (Hull h : list) if (h.plot == key) hull = h;
            if (hull == null) return false;
            long s = SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            Long2ObjectOpenHashMap<Long2LongOpenHashMap> sections = hull.sections;
            this.level = level;
            if (s != section || shape != sections || from.get() != level) {
                section = s;
                shape = sections;
                from = new WeakReference<>(level);
                load(sections);
            }
            return !empty && near[index(pos.getX(), pos.getY(), pos.getZ())] != 0;
        }

        private int index(int x, int y, int z) {
            return x - ox + N * (z - oz + N * (y - oy));
        }

        private void load(Long2ObjectOpenHashMap<Long2LongOpenHashMap> sections) {
            int sx = SectionPos.x(section), sy = SectionPos.y(section), sz = SectionPos.z(section);
            ox = (sx << 4) - 2;
            oy = (sy << 4) - 2;
            oz = (sz << 4) - 2;
            if (!empty || cells[0] != 0) {
                Arrays.fill(cells, 0);
                Arrays.fill(near, (byte) 0);
            }
            empty = true;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                Long2LongOpenHashMap here = sections.get(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
                if (here == null) continue;
                for (Long2LongMap.Entry e : here.long2LongEntrySet()) {
                    int x = BlockPos.getX(e.getLongKey()), y = BlockPos.getY(e.getLongKey()), z = BlockPos.getZ(e.getLongKey());
                    if (x < ox || y < oy || z < oz || x >= ox + N || y >= oy + N || z >= oz + N) continue;
                    BlockState state = level.getBlockState(at.set(x, y, z));
                    if (state.isAir()) continue;
                    int t = (int) e.getLongValue();
                    cells[index(x, y, z)] = Wear.pack(Traces.way(t), Traces.axis(t), Traces.scrape(t), Traces.soot(t), (int) (e.getLongValue() >>> 32) & 127, Traces.age(t, time), kind(state)) | (int) (e.getLongValue() >>> 40) << 24;
                    empty = false;
                    for (int ax = Math.max(ox, x - 1); ax <= Math.min(ox + N - 1, x + 1); ax++) for (int ay = Math.max(oy, y - 1); ay <= Math.min(oy + N - 1, y + 1); ay++) for (int az = Math.max(oz, z - 1); az <= Math.min(oz + N - 1, z + 1); az++) near[index(ax, ay, az)] = 1;
                }
            }
        }

        @Override
        public int at(int x, int y, int z) {
            if (x < ox || y < oy || z < oz || x >= ox + N || y >= oy + N || z >= oz + N) return 0;
            int w = cells[index(x, y, z)];
            return w != 0 ? w : level.getBlockState(at.set(x, y, z)).isAir() ? Wear.NOTHING : 0;
        }

        /** Lo mismo, pero sin mirar si hay bloque: 0 si no hay nada apuntado. */
        int mark(int x, int y, int z) {
            return x < ox || y < oy || z < oz || x >= ox + N || y >= oy + N || z >= oz + N ? 0 : cells[index(x, y, z)];
        }
    }
}
