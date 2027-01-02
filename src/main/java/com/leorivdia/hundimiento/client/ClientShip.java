package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.RoomBoxes;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.UUID;

/** Lo que el cliente sabe de un barco: la forma de sus salas y cuanta agua lleva cada una. */
final class ClientShip {
    final UUID id;
    int version = -1;
    HullLayout layout;
    FloodSim sim;
    MaskMesh mask;
    /** Las salas en cajas grandes, para saber que trozo del mar cae dentro del casco. */
    RoomBoxes boxes;
    /** Las columnas que dan al mar por un boquete. */
    com.leorivdia.hundimiento.core.Wells wells;
    /** Salas en las que el agua ya esta a la altura del mar: ahi se ve el propio mar, sin costuras. Y salas por las que respira el aire. */
    boolean[] flush = new boolean[0], vents = new boolean[0];
    /** El barco visto de lado, para el cuadro de averias. */
    Panel.Profile profile;
    /** Grupos completos de 8x8x8 celdas de una misma sala. */
    LongOpenHashSet fullBricks = new LongOpenHashSet();
    float[] target = new float[0];
    WaterPayload.Jet[] jets = new WaterPayload.Jet[0];
    /** El agua que corre por las salas cercanas al jugador. */
    final RoomWater running = new RoomWater(this);
    final Aboard aboard = new Aboard(this);
    /** El agua que se ve caer por cada hueco. */
    final java.util.Map<Long, Stream> streams = new java.util.LinkedHashMap<>();
    /** Agitacion de cada sala segun el agua que le cae. */
    float[] turbulence = new float[0];
    /** El agua que ha llegado para formas del barco que todavia se estan preparando: la ultima de cada una. */
    private final java.util.TreeMap<Integer, WaterPayload> early = new java.util.TreeMap<>();
    /** La ultima forma recibida que falta por preparar, y si ya hay una en ello. */
    final java.util.TreeMap<Integer, byte[]> earlySmoke = new java.util.TreeMap<>();
    byte[] waiting;
    int waitingVersion;
    boolean building;
    boolean fresh;
    int nextFlowSound;
    /** Salas sin suelo propio: el agua cae a la de abajo en vez de quedarse encima. Y altura del suelo de cada una. */
    boolean[] floorless = new boolean[0];
    float[] floor = new float[0];
    /** Altura del mar alrededor, o un valor muy bajo si no hay. */
    double sea = -1e9;
    /** Lo empapado que esta el casco por fuera, de 0 a 1: al salir del mar chorrea un rato. */
    float soaked;
    final Vector3d up = new Vector3d(0, 1, 0);
    final Lights lights = new Lights(this);
    final Wake wake = new Wake();
    /** Humo de cada sala, de 0 a 255 tal como llega, y el que se dibuja, que lo sigue sin saltos. */
    byte[] smoke = new byte[0];
    private float[] shown = new float[0];

    float shownSmoke(int room) {
        return room < shown.length ? shown[room] : 0;
    }

    /** Altura a la que empieza el humo de una sala: por debajo se ve y se respira. */
    double smokeBase(int room) {
        double top = sim.ceiling(room), low = sim.floor(room);
        return Math.max(low + 0.2, top - 1.5 * shownSmoke(room) * (top - low));
    }

    // Recepcion por partes.
    int partVersion = -1;
    byte[][] parts;

    ClientShip(UUID id) {
        this.id = id;
    }

    static long brickKey(int room, int x, int y, int z) {
        return (long) room << 48 | (long) x << 32 | (long) y << 16 | z;
    }

    void setLayout(int version, HullLayout layout, LongOpenHashSet full, MaskMesh mask, RoomBoxes boxes, com.leorivdia.hundimiento.core.Wells wells, Panel.Profile profile, @org.jetbrains.annotations.Nullable FloodSim.Transfer carry) {
        // La malla que se este haciendo mira la forma de antes.
        film.drop();
        this.boxes = boxes;
        this.wells = wells;
        flush = new boolean[layout.roomCount + 1];
        vents = new boolean[layout.roomCount + 1];
        this.profile = profile;
        if (this.mask != null) this.mask.close();
        running.reshape();
        FloodSim old = sim;
        this.version = version;
        this.layout = layout;
        this.sim = new FloodSim(layout);
        this.fullBricks = full;
        this.mask = mask;
        // El agua sigue donde estaba, aunque las salas se llamen ahora de otra manera.
        fresh = old == null || carry == null;
        if (!fresh) sim.inherit(old, carry);
        target = new float[layout.roomCount + 1];
        for (int r = 1; r < target.length; r++) target[r] = (float) sim.water[r];
        turbulence = new float[layout.roomCount + 1];
        earlySmoke.headMap(version, false).clear();
        smoke = earlySmoke.getOrDefault(version, new byte[0]);
        earlySmoke.remove(version);
        jets = new WaterPayload.Jet[0];
        for (Stream s : streams.values()) s.orphan();
        findFloors();
        early.headMap(version, false).clear();
        WaterPayload water = early.remove(version);
        if (water != null) setWater(water);
        if (old != null) sim.follow(old);
        running.refit();
    }

    private void findFloors() {
        HullLayout l = layout;
        floor = new float[l.roomCount + 1];
        floorless = new boolean[l.roomCount + 1];
        float[] drain = new float[l.roomCount + 1];
        for (int o = 0; o < l.openingCount; o++) {
            if (l.axis[o] != 1 || l.crack[o] || l.oa[o] == 0) continue;
            drain[l.dir[o] > 0 ? l.ob[o] : l.oa[o]] += l.area[o];
        }
        for (int r = 1; r <= l.roomCount; r++) {
            float low = Float.MAX_VALUE, high = 0;
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                float half = (float) Math.sqrt(3 * l.cyy[b]);
                low = Math.min(low, l.by[b] - half);
                high = Math.max(high, l.by[b] + half);
            }
            floor[r] = low;
            floorless[r] = drain[r] > 0.35f * l.roomCells[r] / Math.max(1, high - low);
        }
    }

    /** Mira a que altura esta el mar junto al barco. */
    void findSea(net.minecraft.client.multiplayer.ClientLevel level, ClientSubLevel body) {
        var box = body.boundingBox();
        sea = -1e9;
        for (int k = 0; k < 5; k++) {
            double x = k == 4 ? (box.minX() + box.maxX()) / 2 : k % 2 == 0 ? box.minX() - 1.5 : box.maxX() + 1.5;
            double z = k == 4 ? (box.minZ() + box.maxZ()) / 2 : k < 2 ? box.minZ() - 1.5 : box.maxZ() + 1.5;
            var at = net.minecraft.core.BlockPos.containing(x, box.maxY() + 1, z).mutable();
            int low = (int) box.minY() - 1;
            while (at.getY() >= low && !level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER)) at.move(0, -1, 0);
            if (at.getY() < low) continue;
            for (int up = 0; up < 256 && level.getFluidState(at.above()).is(net.minecraft.tags.FluidTags.WATER); up++) at.move(0, 1, 0);
            sea = Math.max(sea, at.getY() + level.getFluidState(at).getHeight(level, at));
        }
    }

    /** Si sus chorros y el agua de sus salas se ven desde donde esta la camara. */
    boolean watched = true;

    /** Si el mar lo cubre entero. */
    boolean drowned(dev.ryanhcode.sable.companion.math.BoundingBox3dc box) {
        return sea > box.maxY() - 0.3;
    }

    /** Altura del agua de una sala vista desde un hueco: muy alta si esta llena y muy baja si esta seca. La sala 0 es el mar. */
    double surface(int room) {
        if (room == 0) return sea;
        double water = sim.water[room];
        return water < 0.02 ? -1e9 : water >= layout.roomCells[room] * 0.999 ? 1e9 : sim.level[room];
    }

    /** Lo mismo, pero justo al lado de un hueco: puede que el agua de la sala todavia no haya llegado hasta el. */
    double surfaceBeside(int room, int opening) {
        double here = room == 0 || opening < 0 ? Double.NaN : running.surfaceBeside(room, opening);
        return Double.isNaN(here) ? surface(room) : here;
    }

    private int nextVents;

    /** Una vez por tick: que salas estan ya a la altura del mar, y cuales tienen por donde soltar el aire. */
    void level() {
        if (sim == null || layout == null || flush.length != layout.roomCount + 1) return;
        boolean afloat = sea > -1e8;
        // Metros cuadrados por los que cada sala esta abierta de par en par al mar, a su altura: una cubierta anegada no tiene un agua suya, es el mar.
        float[] wide = new float[flush.length];
        if (afloat) for (int o = 0; o < layout.openingCount; o++) {
            int r = layout.oa[o] + layout.ob[o];
            if (layout.crack[o] || layout.oa[o] != 0 && layout.ob[o] != 0) continue;
            double reach = Math.abs(up.x) * layout.ex[o] + Math.abs(up.y) * layout.ey[o] + Math.abs(up.z) * layout.ez[o], at = sim.heightOf(layout.px[o], layout.py[o], layout.pz[o]);
            if (at - reach < sea - 0.1) wide[r] += layout.area[o] * (float) Math.min(1, reach < 0.3 ? 1 : (sea - at + reach) / (2 * reach));
        }
        for (int r = 1; r < flush.length; r++) {
            double off = Math.abs(sim.level[r] - sea);
            if (afloat && wide[r] > 4 && sim.water[r] > 0.2 && off < (flush[r] ? 0.7 : 0.45)) {
                flush[r] = true;
                continue;
            }
            flush[r] = afloat && sim.water[r] > 0.2 && sim.water[r] < 0.999 * layout.roomCells[r] && off < (flush[r] ? 0.14 : 0.07) && turbulence[r] < (flush[r] ? 0.5 : 0.25) && running.calm(r);
        }
        // Si al lado, sin nada en medio, todavia esta seco, el agua tiene que correr hasta alli: no puede acabar en una pared.
        for (int turn = 0; turn < 3 && afloat; turn++) for (int o = 0; o < layout.openingCount; o++) {
            int a = layout.oa[o], b = layout.ob[o];
            if (a == 0 || b == 0 || layout.crack[o] || layout.area[o] < 2 || flush[a] == flush[b] || !running.joined(a, b)) continue;
            int wet = flush[a] ? a : b, dry = flush[a] ? b : a;
            if (sim.level[dry] < sea - 0.25) flush[wet] = false;
        }
        if (wells.sides == null || --nextVents > 0) return;
        nextVents = 10;
        java.util.Arrays.fill(vents, false);
        for (boolean more = true; more; ) {
            more = false;
            for (int o = 0; o < layout.openingCount; o++) {
                int a = layout.oa[o], b = layout.ob[o];
                if (layout.crack[o] || vents[a] && vents[b]) continue;
                double high = sim.heightOf(layout.px[o], layout.py[o], layout.pz[o]) + Math.abs(up.x) * layout.ex[o] + Math.abs(up.y) * layout.ey[o] + Math.abs(up.z) * layout.ez[o];
                if (a == 0 || b == 0) {
                    int r = a + b;
                    if (!vents[r] && high > sea + 0.05) vents[r] = more = true;
                } else if (vents[a] != vents[b] && high > Math.max(sim.level[a], sim.level[b])) vents[a] = vents[b] = more = true;
            }
        }
    }

    /** Hacia donde nota el agua que se mueve el barco. */
    Vector3d sway() {
        return sway;
    }

    /** Si el barco lleva un rato casi quieto. */
    boolean steady() {
        return sway.lengthSquared() < 0.01 && Math.abs(up.dot(lastUp)) > 0.999999;
    }

    private final Vector3d lastUp = new Vector3d(0, 1, 0);

    /** Si el agua llega a un bloque, sea macizo o no: mira las celdas de alrededor. */
    boolean soaked(ClientSubLevel body, net.minecraft.core.BlockPos pos, double part) {
        double y = body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)).y - 0.5 + part;
        for (int k = -1; k < 6; k++) {
            net.minecraft.core.BlockPos cell = k < 0 ? pos : pos.relative(net.minecraft.core.Direction.from3DDataValue(k));
            int room = layout.roomAtBlock(cell.getX(), cell.getY(), cell.getZ());
            if (room != 0) {
                if (sim.water[room] > 0.05 && sim.level[room] > y) return true;
            } else if (sea > y && (k >= 0 || body.getLevel().getBlockState(cell).getCollisionShape(body.getLevel(), cell).isEmpty()) && body.getLevel().getBlockState(cell).isAir()) {
                return true;
            }
        }
        return false;
    }

    void setWater(WaterPayload p) {
        if (p.version() != version) {
            // El agua puede llegar antes de terminar de preparar la forma nueva.
            if (p.version() > version) {
                early.put(p.version(), p);
                if (early.size() > 12) early.pollFirstEntry();
            }
            return;
        }
        if (p.water().length != target.length) return;
        target = p.water();
        jets = split(p.jets());
        for (WaterPayload.Jet jet : jets) if (jet.room() > layout.roomCount || jet.from() > layout.roomCount) jets = new WaterPayload.Jet[0];
        for (Stream s : streams.values()) s.dry();
        gather(jets);
        float[] flow = new float[turbulence.length];
        for (WaterPayload.Jet jet : jets) flow[jet.room()] += jet.flow() * (1 + jet.speed() * 0.2f);
        for (int r = 1; r < flow.length; r++) {
            float goal = Math.min(1, flow[r] / (4 + (float) Math.pow(layout.roomCells[r], 2 / 3.0) * 0.5f));
            turbulence[r] += (goal - turbulence[r]) * 0.4f;
        }
        if (fresh) {
            for (int r = 1; r < target.length; r++) sim.water[r] = target[r];
            fresh = false;
        }
    }

    /** Por un agujero sale un solo chorro: un casco a escalones abre hacia la sala por varias caras, y cada una echaria el suyo, alguno pegado a la pared. Se juntan en el mayor, que sale hacia donde mandan todos. */
    private void gather(WaterPayload.Jet[] all) {
        boolean[] done = new boolean[all.length];
        Integer[] order = new Integer[all.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Float.compare(all[b].flow(), all[a].flow()));
        for (int a : order) {
            if (done[a]) continue;
            done[a] = true;
            WaterPayload.Jet big = all[a];
            Vector3d aim = null;
            if (big.from() == 0 && big.room() > 0 && !big.crack()) {
                aim = push(new Vector3d(), big);
                float flow = big.flow();
                for (int b = 0; b < all.length; b++) {
                    WaterPayload.Jet j = all[b];
                    if (done[b] || j.from() != 0 || j.room() != big.room() || j.crack() || j.axis() == big.axis()) continue;
                    if (gap(j.x(), j.ex(), big.x(), big.ex()) > 0.6 || gap(j.y(), j.ey(), big.y(), big.ey()) > 0.6 || gap(j.z(), j.ez(), big.z(), big.ez()) > 0.6) continue;
                    done[b] = true;
                    push(aim, j);
                    flow += j.flow();
                }
                big = new WaterPayload.Jet(big.x(), big.y(), big.z(), big.ex(), big.ey(), big.ez(), big.axis(), big.dir(), big.room(), big.from(), flow, big.speed(), big.air(), false);
            }
            streams.computeIfAbsent(Stream.key(big), k -> new Stream()).feed(big, aim);
        }
    }

    private static Vector3d push(Vector3d to, WaterPayload.Jet j) {
        double f = Math.max(1e-3, j.flow()) * (j.dir() > 0 ? 1 : -1);
        return to.add(j.axis() == 0 ? f : 0, j.axis() == 1 ? f : 0, j.axis() == 2 ? f : 0);
    }

    /** Lo que separa dos tramos, cada uno con su centro y su medio largo. */
    private static double gap(float a, float ha, float b, float hb) {
        return Math.abs(a - b) - ha - hb;
    }

    /** Una costura abierta de varios bloques se ve como varios chorritos. */
    private static WaterPayload.Jet[] split(WaterPayload.Jet[] all) {
        java.util.List<WaterPayload.Jet> list = new java.util.ArrayList<>();
        for (WaterPayload.Jet j : all) {
            float spread = Math.max(j.ex(), Math.max(j.ey(), j.ez()));
            int n = !j.crack() || all.length > 40 ? 1 : Math.min(3, 1 + (int) spread);
            if (n == 1) {
                list.add(j);
                continue;
            }
            for (int i = 0; i < n; i++) {
                float t = (i + 0.5f) / n * 2 - 1;
                list.add(new WaterPayload.Jet(j.x() + j.ex() * t, j.y() + j.ey() * t * 0.6f, j.z() + j.ez() * t, 0.1f, 0.1f, 0.1f, j.axis(), j.dir(),
                        j.room(), j.from(), j.flow() / n, j.speed(), j.air(), true));
            }
        }
        return list.toArray(new WaterPayload.Jet[0]);
    }

    /** Acerca el agua dibujada a la recibida para que suba sin saltos. */
    void animate(float seconds) {
        if (sim == null) return;
        for (float left = Math.min(0.25f, seconds); left > 1e-4f; left -= 0.05f) sim.slosh(Math.min(0.05f, left), sway.x, sway.y, sway.z);
        double k = 1 - Math.exp(-seconds * 5);
        for (int r = 1; r < target.length; r++) sim.water[r] += (target[r] - sim.water[r]) * k;
        if (smoke.length == 0 && shown.length == 0) return;
        if (shown.length != target.length) shown = new float[target.length];
        double slow = 1 - Math.exp(-seconds * 1.5);
        float most = 0;
        for (int r = 1; r < shown.length; r++) {
            shown[r] += ((r < smoke.length ? (smoke[r] & 0xFF) / 255f : 0) - shown[r]) * (float) slow;
            most = Math.max(most, shown[r]);
        }
        if (smoke.length == 0 && most < 0.01f) shown = new float[0];
    }

    /** Aceleracion del barco en sus propios ejes, suavizada: lo que echa el agua hacia un lado al girar o al frenar. */
    private final Vector3d sway = new Vector3d(), lastAt = new Vector3d(), lastSpeed = new Vector3d(), spot = new Vector3d();
    private int seen;
    int nextSlap;

    /** Una vez por tick: mide como se mueve el barco. */
    void feel(ClientSubLevel body) {
        var keel = body.getPlot().getCenterBlock();
        Pose3dc pose = body.logicalPose();
        pose.transformPosition(spot.set(keel.getX() + 0.5, keel.getY() + 0.5, keel.getZ() + 0.5));
        Vector3d speed = new Vector3d(spot).sub(lastAt).mul(20);
        lastAt.set(spot);
        if (++seen < 3 || speed.lengthSquared() > 3600) {
            lastSpeed.set(speed.lengthSquared() > 3600 ? new Vector3d() : speed);
            return;
        }
        // La posicion que llega del servidor va a saltitos: solo se nota lo que dura.
        speed.lerp(lastSpeed, 0.7);
        Vector3d pull = new Vector3d(speed).sub(lastSpeed).mul(20);
        lastSpeed.set(speed);
        if (pull.length() > 5) pull.normalize(5);
        pose.orientation().transformInverse(pull);
        sway.lerp(pull, 0.2);
        lastUp.lerp(up, 0.1);
    }

    void updatePose(Pose3dc pose) {
        pose.orientation().transformInverse(up.set(0, 1, 0));
        Vector3dc c = pose.rotationPoint();
        sim.setPose(up.x, up.y, up.z, pose.position().y()
                + up.x * (layout.ox - c.x()) + up.y * (layout.oy - c.y()) + up.z * (layout.oz - c.z()));
        sim.solveLevels();
    }

    /** Las rejas y los cristales por los que se ve el agua. */
    final Panes panes = new Panes();
    /** Su agua, ya cargada en la tarjeta grafica. */
    final WaterRenderer.Film film = new WaterRenderer.Film();
    /** El agua que dice el servidor que hay en una sala. */
    double target(int room) {
        return room > 0 && room < target.length ? target[room] : 0;
    }

    private long lastAboard;

    /**
     * Si quien mira esta dentro del barco. Encima de una losa, en un peldano o pegado a una pared la camara cae a veces en una celda que no es de ninguna sala: se mira
     * tambien alrededor, y se da un segundo de margen. Si no, por un fotograma se apagaria toda el agua de dentro.
     */
    boolean aboardNow(boolean inBox, ClientSubLevel body, Pose3dc pose, net.minecraft.world.phys.Vec3 eye, long nanos) {
        if (!inBox) return false;
        pose.transformPositionInverse(look.set(eye.x, eye.y, eye.z));
        boolean in = false;
        for (int k = 0; k < 7 && !in; k++) {
            double x = look.x + (k == 1 ? 0.45 : k == 2 ? -0.45 : 0), y = look.y + (k == 3 ? 0.55 : k == 4 ? -0.55 : 0), z = look.z + (k == 5 ? 0.45 : k == 6 ? -0.45 : 0);
            in = layout.roomAtBlock((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)) != 0;
        }
        if (in) lastAboard = nanos;
        return in || nanos - lastAboard < 1_000_000_000L;
    }

    private final Vector3d look = new Vector3d();

    int roomAt(ClientSubLevel body, Pose3dc pose, double x, double y, double z, Vector3d tmp) {
        pose.transformPositionInverse(tmp.set(x, y, z));
        return layout.roomAtBlock((int) Math.floor(tmp.x), (int) Math.floor(tmp.y), (int) Math.floor(tmp.z));
    }

    void close() {
        film.close();
        lights.close();
        if (mask != null) mask.close();
        mask = null;
    }
}
