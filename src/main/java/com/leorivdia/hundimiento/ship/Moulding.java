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
import org.joml.Vector3dc;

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
    /** Hilos propios. Con la prioridad de los demas: con menos, el sistema los dejaba para el final y el golpe llegaba medio minuto tarde. */
    static final java.util.concurrent.ForkJoinPool POOL = new java.util.concurrent.ForkJoinPool(Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2)), pool -> {
        var thread = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        thread.setName("Hundimiento, armazon " + thread.getPoolIndex());
        thread.setDaemon(true);
        return thread;
    }, null, false);
    /** A los cuantos segundos de tocar el fondo se ensena como va, para que se le vea arrugarse. */
    private static final double[] STAGES = {0.05, 0.2, 0.45, 0.8, 1.3, 2, 3, 4.2, 5.6, 7}, FEW = {0.05, 0.3, 0.7, 1.4, 2.4, 3.8, 5.4, 7};

    private final Ship ship;
    private final ServerLevel level;
    private final HullGrid box;
    private final java.util.concurrent.ConcurrentLinkedQueue<Mould.Result> ready = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final CompletableFuture<Void> job;
    private volatile Mould mould;
    private volatile boolean dropped;
    /** Como queda al final, si las etapas de por medio eran solo dibujo. */
    private volatile Mould.@Nullable Result end;
    private final long asked = System.nanoTime();
    /** Hacia donde queda arriba, en los ejes del barco, cuando toque el fondo. */
    private final Vector3d landingUp;
    /** Con que giro y en que sitio del mundo se ha contado que llega: un punto x de la rejilla esta en arrival * x + place. */
    private final org.joml.Quaterniond arrival;
    private final Vector3d place;
    /** Lo que abultaba: si al llegar le falta un buen trozo, ya no es el mismo barco. */
    private final double volume;
    private final double speed;
    /** Tick en el que ha tocado el fondo, o -1 si aun viene cayendo. */
    private long touched = -1, next;

    private Moulding(Ship ship, HullGrid box, Mould.Hull hull, Mould.Fall fall, int count, double speed, org.joml.Quaterniond arrival, Vector3d place) {
        this.ship = ship;
        this.level = ship.level();
        this.box = box;
        this.speed = speed;
        this.arrival = arrival;
        volume = Math.max(1, ship.volume());
        this.place = place;
        landingUp = arrival.transformInverse(new Vector3d(0, 1, 0));
        job = CompletableFuture.runAsync(() -> {
            if (dropped) return;
            Mould m = mould = new Mould(hull, fall);
            if (dropped) return;
            // En uno pequeno mover los bloques no cuesta nada, y en cada etapa quedan donde estan de verdad.
            m.drawn = count > 6_000;
            Mould.Result last = m.run(12, ready::add, count > 40_000 ? FEW : STAGES);
            // Si se le desboca la cuenta, se tira entera y se repite con pasos mas cortos.
            for (double haste = 0.5; m.wild && !dropped && haste > 0.1; haste /= 2) {
                Hundimiento.LOG.warn("El golpe de {} se ha desbocado: se repite con pasos de {} us", ship.body.getUniqueId(), Math.round(m.frame.step * 5e5));
                ready.clear();
                m = mould = new Mould(hull, fall, haste);
                m.drawn = count > 6_000;
                last = m.run(12, ready::add, count > 40_000 ? FEW : STAGES);
            }
            if (dropped || last == null) return;
            if (m.drawn) end = last;
            else ready.add(last);
            double took = (System.nanoTime() - asked) / 1e9;
            if (last.seconds > 1 && count > 14_000) pace = Math.max(0.2, Math.min(5, took / last.seconds));
            Hundimiento.LOG.info("Golpe de {} calculado en {} s", ship.body.getUniqueId(), Math.round((System.nanoTime() - asked) / 1e8) / 10.0);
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
        org.joml.Quaterniond q = arriving(ship, ahead);
        Vector3d place = new Vector3d();
        Mould.Fall fall = fall(ship, g, velocity, speed, hull, ahead, q, place);
        Hundimiento.LOG.info("Armazon de {}: {} bloques, {} m/s, {} s antes de llegar; copiado en {} ms", ship.body.getUniqueId(), count, Math.round(10 * speed) / 10.0, Math.round(10 * ahead) / 10.0, (System.nanoTime() - from) / 1_000_000);
        return new Moulding(ship, g, hull, fall, count, speed, q, place);
    }

    /**
     * Como estara de inclinado cuando llegue, si sigue girando como ahora. Un casco lleno de agua que baja de punta se va poniendo derecho poco a poco, y al llegar a estarlo deja de
     * girar: no se vuelca hacia el otro lado. Lo que gira sobre si mismo como una hoja no importa.
     */
    static org.joml.Quaterniond arriving(Ship ship, double ahead) {
        org.joml.Quaterniond q = new org.joml.Quaterniond(ship.body.logicalPose().orientation());
        Vector3d w = dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(ship.level()).getPhysicsHandle(ship.body).getAngularVelocity(new Vector3d());
        w.y = 0;
        double rate = w.length(), time = Math.min(30, ahead);
        if (!(rate > 1e-4)) return q;
        w.div(rate);
        double tilt = tilt(q);
        boolean righting = tilt > Math.toRadians(4);
        // El agua endereza a un casco largo cada vez mas deprisa mientras coge velocidad: medido con el transatlantico, un tercio de su velocidad partido por su eslora, y tarda unos
        // cuatro segundos en llegar a eso. Contando solo con lo que gira ahora, se esperaba que llegara mucho mas de punta de lo que llega.
        double v = ship.motion().length(), fast = Math.max(v, Math.min(16, v + time)), most = rate;
        HullGrid g = ship.grid();
        if (righting && g != null && tilt(new org.joml.Quaterniond().rotationAxis(0.01, w.x, w.y, w.z).mul(q)) < tilt) most = Math.max(rate, 0.33 * fast / Math.max(20, Math.max(g.nx, g.nz)) * Math.min(1, tilt / 0.17));
        double all = Math.min(1.2, most * time - (most - rate) * 4 * (1 - Math.exp(-time / 4)));
        for (double done = 0; done < all; done += 0.01) {
            org.joml.Quaterniond next = new org.joml.Quaterniond().rotationAxis(0.01, w.x, w.y, w.z).mul(q);
            double now = tilt(next);
            if (righting && now > tilt) break;
            tilt = now;
            q = next;
        }
        return q;
    }

    private static double tilt(org.joml.Quaterniond q) {
        return Math.acos(Math.max(-1, Math.min(1, q.transform(new Vector3d(0, 1, 0)).y)));
    }

    /** Segundos de calculo por cada segundo de golpe en este ordenador, segun los ultimos. */
    private static volatile double pace = 1.6;

    /** Con cuanta antelacion se empieza: la justa para que el calculo vaya siempre por delante. Cuanto mas tarde se empieza, mejor se sabe como va a llegar. */
    static double lead(int count) {
        return Math.min(40, (count > 14_000 ? 4 : 1.5) + Math.min(7.5, 1.5 + 1e-4 * count) * Math.max(0.5, 1.25 * pace));
    }

    private static final java.util.concurrent.atomic.AtomicBoolean WARM = new java.util.concurrent.atomic.AtomicBoolean();

    /** El primer calculo de cada partida tarda el doble, porque Java aun no lo ha compilado. En cuanto un barco hace agua, se ensaya con una caja de acero y ya esta caliente cuando haga falta. */
    static void warm() {
        if (WARM.getAndSet(true)) return;
        CompletableFuture.runAsync(() -> {
            int nx = 16, ny = 18, nz = 64;
            byte[] what = new byte[nx * ny * nz];
            for (int y = 1; y < ny - 1; y++) for (int z = 1; z < nz - 1; z++) for (int x = 1; x < nx - 1; x++) if (x == 1 || x == nx - 2 || z == 1 || z == nz - 2 || y % 5 == 1 || z % 12 == 0) what[x + nx * (z + nz * y)] = Mould.STEEL;
            Mould.Hull hull = new Mould.Hull(0, 0, 0, nx, ny, nz, what);
            double bulk = Mould.bulk(hull);
            Mould m = new Mould(hull, new Mould.Fall(new double[]{0, 1, 0}, new double[]{0, -10, 0}, new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, 10, new com.leorivdia.hundimiento.core.Frame.Ground() {
                @Override
                public double deep(double x, double y, double z) {
                    return 0.8 - y;
                }

                @Override
                public double push(double deep) {
                    return 1000 * Soil.ARENA.strength(deep);
                }

                @Override
                public double grip() {
                    return 0.3;
                }
            }));
            m.drawn = true;
            m.run(3, x -> {
            }, FEW);
        }, POOL).exceptionally(e -> {
            Hundimiento.LOG.debug("No se ha podido ensayar el golpe", e);
            return null;
        });
    }

    /** Si ha llegado mas o menos como se esperaba. */
    boolean fits(double now, double left) {
        // Que gire sobre si mismo mientras baja da igual: lo que cuenta es por donde va a tocar.
        double off = landingUp.angle(arriving(ship, left).transformInverse(new Vector3d(0, 1, 0)));
        // Por encima de catorce metros por segundo el golpe se cuenta igual.
        now = Math.min(14, now);
        double speed = Math.min(14, this.speed);
        // Un calculo a medio hacer que se acerca vale mas que uno perfecto que llega tarde.
        // Y si ya esta tocando, empezar de cero es quedarse sin golpe: la diferencia de postura se va corrigiendo mientras se clava.
        double part = left / lead((int) ship.volume());
        boolean good = Math.abs(ship.volume() - volume) < 0.04 * volume && off < Math.toRadians(part > 0.6 ? 8 : part > 0.35 ? 12 : part > 0.15 ? 16 : left > 0 ? 24 : 32) && now > 0.6 * speed - 0.5 && now < 1.6 * speed + 0.5;
        if (!good) Hundimiento.LOG.info("El golpe calculado de {} ya no vale: {} grados de diferencia, {} m/s y se conto con {}, abulta {} y eran {}, faltan {} s", ship.body.getUniqueId(), Math.round(Math.toDegrees(off)), Math.round(10 * now) / 10.0, Math.round(10 * speed) / 10.0, Math.round(ship.volume()), Math.round(volume), Math.round(10 * left) / 10.0);
        return good;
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
        hurry();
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
        // De dieciseis en dieciseis, sin buscar cada vez en que trozo de mundo cae el bloque: son medio millon de celdas.
        int lowest = level.getMinSection(), sx0 = g.ox + 1 >> 4, sy0 = g.oy + 1 >> 4, sz0 = g.oz + 1 >> 4, sw = (g.ox + g.nx >> 4) - sx0 + 1, sh = (g.oy + g.ny >> 4) - sy0 + 1, sd = (g.oz + g.nz >> 4) - sz0 + 1;
        net.minecraft.world.level.chunk.LevelChunkSection[] near = new net.minecraft.world.level.chunk.LevelChunkSection[sw * sh * sd];
        for (int cx = 0; cx < sw; cx++) for (int cz = 0; cz < sd; cz++) {
            var sections = level.getChunk(sx0 + cx, sz0 + cz).getSections();
            for (int cy = 0; cy < sh; cy++) {
                int k = sy0 + cy - lowest;
                if (k >= 0 && k < sections.length && !sections[k].hasOnlyAir()) near[cx + sw * (cz + sd * cy)] = sections[k];
            }
        }
        for (int y = 1, i; y < g.ny - 1; y++) for (int z = 1; z < g.nz - 1; z++) for (int x = 1; x < g.nx - 1; x++) {
            int bx = g.ox + x, by = g.oy + y, bz = g.oz + z;
            var part = near[(bx >> 4) - sx0 + sw * ((bz >> 4) - sz0 + sd * ((by >> 4) - sy0))];
            if (part == null) {
                // Todo aire: hasta el final del trozo no hay nada.
                x += 15 - (bx & 15);
                continue;
            }
            BlockState s = part.getBlockState(bx & 15, by & 15, bz & 15);
            i = g.index(x, y, z);
            if (g.solid[i] == 0 && (g.mask[i] & HullGrid.OPEN) == HullGrid.OPEN && (g.mask[i] & HullGrid.DOOR) == 0) {
                // Lo que no pesa ni estorba, como una antorcha, tambien hay que llevarselo.
                if (!s.isAir() && !s.liquid()) what[i] = Mould.LOOSE;
                continue;
            }
            if (s.isAir() || s.liquid()) continue;
            Byte kind = known.get(s);
            if (kind == null) known.put(s, kind = kind(s, (g.solid[i] & 255) >= 8));
            what[i] = kind;
        }
        // Un palo que ya se ha tumbado va entero con el pie en el que se ha doblado: el armazon no sabe seguir una pieza de un bloque de grueso puesta en diagonal.
        int[] rides = null;
        for (Stoop.Lain l : ship.lain()) {
            int foot = firm(g, what, l);
            if (foot < 0) {
                Hundimiento.LOG.info("El palo tumbado de {} no tiene cubierta firme en el pie", ship.body.getUniqueId());
                continue;
            }
            for (BlockPos p : l.cells()) {
                int i = g.indexOfBlock(p.getX(), p.getY(), p.getZ());
                if (i < 0 || what[i] == Mould.AIR) continue;
                if (rides == null) rides = new int[what.length];
                rides[i] = foot + 1;
                what[i] = Mould.LOOSE;
            }
        }
        // Una chimenea en pie es un tubo apoyado en la cubierta: va entera con lo que pisa. Con cada bloque por su cuenta, la grieta que pasa por debajo la cortaba en rodajas.
        java.util.List<int[]> feet = new java.util.ArrayList<>();
        for (java.util.List<BlockPos> stack : ship.stacks()) {
            java.util.Set<Integer> own = new java.util.HashSet<>(), under = new java.util.LinkedHashSet<>();
            int low = Integer.MAX_VALUE;
            for (BlockPos p : stack) {
                int i = g.indexOfBlock(p.getX(), p.getY(), p.getZ());
                if (i < 0 || what[i] == Mould.AIR) continue;
                own.add(i);
                low = Math.min(low, p.getY());
            }
            for (BlockPos p : stack) if (p.getY() == low) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int i = g.indexOfBlock(p.getX() + dx, low - 1, p.getZ() + dz);
                if (i >= 0 && what[i] > Mould.LOOSE && !own.contains(i)) under.add(i);
            }
            if (own.isEmpty() || under.size() < 3) continue;
            if (rides == null) rides = new int[what.length];
            feet.add(under.stream().mapToInt(Integer::intValue).toArray());
            for (int i : own) {
                what[i] = Mould.LOOSE;
                rides[i] = -feet.size();
            }
        }
        return new Mould.Hull(g.ox, g.oy, g.oz, g.nx, g.ny, g.nz, what, ship.built(), rides, feet.isEmpty() ? null : feet.toArray(new int[0][]), ship.spent(g.nx >= g.nz, g.nx >= g.nz ? g.ox : g.oz, Math.max(g.nx, g.nz)));
    }

    /** El bloque firme mas cercano al pie de un palo tumbado, sin contar los suyos: justo debajo puede haber una losa, una reja o un hueco. */
    private static int firm(HullGrid g, byte[] what, Stoop.Lain l) {
        java.util.Set<BlockPos> own = new java.util.HashSet<>(l.cells());
        int best = -1, least = Integer.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(l.foot().offset(-3, -3, -3), l.foot().offset(3, 2, 3))) {
            int i = g.indexOfBlock(p.getX(), p.getY(), p.getZ()), off = p.distManhattan(l.foot());
            if (i < 0 || off >= least || what[i] <= Mould.LOOSE || own.contains(p)) continue;
            least = off;
            best = i;
        }
        return best;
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
    private static Mould.Fall fall(Ship ship, HullGrid g, Vector3d velocity, double speed, Mould.Hull hull, double ahead, org.joml.Quaterniond turn, Vector3d place) {
        ServerLevel level = ship.level();
        Pose3dc pose = ship.body.logicalPose();
        Vector3d sky = turn.transformInverse(new Vector3d(0, 1, 0)), v = new Vector3d(velocity), spin = dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPhysicsHandle(ship.body).getAngularVelocity(new Vector3d());
        if (v.length() < 1.6) v.set(0, -1.6, 0);
        if (v.length() > 14) v.normalize(14);
        // Donde estara cuando llegue: un casco que baja de punta planea, y puede tocar a cien metros de aqui.
        Vector3d moved = turn.transform(new Vector3d(g.ox, g.oy, g.oz).sub(pose.rotationPoint())).add(pose.position()).fma(ahead, velocity);
        place.set(moved);
        double minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
        for (int c = 0; c < 8; c++) {
            Vector3d q = turn.transform(new Vector3d((c & 1) * g.nx, (c >> 1 & 1) * g.ny, (c >> 2) * g.nz)).add(moved);
            minX = Math.min(minX, q.x);
            maxX = Math.max(maxX, q.x);
            minZ = Math.min(minZ, q.z);
            maxZ = Math.max(maxZ, q.z);
        }
        // El fondo que habra debajo, cada dos bloques.
        BoundingBox3dc b = ship.body.boundingBox();
        int step = 2, x0 = (int) Math.floor(minX) - 14, z0 = (int) Math.floor(minZ) - 14, nx = ((int) Math.ceil(maxX) + 14 - x0) / step + 2, nz = ((int) Math.ceil(maxZ) + 14 - z0) / step + 2;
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
            if (Double.isNaN(h)) h = Landing.ground(level, x, z, (int) Math.min(b.minY() + 0.6 * (b.maxY() - b.minY()), level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z)) + 1, (int) (b.minY() - 24 - 1.5 * ahead * velocity.length()));
            top[k + nx * j] = (float) h;
            // El fondo por el que pregunta es el de cuando llegue, no el que tiene ahora debajo.
            if (h < b.minY() - 20 - 1.5 * ahead * velocity.length()) continue;
            seen++;
            BlockState s = level.getBlockState(at.set(x, (int) Math.ceil(h) - 1, z));
            if (Toughness.isSoil(s)) soils.merge(Mire.soilOf(s, ship.seaOver(x, z) - h), 1, Integer::sum);
            else rock++;
        }
        boolean hard = rock > 0.5 * Math.max(1, seen) || soils.isEmpty();
        Soil soil = soils.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Soil.ARENA);
        Vector3d local = new Vector3d(sky), p = new Vector3d(), scratch = new Vector3d();
        // Lo que todavia no esta cargado, o es un pozo sin fondo, se cuenta como el fondo de alrededor.
        double sum = 0;
        int known = 0;
        for (float t : top) if (t > -1e5f && t > b.minY() - 20 - 1.5 * ahead * velocity.length()) {
            sum += t;
            known++;
        }
        float usual = known > 0 ? (float) (sum / known) : (float) (b.minY() - ahead * Math.abs(velocity.y));
        for (int k = 0; k < top.length; k++) if (!(top[k] > -1e5f)) top[k] = usual;
        org.joml.Quaterniond q = new org.joml.Quaterniond(turn);
        double fast = v.length();
        Frame.Ground ground = new Frame.Ground() {
            final ThreadLocal<Vector3d> mine = ThreadLocal.withInitial(Vector3d::new);

            @Override
            public double deep(double x, double y, double z) {
                Vector3d w = q.transform(mine.get().set(x, y, z)).add(moved);
                double fx = (w.x - x0) / step, fz = (w.z - z0) / step;
                int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
                if (i < 0 || j < 0 || i >= nx - 1 || j >= nz - 1) return usual - w.y;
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

    // ---------------------------------------------------------------- el movimiento

    /** Segundos de golpe que se han visto ya, contados desde que toca; -1 si todavia no manda. */
    private double played = -1;
    /** Lo que hay que girar y llevar lo calculado para que caiga donde de verdad ha tocado el barco. */
    private final org.joml.Quaterniond heading = new org.joml.Quaterniond(), off = new org.joml.Quaterniond();
    private final Vector3d from = new Vector3d(), onto = new Vector3d(), aside = new Vector3d();

    private boolean lost;
    /** Segundos que ha tenido que esperar al calculo. */
    private double late;

    /** Si el barco va por donde dice el calculo del golpe, y no por el motor de fisicas. */
    boolean leads() {
        return played >= 0;
    }

    private Vector3d middle() {
        return new Vector3d(box.nx / 2.0, box.ny / 2.0, box.nz / 2.0);
    }

    /** Donde esta el barco, segun el calculo, tantos segundos despues de tocar: su giro, y el sitio de su centro. */
    private boolean computed(double since, org.joml.Quaterniond turn, Vector3d center) {
        Mould m = mould;
        double[][] two = m == null ? null : m.around(m.touchedAt() + since);
        if (two == null) return false;
        org.joml.Quaterniond[] q = new org.joml.Quaterniond[2];
        Vector3d[] c = new Vector3d[2];
        for (int k = 0; k < 2; k++) {
            double[] w = two[k];
            q[k] = new org.joml.Matrix3d(w[1], w[4], w[7], w[2], w[5], w[8], w[3], w[6], w[9]).getNormalizedRotation(new org.joml.Quaterniond());
            c[k] = q[k].transform(middle()).add(w[10], w[11], w[12]);
        }
        double f = two[1][0] <= two[0][0] ? 1 : Math.max(0, Math.min(1, (m.touchedAt() + since - two[0][0]) / (two[1][0] - two[0][0])));
        arrival.mul(q[0].slerp(q[1], f), turn);
        arrival.transform(c[0].lerp(c[1], f), center).add(place);
        // Se lleva a donde ha tocado de verdad.
        heading.mul(turn, turn);
        heading.transform(center.sub(from)).add(onto);
        return true;
    }

    private double ground(double x, double z) {
        double h = SeaFloor.of(level).silt.top((int) Math.floor(x), (int) Math.floor(z));
        return Double.isNaN(h) ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, (int) Math.floor(x), (int) Math.floor(z)) : h;
    }

    /** Empieza a mandar: se mira en que se diferencia lo calculado de como ha llegado. */
    private boolean take(Pose3dc pose) {
        Mould m = mould;
        if (m == null || Double.isNaN(m.touchedAt())) return false;
        heading.identity();
        from.zero();
        onto.zero();
        org.joml.Quaterniond turn = new org.joml.Quaterniond();
        Vector3d center = new Vector3d();
        if (!computed(0, turn, center)) return false;
        Vector3d along = box.nx >= box.nz ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1), was = turn.transform(new Vector3d(along)), is = pose.orientation().transform(new Vector3d(along));
        // Solo se corrige el rumbo y el sitio. Lo que cambie la inclinacion se va perdiendo en un segundo: el fondo es el que es.
        heading.rotationY(Math.atan2(is.x, is.z) - Math.atan2(was.x, was.z));
        Vector3d here = pose.transformPosition(middle().add(box.ox, box.oy, box.oz));
        double rise = 0;
        for (int k = -2; k <= 2; k++) {
            double s = 0.2 * k * Math.max(box.nx, box.nz);
            rise += (ground(here.x + is.x * s, here.z + is.z * s) - ground(center.x + was.x * s, center.z + was.z * s)) / 5;
        }
        from.set(center);
        onto.set(here.x, center.y + (Math.abs(rise) < 30 ? rise : 0), here.z);
        aside.set(here).sub(onto);
        pose.orientation().mul(heading.mul(turn, new org.joml.Quaterniond()).conjugate(), off);
        if (off.w < 0) off.set(-off.x, -off.y, -off.z, -off.w);
        played = 0;
        Hundimiento.LOG.info("El golpe de {} lleva el barco: llega a {} bloques y {} grados de lo calculado", ship.body.getUniqueId(), Math.round(10 * Math.hypot(here.x - center.x, Math.hypot(here.y - onto.y, here.z - center.z))) / 10.0, Math.round(Math.toDegrees(off.angle())));
        return true;
    }

    /** Lleva el barco a donde dice el calculo, en este paso del motor de fisicas. Devuelve false si todavia no puede. */
    boolean steer(dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle handle, double dt, Vector3dc gravity) {
        if (!going() || lost) return false;
        Pose3dc pose = ship.body.logicalPose();
        if (played < 0 && !take(pose)) return false;
        // Si el calculo todavia va por detras, se le espera: mas despacio, pero nunca por otro camino.
        double known = mould.known() - mould.touchedAt();
        // Si va tan por detras que se notaria a camara lenta, no se le espera: el barro lo lleva desde donde este, y la chapa se dobla cuando se sepa.
        late = played + dt > known ? late + dt : Math.max(0, late - dt / 4);
        if (late > 0.35) {
            Hundimiento.LOG.info("El calculo del golpe de {} va por detras, en el segundo {}: sigue por su cuenta", ship.body.getUniqueId(), Math.round(100 * played) / 100.0);
            lost = true;
            played = -1;
            return false;
        }
        played = Math.max(played, Math.min(known, played + dt));
        org.joml.Quaterniond turn = new org.joml.Quaterniond();
        Vector3d center = new Vector3d();
        if (!computed(played, turn, center)) return false;
        double left = Math.max(0, 1 - played / 1.5);
        left = left * left * (3 - 2 * left);
        new org.joml.Quaterniond().slerp(off, left).mul(turn, turn);
        center.fma(left, aside);
        Vector3d goal = turn.transform(new Vector3d(pose.rotationPoint()).sub(box.ox, box.oy, box.oz).sub(middle())).add(center);
        Vector3d v = goal.sub(pose.position()).div(dt), w = new Vector3d();
        // Si el calculo se hubiera equivocado de fondo, que mande el barro.
        if (center.y < ground(center.x, center.z) - 0.6 * box.ny) {
            Hundimiento.LOG.warn("El golpe de {} lo llevaria {} bloques por debajo del fondo: no se le hace caso", ship.body.getUniqueId(), Math.round(ground(center.x, center.z) - center.y));
            lost = true;
            played = -1;
            return false;
        }
        if (v.length() > 40) v.normalize(40);
        org.joml.Quaterniond by = turn.mul(new org.joml.Quaterniond(pose.orientation()).conjugate(), new org.joml.Quaterniond());
        if (by.w < 0) by.set(-by.x, -by.y, -by.z, -by.w);
        double sin = Math.sqrt(by.x * by.x + by.y * by.y + by.z * by.z);
        if (sin > 1e-7) w.set(by.x, by.y, by.z).mul(2 * Math.atan2(sin, by.w) / sin / dt);
        if (w.length() > 2) w.normalize(2);
        // El peso llega repartido a lo largo del paso: se descuenta lo que de verdad va a mover.
        v.fma(-Mire.EVEN * dt, gravity).sub(handle.getLinearVelocity(new Vector3d()));
        w.sub(handle.getAngularVelocity(new Vector3d()));
        if (!v.isFinite() || !w.isFinite()) return false;
        dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPipeline().wakeUp(ship.body);
        handle.addLinearAndAngularVelocity(v, w);
        return true;
    }

    private @Nullable Laying laying;
    private boolean placed;
    private int shown;

    /** Se cierra el mundo: lo que estuviera a medias se termina de poner ahora mismo. */
    void hurry() {
        if (!going() || ship.body.isRemoved()) return;
        if (laying == null && mould != null && mould.drawn) {
            Mould.Result last = end;
            if (last == null) {
                // Aun no se sabe como acaba: se queda como estaba antes del golpe.
                ship.plating().mould(List.of(), pieces);
                pieces = List.of();
                return;
            }
            laying = new Laying(ship, box, last);
            placed = false;
        }
        if (laying == null) return;
        if (!placed) laying.work(Long.MAX_VALUE / 4);
        Splitting.hide(ship.body, false);
        ship.plating().mould(laying.r.casts, pieces);
        pieces = laying.r.casts;
        laying = null;
    }

    /**
     * En un barco grande las etapas son solo dibujo. Mientras se ven, los bloques se van poniendo a escondidas donde acaban, un poco en cada tick, y al final se cambian los dos a la
     * vez: el juego no se para en ningun momento.
     */
    private boolean paint(long now) {
        Mould.Result last = end;
        if (laying == null && last != null) {
            laying = new Laying(ship, box, last);
            placed = false;
            Splitting.hide(ship.body, true);
        }
        double at = leads() ? played : (now - touched) / 20.0;
        boolean over = last != null && at >= last.since - 0.03;
        // Un tick los bloques y otro la arena: juntos se notan, y por separado no.
        if (laying != null && !placed && (over || (now & 1) == 1)) placed = laying.work(over ? Meter.room(6, 16) : Meter.room(1, 14));
        Mould.Result show = null;
        while (ready.peek() != null && ready.peek().since <= at + 0.02) show = ready.poll();
        if (over && placed) {
            Splitting.hide(ship.body, false);
            Laying done = laying;
            laying = null;
            ship.plating().mould(last.casts, pieces);
            pieces = last.casts;
            finished(last, done, now);
            return true;
        }
        if (show != null) {
            ship.plating().mould(show.casts, pieces);
            pieces = show.casts;
            shown++;
            Hundimiento.LOG.info("El armazon de {} a los {} s: {} uniones rotas, solo dibujo en {} moldes, {} s despues de tocar", ship.body.getUniqueId(), Math.round(100 * show.since) / 100.0, show.cuts, show.casts.size(), (now - touched) / 20.0);
            if (level.random.nextInt(2) == 0) ship.groan(2);
        }
        return false;
    }

    /** Los trozos que ya no tocan el resto del casco: el barco decide cuales se sostienen donde estan y cuales tienen que caer. */
    private void scatter(Mould.Result r) {
        if (r.riders > 0) Hundimiento.LOG.info("Los palos tumbados de {}: {} bloques, {} sin sitio y {} separados", ship.body.getUniqueId(), r.riders, r.unseated, r.apart);
        for (int[] cells : r.islands) {
            List<BlockPos> some = new ArrayList<>(cells.length);
            for (int i : cells) some.add(at(box, i));
            ship.loosen(some);
        }
    }

    /** Los palos tumbados han ido con su pie: se apunta donde han quedado. */
    private void follow(Mould.Result r) {
        List<Stoop.Lain> lain = ship.lain();
        if (lain.isEmpty()) return;
        var at = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        for (Stoop.Lain l : lain) {
            at.put(index(l.foot()), index(l.foot()));
            for (BlockPos p : l.cells()) at.put(index(p), index(p));
        }
        for (Mould.Move m : r.moves) if (at.containsKey(m.from())) at.put(m.from(), m.to());
        for (int i : r.lost) if (at.containsKey(i)) at.put(i, -1);
        lain.replaceAll(l -> {
            List<BlockPos> cells = new ArrayList<>();
            for (BlockPos p : l.cells()) {
                int i = at.get(index(p));
                if (i >= 0) cells.add(at(box, i));
            }
            int foot = at.get(index(l.foot()));
            return new Stoop.Lain(foot < 0 ? l.foot() : at(box, foot), cells, l.girth(), l.rests());
        });
    }

    private int index(BlockPos p) {
        int i = box.indexOfBlock(p.getX(), p.getY(), p.getZ());
        return i < 0 ? -2 : i;
    }

    private void finished(Mould.Result r, Laying l, long now) {
        follow(r);
        scatter(r);
        Vector3d p = ship.somewhere(level.random);
        level.playSound(null, p.x, p.y, p.z, ship.isMetal() ? Sounds.TEAR : Sounds.SPLINTER, SoundSource.BLOCKS, 3, 0.7f);
        ship.groan(2);
        Hundimiento.LOG.info("El armazon de {}: {} s de golpe, terminados {} s despues de empezar y {} s despues de tocar; {} MJ en doblarse, {} uniones rotas de {}, {} trozos; {} bloques cambian de sitio, {} celdas escritas, {} se pierden, {} moldes; puesto en {} ms en {} ticks, el peor {} ms", ship.body.getUniqueId(), Math.round(10 * r.since) / 10.0,
                Math.round((System.nanoTime() - asked) / 1e8) / 10.0, (now - touched) / 20.0, Math.round(r.work / 1e6), r.cuts, r.bonds, r.pieces, r.moves.size(), l.written, r.lost.length, r.casts.size(), l.spent / 1_000_000, l.ticks, l.longest / 1_000_000);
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
        if (Rupture.rushed(level) && ready.isEmpty() && !job.isDone()) try {
            job.join();
        } catch (RuntimeException e) {
            return false;
        }
        if (mould != null && mould.drawn) return paint(now);
        if (laying == null) {
            Mould.Result r = ready.poll();
            if (r == null) return false;
            laying = new Laying(ship, box, r);
            placed = false;
            Splitting.hide(ship.body, true);
        }
        Mould.Result r = laying.r;
        boolean due = leads() ? played >= r.since - 0.03 : (now - touched) / 20.0 >= r.since || r.last && shown > 0;
        // Se va poniendo con tiempo y a escondidas; si ya se tendria que estar viendo, mas deprisa.
        if (!placed) placed = laying.work(due ? 45_000_000 : 22_000_000);
        // En su momento: lo que pasa al segundo de tocar fondo se ve al segundo.
        if (!placed || !due) return false;
        Splitting.hide(ship.body, false);
        int written = laying.written;
        long spent = laying.spent, longest = laying.longest;
        int ticks = laying.ticks;
        laying = null;
        shown++;
        next = now + 3;
        ship.plating().mould(r.casts, pieces);
        pieces = r.casts;
        follow(r);
        if (!r.last) {
            Hundimiento.LOG.info("El armazon de {} a los {} s: {} uniones rotas, {} bloques cambian de sitio, {} celdas escritas; puesto en {} ms en {} ticks, el peor {} ms, {} s despues de tocar", ship.body.getUniqueId(), Math.round(100 * r.since) / 100.0, r.cuts, r.moves.size(), written, spent / 1_000_000, ticks, longest / 1_000_000, (now - touched) / 20.0);
            if (level.random.nextInt(2) == 0) ship.groan(2);
            return false;
        }
        scatter(r);
        Vector3d p = ship.somewhere(level.random);
        level.playSound(null, p.x, p.y, p.z, ship.isMetal() ? Sounds.TEAR : Sounds.SPLINTER, SoundSource.BLOCKS, 3, 0.7f);
        ship.groan(2);
        Hundimiento.LOG.info("El armazon de {}: {} s de golpe, terminados {} s despues de empezar y {} s despues de tocar; {} MJ en doblarse, {} uniones rotas de {}, {} trozos; {} bloques cambian de sitio, {} celdas escritas, {} se pierden, {} moldes; puesto en {} ms en {} ticks, el peor {} ms", ship.body.getUniqueId(), Math.round(10 * r.since) / 10.0,
                Math.round((System.nanoTime() - asked) / 1e8) / 10.0, (now - touched) / 20.0, Math.round(r.work / 1e6), r.cuts, r.bonds, r.pieces, r.moves.size(), written, r.lost.length, r.casts.size(), spent / 1_000_000, ticks, longest / 1_000_000);
        return true;
    }

    /** El dibujo de la ultima etapa, que la siguiente sustituye. */
    private List<com.leorivdia.hundimiento.core.Strain.Cast> pieces = List.of();

    static BlockPos at(HullGrid box, int i) {
        int layer = box.nx * box.nz, rest = i % layer;
        return new BlockPos(box.ox + rest % box.nx, box.oy + i / layer, box.oz + rest / box.nx);
    }

    /** Como tiene que quedar una celda: que bloque, sus datos y sus marcas. Con aire, vacia. */
    private record Load(BlockState state, @Nullable CompoundTag data, float wound, int mark) {
    }

    private static final Load NOTHING = new Load(Blocks.AIR.defaultBlockState(), null, 0, 0);

    /**
     * Lleva cada bloque a donde ha quedado. Primero se mira como tiene que quedar cada celda, y solo se tocan las que cambian: si una pared entera baja un bloque, casi toda ella sigue
     * siendo la misma pared. En un barco enorme son cien mil bloques: se hace a ratos y sin que nadie lo vea, y cuando estan todos en su sitio se ensenan a la vez, con su forma. Asi ni
     * se para el juego ni se ve ningun salto.
     */
    static final class Laying {
        private final Ship ship;
        private final ServerLevel level;
        private final HullGrid box;
        private final Mould.Result r;
        private final Map<BlockPos, Load> want;
        private final List<BlockPos> to;
        private final List<Load> loads;
        private int step, at, kept, written, ticks;
        private long spent, longest;
        private List<Map.Entry<BlockPos, Load>> plan = List.of();

        Laying(Ship ship, HullGrid box, Mould.Result r) {
            this.ship = ship;
            this.level = ship.level();
            this.box = box;
            this.r = r;
            want = new java.util.LinkedHashMap<>(2 * r.moves.size() + r.lost.length);
            to = new ArrayList<>(r.moves.size());
            loads = new ArrayList<>(r.moves.size());
        }

        long nanos() {
            return spent;
        }

        int turns() {
            return ticks;
        }

        /** Trabaja ese rato, en nanosegundos. Devuelve true cuando ya esta todo puesto. */
        boolean work(long budget) {
            long from = System.nanoTime(), end = from + budget;
            Splitting.bulk(level, ship.body, () -> {
                ship.moving = true;
                try {
                    while (step < 6 && System.nanoTime() < end) if (!some()) {
                        step++;
                        at = 0;
                    }
                } finally {
                    ship.moving = false;
                }
            }, () -> step >= 6 && bruised == 0);
            long took = System.nanoTime() - from;
            spent += took;
            longest = Math.max(longest, took);
            ticks++;
            if (step < 6) return false;
            if (r.last) for (; bruised < r.hurtAt.length; bruised++) {
                if ((bruised & 63) == 0 && System.nanoTime() > end) return false;
                int k = bruised;
                BlockPos p = Moulding.at(box, r.hurtAt[k]);
                if (ship.isWall(p)) ship.setWound(p, Math.max(ship.woundAt(p), Math.min(0.8f, 0.2f + 0.6f * r.hurt[k])));
            }
            ship.hurt();
            return true;
        }

        /** Un punado mas de este paso. Devuelve false si ya no queda ninguno. */
        private boolean some() {
            int size = step == 0 ? r.lost.length : step == 1 ? r.moves.size() : step == 2 ? loads.size() : plan.size();
            if (step == 3) return sort();
            int end = Math.min(size, at + 64);
            for (; at < end; at++) switch (step) {
                case 0 -> lose(Moulding.at(box, r.lost[at]));
                case 1 -> take(r.moves.get(at));
                case 2 -> {
                    Load old = want.put(to.get(at), loads.get(at));
                    if (old != null && old != NOTHING) ship.litter().add(old.state);
                }
                case 4 -> put(plan.get(at));
                default -> {
                    BlockPos p = plan.get(at).getKey();
                    Load l = plan.get(at).getValue();
                    if (l.mark != 0) ship.trace(p, Traces.way(l.mark), Traces.axis(l.mark), Traces.scrape(l.mark), Traces.soot(l.mark));
                    if (l.wound > 0) ship.setWound(p, l.wound);
                }
            }
            return at < size;
        }

        private java.util.@Nullable Iterator<Map.Entry<BlockPos, Load>> left;
        private final it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap<List<Map.Entry<BlockPos, Load>>> parts = new it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap<>();

        /** Trozo a trozo de mundo: por cada uno que se toca, el motor de fisicas y el juego lo repasan entero, y asi se toca una vez. Tambien se ordena poco a poco. */
        private boolean sort() {
            if (left == null) {
                left = want.entrySet().iterator();
                plan = new ArrayList<>(want.size());
            }
            for (int k = 0; k < 1024 && left.hasNext(); k++) {
                Map.Entry<BlockPos, Load> e = left.next();
                parts.computeIfAbsent(net.minecraft.core.SectionPos.asLong(e.getKey()), x -> new ArrayList<>()).add(e);
            }
            if (left.hasNext()) return true;
            for (int k = 0; k < 40 && !parts.isEmpty(); k++) plan.addAll(parts.removeFirst());
            return !parts.isEmpty();
        }

        private int bruised;

        private void lose(BlockPos p) {
            BlockState s = level.getBlockState(p);
            if (s.isAir()) return;
            if (s.hasBlockEntity() || s.getCollisionShape(level, p).isEmpty()) Spill.smash(level, p);
            else {
                want.put(p, NOTHING);
                // De un barco enorme quedan solo unos cientos de restos a la vista; en uno normal, todos.
                if (kept++ < 600 || ship.built() < 150) ship.litter().add(s);
            }
        }

        private void take(Mould.Move m) {
            BlockPos from = Moulding.at(box, m.from()), goal = Moulding.at(box, m.to());
            BlockState s = level.getBlockState(from);
            // Dos moldes no pueden llevarse el mismo bloque, ni nadie lo que ya se ha perdido.
            if (s.isAir() || want.putIfAbsent(from, NOTHING) != null) return;
            if (!ship.hasRoomFor(goal)) {
                ship.litter().add(s);
                if (s.hasBlockEntity()) Breaker.lift(level, from);
                return;
            }
            float wound = ship.woundAt(from);
            int mark = ship.traceAt(from);
            to.add(goal);
            loads.add(new Load(s, s.hasBlockEntity() ? Breaker.lift(level, from) : null, wound, mark));
        }

        private void put(Map.Entry<BlockPos, Load> e) {
            BlockPos p = e.getKey();
            Load l = e.getValue();
            BlockState there = level.getBlockState(p);
            if (there.hasBlockEntity()) {
                Spill.smash(level, p);
                there = level.getBlockState(p);
            }
            ship.heal(p, there);
            if (there == l.state && l.data == null) return;
            level.setBlock(p, l.state, Breaker.QUIET);
            written++;
            if (l.data != null) Breaker.restore(level, p, l.data);
        }
    }
}
