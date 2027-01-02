package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.net.DrawnPayload;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Un barco que se esta separando en dos cuerpos. Mover medio barco enorme de golpe congelaria el juego varios segundos, asi que
 * los bloques pasan al cuerpo nuevo poco a poco; hasta que no termina, y hasta tener estudiadas las dos mitades, ambas se
 * mueven como si siguieran siendo una sola pieza.
 */
public final class Splitting {
    /** Tiempo por tick para mover bloques: corto en barcos normales, mas largo en los enormes para que no se eternice. */
    private static final long SHORT = 12_000_000, LONG = 26_000_000;
    private static final int BATCH = 96;
    /** Ticks que se espera como mucho a que los jugadores terminen de dibujar. */
    private static final int PATIENCE = 300;

    /** Cuerpos nuevos que aun no son barcos por su cuenta. */
    static final Set<ServerSubLevel> GUESTS = new HashSet<>();
    private static final Set<ServerSubLevel> INVOLVED = new HashSet<>();
    /** Cascos que se estan arrugando contra el fondo: hasta que acaben no se buscan trozos sueltos. */
    static final Set<ServerSubLevel> BUSY = new HashSet<>();

    /**
     * Parcelas cuyos cambios aun no se cuentan a los jugadores. Si se contaran enseguida, media eslora dejaria de verse hasta que
     * cada ordenador dibujase la mitad nueva: se espera a que este dibujada, que ocupa justo el mismo sitio, y luego se cuentan.
     */
    private static final Set<LevelPlot> SECRET = new HashSet<>();

    /** Si los cambios de este trozo de parcela tienen que esperar. */
    public static boolean hides(PlotChunkHolder chunk) {
        if (SECRET.isEmpty()) return false;
        for (LevelPlot plot : SECRET) if (plot.contains(chunk.getPos())) return true;
        return false;
    }

    public static boolean hides(SubLevel body) {
        return !SECRET.isEmpty() && SECRET.contains(body.getPlot());
    }

    /** Separaciones que esperan a que algun jugador termine de dibujar. */
    private static final Map<Integer, Splitting> ASKED = new HashMap<>();
    private static int tickets;

    private static boolean batching, bulking;

    /** Si se estan cambiando muchos bloques de una vez: la caja del barco se mide al final. */
    public static boolean bulking() {
        return bulking;
    }

    private static final Set<Shrinkable> TOUCHED = new HashSet<>();

    /** Trozo de parcela cuya caja hay que volver a medir. */
    public interface Shrinkable {
        void hundimiento$measure();
    }

    /** Al quitar muchos bloques seguidos, Sable mide la caja del trozo una y otra vez; aqui se mide una sola vez al final. */
    public static boolean postpone(Shrinkable chunk) {
        if (!batching) return false;
        TOUCHED.add(chunk);
        return true;
    }

    /** Mientras se reparten los bloques, Sable no debe buscar trozos sueltos: los encontraria a medias. */
    public static boolean involves(ServerSubLevel body) {
        return !INVOLVED.isEmpty() && INVOLVED.contains(body);
    }

    /** Si hay que esperar para buscar trozos sueltos en este cuerpo. */
    public static boolean unsettled(ServerSubLevel body) {
        if (involves(body) || !BUSY.isEmpty() && BUSY.contains(body)) return true;
        // Mientras el golpe todavia lo esta arrugando es un solo casco: los trozos se cuentan cuando ha terminado.
        Ship ship = ShipManager.get(body.getLevel(), body);
        return ship != null && (ship.isMoulding() || ship.isStooping());
    }

    static void clear() {
        GUESTS.clear();
        BUSY.clear();
        INVOLVED.clear();
        SECRET.clear();
        ASKED.clear();
        TOUCHED.clear();
        MOVING.clear();
        batching = bulking = weigh = false;
    }

    private final Ship host;
    private final ServerLevel level;
    private final ServerSubLevel guest;
    private final List<BlockPos> moved;
    private final BlockPos anchor, center;
    private final Ship.Side side;
    private final CompoundTag wounds;
    private final SubLevelAssemblyHelper.AssemblyTransform transform;
    /** Si lo que se separa es una chimenea o un palo caido, y no medio barco. */
    boolean onlyFelled() {
        return felled != null;
    }

    private final long begin = System.nanoTime();
    private int cursor, wait, ticket, patience;
    private long askedAt;
    private boolean told, visible;
    private dev.ryanhcode.sable.api.physics.constraint.@Nullable PhysicsConstraintHandle aside;
    private final Set<UUID> drawing = new HashSet<>();
    private long spent;

    // El barco entero como un solo solido, con la masa que tenia antes de empezar.
    private final double mass;
    private final Vector3d com, velocity = new Vector3d(), spin = new Vector3d();
    private final Matrix3d inertia, inverse;
    private final Vector3d hostSet = new Vector3d(), hostSpin = new Vector3d();
    private boolean set;
    private final Vector3d a = new Vector3d(), b = new Vector3d(), c = new Vector3d(), origin = new Vector3d();

    private final Hinge.@Nullable Plan hinge;
    /** Si lo que se separa es una chimenea o un mastil, como cae. */
    private final Masts.@Nullable Fall felled;

    Splitting(Ship host, List<BlockPos> moved, Ship.Side side, Hinge.@Nullable Plan hinge, Masts.@Nullable Fall fall) {
        this.host = host;
        this.hinge = hinge;
        felled = fall;
        this.level = host.level();
        this.moved = moved;
        this.side = side;
        anchor = moved.getFirst();
        MassData data = host.body.getMassTracker();
        mass = data.getMass();
        com = new Vector3d(data.getCenterOfMass());
        inertia = new Matrix3d(data.getInertiaTensor());
        inverse = inertia.invert(new Matrix3d());
        RigidBodyHandle handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(host.body);
        handle.getLinearVelocity(velocity);
        handle.getAngularVelocity(spin);
        wounds = host.woundsOf(side, anchor);
        host.moving = true;
        INVOLVED.add(host.body);
        BoundingBox3i bounds = BoundingBox3i.from(moved);
        bounds.expand(1, 1, 1);
        // Lo que ya habia cambiado, como los bloques arrancados por la grieta, si se cuenta ahora.
        LevelPlot plot = host.body.getPlot();
        for (PlotChunkHolder chunk : List.copyOf(plot.getLoadedChunks())) chunk.broadcastChanges(chunk.getChunk());
        SECRET.add(plot);
        cursor = Math.min(BATCH, moved.size());
        guest = SubLevelAssemblyHelper.assembleBlocks(level, anchor, List.copyOf(moved.subList(0, cursor)), bounds);
        GUESTS.add(guest);
        INVOLVED.add(guest);
        center = guest.getPlot().getCenterBlock();
        transform = new SubLevelAssemblyHelper.AssemblyTransform(anchor, center, 0, Rotation.NONE, level);
        if (moved.size() >= HUGE) {
            MOVING.add(host.body);
            MOVING.add(guest);
        }
    }

    /** Devuelve true cuando las dos mitades ya son barcos independientes. */
    boolean tick() {
        if (host.body.isRemoved() || guest.isRemoved()) {
            finish();
            return true;
        }
        // Las dos mitades estan una dentro de otra hasta que se las une con la bisagra: que el motor de fisicas no pierda el tiempo en separarlas.
        if (aside == null && hinge != null) aside = Hinge.passage(level, host.body, guest);
        if (cursor < moved.size()) {
            move();
            return false;
        }
        if (!told) {
            if (!everyoneHasDrawn()) return false;
            told = true;
            patience = 0;
            // La mitad nueva ya se ve: se borra la copia vieja, la nueva recibe su agua, sus danos y su hueco, y las dos se estudian.
            SECRET.remove(host.body.getPlot());
            CompoundTag tag = host.halve(side, anchor, wounds, felled != null);
            if (felled != null) {
                tag.getCompound(Ship.TAG).putBoolean("torre", true);
                tag.getCompound(Ship.TAG).putLongArray("roturas", new long[0]);
            }
            guest.setUserDataTag(tag);
            GUESTS.remove(guest);
            host.study();
            return false;
        }
        Ship other = ShipManager.get(level, guest);
        visible = visible || everyoneHasDrawn();
        wait++;
        if ((!visible || other == null || other.sim() == null || !host.studied()) && (wait < 600 || !visible && System.nanoTime() - askedAt < 30_000_000_000L)) return false;
        finish();
        host.hurt();
        if (other != null) other.hurt();
        if (felled != null) {
            ShipManager.noteSplit(host.body, guest);
            if (other != null && !host.body.isRemoved()) felled.release(host, other);
            return true;
        }
        Hundimiento.LOG.info("Barco partido en dos: {} bloques trasladados en {} ms de trabajo, {} s en total", moved.size(), spent / 1_000_000,
                (System.nanoTime() - begin) / 1_000_000_000);
        ShipManager.noteSplit(host.body, guest);
        if (other != null && !host.body.isRemoved()) {
            Hinge joint = Hinge.join(host, other, hinge, anchor, center);
            if (joint == null) Parting.begin(host, other);
            else host.hinge(other, joint);
            host.rend();
            other.rend();
            // Lo que se desprende de una mitad ya no suelta nada mas.
            if (hinge.length() > 0 && host.landings() == 0) {
                host.shedLater();
                other.shedLater();
            }
        }
        return true;
    }

    /** Pregunta a quienes ven el barco si ya han dibujado los ultimos cambios, y espera a que contesten. */
    private boolean everyoneHasDrawn() {
        PlayerList players = level.getServer().getPlayerList();
        // Los cambios salen hacia los jugadores en el tick siguiente; la pregunta tiene que ir detras.
        if (++patience == 2) {
            ASKED.remove(ticket);
            ASKED.put(ticket = ++tickets, this);
            askedAt = System.nanoTime();
            drawing.clear();
            for (UUID id : host.body.getTrackingPlayers()) {
                ServerPlayer player = players.getPlayer(id);
                if (player != null && drawing.add(id)) PacketDistributor.sendToPlayer(player, new DrawnPayload(ticket, host.body.getUniqueId(), guest.getUniqueId()));
            }
        }
        if (patience < 4) return false;
        drawing.removeIf(id -> players.getPlayer(id) == null);
        // Se cuenta tambien en tiempo de verdad: si el servidor va deprisa, el ordenador del jugador no por eso dibuja antes.
        return drawing.isEmpty() || patience >= PATIENCE && System.nanoTime() - askedAt > PATIENCE * 50_000_000L;
    }

    /** Un jugador ha terminado de dibujar. */
    public static void drawn(UUID player, int ticket) {
        Splitting splitting = ASKED.get(ticket);
        if (splitting != null) splitting.drawing.remove(player);
    }

    /** Los bloques de los que hay que avisar al motor de fisicas al acabar. Null si no se esta cambiando nada de golpe. */
    private static it.unimi.dsi.fastutil.longs.@Nullable LongOpenHashSet later;

    public static boolean telling() {
        return later != null;
    }

    /**
     * Apunta un bloque que ha cambiado. Cada aviso pone al dia un bloque y sus seis vecinos, y las celdas en las que x + 2y + 3z es multiplo de siete cubren asi todo el espacio sin
     * repetir ninguna: basta con avisar de esas.
     */
    public static boolean tellLater(int x, int y, int z) {
        if (later == null) return false;
        cover(x, y, z);
        cover(x + 1, y, z);
        cover(x - 1, y, z);
        cover(x, y + 1, z);
        cover(x, y - 1, z);
        cover(x, y, z + 1);
        cover(x, y, z - 1);
        return true;
    }

    private static void cover(int x, int y, int z) {
        switch (Math.floorMod(x + 2 * y + 3 * z, 7)) {
            case 1 -> x--;
            case 2 -> y--;
            case 3 -> z--;
            case 4 -> z++;
            case 5 -> y++;
            case 6 -> x++;
            default -> {
            }
        }
        later.add(BlockPos.asLong(x, y, z));
    }

    private static void tell(ServerLevel level, ServerSubLevel body) {
        var all = later;
        later = null;
        if (body.isRemoved() || all == null || all.isEmpty()) return;
        var pipeline = SubLevelPhysicsSystem.require(level).getPipeline();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (var it = all.iterator(); it.hasNext(); ) {
            at.set(it.nextLong());
            var chunk = level.getChunk(at.getX() >> 4, at.getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            if (!(chunk instanceof net.minecraft.world.level.chunk.LevelChunk) || level.isOutsideBuildHeight(at)) continue;
            var state = chunk.getBlockState(at);
            pipeline.handleBlockChange(net.minecraft.core.SectionPos.of(at), chunk.getSection(chunk.getSectionIndex(at.getY())), at.getX() & 15, at.getY() & 15, at.getZ() & 15, state, state);
        }
        pipeline.wakeUp(body);
    }

    /** Cambia muchos bloques de un cuerpo de una vez: la caja, la masa y el equilibrio se vuelven a medir una sola vez al final. */
    static void bulk(ServerLevel level, ServerSubLevel body, Runnable work) {
        bulk(level, body, work, () -> true);
    }

    /** Lo que pasa en ese cuerpo se cuenta a los jugadores ya, o cuando se deje de esconder. */
    static void hide(ServerSubLevel body, boolean on) {
        if (on) SECRET.add(body.getPlot());
        else SECRET.remove(body.getPlot());
    }

    /** Si close dice que no, todavia falta: la caja y la masa se miden cuando este todo. */
    static void bulk(ServerLevel level, ServerSubLevel body, Runnable work, java.util.function.BooleanSupplier close) {
        boolean before = SubLevelPhysicsSystem.IN_PHYSICS_STEP;
        bulking = true;
        batching = true;
        boolean first = later == null;
        if (first) later = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        SubLevelPhysicsSystem.IN_PHYSICS_STEP = true;
        try {
            work.run();
        } finally {
            SubLevelPhysicsSystem.IN_PHYSICS_STEP = before;
            batching = bulking = false;
            for (Shrinkable chunk : TOUCHED) chunk.hundimiento$measure();
            TOUCHED.clear();
            if (first) tell(level, body);
        }
        if (body.isRemoved() || !close.getAsBoolean()) return;
        body.getPlot().updateBoundingBox();
        // Al actualizar la masa Sable ya avisa al motor de fisicas; repetirlo cuesta mucho en barcos enormes.
        body.updateMergedMassData(1);
    }

    private void move() {
        long start = System.nanoTime(), budget = moved.size() >= HUGE ? Meter.room(18, LONG / 1e6) : SHORT;
        boolean before = SubLevelPhysicsSystem.IN_PHYSICS_STEP;
        batching = true;
        // Con esta marca Sable no recalcula la masa a cada bloque; se hace una vez al final.
        SubLevelPhysicsSystem.IN_PHYSICS_STEP = true;
        try {
            do {
                int end = Math.min(moved.size(), cursor + BATCH);
                SubLevelAssemblyHelper.moveBlocks(level, transform, moved.subList(cursor, end));
                cursor = end;
            } while (cursor < moved.size() && System.nanoTime() - start < budget);
        } finally {
            SubLevelPhysicsSystem.IN_PHYSICS_STEP = before;
            batching = false;
            for (Shrinkable chunk : TOUCHED) chunk.hundimiento$measure();
            TOUCHED.clear();
        }
        // Pesar otra vez un barco enorme en cada tick se nota: mientras dura el traslado basta con hacerlo de vez en cuando.
        weigh = cursor >= moved.size() || moved.size() < HUGE || ++trips % 8 == 0;
        if (cursor >= moved.size()) settle();
        if (weigh) for (ServerSubLevel body : List.of(host.body, guest)) {
            if (body.isRemoved()) continue;
            body.getPlot().updateBoundingBox();
            body.updateMergedMassData(1);
        }
        weigh = false;
        spent += System.nanoTime() - start;
    }

    private void settle() {
        MOVING.remove(host.body);
        MOVING.remove(guest);
    }

    private static final int HUGE = 30_000;
    private int trips;
    private static boolean weigh;

    /** Si Sable debe esperar para volver a pesar un cuerpo: mientras se le mueven bloques se mueve como parte del barco entero. */
    public static boolean unweighed(ServerSubLevel body) {
        return !weigh && MOVING.contains(body);
    }

    private static final Set<ServerSubLevel> MOVING = new HashSet<>();

    void finish() {
        settle();
        INVOLVED.remove(host.body);
        INVOLVED.remove(guest);
        GUESTS.remove(guest);
        SECRET.remove(host.body.getPlot());
        ASKED.remove(ticket);
        host.moving = false;
        if (aside != null && aside.isValid()) aside.remove();
        aside = null;
        if (!host.body.isRemoved()) host.adopt();
    }

    double lowest() {
        return guest.boundingBox().minY();
    }

    double highest() {
        return guest.boundingBox().maxY();
    }

    // ---------------------------------------------------------------- fisicas

    /** Mueve las dos mitades como un solo cuerpo. */
    void physics(SubLevelPhysicsSystem system, double dt, boolean frozen) {
        if (host.body.isRemoved() || guest.isRemoved()) return;
        RigidBodyHandle one = system.getPhysicsHandle(host.body), two = system.getPhysicsHandle(guest);
        Pose3dc pose = host.body.logicalPose();
        Vector3dc gravity = DimensionPhysicsData.getGravity(level);
        pose.transformPosition(origin.set(com));
        if (frozen) {
            velocity.zero();
            spin.zero();
        } else {
            // Si algo ha frenado al cuerpo, por ejemplo el fondo, se respeta.
            if (set) {
                one.getLinearVelocity(a);
                one.getAngularVelocity(b);
                if (a.distance(hostSet) > 0.05 + 0.02 * hostSet.length() || b.distance(hostSpin) > 0.03) {
                    spin.set(b);
                    velocity.set(a).sub(spin.cross(c.set(pose.position()).sub(origin), b));
                }
            }
            if (host.push(mass, inertia, com, velocity, spin, dt)) {
                pose.orientation().transform(a.set(host.impulse()));
                velocity.fma(1 / mass, a);
                inverse.transform(a.set(host.torque()));
                pose.orientation().transform(a);
                spin.add(a);
            }
            velocity.fma(dt, gravity);
        }
        drive(one, pose.position(), gravity, dt);
        hostSet.set(velocityAt(pose.position(), new Vector3d()));
        hostSpin.set(spin);
        set = !frozen;
        // La mitad nueva se coloca exactamente donde le toca y recibe la velocidad de ese punto.
        Vector3dc middle = guest.getMassTracker().getCenterOfMass();
        if (middle == null) return;
        a.set(middle).sub(center.getX(), center.getY(), center.getZ()).add(anchor.getX(), anchor.getY(), anchor.getZ());
        pose.transformPosition(a);
        if (a.distanceSquared(guest.logicalPose().position()) > 1e-6) system.getPipeline().teleport(guest, new Vector3d(a), pose.orientation());
        drive(two, new Vector3d(a), gravity, dt);
    }

    private Vector3d velocityAt(Vector3dc point, Vector3d out) {
        return spin.cross(point.sub(origin, out), out).add(velocity);
    }

    /** Fija la velocidad de un cuerpo contando con que el motor le sumara la gravedad en este paso. */
    private void drive(RigidBodyHandle handle, Vector3dc point, Vector3dc gravity, double dt) {
        Vector3d v = velocityAt(point, new Vector3d()).fma(-dt, gravity).sub(handle.getLinearVelocity(b));
        Vector3d w = new Vector3d(spin).sub(handle.getAngularVelocity(b));
        if (v.isFinite() && w.isFinite()) handle.addLinearAndAngularVelocity(v, w);
    }
}
