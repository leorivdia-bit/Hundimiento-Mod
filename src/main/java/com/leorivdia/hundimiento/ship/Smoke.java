package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.wreck.Toughness;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * El humo de un incendio a bordo. Cada llama llena de humo su sala; por puertas, escaleras y escotillas pasa a las demas, sobre todo hacia
 * arriba, y lo que llega a una abertura sale al aire. Se acumula contra el techo: en un barco ardiendo se escapa agachado. Mientras
 * tanto el calor va abriendo las costuras de alrededor, comba los mamparos y lo deja todo negro. En una sala cerrada el fuego se queda sin aire y se apaga.
 */
final class Smoke {
    private static final int FIRES = 160;

    private final LongOpenHashSet fires = new LongOpenHashSet();
    private HullLayout layout;
    /** Humo de cada sala, de 0 a 1: la parte de la altura que ocupa contando desde el techo. */
    private float[] thick = new float[0];
    private double[] change = new double[0];
    /** Aire que le queda a cada sala para arder, de 1 a 0. */
    private float[] fresh = new float[0];
    private double[] draught = new double[0];
    private boolean smoky, choked;
    /** Cuando ha ardido por ultima vez, para saber si el aceite que suelte va encendido. */
    private long lastFlame = Long.MIN_VALUE / 2, nextWarp;
    private final List<BlockPos> warped = new ArrayList<>();

    void track(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof BaseFireBlock) fires.add(pos.asLong());
        else if (!fires.isEmpty()) fires.remove(pos.asLong());
    }

    boolean burning() {
        return !fires.isEmpty();
    }

    /** Si ha habido llamas a bordo en el ultimo minuto y medio. */
    boolean burnedAt(long now) {
        return !fires.isEmpty() || now - lastFlame < 1800;
    }

    /** Si hay llamas pegadas a un bloque o casi. */
    boolean near(BlockPos pos) {
        for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            if (fires.contains(BlockPos.asLong(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz))) return true;
        }
        return false;
    }

    float at(int room) {
        return room > 0 && room < thick.length ? thick[room] : 0;
    }

    boolean smoky() {
        return smoky;
    }

    /** Copia para enviar a los jugadores. */
    byte[] pack() {
        byte[] out = new byte[thick.length];
        for (int r = 0; r < out.length; r++) out[r] = (byte) Math.round(Math.min(1, thick[r]) * 255);
        return out;
    }

    /** Medio segundo de incendio. */
    void tick(ServerLevel level, Ship ship) {
        if (fires.isEmpty() && !smoky && !choked || !Config.HUMO.get()) {
            if (smoky) {
                Arrays.fill(thick, 0);
                smoky = false;
            }
            return;
        }
        if (!fires.isEmpty()) lastFlame = level.getGameTime();
        FloodSim sim = ship.sim();
        if (layout != sim.layout) adopt(sim.layout);
        if (thick.length < 2) return;
        double dt = 0.5;
        RandomSource random = level.random;
        burn(level, ship, dt, random);
        spread(sim, dt);
        stain(ship, sim, random);
        smoky = choked = false;
        double keep = Math.exp(-dt / 90);
        for (int r = 1; r < thick.length; r++) {
            fresh[r] = (float) Math.max(0, Math.min(1, fresh[r] + draught[r]));
            if (fresh[r] < 0.99f) choked = true;
            thick[r] = (float) Math.max(0, Math.min(1, (thick[r] + change[r]) * keep));
            // Una sala inundada no guarda humo.
            thick[r] *= (float) (1 - Math.pow(sim.fill(r), 4));
            if (thick[r] < 0.004f) thick[r] = 0;
            else smoky = true;
        }
    }

    private void burn(ServerLevel level, Ship ship, double dt, RandomSource random) {
        Arrays.fill(change, 0);
        Arrays.fill(draught, 0);
        LongArrayList out = new LongArrayList();
        int skip = Math.max(0, fires.size() - FIRES), k = 0, from = skip == 0 ? 0 : random.nextInt(skip + 1);
        double weight = fires.size() / (double) Math.min(FIRES, Math.max(1, fires.size()));
        for (long key : fires) {
            if (k++ < from) continue;
            if (k > from + FIRES) break;
            BlockPos pos = BlockPos.of(key);
            int room = ship.roomAt(pos);
            // Una hoguera de un metro cuadrado da algo mas de un metro cubico de humo por segundo.
            if (room > 0 && room < change.length) {
                change[room] += 1.3 * weight * dt / layout.roomCells[room];
                // Y gasta un metro cubico de aire cada tres segundos y medio. Con la sala cerrada se ahoga sola.
                draught[room] -= 0.28 * weight * dt / layout.roomCells[room];
                if (fresh[room] < 0.22f && random.nextInt(6) == 0) out.add(key);
            }
            soot(ship, pos, random);
            if (random.nextInt(24) != 0) continue;
            BlockPos near = pos.relative(Direction.getRandom(random));
            if (!ship.isWall(near)) continue;
            // La chapa al rojo se comba y abre las costuras; la madera se va quemando con el fuego normal.
            float wound = ship.woundAt(near), most = Toughness.isMetal(level.getBlockState(near)) ? 0.6f : 0.4f;
            if (wound < most) ship.setWound(near, Math.min(most, wound + 0.12f));
            else if (most > 0.5f) warp(level, ship, near, random);
        }
        for (long key : out) {
            BlockPos pos = BlockPos.of(key);
            if (!(level.getBlockState(pos).getBlock() instanceof BaseFireBlock)) continue;
            level.removeBlock(pos, false);
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5));
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 5, 0.3, 0.3, 0.3, 0.01);
        }
    }

    /** El humo ennegrece lo que tiene cerca, y sobre todo lo que tiene encima. */
    private static void soot(Ship ship, BlockPos fire, RandomSource random) {
        for (int k = 0; k < 4; k++) soot(ship, fire, random.nextInt(5) - 2, random.nextInt(6) - 1, random.nextInt(5) - 2);
    }

    private static void soot(Ship ship, BlockPos fire, int dx, int dy, int dz) {
        BlockPos at = fire.offset(dx, dy, dz);
        if (!ship.isWall(at)) return;
        // Hacia arriba llega lejos; hacia los lados se queda corto.
        int most = (int) Math.round(7.5 - 1.7 * Math.hypot(dx, dz) - (dy < 0 ? 2 : 0.7 * Math.max(0, dy - 1))), old = Traces.soot(ship.traceAt(at));
        if (old < most) ship.trace(at, Traces.UNKNOWN, 0, 0, old + 1);
    }

    /** Por donde sale el humo a la calle queda una lengua negra pared arriba. */
    private void stain(Ship ship, FloodSim sim, RandomSource random) {
        HullLayout l = layout;
        if (l.openingCount == 0) return;
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        Direction rise = Direction.getNearest(up.x, up.y, up.z);
        for (int k = 0; k < 24; k++) {
            int o = random.nextInt(l.openingCount);
            if (l.oa[o] != 0 || l.crack[o] || thick[l.ob[o]] < 0.12f || sim.isDrowned(o) || Math.abs(sim.steepness(o)) > 0.5) continue;
            BlockPos hole = BlockPos.containing(l.ox + l.px[o] + (random.nextDouble() - 0.5) * Math.sqrt(l.area[o]), l.oy + l.py[o], l.oz + l.pz[o]);
            Direction out = Direction.fromAxisAndDirection(l.axis[o] == 0 ? Direction.Axis.X : l.axis[o] == 1 ? Direction.Axis.Y : Direction.Axis.Z, Direction.AxisDirection.POSITIVE);
            for (int n = 1; n <= 7; n++) for (int side = -1; side <= 1; side++) {
                BlockPos at = hole.relative(rise, n).relative(out, side);
                if (!ship.isWall(at)) continue;
                int old = Traces.soot(ship.traceAt(at));
                if (old < 8 - n) ship.trace(at, Traces.UNKNOWN, 0, 0, old + 1);
            }
        }
    }

    /** El acero al rojo pierde la fuerza: el mamparo se comba y la cubierta de encima se hunde. */
    private void warp(ServerLevel level, Ship ship, BlockPos at, RandomSource random) {
        long now = level.getGameTime();
        if (now < nextWarp || warped.size() > 24) return;
        for (BlockPos p : warped) if (p.distSqr(at) < 30) return;
        nextWarp = now + 120;
        warped.add(at);
        Vector3d down = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, -1, 0));
        Direction sink = Direction.getNearest(down.x, down.y, down.z), way = null;
        // Hacia donde haya hueco: una cubierta, hacia abajo; un mamparo, hacia el lado que sea.
        if (!ship.isWall(at.relative(sink)) && !ship.isWall(at.relative(sink.getOpposite()))) way = sink;
        for (Direction d : Direction.values()) if (way == null && d.getAxis() != sink.getAxis() && !ship.isWall(at.relative(d)) && !ship.isWall(at.relative(d.getOpposite()))) way = random.nextBoolean() ? d : d.getOpposite();
        if (way == null) return;
        ship.plating().push(at, way, 2.6 + 1.6 * random.nextDouble(), 0.4 + 0.3 * random.nextDouble());
        ship.creak(at);
    }

    private void spread(FloodSim sim, double dt) {
        HullLayout l = layout;
        for (int o = 0; o < l.openingCount; o++) {
            if (l.crack[o]) continue;
            int a = l.oa[o], b = l.ob[o];
            float fa = a == 0 ? 1 : fresh[a];
            if (fa != fresh[b] && !sim.isDrowned(o)) {
                double wind = Math.min(0.25 * (a == 0 ? l.roomCells[b] : Math.min(l.roomCells[a], l.roomCells[b])), 0.35 * l.area[o] * dt) * (fa - fresh[b]);
                if (a != 0) draught[a] -= wind / l.roomCells[a];
                draught[b] += wind / l.roomCells[b];
            }
            float ta = a == 0 ? 0 : thick[a], tb = thick[b];
            if (ta == 0 && tb == 0 || sim.isDrowned(o)) continue;
            // El humo caliente sube deprisa por escaleras y escotillas y pasa despacio de una sala a otra.
            double up = sim.steepness(o) * l.dir[o], hot = Math.sqrt(Math.max(ta, tb)), speed = 0.5 * hot;
            if (up > 0.5 && ta > tb || up < -0.5 && tb > ta) speed = 1.6 * hot;
            else if (Math.abs(up) > 0.5) speed = 0.05 * hot;
            double moved = l.area[o] * speed * dt * (ta - tb);
            double most = 0.3 * Math.abs(ta - tb) * Math.min(a == 0 ? Double.MAX_VALUE : l.roomCells[a], l.roomCells[b]);
            moved = Math.max(-most, Math.min(most, moved));
            if (a != 0) change[a] -= moved / l.roomCells[a];
            change[b] += moved / l.roomCells[b];
        }
    }

    /** La forma de las salas ha cambiado: cada una se queda con el humo que habia en ese sitio. */
    private void adopt(HullLayout now) {
        float[] next = new float[now.roomCount + 1], air = new float[now.roomCount + 1];
        Arrays.fill(air, 1);
        if (layout != null) for (int r = 1; r < next.length; r++) {
            int i = now.sample[r], layer = now.nx * now.nz, rest = i % layer;
            int old = layout.roomAtBlock(now.ox + rest % now.nx, now.oy + i / layer, now.oz + rest / now.nx);
            if (old <= 0 || old >= thick.length) continue;
            next[r] = thick[old];
            air[r] = fresh[old];
        }
        layout = now;
        thick = next;
        fresh = air;
        change = new double[next.length];
        draught = new double[next.length];
    }
}
