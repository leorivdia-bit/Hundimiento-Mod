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
    /** El barco visto de lado, para el cuadro de averias. */
    Panel.Profile profile;
    /** Grupos completos de 8x8x8 celdas de una misma sala. */
    LongOpenHashSet fullBricks = new LongOpenHashSet();
    float[] target = new float[0];
    WaterPayload.Jet[] jets = new WaterPayload.Jet[0];
    /** El agua que corre por las salas cercanas al jugador. */
    final RoomWater running = new RoomWater(this);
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
    /** Bloques agrietados, en la parcela, y las marcas que ya se han dibujado con su numero. */
    long[] wounds = new long[0];
    byte[] woundLevels = new byte[0];
    boolean woundsFresh;
    /** Lo empapado que esta el casco por fuera, de 0 a 1: al salir del mar chorrea un rato. */
    float soaked;
    final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap marks = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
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

    void setLayout(int version, HullLayout layout, LongOpenHashSet full, MaskMesh mask, RoomBoxes boxes, Panel.Profile profile, @org.jetbrains.annotations.Nullable FloodSim.Transfer carry) {
        this.boxes = boxes;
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
        for (WaterPayload.Jet jet : jets) streams.computeIfAbsent(Stream.key(jet), k -> new Stream()).feed(jet);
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

    int roomAt(ClientSubLevel body, Pose3dc pose, double x, double y, double z, Vector3d tmp) {
        pose.transformPositionInverse(tmp.set(x, y, z));
        return layout.roomAtBlock((int) Math.floor(tmp.x), (int) Math.floor(tmp.y), (int) Math.floor(tmp.z));
    }

    void close() {
        lights.close();
        if (mask != null) mask.close();
        mask = null;
    }
}
