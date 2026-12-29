package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Fluid;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * El agua que corre por las salas cercanas al jugador. El servidor dice cuanta entra por cada hueco y cuanta hay en cada sala; aqui se ve como llega:
 * cae donde rompe el chorro, baja por el suelo, choca con la pared y se va amontonando. Donde no ha llegado, el suelo sigue seco.
 */
final class RoomWater {
    private static final double REACH = 56;
    private static final int BUDGET = 30_000;

    /** Una sala con su agua en marcha. */
    static final class Pool {
        final Fluid fluid;
        /** Tramos junto a cada hueco, por su numero en la forma del barco. */
        private final Map<Integer, int[]> doors = new HashMap<>();
        /** Huecos en el suelo por los que el agua se va a la sala de abajo. */
        private final List<Integer> drains = new ArrayList<>();
        private int calm;
        float churn;

        Pool(Fluid fluid) {
            this.fluid = fluid;
        }
    }

    private final ClientShip ship;
    private Map<Integer, Pool> pools = new HashMap<>();
    /** Las de antes de que cambiara la forma del barco, para no perder de vista el agua que ya corria. */
    private @Nullable Map<Integer, Pool> former;
    private int formerX, formerY, formerZ, formerAge;

    RoomWater(ClientShip ship) {
        this.ship = ship;
    }

    @Nullable Pool pool(int room) {
        return pools.isEmpty() ? null : pools.get(room);
    }

    /** La forma del barco va a cambiar: las salas se numeran de otra manera. */
    void reshape() {
        if (ship.layout == null || pools.isEmpty()) return;
        former = pools;
        formerX = ship.layout.ox;
        formerY = ship.layout.oy;
        formerZ = ship.layout.oz;
        formerAge = 0;
        pools = new HashMap<>();
    }

    void clear() {
        pools = new HashMap<>();
        former = null;
    }

    private final Vector3d tmp = new Vector3d(), eye = new Vector3d(), lean = new Vector3d();

    void tick(ClientLevel level, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        if (l == null || !ship.watched || !Config.SUPERFICIE.get()) {
            clear();
            return;
        }
        if (former != null && ++formerAge > 40) former = null;
        // Todo va en ejes de la rejilla del barco. La vertical es la que nota el agua: se echa hacia un lado si el barco gira o frena.
        pose.transformPositionInverse(eye.set(ear.x, ear.y, ear.z)).sub(l.ox, l.oy, l.oz);
        lean.set(ship.up).mul(9.81).add(ship.sway()).normalize();
        choose(l);
        for (var it = pools.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!run(l, pose, e.getKey(), e.getValue())) it.remove();
        }
        if (Config.PARTICULAS.get()) spray(level, pose, l);
        roar(level, pose, l);
    }

    /** Se queda con las salas a medio llenar mas cercanas. */
    private void choose(HullLayout l) {
        record Near(int room, double distance) {
        }
        List<Near> near = new ArrayList<>();
        for (int r = 1; r <= l.roomCount; r++) {
            double water = ship.sim.water[r];
            if (water < 0.03 || water > 0.992 * l.roomCells[r]) continue;
            double best = 1e9;
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) best = Math.min(best, eye.distanceSquared(l.bx[b], l.by[b], l.bz[b]));
            if (best < REACH * REACH) near.add(new Near(r, best));
        }
        near.sort((a, b) -> Double.compare(a.distance, b.distance));
        Map<Integer, Pool> kept = new HashMap<>();
        int columns = 0, built = 0;
        for (Near n : near) {
            Pool pool = pools.get(n.room);
            if (pool == null) {
                if (built >= 3) continue;
                built++;
                pool = open(l, n.room, -1);
                if (pool == null) continue;
            }
            columns += pool.fluid.count;
            if (columns > BUDGET && !kept.isEmpty()) break;
            kept.put(n.room, pool);
        }
        pools = kept;
    }

    private @Nullable Pool open(HullLayout l, int room, int axis) {
        Fluid f = Fluid.of(l, room, lean.x, lean.y, lean.z, axis);
        if (f == null) return null;
        Pool pool = new Pool(f);
        for (int o = 0; o < l.openingCount; o++) {
            if (l.oa[o] != room && l.ob[o] != room) continue;
            pool.doors.put(o, beside(l, f, o, l.oa[o] == room ? -l.dir[o] : l.dir[o]));
            // Un hueco en el suelo: la vertical entra por el hacia dentro de la sala.
            double way = (l.oa[o] == room ? -l.dir[o] : l.dir[o]) * (l.axis[o] == 0 ? lean.x : l.axis[o] == 1 ? lean.y : lean.z);
            if (!l.crack[o] && l.axis[o] == f.axis && way > 0) pool.drains.add(o);
        }
        double water = ship.sim.water[room];
        if (former != null) for (Pool old : former.values()) f.inherit(old.fluid, formerX - l.ox, formerY - l.oy, formerZ - l.oz);
        // Si apenas ha empezado a entrar, se ve llegar; si ya habia mucha cuando nos hemos acercado, esta en reposo.
        if (f.volume() < 0.3 * water && water > Math.max(2.5, 0.012 * l.roomCells[room])) still(f, room);
        return pool;
    }

    /** El agua de una sala en reposo: plana, y ni una gota mas de la que hay. */
    private void still(Fluid f, int room) {
        f.rest(ship.sim.level[room] - ship.sim.origin());
        double water = ship.sim.water[room];
        if (f.volume() > 0.5 * water && f.volume() < 2 * water) {
            f.balance(water);
            return;
        }
        // Un charco tan pequeno que la altura media no dice nada: va al rincon mas bajo.
        f.puddle(water);
    }

    /** Los tramos de una sala pegados a un hueco. inside es el sentido, a lo largo de su eje, en el que queda la sala. */
    private static int[] beside(HullLayout l, Fluid f, int o, int inside) {
        java.util.LinkedHashSet<Integer> found = new java.util.LinkedHashSet<>();
        int axis = l.axis[o];
        double shift = 0.55 * inside;
        for (int a = 0; a < 7; a++) for (int b = 0; b < 7; b++) {
            double s = (a + 0.5) / 3.5 - 1, t = (b + 0.5) / 3.5 - 1;
            double x = l.px[o] + (axis == 0 ? shift : s * l.ex[o]), y = l.py[o] + (axis == 1 ? shift : axis == 0 ? s * l.ey[o] : t * l.ey[o]), z = l.pz[o] + (axis == 2 ? shift : t * l.ez[o]);
            int i = f.at(x, y, z);
            if (i >= 0) found.add(i);
        }
        return found.stream().mapToInt(Integer::intValue).toArray();
    }

    private boolean run(HullLayout l, Pose3dc pose, int room, Pool pool) {
        Fluid f = pool.fluid;
        if (!f.tilt(lean.x, lean.y, lean.z)) {
            Pool next = open(l, room, -1);
            if (next == null) return false;
            still(next.fluid, room);
            pools.replace(room, next);
            return true;
        }
        f.keep();
        double dt = 0.05, wanted = ship.sim.water[room], in = 0, gone = 0;
        for (WaterPayload.Jet jet : ship.jets) {
            if (jet.room() == room) in += jet.flow() * dt;
            else if (jet.from() == room) gone += jet.flow() * dt;
        }
        double missing = wanted - f.volume();
        boolean busy = in + gone > 1e-3 || Math.abs(missing) > 0.02 + 0.002 * wanted || f.fastest() > 0.04;
        if (!busy && ++pool.calm > 30 && ship.steady()) return true;
        if (busy) pool.calm = 0;
        // Lo que sale, por donde sale.
        for (WaterPayload.Jet jet : ship.jets) if (jet.from() == room && jet.room() != room) take(l, pool, jet, jet.flow() * dt);
        for (int o : pool.drains) {
            // Por un hueco del suelo el agua se cae a la sala de abajo, si no esta llena hasta arriba.
            int other = l.oa[o] == room ? l.ob[o] : l.oa[o];
            if (ship.surface(other) > ship.sim.origin() + lean.x * l.px[o] + lean.y * l.py[o] + lean.z * l.pz[o] - 0.15) continue;
            for (int i : pool.doors.get(o)) f.draw(i, f.depth[i] * 0.6);
        }
        missing = wanted - f.volume();
        // Lo que entra, donde rompe cada chorro, en la proporcion que manda el servidor.
        if (missing > 0 && in > 1e-4) {
            double k = Math.min(missing, 4 * in + 0.05 * missing) / in;
            for (WaterPayload.Jet jet : ship.jets) if (jet.room() == room) give(l, pose, pool, jet, jet.flow() * dt * k);
            missing = wanted - f.volume();
            // Si se queda muy atras, por ejemplo porque el jugador acaba de llegar, se reparte lo que falta.
            if (missing > 0.25 * wanted + 1) f.balance(wanted - 0.2 * wanted);
        } else if (Math.abs(missing) > 1e-3) {
            if (f.volume() > 0.05) f.balance(f.volume() + missing * (missing > 0 ? 0.15 : 0.4));
            else if (missing > 0) f.puddle(wanted);
        }
        f.step(dt / 2);
        f.step(dt / 2);
        f.currents();
        pool.churn = Math.min(1, ship.turbulence[room]);
        return true;
    }

    private void take(HullLayout l, Pool pool, WaterPayload.Jet jet, double amount) {
        int[] near = nodes(l, pool, jet);
        if (near.length == 0) return;
        double each = amount / near.length, left = 0;
        for (int i : near) left += each - pool.fluid.draw(i, each);
        for (int i : near) if (left > 0) left -= pool.fluid.draw(i, left);
    }

    private void give(HullLayout l, Pose3dc pose, Pool pool, WaterPayload.Jet jet, double amount) {
        Fluid f = pool.fluid;
        Stream s = ship.streams.get(Stream.key(jet));
        if (s != null && s.shown()) {
            // Cae donde se ve caer, y sigue corriendo hacia donde iba.
            int n = s.columns + 1, hit = 0;
            for (int turn = 0; turn < 2; turn++) for (int i = 0; i < n; i++) {
                s.end(i, tmp);
                pose.transformPositionInverse(tmp).sub(l.ox, l.oy, l.oz);
                int at = f.at(tmp.x, tmp.y, tmp.z);
                if (at < 0) continue;
                if (turn == 0) {
                    hit++;
                    continue;
                }
                s.heading(i, tmp);
                pose.orientation().transformInverse(tmp);
                f.pour(at, amount / hit, 0.5 * (f.axis == 0 ? tmp.z : tmp.x), 0.5 * (f.axis == 1 ? tmp.z : tmp.y));
            }
            if (hit > 0) return;
        }
        int[] near = nodes(l, pool, jet);
        if (near.length == 0) return;
        double push = jet.axis() == f.axis ? 0 : Math.min(6, jet.speed()) * 0.5 * jet.dir();
        int au = f.axis == 0 ? 2 : 0;
        for (int i : near) f.pour(i, amount / near.length, jet.axis() == au ? push : 0, jet.axis() == au ? 0 : push);
    }

    private int[] nodes(HullLayout l, Pool pool, WaterPayload.Jet jet) {
        int best = -1;
        double close = 4;
        for (int o : pool.doors.keySet()) {
            if (l.axis[o] != jet.axis()) continue;
            double d = Math.abs(l.px[o] - jet.x()) + Math.abs(l.py[o] - jet.y()) + Math.abs(l.pz[o] - jet.z());
            if (d < close) {
                close = d;
                best = o;
            }
        }
        return best < 0 ? new int[0] : pool.doors.get(best);
    }

    // ---------------------------------------------------------------- consultas

    /** Altura del agua en el mundo sobre un punto de la rejilla; NaN si esa sala no tiene agua en marcha y muy baja si ahi esta seco. */
    double surfaceAt(int room, double x, double y, double z) {
        Pool pool = pool(room);
        if (pool == null) return Double.NaN;
        Fluid f = pool.fluid;
        int i = f.at(x, y, z);
        if (i < 0) return Double.NaN;
        if (f.depth[i] < 0.02) return -1e9;
        return ship.sim.origin() + f.height(f.axis == 0 ? z : x, f.axis == 1 ? z : y, f.floor[i] + Math.min(f.depth[i], f.cap[i]));
    }

    /** Altura del agua junto a un hueco. NaN si esa sala no tiene agua en marcha. */
    double surfaceBeside(int room, int opening) {
        Pool pool = pool(room);
        int[] near = pool == null ? null : pool.doors.get(opening);
        if (near == null || near.length == 0) return Double.NaN;
        double best = -1e9;
        for (int i : near) if (pool.fluid.depth[i] > 0.02) best = Math.max(best, ship.sim.origin() + pool.fluid.surface(i));
        return best;
    }

    int openingOf(int room, WaterPayload.Jet jet) {
        Pool pool = pool(room);
        if (pool == null) return -1;
        HullLayout l = ship.layout;
        for (int o : pool.doors.keySet()) if (l.axis[o] == jet.axis() && Math.abs(l.px[o] - jet.x()) + Math.abs(l.py[o] - jet.y()) + Math.abs(l.pz[o] - jet.z()) < 0.1) return o;
        return -1;
    }

    /** Velocidad del agua en un punto de la rejilla, en ejes del barco y bloques por segundo. Null si ahi no corre. */
    @Nullable Vector3d flowAt(int room, double x, double y, double z) {
        Pool pool = pool(room);
        int i = pool == null ? -1 : pool.fluid.at(x, y, z);
        if (i < 0 || pool.fluid.depth[i] < 0.03) return null;
        Fluid f = pool.fluid;
        return f.axis == 0 ? new Vector3d(0, f.sv[i], f.su[i]) : f.axis == 1 ? new Vector3d(f.su[i], 0, f.sv[i]) : new Vector3d(f.su[i], f.sv[i], 0);
    }

    /** El frente que choca contra una pared salta hacia arriba. */
    private void spray(ClientLevel level, Pose3dc pose, HullLayout l) {
        RandomSource random = level.random;
        int budget = 36;
        for (Pool pool : pools.values()) {
            Fluid f = pool.fluid;
            if (f.fastest() < 1.6) continue;
            int tries = Math.min(260, f.count);
            for (int k = 0; k < tries && budget > 0; k++) {
                int i = random.nextInt(f.count);
                if (f.depth[i] < 0.05) continue;
                float su = f.su[i], sv = f.sv[i];
                double fast = Math.hypot(su, sv);
                if (fast < 1.3) continue;
                boolean wall = Math.abs(su) > 0.9 && f.neighbor(i, su > 0 ? 0 : 2) < 0 || Math.abs(sv) > 0.9 && f.neighbor(i, sv > 0 ? 1 : 3) < 0;
                if (!wall && random.nextFloat() > 0.06f * (fast - 1.3f)) continue;
                double cu = f.u[i] + random.nextDouble(), cv = f.v[i] + random.nextDouble(), s = f.sense * (f.floor[i] + f.depth[i] + 0.06);
                pose.transformPosition(f.axis == 0 ? tmp.set(l.ox + s, l.oy + cv, l.oz + cu) : f.axis == 1 ? tmp.set(l.ox + cu, l.oy + s, l.oz + cv) : tmp.set(l.ox + cu, l.oy + cv, l.oz + s));
                level.addParticle(ParticleTypes.SPLASH, tmp.x, tmp.y, tmp.z, 0, wall ? 0.12 + 0.05 * fast : 0.05, 0);
                budget--;
            }
        }
    }

    private int nextRoar;

    /** El agua que corre suena donde corre, mas grave y mas fuerte cuanta mas pasa. */
    private void roar(ClientLevel level, Pose3dc pose, HullLayout l) {
        if (--nextRoar > 0 || Config.VOLUMEN.get() <= 0) return;
        double best = 0;
        Vector3d at = new Vector3d();
        for (Pool pool : pools.values()) {
            Fluid f = pool.fluid;
            if (f.fastest() < 1.2) continue;
            for (int k = 0; k < Math.min(160, f.count); k++) {
                int i = level.random.nextInt(f.count);
                double mass = Math.hypot(f.su[i], f.sv[i]) * Math.min(1.5, f.depth[i]);
                if (mass < 0.15) continue;
                double s = f.sense * (f.floor[i] + f.depth[i]), cu = f.u[i] + 0.5, cv = f.v[i] + 0.5;
                if (f.axis == 0) tmp.set(s, cv, cu);
                else if (f.axis == 1) tmp.set(cu, s, cv);
                else tmp.set(cu, cv, s);
                double heard = mass / (6 + tmp.distanceSquared(eye));
                if (heard <= best) continue;
                best = heard;
                at.set(tmp);
            }
        }
        nextRoar = 24 + level.random.nextInt(14);
        if (best < 0.004) return;
        pose.transformPosition(at.add(l.ox, l.oy, l.oz));
        float volume = (float) (Config.VOLUMEN.get() * Math.min(0.75, 0.12 + 1.6 * Math.sqrt(best)));
        level.playLocalSound(at.x, at.y, at.z, Effects.FLOW, net.minecraft.sounds.SoundSource.BLOCKS, volume, 0.62f + 0.2f * level.random.nextFloat(), false);
    }

    Iterable<Pool> all() {
        return pools.values();
    }
}
