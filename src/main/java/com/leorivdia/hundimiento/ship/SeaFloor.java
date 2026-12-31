package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.Furrow;
import com.leorivdia.hundimiento.wreck.Silt;
import com.leorivdia.hundimiento.wreck.Sediment;
import com.leorivdia.hundimiento.wreck.Toughness;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** El fondo del mar de un mundo mientras un casco se hunde en el: lee el terreno, deja que la arena corra y va cambiando los bloques poco a poco. */
public final class SeaFloor {
    private static final int SOFT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE, DEEP = 16;
    private static final Map<ServerLevel, SeaFloor> ALL = new HashMap<>();

    static SeaFloor of(ServerLevel level) {
        return ALL.computeIfAbsent(level, SeaFloor::new);
    }

    static void clear() {
        ALL.clear();
    }

    static void tick(ServerLevel level) {
        SeaFloor floor = ALL.get(level);
        if (floor != null) floor.run();
    }

    /** Se cierra el mundo: la arena que quedaba por caer cae de una vez. */
    static void finish(ServerLevel level) {
        SeaFloor floor = ALL.get(level);
        if (floor == null) return;
        long end = System.nanoTime() + 1_500_000_000L;
        while (!floor.silt.idle() && System.nanoTime() < end) {
            floor.silt.slide(end);
            if (floor.silt.moving() == 0) floor.silt.show(floor::write, 100_000, end);
        }
        floor.silt.show(floor::write, 100_000, end + 1_000_000_000L);
    }

    private final ServerLevel level;
    final Silt silt = new Silt(this::read);
    /** De que es el fondo en cada columna, y por debajo de que altura se busca. */
    private final Long2ObjectOpenHashMap<BlockState> kinds = new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private int hint = Integer.MAX_VALUE, idle, clouds;
    private final java.util.Set<Mire> users = new java.util.HashSet<>();
    private @Nullable Ship working;

    private SeaFloor(ServerLevel level) {
        this.level = level;
    }

    void enter(Mire mire) {
        users.add(mire);
    }

    void leave(Mire mire) {
        users.remove(mire);
    }

    /** Desde que altura se busca el fondo: por debajo de los puentes y las cornisas, y de otros pecios no hay que preocuparse. */
    void from(Ship ship, double y) {
        working = ship;
        hint = (int) Math.floor(y);
    }

    private boolean read(int x, int z, double[] out) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        int y = Math.min(level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), hint) - 1, least = level.getMinBuildHeight();
        while (y > least && (open(level.getBlockState(at.set(x, y, z))) || Rubble.isLoose(level, at))) y--;
        BlockState top = level.getBlockState(at.set(x, y, z));
        out[0] = y + (top.getBlock() instanceof Sediment ? top.getValue(Sediment.LAYERS) / 8.0 : 1);
        int k = y;
        if (top.getBlock() instanceof Sediment) k--;
        while (k > y - DEEP && k > least && (soft(level.getBlockState(at.set(x, k, z))) || Rubble.isLoose(level, at))) k--;
        out[1] = Math.min(out[0], k + 1);
        kinds.put(Furrow.key(x, z), broken(soft(top) ? top : Blocks.SAND.defaultBlockState()));
        return true;
    }

    private boolean open(BlockState state) {
        return state.isAir() || state.canBeReplaced() || state.getCollisionShape(level, at).isEmpty();
    }

    static boolean soft(BlockState state) {
        return Toughness.isSoil(state) && !state.hasBlockEntity();
    }

    /** Como queda la tierra removida. */
    private static BlockState broken(BlockState state) {
        return state.getBlock() instanceof Sediment ? state.getValue(Sediment.KIND).block.defaultBlockState()
                : state.is(net.minecraft.tags.BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.MUD) ? state : Blocks.DIRT.defaultBlockState();
    }

    BlockState kind(int x, int z) {
        BlockState kind = kinds.get(Furrow.key(x, z));
        return kind == null ? Blocks.SAND.defaultBlockState() : kind;
    }

    private void run() {
        long start = System.nanoTime();
        clouds = 6;
        // La arena se aparta y se amontona en el momento: lo que tarda en caer un monton de verdad, y no lo que tarde el juego en irla poniendo.
        boolean now = Meter.watching();
        for (int turn = 0; turn < (now ? 8 : 3); turn++) if (silt.slide(start + (now ? 5_000_000L : 1_500_000L)) == 0) break;
        silt.show(this::write, 4000, System.nanoTime() + (now ? Meter.room(5, 16) : 3_000_000L));
        if (!silt.idle() || !users.isEmpty()) {
            idle = 0;
            return;
        }
        // Cuando todo lleva un rato quieto, el fondo vuelve a ser terreno corriente.
        if (++idle < 200) return;
        silt.forget();
        kinds.clear();
        ALL.remove(level);
    }

    private static boolean writing;

    /** Si es el propio mod el que esta moviendo la arena del fondo ahora mismo. */
    public static boolean isWriting() {
        return writing;
    }

    private boolean write(int x, int z, double before, double now, double first, double low, double high) {
        writing = true;
        try {
            return lay(x, z, before, now, first, low, high);
        } finally {
            writing = false;
        }
    }

    /** Lleva una columna a su altura nueva, en octavos de bloque. low y high son lo que ocupa un casco enterrado. */
    private boolean lay(int x, int z, double before, double now, double first, double low, double high) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return false;
        int eighths = (int) Math.round(now * 8), bottom = (int) Math.floor(Math.min(before, Math.min(now, low)) - 0.01), top = (int) Math.ceil(Math.max(before, now) - 0.01);
        BlockState kind = kind(x, z);
        Sediment.Kind fine = Sediment.Kind.of(kind);
        boolean wet = !level.getFluidState(at.set(x, top + 1, z)).isEmpty() || !level.getFluidState(at.set(x, top, z)).isEmpty(), changed = false;
        BlockState empty = wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        for (int y = Math.max(bottom, level.getMinBuildHeight()); y <= top; y++) {
            BlockState there = level.getBlockState(at.set(x, y, z));
            boolean hollow = y + 0.5 > low && y + 0.5 < high, loose = !there.isAir() && there.getFluidState().isEmpty() && Rubble.isLoose(level, at);
            int part = hollow ? 0 : Math.max(0, Math.min(8, eighths - 8 * y));
            boolean soil = soft(there), free = open(there);
            // La roca y lo que ha construido alguien no se tocan. Un escombro se queda enterrado, salvo que estorbe al casco.
            if (!soil && !free && !loose || loose && part > 0) continue;
            BlockState want = part == 0 ? empty : part == 8 ? soil && !(there.getBlock() instanceof Sediment) ? there : kind : Sediment.of(fine, part, wet);
            if (want == there || part == 0 && free && (there.is(Blocks.WATER) || there.isAir())) continue;
            // Lo que crece no estorba si el fondo no llega hasta ahi.
            if (part == 0 && free && y >= now - 0.1 && y > before - 0.1) continue;
            if (part > 0 && free && now > first && ShipManager.touches(level, x + 0.5, y + 0.5, z + 0.5, working)) continue;
            if (loose) {
                // Lo que se quita de en medio lo vuelve a soltar un barco cuando se queda quieto: sin ninguno a mano, se deja donde esta.
                Ship owner = working != null ? working : ShipManager.around(level, x + 0.5, y + 0.5, z + 0.5);
                if (owner == null) continue;
                owner.litter().add(com.leorivdia.hundimiento.wreck.Scrap.origin(level, at, there));
                Rubble.pick(level, at);
            }
            level.setBlock(at, want, SOFT);
            changed = true;
        }
        // Las plantas que se han quedado sin suelo: las que crecian donde estaba antes el fondo, y las de donde esta ahora.
        if (changed) for (int y : new int[]{Math.floorDiv(eighths + 7, 8), (int) Math.ceil(before - 0.01)}) {
            BlockState plant = level.getBlockState(at.set(x, y, z));
            for (int k = 0; k < 24 && !plant.isAir() && !plant.is(Blocks.WATER) && open(plant); k++) {
                level.setBlock(at, plant.getFluidState().createLegacyBlock(), SOFT);
                plant = level.getBlockState(at.move(0, 1, 0));
            }
        }
        if (changed && clouds > 0 && level.random.nextInt(24) == 0) {
            clouds--;
            Seabed.cloud(level, new BlockPos(x, (int) Math.floor(now), z), kind, 1.6);
        }
        return true;
    }
}
