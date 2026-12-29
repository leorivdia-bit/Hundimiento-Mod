package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.net.BendPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * El casco se dobla. La proa llega primero, se clava y se queda con la inclinacion que traia; el resto del barco sigue cayendo hasta tenderse, y algo
 * tiene que ceder entre los dos. El Titanic tiene la proa doblada asi, unos seis u ocho grados por debajo de las gruas. Aqui las rebanadas de proa
 * bajan bloque a bloque respecto al resto conforme el barco se tiende, y el dibujo hace el resto.
 */
final class Bend {
    private final Ship ship;
    private final ServerLevel level;
    private final boolean alongX;
    private final int hinge, way, sense, count;
    private final double arc, most, share;
    private double slope, wanted;
    private byte[] moved;
    private int cursor, version = 1;
    private boolean shifting, stopped;
    /** Inclinacion con la que se clavo. */
    private final double start;
    private final Map<UUID, Integer> sent = new HashMap<>();

    private Bend(Ship ship, boolean alongX, int hinge, int way, int sense, int count, double arc, double most, double share, double start) {
        this.ship = ship;
        this.level = ship.level();
        this.alongX = alongX;
        this.hinge = hinge;
        this.way = way;
        this.sense = sense;
        this.count = count;
        this.arc = arc;
        this.most = most;
        this.share = share;
        this.start = start;
        moved = new byte[count];
    }

    /** Si al clavarse de punta tiene de que doblarse, prepara la bisagra. pitch es la inclinacion, en radianes. */
    static @Nullable Bend plan(Ship ship, boolean alongX, double pitch, double strength) {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        int from = alongX ? box.minX() : box.minZ(), to = (alongX ? box.maxX() : box.maxZ()) + 1, length = to - from;
        double steep = ship.upAlong(alongX), upright = ship.upright();
        if (length < 24 || pitch < Math.toRadians(6) || Math.abs(upright) < 0.5 || strength <= 0) return null;
        var random = level(ship).random;
        // El extremo que esta abajo. Cuanto mas empinado llega, mas se dobla.
        int way = steep > 0 ? -1 : 1, count = (int) Math.round(length * (0.24 + 0.12 * random.nextDouble()));
        double most = Math.min(0.75 * pitch, Math.toRadians(5 + 6 * random.nextDouble()) * Math.min(1.6, strength));
        return new Bend(ship, alongX, way > 0 ? to - count : from + count, way, upright > 0 ? -1 : 1, count, Math.max(5, 0.45 * count), Math.tan(most), 0.7 + 0.2 * random.nextDouble(), pitch);
    }

    private static ServerLevel level(Ship ship) {
        return ship.level();
    }

    /** El barco se va tendiendo: lo que ya no baja la proa lo pone la bisagra. */
    void settle(double pitch) {
        if (!stopped) wanted = Math.max(wanted, Math.min(most, share * Math.tan(Math.max(0, start - pitch))));
    }

    /** Se acabo de doblar: lo que falte se queda como esta. */
    void stop() {
        stopped = true;
        wanted = Math.min(wanted, slope);
    }

    boolean busy() {
        return shifting || wanted > slope + 0.004;
    }

    double degrees() {
        return Math.toDegrees(Math.atan(slope));
    }

    void tick() {
        if (!shifting && wanted > slope + 0.002) {
            // Medio bloque cada vez en la punta, como mucho: el movimiento tiene que verse seguido.
            slope = Math.min(wanted, slope + Math.max(0.004, 0.5 / Math.max(1, count - arc / 2)));
            shifting = true;
            cursor = 0;
            if (level.random.nextInt(3) == 0) ship.groan(1.4f);
        }
        if (!shifting) return;
        long end = System.nanoTime() + 5_000_000;
        boolean[] any = {false};
        Splitting.bulk(level, ship.body, () -> {
            ship.moving = true;
            try {
                while (cursor < count && System.nanoTime() < end) {
                    int i = cursor++, slice = way > 0 ? hinge + i : hinge - 1 - i;
                    int target = (int) Math.round(Curve.drop(i + 0.5, arc, slope));
                    while (moved[i] < target) {
                        if (!shift(slice)) {
                            stop();
                            break;
                        }
                        moved[i]++;
                        any[0] = true;
                    }
                }
            } finally {
                ship.moving = false;
            }
        });
        if (cursor < count) return;
        shifting = false;
        version++;
        if (any[0] && level.random.nextInt(2) == 0) crack();
    }

    /** Baja una rebanada entera un bloque. Devuelve false si no hay sitio. */
    private boolean shift(int slice) {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        int u0 = alongX ? box.minZ() : box.minX(), u1 = alongX ? box.maxZ() : box.maxX(), low = box.minY() - 1, high = box.maxY() + 1;
        if (low <= level.getMinBuildHeight() || high >= level.getMaxBuildHeight() - 1) return false;
        BlockPos.MutableBlockPos from = new BlockPos.MutableBlockPos(), to = new BlockPos.MutableBlockPos();
        for (int u = u0; u <= u1; u++) for (int k = 0; k <= high - low; k++) {
            int y = sense < 0 ? low + k : high - k;
            from.set(alongX ? slice : u, y, alongX ? u : slice);
            BlockState state = level.getBlockState(from);
            if (state.isAir()) continue;
            to.set(from.getX(), y + sense, from.getZ());
            BlockState there = level.getBlockState(to);
            if (!there.isAir()) continue;
            CompoundTag data = Breaker.lift(level, from);
            level.setBlock(to, state, Breaker.QUIET);
            if (data != null) Breaker.restore(level, to.immutable(), data);
        }
        return true;
    }

    /** La chapa se agrieta por donde se dobla. */
    private void crack() {
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        for (int k = 0; k < 40; k++) {
            int i = (int) (level.random.nextDouble() * arc * 1.2), slice = way > 0 ? hinge + i : hinge - 1 - i;
            int u = alongX ? box.minZ() + level.random.nextInt(box.maxZ() - box.minZ() + 1) : box.minX() + level.random.nextInt(box.maxX() - box.minX() + 1), y = box.minY() + level.random.nextInt(box.maxY() - box.minY() + 1);
            BlockPos at = new BlockPos(alongX ? slice : u, y, alongX ? u : slice);
            if (ship.isWall(at)) ship.setWound(at, 0.35f + 0.5f * level.random.nextFloat());
        }
    }

    Curve curve() {
        return new Curve(alongX, hinge, way, sense, (float) arc, (float) slope, moved.clone());
    }

    /** Manda la curva a quien la vea y todavia no la tenga. */
    void sync() {
        if (shifting || slope <= 0) return;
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
        tag.putByteArray("movido", moved);
        return tag;
    }

    static Bend load(Ship ship, CompoundTag tag) {
        byte[] moved = tag.getByteArray("movido");
        Bend b = new Bend(ship, tag.getBoolean("x"), tag.getInt("bisagra") + middle(ship, tag.getBoolean("x")), tag.getInt("lado"), tag.getInt("sentido"), moved.length, tag.getDouble("arco"), 0, 0, 0);
        b.moved = moved;
        b.slope = b.wanted = tag.getDouble("pendiente");
        b.stopped = true;
        return b;
    }

    @Override
    public String toString() {
        return "doblado " + Math.round(10 * degrees()) / 10.0 + " grados en " + count + " rebanadas, " + (count == 0 ? 0 : moved[count - 1]) + " bloques en la punta";
    }
}
