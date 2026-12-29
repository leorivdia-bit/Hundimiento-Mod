package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.wreck.Toughness;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * El humo de un incendio a bordo. Cada llama llena de humo su sala; por puertas, escaleras y escotillas pasa a las demas, sobre todo hacia
 * arriba, y lo que llega a una abertura sale al aire. Se acumula contra el techo: en un barco ardiendo se escapa agachado. Mientras
 * tanto el calor va abriendo las costuras de alrededor.
 */
final class Smoke {
    private static final int FIRES = 160;

    private final LongOpenHashSet fires = new LongOpenHashSet();
    private HullLayout layout;
    /** Humo de cada sala, de 0 a 1: la parte de la altura que ocupa contando desde el techo. */
    private float[] thick = new float[0];
    private double[] change = new double[0];
    private boolean smoky;

    void track(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof BaseFireBlock) fires.add(pos.asLong());
        else if (!fires.isEmpty()) fires.remove(pos.asLong());
    }

    boolean burning() {
        return !fires.isEmpty();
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
        if (fires.isEmpty() && !smoky || !Config.HUMO.get()) {
            if (smoky) {
                Arrays.fill(thick, 0);
                smoky = false;
            }
            return;
        }
        FloodSim sim = ship.sim();
        if (layout != sim.layout) adopt(sim.layout);
        if (thick.length < 2) return;
        double dt = 0.5;
        RandomSource random = level.random;
        burn(level, ship, dt, random);
        spread(sim, dt);
        smoky = false;
        double keep = Math.exp(-dt / 90);
        for (int r = 1; r < thick.length; r++) {
            thick[r] = (float) Math.max(0, Math.min(1, (thick[r] + change[r]) * keep));
            // Una sala inundada no guarda humo.
            thick[r] *= (float) (1 - Math.pow(sim.fill(r), 4));
            if (thick[r] < 0.004f) thick[r] = 0;
            else smoky = true;
        }
    }

    private void burn(ServerLevel level, Ship ship, double dt, RandomSource random) {
        Arrays.fill(change, 0);
        int skip = Math.max(0, fires.size() - FIRES), k = 0, from = skip == 0 ? 0 : random.nextInt(skip + 1);
        double weight = fires.size() / (double) Math.min(FIRES, Math.max(1, fires.size()));
        for (long key : fires) {
            if (k++ < from) continue;
            if (k > from + FIRES) break;
            BlockPos pos = BlockPos.of(key);
            int room = ship.roomAt(pos);
            // Una hoguera de un metro cuadrado da algo mas de un metro cubico de humo por segundo.
            if (room > 0 && room < change.length) change[room] += 1.3 * weight * dt / layout.roomCells[room];
            if (random.nextInt(24) != 0) continue;
            BlockPos near = pos.relative(Direction.getRandom(random));
            if (!ship.isWall(near)) continue;
            // La chapa al rojo se comba y abre las costuras; la madera se va quemando con el fuego normal.
            float wound = ship.woundAt(near), most = Toughness.isMetal(level.getBlockState(near)) ? 0.6f : 0.4f;
            if (wound < most) ship.setWound(near, Math.min(most, wound + 0.12f));
        }
    }

    private void spread(FloodSim sim, double dt) {
        HullLayout l = layout;
        for (int o = 0; o < l.openingCount; o++) {
            if (l.crack[o]) continue;
            int a = l.oa[o], b = l.ob[o];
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
        float[] next = new float[now.roomCount + 1];
        if (layout != null) for (int r = 1; r < next.length; r++) {
            int i = now.sample[r], layer = now.nx * now.nz, rest = i % layer;
            int old = layout.roomAtBlock(now.ox + rest % now.nx, now.oy + i / layer, now.oz + rest / now.nx);
            if (old > 0 && old < thick.length) next[r] = thick[old];
        }
        layout = now;
        thick = next;
        change = new double[next.length];
    }
}
