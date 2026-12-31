package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.Frame;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Mould;
import com.leorivdia.hundimiento.core.Soil;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.core.Wear;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Un casco que llega al fondo, resuelto con el armazon: se copia el barco tal como esta, otro hilo calcula el golpe con sus fuerzas, y cuando acaba cada bloque va al sitio en
 * el que ha quedado. Ningun dibujo se inventa aqui.
 */
final class Moulding {
    /** Hilos propios y con poca prisa: el calculo no puede quitarle fotogramas al juego. */
    static final java.util.concurrent.ForkJoinPool POOL = new java.util.concurrent.ForkJoinPool(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 3)), pool -> {
        var thread = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        thread.setName("Hundimiento, armazon " + thread.getPoolIndex());
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        thread.setDaemon(true);
        return thread;
    }, null, false);
    /** A los cuantos segundos de tocar el fondo se ensena como va, para que se le vea arrugarse. */
    private static final double[] STAGES = {0.25, 0.6, 1.1, 1.8, 2.8, 4.2}, FEW = {0.7, 2};

    private final Ship ship;
    private final ServerLevel level;
    private final HullGrid box;
    private final java.util.concurrent.ConcurrentLinkedQueue<Mould.Result> ready = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final CompletableFuture<Void> job;
    private volatile Mould mould;
    private volatile boolean dropped;
    private final long asked = System.nanoTime();
    private final org.joml.Quaterniond turn;
    private final double speed;
    /** Tick en el que ha tocado el fondo, o -1 si aun viene cayendo. */
    private long touched = -1, next;

    private Moulding(Ship ship, HullGrid box, Mould.Hull hull, Mould.Fall fall, int count, double speed) {
        this.ship = ship;
        this.level = ship.level();
        this.box = box;
        this.speed = speed;
        turn = new org.joml.Quaterniond(ship.body.logicalPose().orientation());
        job = CompletableFuture.runAsync(() -> {
            Mould m = mould = new Mould(hull, fall);
            if (dropped) return;
            ready.add(m.run(7, ready::add, count > 40_000 ? FEW : STAGES));
        }, POOL);
    }

    /** Mas bloques que estos no le caben al calculo en un tiempo razonable. */
    private static final int MOST = 260_000;

    /** Si ese barco es lo bastante grande para que tenga sentido, y lo bastante pequeno para que de tiempo. ahead, los segundos que le faltan para llegar al fondo. */
    static @Nullable Moulding start(Ship ship, Vector3d velocity, double speed, double ahead) {
        HullGrid g = ship.grid();
        if (g == null || ship.sim() == null || !Config.ARMAZON.get()) return null;
        long from = System.nanoTime();
        Mould.Hull hull = copy(ship, g);
        int count = count(hull);
        if (count < 40 || count > MOST) return null;
        Mould.Fall fall = fall(ship, g, velocity, speed, hull, ahead);
        Hundimiento.LOG.info("Armazon de {}: {} bloques, {} m/s, {} s antes de llegar; copiado en {} ms", ship.body.getUniqueId(), count, Math.round(10 * speed) / 10.0, Math.round(10 * ahead) / 10.0, (System.nanoTime() - from) / 1_000_000);
        return new Moulding(ship, g, hull, fall, count, speed);
    }

    /** Segundos que suele tardar el calculo de un barco asi. */
    static double lead(int count) {
        return Math.min(25, 1 + count * (count > 14_000 ? 2e-4 : 8e-4));
    }

    /** Si ha llegado mas o menos como se esperaba. */
    boolean fits(double now) {
        double off = 2 * Math.acos(Math.min(1, Math.abs(turn.dot(ship.body.logicalPose().orientation()))));
        return box == ship.grid() && off < Math.toRadians(9) && now > 0.6 * speed - 0.5 && now < 1.6 * speed + 0.5;
    }

    /** Ha tocado el fondo: desde ahora se puede ensenar. */
    void touch() {
        if (touched < 0) touched = level.getGameTime();
    }

    boolean going() {
        return touched >= 0;
    }

    /** Ya no hace falta. */
    void drop() {
        dropped = true;
        Mould m = mould;
        if (m != null) m.stop = true;
    }

    static int count(Mould.Hull hull) {
        int count = 0;
        for (byte b : hull.what()) if (b > Mould.LOOSE) count++;
        return count;
    }

    /** De que es cada bloque del barco, tal como esta ahora. */
    static Mould.Hull copy(Ship ship, HullGrid g) {
        ServerLevel level = ship.level();
        byte[] what = new byte[g.solid.length];
        Map<BlockState, Byte> known = new java.util.IdentityHashMap<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = 1, i; y < g.ny - 1; y++) for (int z = 1; z < g.nz - 1; z++) for (int x = 1; x < g.nx - 1; x++) {
            i = g.index(x, y, z);
            if (g.solid[i] == 0 && (g.mask[i] & HullGrid.OPEN) == HullGrid.OPEN && (g.mask[i] & HullGrid.DOOR) == 0) {
                // Lo que no pesa ni estorba, como una antorcha, tambien hay que llevarselo.
                BlockState s = level.getBlockState(at.set(g.ox + x, g.oy + y, g.oz + z));
                if (!s.isAir() && !s.liquid()) what[i] = Mould.LOOSE;
                continue;
            }
            BlockState s = level.getBlockState(at.set(g.ox + x, g.oy + y, g.oz + z));
            if (s.isAir() || s.liquid()) continue;
            Byte kind = known.get(s);
            if (kind == null) known.put(s, kind = kind(s, (g.solid[i] & 255) >= 8));
            what[i] = kind;
        }
        return new Mould.Hull(g.ox, g.oy, g.oz, g.nx, g.ny, g.nz, what, ship.built());
    }

    /** De que es, para saber que chapa representa. */
    static int material(BlockState s) {
        return kind(s, true);
    }

    private static byte kind(BlockState s, boolean stout) {
        if (s.hasBlockEntity() || !stout) return Mould.LOOSE;
        if (s.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h) return (byte) (Mould.OWN + h.style.role.ordinal());
        int kind = Toughness.kind(s);
        return kind == Wear.GLASS ? Mould.GLASS : kind == Wear.WOOD ? Mould.WOOD : Mould.STEEL;
    }

    /** Como llega: en los ejes del barco. */
    private static Mould.Fall fall(Ship ship, HullGrid g, Vector3d velocity, double speed, Mould.Hull hull, double ahead) {
        ServerLevel level = ship.level();
        Pose3dc pose = ship.body.logicalPose();
        org.joml.Quaterniondc turn = pose.orientation();
        Vector3d sky = turn.transformInverse(new Vector3d(0, 1, 0)), v = new Vector3d(velocity), spin = dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPhysicsHandle(ship.body).getAngularVelocity(new Vector3d());
        if (v.length() < 1.6) v.set(0, -1.6, 0);
        if (v.length() > 14) v.normalize(14);
        // El fondo que tiene debajo, cada dos bloques.
        BoundingBox3dc b = ship.body.boundingBox();
        int step = 2, x0 = (int) Math.floor(b.minX()) - 6, z0 = (int) Math.floor(b.minZ()) - 6, nx = ((int) Math.ceil(b.maxX()) + 6 - x0) / step + 2, nz = ((int) Math.ceil(b.maxZ()) + 6 - z0) / step + 2;
        float[] top = new float[nx * nz];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        SeaFloor floor = SeaFloor.of(level);
        Map<Soil, Integer> soils = new HashMap<>();
        int rock = 0, seen = 0;
        for (int k = 0; k < nx; k++) for (int j = 0; j < nz; j++) {
            int x = x0 + k * step, z = z0 + j * step;
            top[k + nx * j] = -1e6f;
            if (!level.isLoaded(at.set(x, 0, z))) continue;
            double h = floor.silt.top(x, z);
            if (Double.isNaN(h)) h = Landing.ground(level, x, z, (int) Math.min(b.minY() + 0.6 * (b.maxY() - b.minY()), level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z)) + 1, (int) b.minY() - 24);
            top[k + nx * j] = (float) h;
            if (h < b.minY() - 20) continue;
            seen++;
            BlockState s = level.getBlockState(at.set(x, (int) Math.ceil(h) - 1, z));
            if (Toughness.isSoil(s)) soils.merge(Mire.soilOf(s), 1, Integer::sum);
            else rock++;
        }
        boolean hard = rock > 0.5 * Math.max(1, seen) || soils.isEmpty();
        Soil soil = soils.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Soil.ARENA);
        Vector3d local = new Vector3d(sky), p = new Vector3d(), scratch = new Vector3d();
        // Donde estara cuando llegue.
        Vector3d moved = pose.transformPosition(new Vector3d(g.ox, g.oy, g.oz)).fma(ahead, velocity);
        org.joml.Quaterniond q = new org.joml.Quaterniond(turn);
        double fast = v.length();
        Frame.Ground ground = new Frame.Ground() {
            final ThreadLocal<Vector3d> mine = ThreadLocal.withInitial(Vector3d::new);

            @Override
            public double deep(double x, double y, double z) {
                Vector3d w = q.transform(mine.get().set(x, y, z)).add(moved);
                double fx = (w.x - x0) / step, fz = (w.z - z0) / step;
                int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
                if (i < 0 || j < 0 || i >= nx - 1 || j >= nz - 1) return -1;
                fx -= i;
                fz -= j;
                double h = (1 - fx) * (1 - fz) * top[i + nx * j] + fx * (1 - fz) * top[i + 1 + nx * j] + (1 - fx) * fz * top[i + nx * (j + 1)] + fx * fz * top[i + 1 + nx * (j + 1)];
                return h - w.y;
            }

            @Override
            public double push(double deep) {
                // La roca no cede: lo que se aplasta es el barco. En lo blando, lo que dice cada suelo, y lo que cuesta apartarlo deprisa.
                return hard ? 9e6 * Math.min(1, deep / 0.25) : 1000 * (soil.strength(deep) + Soil.FLOW * Math.min(60, fast * fast) * Math.min(1, deep / 0.5));
            }

            @Override
            public double grip() {
                return hard ? 0.8 : 0.3;
            }
        };
        // Lo que hay que parar: el barco con el agua que lleva dentro y la que arrastra. Cuenta lo que ocupa su casco.
        double bulk = Mould.bulk(hull);
        double net = Soil.load(1, 0.45) * bulk;
        turn.transformInverse(v);
        turn.transformInverse(spin);
        Hundimiento.LOG.info("Cae sobre {} con {} t en marcha y {} t de peso bajo el agua", hard ? "ROCA" : soil, Math.round(Soil.MOVING * bulk), Math.round(net / 9.81));
        return new Mould.Fall(new double[]{sky.x, sky.y, sky.z}, new double[]{v.x, v.y, v.z}, new double[]{spin.x, spin.y, spin.z}, Soil.MOVING * bulk, net, Math.max(3, speed), ground);
    }

    /** Devuelve true cuando ha acabado, haya salido bien o no. */
    boolean tick() {
        if (ship.body.isRemoved()) {
            drop();
            return true;
        }
        if (job.isCompletedExceptionally()) {
            try {
                job.join();
            } catch (RuntimeException e) {
                Hundimiento.LOG.error("El armazon de {} no ha podido calcularse", ship.body.getUniqueId(), e);
            }
            return true;
        }
        long now = level.getGameTime();
        if (!going() || now < next || ship.isSplitting() || ship.grid() == null) return false;
        // Con el tiempo acelerado se espera al calculo, para que el choque acabe cuando le toca.
        if (Rupture.rushed(level) && ready.isEmpty() && now - touched > 200 && !job.isDone()) try {
            job.join();
        } catch (RuntimeException e) {
            return false;
        }
        Mould.Result r = ready.peek();
        // En su momento: lo que pasa al segundo de tocar fondo se ve al segundo, si ya esta calculado.
        if (r == null || (now - touched) / 20.0 < r.since && !r.last) return false;
        ready.poll();
        next = now + 4;
        long from = System.nanoTime();
        int written = apply(ship, box, r);
        ship.plating().mould(r.casts, pieces);
        pieces = r.casts;
        if (!r.last) {
            Hundimiento.LOG.info("El armazon de {} a los {} s: {} uniones rotas, {} bloques cambian de sitio, {} celdas escritas; puesto en {} ms, {} s despues de tocar", ship.body.getUniqueId(), Math.round(100 * r.since) / 100.0, r.cuts, r.moves.size(), written, (System.nanoTime() - from) / 1_000_000, (now - touched) / 20.0);
            if (level.random.nextInt(2) == 0) ship.groan(2);
            return false;
        }
        Vector3d p = ship.somewhere(level.random);
        level.playSound(null, p.x, p.y, p.z, ship.isMetal() ? Sounds.TEAR : Sounds.SPLINTER, SoundSource.BLOCKS, 3, 0.7f);
        ship.groan(2);
        Hundimiento.LOG.info("El armazon de {}: {} s de golpe, terminados {} s despues de empezar y {} s despues de tocar; {} MJ en doblarse, {} uniones rotas de {}, {} trozos; {} bloques cambian de sitio, {} celdas escritas, {} se pierden, {} moldes; puesto en {} ms", ship.body.getUniqueId(), Math.round(10 * r.since) / 10.0,
                Math.round((from - asked) / 1e8) / 10.0, (now - touched) / 20.0, Math.round(r.work / 1e6), r.cuts, r.bonds, r.pieces, r.moves.size(), written, r.lost.length, r.casts.size(), (System.nanoTime() - from) / 1_000_000);
        return true;
    }

    /** El dibujo de la ultima etapa, que la siguiente sustituye. */
    private List<com.leorivdia.hundimiento.core.Strain.Cast> pieces = List.of();

    private static BlockPos at(HullGrid box, int i) {
        int layer = box.nx * box.nz, rest = i % layer;
        return new BlockPos(box.ox + rest % box.nx, box.oy + i / layer, box.oz + rest / box.nx);
    }

    /** Como tiene que quedar una celda: que bloque, sus datos y sus marcas. Con aire, vacia. */
    private record Load(BlockState state, @Nullable CompoundTag data, float wound, int mark) {
    }

    private static final Load NOTHING = new Load(Blocks.AIR.defaultBlockState(), null, 0, 0);

    /**
     * Lleva cada bloque a donde ha quedado, todos a la vez: el dibujo nuevo llega en el mismo instante y no se ve ningun salto. Primero se mira como tiene que quedar cada celda,
     * y solo se tocan las que cambian: si una pared entera baja un bloque, casi toda ella sigue siendo la misma pared.
     */
    static int apply(Ship ship, HullGrid box, Mould.Result r) {
        ServerLevel level = ship.level();
        Map<BlockPos, Load> want = new java.util.LinkedHashMap<>(2 * r.moves.size() + r.lost.length);
        int[] written = {0};
        Splitting.bulk(level, ship.body, () -> {
            ship.moving = true;
            try {
                int kept = 0;
                for (int i : r.lost) {
                    BlockPos p = at(box, i);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (s.hasBlockEntity() || s.getCollisionShape(level, p).isEmpty()) Spill.smash(level, p);
                    else {
                        want.put(p, NOTHING);
                        if (kept++ < 600) ship.litter().add(s);
                    }
                }
                List<BlockPos> to = new ArrayList<>(r.moves.size());
                List<Load> loads = new ArrayList<>(r.moves.size());
                for (Mould.Move m : r.moves) {
                    BlockPos from = at(box, m.from()), at = at(box, m.to());
                    BlockState s = level.getBlockState(from);
                    // Dos moldes no pueden llevarse el mismo bloque, ni nadie lo que ya se ha perdido.
                    if (s.isAir() || want.putIfAbsent(from, NOTHING) != null) continue;
                    if (!ship.hasRoomFor(at)) {
                        ship.litter().add(s);
                        if (s.hasBlockEntity()) Breaker.lift(level, from);
                        continue;
                    }
                    float wound = ship.woundAt(from);
                    int mark = ship.traceAt(from);
                    to.add(at);
                    loads.add(new Load(s, s.hasBlockEntity() ? Breaker.lift(level, from) : null, wound, mark));
                }
                for (int k = 0; k < loads.size(); k++) {
                    Load old = want.put(to.get(k), loads.get(k));
                    if (old != null && old != NOTHING) ship.litter().add(old.state);
                }
                for (Map.Entry<BlockPos, Load> e : want.entrySet()) {
                    BlockPos p = e.getKey();
                    Load l = e.getValue();
                    BlockState there = level.getBlockState(p);
                    if (there.hasBlockEntity()) {
                        Spill.smash(level, p);
                        there = level.getBlockState(p);
                    }
                    ship.heal(p, there);
                    if (there == l.state && l.data == null) continue;
                    level.setBlock(p, l.state, Breaker.QUIET);
                    written[0]++;
                    if (l.data != null) Breaker.restore(level, p, l.data);
                }
                for (Map.Entry<BlockPos, Load> e : want.entrySet()) {
                    Load l = e.getValue();
                    if (l.mark != 0) ship.trace(e.getKey(), Traces.way(l.mark), Traces.axis(l.mark), Traces.scrape(l.mark), Traces.soot(l.mark));
                    if (l.wound > 0) ship.setWound(e.getKey(), l.wound);
                }
            } finally {
                ship.moving = false;
            }
        });
        if (r.last) for (int k = 0; k < r.hurtAt.length; k++) {
            BlockPos p = at(box, r.hurtAt[k]);
            if (ship.isWall(p)) ship.setWound(p, Math.max(ship.woundAt(p), Math.min(0.8f, 0.2f + 0.6f * r.hurt[k])));
        }
        ship.hurt();
        return written[0];
    }
}
