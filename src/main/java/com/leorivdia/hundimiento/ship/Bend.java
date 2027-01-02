package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.net.BendPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * El casco se dobla. La proa llega primero y se clava; el resto trae todo su peso detras y sigue cayendo, y algo tiene que ceder entre los dos. Pasa en un par de segundos,
 * no poco a poco. El Titanic quedo doblado unos ocho grados por debajo de las gruas; al Britannic, que toco fondo con la popa todavia fuera del agua, la proa se le torcio
 * casi veinte y se le abrio un boquete en el lado que se estiraba.
 * <p>
 * Los bloques de cada rebanada van de una vez a su sitio, y el dibujo hace la curva: por eso nunca se ven escalones.
 */
final class Bend {
    /** Lo que tarda en doblarse, en ticks, y cada cuantos se manda como va. */
    private static final int TIME = 32, STEP = 4;

    private final Ship ship;
    private final ServerLevel level;
    private final boolean alongX;
    private final int hinge, way, sense, count;
    private final double arc;
    /** Hacia donde se dobla, en ejes del casco: cuanto en vertical, siempre positivo, y cuanto de costado, con su signo. Entre los dos suman uno. */
    private final double fall, aslant;
    private double goal, slope;
    private byte[] moved, aside;
    private int cursor, version = 1, age = -1;
    private boolean ripped, done;
    private List<BlockPos> wedge;
    private final Map<UUID, Integer> sent = new HashMap<>();

    private Bend(Ship ship, boolean alongX, int hinge, int way, int sense, int count, double arc, double fall, double aslant) {
        this.ship = ship;
        this.level = ship.level();
        this.alongX = alongX;
        this.hinge = hinge;
        this.way = way;
        this.sense = sense;
        this.count = count;
        this.arc = arc;
        this.fall = fall;
        this.aslant = aslant;
        moved = new byte[count];
        aside = new byte[count];
    }

    /** Si al clavarse de punta tiene de que doblarse, prepara la bisagra donde el casco es mas debil. pitch es la inclinacion, en radianes. */
    static @Nullable Bend plan(Ship ship, boolean alongX, double pitch, double strength) {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        int from = alongX ? box.minX() : box.minZ(), to = (alongX ? box.maxX() : box.maxZ()) + 1, length = to - from;
        double steep = ship.upAlong(alongX), upright = ship.upright(), side = ship.upAlong(!alongX), size = Math.hypot(upright, side);
        if (length < 24 || pitch < Math.toRadians(5) || size < 0.3 || strength <= 0) return null;
        // El extremo que esta abajo.
        int way = steep > 0 ? -1 : 1, count = ship.girder() == null ? 0 : ship.girder().weakest(alongX, way > 0 ? to : from, -way, (int) (0.2 * length), (int) (0.38 * length));
        if (count < 6) count = (int) Math.round(length * (0.24 + 0.12 * ship.level().random.nextDouble()));
        // Un casco tumbado se dobla de costado, y uno derecho, hacia la quilla: siempre hacia el fondo.
        return new Bend(ship, alongX, way > 0 ? to - count : from + count, way, upright > 0 ? -1 : 1, count, Math.max(3, 0.02 * length), Math.abs(upright) / size, -side / size);
    }

    /** El golpe. load es cuanto de lo que aguanta el casco se ha llevado: a partir de uno, ademas de doblarse, se rasga. */
    void strike(double pitch, double load, double strength) {
        if (age >= 0) return;
        double most = Math.toDegrees(pitch) * 0.6, limit = load > 1 ? 14 + 16 * Math.min(1, load - 1) : 3 + 7 * load;
        double degrees = Math.min(Math.min(most + (load > 1 ? 8 : 0), limit) * Math.min(1.4, strength), 28);
        if (degrees < 1) {
            done = true;
            return;
        }
        // Un byte no da para mas de cien bloques de desvio.
        goal = Math.min(Math.tan(Math.toRadians(degrees)), 100.0 / Math.max(1, count));
        ripped = load > 1 && degrees > 10;
        age = 0;
        if (ripped) wedge = wedge();
        BlockPos at = new BlockPos(alongX ? hinge : middleOf(false), middleOf(true), alongX ? middleOf(false) : hinge);
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(at.getX(), at.getY(), at.getZ()));
        level.playSound(null, p.x, p.y, p.z, ship.isMetal() ? com.leorivdia.hundimiento.Sounds.CLANG : com.leorivdia.hundimiento.Sounds.SPLINTER, net.minecraft.sounds.SoundSource.BLOCKS, 4, ripped ? 0.55f : 0.7f);
        ship.groan(2.5f);
        Hundimiento.LOG.info("El casco {} se dobla {} grados por la rebanada {}{}", ship.body.getUniqueId(), Math.round(degrees), hinge, ripped ? " y se rasga" : "");
    }

    private int middleOf(boolean tall) {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        return tall ? (box.minY() + box.maxY()) / 2 : alongX ? (box.minZ() + box.maxZ()) / 2 : (box.minX() + box.maxX()) / 2;
    }

    /** Se ha partido, o lo han sacado: se queda como este. */
    void stop() {
        if (age < 0) {
            done = true;
            return;
        }
        while (!done && age < 10 * TIME) tick();
    }

    boolean busy() {
        return age >= 0 && !done;
    }

    /** Si todavia espera el golpe. */
    boolean waiting() {
        return age < 0 && !done;
    }

    double degrees() {
        return Math.toDegrees(Math.atan(slope));
    }

    void tick() {
        if (!busy()) return;
        age++;
        if (wedge != null && !wedge.isEmpty()) {
            tear();
            return;
        }
        if (age % STEP != 0) return;
        double t = Math.min(1, age / (double) TIME);
        slope = goal * (1 - Math.pow(1 - t, 2.2));
        if (cursor < count) {
            long end = System.nanoTime() + 14_000_000;
            Splitting.bulk(level, ship.body, () -> {
                ship.moving = true;
                try {
                    // Primero la punta, que es la que mas se mueve: detras siempre queda sitio.
                    while (cursor < count && System.nanoTime() < end) {
                        int i = count - 1 - cursor++;
                        double drop = Curve.drop(i + 0.5, arc, goal);
                        int down = (int) Math.round(drop * fall), side = (int) Math.round(drop * aslant);
                        if (down == 0 && side == 0) continue;
                        shift(way > 0 ? hinge + i : hinge - 1 - i, sense * down, side);
                        moved[i] = (byte) down;
                        aside[i] = (byte) side;
                    }
                } finally {
                    ship.moving = false;
                }
            });
        }
        version++;
        if (cursor < count || t < 1) return;
        done = true;
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        double at = hinge + 0.5 * way * arc;
        if (ripped) ship.plating().mouth(at, way, -sense * fall, -aslant, degrees());
        else ship.plating().kink(at, way, degrees());
        crack(box);
        ship.hurt();
    }

    /** Pone una rebanada entera en su sitio. Solo toca las celdas que cambian: dentro de una pared casi todas se quedan igual. */
    private void shift(int slice, int dy, int side) {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        int u0 = (alongX ? box.minZ() : box.minX()) - Math.max(0, -side), u1 = (alongX ? box.maxZ() : box.maxX()) + Math.max(0, side);
        int low = Math.max(level.getMinBuildHeight() + 1, box.minY() - Math.max(0, -dy)), high = Math.min(level.getMaxBuildHeight() - 2, box.maxY() + Math.max(0, dy)), wide = u1 - u0 + 1, tall = high - low + 1;
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState[] old = new BlockState[wide * tall];
        Map<Integer, CompoundTag> kept = new HashMap<>();
        Map<Integer, float[]> hurt = new HashMap<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < tall; k++) for (int u = 0; u < wide; u++) {
            at.set(alongX ? slice : u0 + u, low + k, alongX ? u0 + u : slice);
            BlockState state = level.getBlockState(at);
            int i = u + k * wide;
            old[i] = state;
            if (state.isAir()) continue;
            float wound = ship.woundAt(at);
            int mark = ship.traceAt(at);
            if (wound > 0 || mark != 0) hurt.put(i, new float[]{wound, Float.intBitsToFloat(mark)});
            if (state.hasBlockEntity()) kept.put(i, Breaker.lift(level, at.immutable()));
        }
        for (int k = 0; k < tall; k++) for (int u = 0; u < wide; u++) {
            int fromU = u - side, fromK = k - dy, i = u + k * wide;
            int from = fromU < 0 || fromK < 0 || fromU >= wide || fromK >= tall ? -1 : fromU + fromK * wide;
            BlockState now = kept.containsKey(i) ? air : old[i], then = from < 0 ? air : old[from];
            if (now == then && (from < 0 || !kept.containsKey(from))) continue;
            at.set(alongX ? slice : u0 + u, low + k, alongX ? u0 + u : slice);
            BlockPos to = at.immutable();
            if (!then.isAir() && !ship.hasRoomFor(to)) {
                ship.litter().add(then);
                then = air;
            }
            level.setBlock(to, then, Breaker.QUIET);
            CompoundTag data = from < 0 || then.isAir() ? null : kept.get(from);
            if (data != null) Breaker.restore(level, to, data);
        }
        hurt.forEach((from, was) -> {
            int u = from % wide + side, k = from / wide + dy, mark = Float.floatToRawIntBits(was[1]);
            if (u < 0 || k < 0 || u >= wide || k >= tall) return;
            BlockPos to = new BlockPos(alongX ? slice : u0 + u, low + k, alongX ? u0 + u : slice);
            if (mark != 0) ship.trace(to, com.leorivdia.hundimiento.core.Traces.way(mark), com.leorivdia.hundimiento.core.Traces.axis(mark), com.leorivdia.hundimiento.core.Traces.scrape(mark), com.leorivdia.hundimiento.core.Traces.soot(mark));
            if (was[0] > 0) ship.setWound(to, was[0]);
        });
    }

    /** Lo que se pierde en la rotura: una cuna que se abre hacia el lado que se estira y se cierra en el que se aprieta, con el borde irregular. */
    private List<BlockPos> wedge() {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        int u0 = alongX ? box.minZ() : box.minX(), u1 = alongX ? box.maxZ() : box.maxX();
        double halfTall = Math.max(1, (box.maxY() - box.minY() + 1) / 2.0), halfWide = Math.max(1, (u1 - u0 + 1) / 2.0), mouth = Math.min(11, 0.45 * Math.min(2 * halfWide, 2 * halfTall)) * Math.min(1.3, goal / Math.tan(Math.toRadians(17)));
        double a = level.random.nextDouble() * 6, b = level.random.nextDouble() * 6, c = level.random.nextDouble() * 6;
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = box.minY(); y <= box.maxY(); y++) for (int u = u0; u <= u1; u++) {
            double f = -sense * fall * (y + 0.5 - box.minY() - halfTall) / halfTall - aslant * (u + 0.5 - u0 - halfWide) / halfWide, wide = mouth * Math.pow(Math.max(0, (f + 0.76) / 1.76), 1.1);
            double jag = 1.6 * Math.sin(0.9 * y + a) + 1.3 * Math.sin(0.5 * u + 0.37 * y + b) + 1.1 * Math.sin(1.7 * y + c);
            for (int s = (int) (-mouth); s <= mouth; s++) {
                if (Math.abs(s + 0.5 - 0.6 * jag) >= wide / 2) continue;
                at.set(alongX ? hinge + s : u, y, alongX ? u : hinge + s);
                BlockState state = level.getBlockState(at);
                if (!state.isAir() && com.leorivdia.hundimiento.wreck.Toughness.energy(state) < com.leorivdia.hundimiento.wreck.Toughness.UNBREAKABLE) out.add(at.immutable());
            }
        }
        return out;
    }

    /** Arranca la cuna en dos o tres ticks. Por ahi entra el mar, si es que quedaba algo seco. */
    private void tear() {
        int left = Math.min(wedge.size(), 500);
        Splitting.bulk(level, ship.body, () -> {
            for (int k = 0; k < left; k++) {
                BlockPos at = wedge.removeLast();
                BlockState state = level.getBlockState(at);
                if (state.isAir()) continue;
                if (state.hasBlockEntity()) Spill.smash(level, at);
                else {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
                    if (level.random.nextInt(3) == 0) ship.litter().add(state);
                }
            }
        });
    }

    /** Remaches y costuras que saltan junto al doblez: unas pocas, no una lluvia de cuadritos. */
    private void crack(BoundingBox3ic box) {
        for (int k = 0; k < 8; k++) {
            int slice = hinge + way * (int) (level.random.nextDouble() * arc * 1.5);
            int u = alongX ? box.minZ() + level.random.nextInt(box.maxZ() - box.minZ() + 1) : box.minX() + level.random.nextInt(box.maxX() - box.minX() + 1), y = box.minY() + level.random.nextInt(box.maxY() - box.minY() + 1);
            BlockPos at = new BlockPos(alongX ? slice : u, y, alongX ? u : slice);
            if (ship.isWall(at)) ship.setWound(at, 0.35f + 0.3f * level.random.nextFloat());
        }
    }

    Curve curve() {
        return new Curve(alongX, hinge, way, sense, (float) arc, (float) (slope * fall), moved.clone(), (float) (slope * aslant), aside.clone());
    }

    /** Manda la curva a quien la vea y todavia no la tenga. Va por delante de los bloques: los dos llegan a la vez y no se ve ningun escalon. */
    void sync() {
        if (age < 0 || slope <= 0) return;
        sent.keySet().retainAll(ship.body.getTrackingPlayers());
        BendPayload payload = null;
        for (UUID id : ship.body.getTrackingPlayers()) {
            if (sent.getOrDefault(id, 0) == version) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            if (payload == null) payload = new BendPayload(ship.body.getUniqueId(), curve());
            PacketDistributor.sendToPlayer(player, payload);
            sent.put(id, version);
        }
    }

    /** La parcela de un barco puede cambiar de sitio al cargar: se guarda contando desde su centro. */
    private static int middle(Ship ship, boolean alongX) {
        BlockPos center = ship.body.getPlot().getCenterBlock();
        return alongX ? center.getX() : center.getZ();
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("x", alongX);
        tag.putInt("bisagra", hinge - middle(ship, alongX));
        tag.putInt("lado", way);
        tag.putInt("sentido", sense);
        tag.putDouble("arco", arc);
        tag.putDouble("pendiente", slope);
        tag.putDouble("vertical", fall);
        tag.putDouble("costado", aslant);
        tag.putByteArray("movido", moved);
        tag.putByteArray("aparte", aside);
        return tag;
    }

    static Bend load(Ship ship, CompoundTag tag) {
        byte[] moved = tag.getByteArray("movido"), aside = tag.getByteArray("aparte");
        // Los de antes solo se doblaban hacia abajo.
        Bend b = new Bend(ship, tag.getBoolean("x"), tag.getInt("bisagra") + middle(ship, tag.getBoolean("x")), tag.getInt("lado"), tag.getInt("sentido"), moved.length, tag.getDouble("arco"),
                tag.contains("vertical") ? tag.getDouble("vertical") : 1, tag.getDouble("costado"));
        b.moved = moved;
        if (aside.length == moved.length) b.aside = aside;
        b.slope = b.goal = tag.getDouble("pendiente");
        b.age = TIME;
        b.cursor = b.count;
        b.done = true;
        return b;
    }

    @Override
    public String toString() {
        return "doblado " + Math.round(10 * degrees()) / 10.0 + " grados en " + count + " rebanadas, " + (count == 0 ? 0 : moved[count - 1]) + " bloques abajo y " + (count == 0 ? 0 : aside[count - 1]) + " de lado en la punta";
    }
}
