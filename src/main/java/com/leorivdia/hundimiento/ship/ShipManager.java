package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.wreck.Debris;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lleva la cuenta de los barcos de cada dimension. Todo ocurre en el hilo del servidor salvo el analisis. */
public final class ShipManager {
    static final ExecutorService WORKERS = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "Hundimiento-analisis");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private static final Map<ServerLevel, Map<SubLevel, Ship>> SHIPS = new HashMap<>();

    private static long spent;
    private static double average;

    private ShipManager() {
    }

    private static volatile boolean ownBuoyancy;

    /**
     * Si el mod calcula la flotacion de todos los bloques. Sable la calcula bloque a bloque y con barcos enormes se lleva casi
     * todo el tick; aqui se hace por grupos. Se decide al arrancar el mundo porque el agua se oculta al motor de fisicas.
     */
    public static boolean ownBuoyancy() {
        return ownBuoyancy;
    }

    public static void onServerStarting(ServerAboutToStartEvent event) {
        ownBuoyancy = Config.FLOTACION_RAPIDA.get();
        Hundimiento.LOG.info("Flotacion por grupos {}", ownBuoyancy ? "activada" : "desactivada");
    }

    /** Tiempo medio que gasta el mod en cada tick del servidor, en milisegundos. */
    public static double averageMillis() {
        return average;
    }

    public static Collection<Ship> ships(ServerLevel level) {
        Map<SubLevel, Ship> map = SHIPS.get(level);
        return map == null ? List.of() : map.values();
    }

    public static @Nullable Ship get(ServerLevel level, SubLevel body) {
        Map<SubLevel, Ship> map = SHIPS.get(level);
        return map == null ? null : map.get(body);
    }

    /** Guarda un barco y lo olvida, como si se descargara la zona; se vuelve a leer en el siguiente tick. */
    public static void reload(ServerLevel level, SubLevel body) {
        Map<SubLevel, Ship> map = SHIPS.get(level);
        Ship ship = map == null ? null : map.remove(body);
        if (ship != null) ship.save();
    }

    public static @Nullable Ship nearest(ServerLevel level, Vec3 point) {
        Ship best = null;
        double distance = Double.MAX_VALUE;
        for (Ship ship : ships(level)) {
            if (ship.sim() == null || ship.sim().layout.roomCount == 0) continue;
            var box = ship.body.boundingBox();
            double dx = Math.max(0, Math.max(box.minX() - point.x, point.x - box.maxX()));
            double dy = Math.max(0, Math.max(box.minY() - point.y, point.y - box.maxY()));
            double dz = Math.max(0, Math.max(box.minZ() - point.z, point.z - box.maxZ()));
            double d = dx * dx + dy * dy + dz * dz;
            if (d < distance) {
                distance = d;
                best = ship;
            }
        }
        return best;
    }

    private static Map<SubLevel, Ship> fleet(ServerLevel level, ServerSubLevelContainer container) {
        return SHIPS.computeIfAbsent(level, l -> {
            container.addObserver(HEIR);
            return new HashMap<>();
        });
    }

    /** Los pecios que acaban de cargarse metidos en la arena: si el motor de fisicas los viera asi, los sacaria de un empujon. */
    private static void adopt(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        Map<SubLevel, Ship> map = fleet(level, container);
        List<Ship> fresh = null;
        for (ServerSubLevel body : container.getAllSubLevels()) {
            if (body.isRemoved() || map.containsKey(body) || Splitting.GUESTS.contains(body) || !Ship.buried(body)) continue;
            if (fresh == null) fresh = new java.util.ArrayList<>();
            fresh.add(new Ship(body));
        }
        if (fresh == null) return;
        for (Ship ship : fresh) map.put(ship.body, ship);
        for (Ship ship : fresh) guard(ship, ship::settle);
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        // Con F3 y L se ve lo que gasta cada cosa.
        level.getProfiler().push("hundimiento");
        long from = System.nanoTime();
        try {
            tick(level);
        } finally {
            Meter.own(System.nanoTime() - from);
            level.getProfiler().pop();
        }
    }

    private static void tick(ServerLevel level) {
        long begin = System.nanoTime();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        Map<SubLevel, Ship> map = fleet(level, container);
        inheritance = null;
        crumb = false;
        mother = null;
        for (ServerSubLevel body : CRUMBS) {
            if (body.isRemoved() || body.getLevel() != level) continue;
            Breaker.crumble(level, body, level.random, SUNK.remove(body));
            crumbled = true;
        }
        CRUMBS.removeIf(body -> body.isRemoved() || body.getLevel() == level);
        for (Ship ship : map.values()) ship.moving = ship.isSplitting();
        map.values().removeIf(ship -> {
            if (!ship.body.isRemoved() && container.getSubLevel(ship.body.getUniqueId()) == ship.body) return false;
            ship.abandon();
            return true;
        });
        long now = level.getGameTime();
        Helms.tick(level);
        for (ServerSubLevel body : List.copyOf(container.getAllSubLevels())) {
            if (body.isRemoved() || Splitting.GUESTS.contains(body)) continue;
            Ship ship = map.computeIfAbsent(body, b -> new Ship(body));
            guard(ship, () -> ship.tick(now));
        }
        Meter.begin();
        level.getProfiler().push("choques");
        guard(null, () -> Impacts.process(level));
        Meter.lap("choques");
        level.getProfiler().popPush("fondo");
        guard(null, () -> Slicks.tick(level));
        guard(null, () -> SeaGap.tick(level));
        guard(null, () -> SeaFloor.tick(level));
        Meter.lap("fondo");
        level.getProfiler().pop();
        SoftGround.refresh(level, container.getAllSubLevels(), map);
        boolean gone = false;
        for (Ship ship : map.values()) {
            ship.forgetLoss();
            gone |= ship.body.isRemoved();
        }
        // Si se guarda la partida con cuerpos deshechos pendientes de retirar, Sable falla y el mundo se queda sin guardar.
        if (gone || crumbled) flush(container);
        crumbled = false;
        spent += System.nanoTime() - begin;
        if (level.dimension() == Level.OVERWORLD) {
            average += (spent / 1e6 - average) * 0.05;
            spent = 0;
        }
    }

    private static int failures;

    /** Errores propios desde que se abrio el mundo. */
    public static int failures() {
        return failures;
    }

    /** Un error con un barco no puede cerrarle el mundo a nadie: se apunta en el registro y el juego sigue. */
    private static void guard(@Nullable Ship ship, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            // Un cuerpo que ha desaparecido a mitad del calculo no es un error: ya no hay nada que calcular.
            if (ship != null && ship.body.isRemoved()) return;
            if (++failures <= 10) Hundimiento.LOG.error("Error interno con el barco {}", ship == null ? null : ship.body.getUniqueId(), e);
        }
    }

    public static void onPhysicsTick(ForgeSablePrePhysicsTickEvent event) {
        long begin = System.nanoTime();
        guard(null, () -> adopt(event.getPhysicsSystem().getLevel()));
        for (Ship ship : ships(event.getPhysicsSystem().getLevel())) {
            guard(ship, () -> ship.physicsTick(event.getPhysicsSystem(), event.getTimeStep()));
        }
        spent += System.nanoTime() - begin;
    }

    /** Sable se salta algunos cuerpos cuando hay que retirar varios a la vez: se repite hasta que no quede ninguno. */
    private static void flush(ServerSubLevelContainer container) {
        for (int k = 0; k < 64; k++) {
            container.processSubLevelRemovals();
            boolean left = false;
            for (SubLevel body : container.getAllSubLevels()) left |= body.isRemoved();
            if (!left) return;
        }
    }

    /** Antes de guardar al salir se retiran los cuerpos deshechos, que harian fallar el guardado. */
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            // Los escombros que un pecio tenia a medio repartir se quedan en el fondo, no se pierden al salir.
            for (Ship ship : List.copyOf(ships(level))) ship.tidy();
            SeaFloor.finish(level);
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) flush(container);
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        SHIPS.clear();
        Impacts.clear();
        Slicks.clear();
        Blasts.forget();
        Splitting.clear();
        CRUMBS.clear();
        SUNK.clear();
        Power.clear();
        Helms.clear();
        Stale.clear();
        SeaGap.clear();
        SeaFloor.clear();
        SoftGround.clear();
    }

    public static void onBlockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        Map<SubLevel, Ship> map = SHIPS.get(level);
        if (map == null || map.isEmpty()) return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) return;
        var plot = container.getPlot(pos.getX() >> 4, pos.getZ() >> 4);
        if (plot == null) return;
        Ship ship = map.get(plot.getSubLevel());
        if (ship != null) ship.onBlockChanged(pos, before, after);
    }

    /** Barco cuya parcela contiene el bloque. */
    public static @Nullable Ship at(ServerLevel level, BlockPos pos) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !container.inBounds(pos)) return null;
        var plot = container.getPlot(pos.getX() >> 4, pos.getZ() >> 4);
        return plot == null ? null : get(level, plot.getSubLevel());
    }

    /** Si hay casco en ese punto del mundo o pegado a el. */
    static boolean touches(ServerLevel level, double x, double y, double z) {
        return touches(level, x, y, z, null);
    }

    static boolean touches(ServerLevel level, double x, double y, double z, @Nullable Ship except) {
        for (Ship ship : ships(level)) if (ship != except && ship.occupies(x, y, z)) return true;
        return false;
    }

    /** Lo que se lleva la parte que se esta separando: su agua, sus danos y el hueco por el que se rompio. */
    private static @Nullable CompoundTag inheritance;

    /** Trocitos que se acaban de separar de un barco danado y que pasan a ser escombros. */
    private static final List<ServerSubLevel> CRUMBS = new ArrayList<>();
    /** De ellos, los que se han soltado de un barco ya hundido: van directos al fondo. */
    private static final Set<ServerSubLevel> SUNK = new HashSet<>();
    private static boolean crumb, crumbled;
    /** Barco del que se esta separando un trozo, y familia de cada cuerpo nacido asi. */
    private static @Nullable Ship mother;
    private static final Map<SubLevel, UUID> FAMILY = new java.util.WeakHashMap<>();

    static @Nullable UUID familyOf(SubLevel body) {
        return FAMILY.get(body);
    }

    static void leave(CompoundTag tag) {
        inheritance = tag;
    }

    /** Sable avisa aqui de cada cuerpo nuevo, justo al crearlo y antes de llenarlo de bloques. */
    private static final SubLevelObserver HEIR = new SubLevelObserver() {
        @Override
        public void onSubLevelAdded(SubLevel body) {
            if (!(body instanceof ServerSubLevel server)) return;
            if (inheritance != null) server.setUserDataTag(inheritance);
            if (crumb) CRUMBS.add(server);
            if (mother != null) {
                FAMILY.put(server, mother.family());
                if (crumb && mother.sunk()) SUNK.add(server);
            }
            mother = null;
            inheritance = null;
            crumb = false;
        }
    };

    /** Sable separa por su cuenta los trozos que se quedan sueltos; aqui se reparte el agua antes de que lo haga. */
    public static void onSplit(Level world, BoundingBox3ic bounds, Collection<BlockPos> blocks) {
        if (!(world instanceof ServerLevel level) || blocks.isEmpty()) return;
        BlockPos anchor = blocks.iterator().next();
        Ship ship = at(level, anchor);
        if (ship == null) return;
        ship.moving = true;
        mother = ship;
        crumb = ship.recentlyHurt() && blocks.size() <= (ship.sunk() ? 300 : Debris.MAX_PIECES);
        if (blocks.size() >= 60 && ship.sim() != null) {
            boolean stays = blocks.size() > 300 && ship.leaves(blocks);
            CompoundTag tag = ship.halve(blocks, anchor);
            if (stays) ship.pin(tag);
            leave(tag);
        }
    }

    /** Cuerpos nacidos al partirse un barco, para poder seguirles la pista en las pruebas. */
    public static final Map<ServerSubLevel, ServerSubLevel> SPLITS = new java.util.WeakHashMap<>();

    static void noteSplit(ServerSubLevel from, ServerSubLevel piece) {
        SPLITS.put(piece, from);
    }

    /** Si lo que hay justo debajo de ese bloque del mundo es el casco de un barco clavado en el fondo. */
    public static boolean holdsUp(ServerLevel level, BlockPos pos) {
        for (Ship ship : ships(level)) if (ship.inMud() && ship.occupies(pos.getX() + 0.5, pos.getY() - 0.5, pos.getZ() + 0.5)) return true;
        return false;
    }

    /** Un barco grande que tenga ese punto dentro de su caja. */
    static @Nullable Ship around(ServerLevel level, double x, double y, double z) {
        for (Ship ship : ships(level)) if (!ship.isTower() && !ship.body.isRemoved() && ship.body.boundingBox().contains(x, y, z)) return ship;
        return null;
    }

    /** Barco con una sala en ese punto del mundo. */
    static @Nullable Ship containing(ServerLevel level, Vec3 p) {
        for (Ship ship : ships(level)) if (!Double.isNaN(ship.surfaceAt(p.x, p.y, p.z))) return ship;
        return null;
    }

    public static final ShipWater.Source WATER = new ShipWater.Source() {
        @Override
        public double surfaceAt(Level level, double x, double y, double z) {
            if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) return ShipWater.OUTSIDE;
            for (Ship ship : ships(server)) {
                double surface = ship.surfaceAt(x, y, z);
                if (!Double.isNaN(surface)) return surface;
            }
            return ShipWater.OUTSIDE;
        }

        @Override
        public Vec3 currentAt(Level level, double x, double y, double z) {
            if (!(level instanceof ServerLevel server)) return Vec3.ZERO;
            for (Ship ship : ships(server)) {
                if (!Double.isNaN(ship.surfaceAt(x, y, z))) return ship.currentAt(x, y, z);
            }
            return Vec3.ZERO;
        }

        @Override
        public double headAt(Level level, BlockPos cell, double x, double y, double z) {
            Ship ship = level instanceof ServerLevel server ? at(server, cell) : null;
            return ship == null || ship.sim() == null ? Double.NaN : ship.waterAt(cell, x, y, z);
        }

        @Override
        public @Nullable Vector3d worldOf(Level level, BlockPos cell, double x, double y, double z) {
            Ship ship = level instanceof ServerLevel server ? at(server, cell) : null;
            return ship == null || ship.sim() == null ? null : ship.body.logicalPose().transformPosition(new Vector3d(x, y, z));
        }

        @Override
        public boolean soaked(Level level, BlockPos block) {
            Ship ship = level instanceof ServerLevel server ? at(server, block) : null;
            return ship != null && ship.soaked(block, 0.3);
        }
    };
}
