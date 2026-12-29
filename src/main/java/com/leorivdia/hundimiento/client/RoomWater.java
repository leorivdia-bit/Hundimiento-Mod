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
 * El agua que corre por las salas cercanas al jugador, toda en un mismo fluido: pasa por las puertas, cae por las escaleras y las rejillas y se remansa donde
 * puede. El servidor manda cuanta hay en cada sala y cuanta entra del mar; aqui se ve por donde llega. Si las dos cuentas se separan, se van igualando
 * despacio y por igual en toda la sala.
 */
final class RoomWater {
    private static final double REACH = 48;
    private static final int BUDGET = 18_000;

    /** Las salas que comparten agua en marcha. */
    static final class Pool {
        final Fluid fluid;
        final boolean[] in;
        final int[] rooms;
        /** Tramos junto a cada hueco: hueco * 2 por el lado de oa y hueco * 2 + 1 por el de ob. */
        private final Map<Integer, int[]> doors = new HashMap<>();
        /** Agua que hay y que falta en cada sala, y cuantos ticks lleva muy lejos de la cuenta del servidor. */
        private final double[] have, missing;
        private final int[] lost;
        private int calm, age;
        float[] churn;

        Pool(Fluid fluid, int[] rooms, int count) {
            this.fluid = fluid;
            this.rooms = rooms;
            in = new boolean[count + 1];
            for (int r : rooms) in[r] = true;
            have = new double[count + 1];
            missing = new double[count + 1];
            lost = new int[count + 1];
            churn = new float[count + 1];
        }
    }

    private final ClientShip ship;
    private @Nullable Pool pool;
    /** El de antes de que cambiara la forma del barco, para no perder de vista el agua que ya corria. */
    private @Nullable Pool former;
    private int formerX, formerY, formerZ, wait;

    RoomWater(ClientShip ship) {
        this.ship = ship;
    }

    @Nullable Pool pool(int room) {
        return pool != null && room > 0 && room < pool.in.length && pool.in[room] ? pool : null;
    }

    /** Si el agua pasa sola de una sala a la otra, sin que haga falta dibujar nada en el hueco. */
    boolean joined(int a, int b) {
        return pool(a) != null && pool(b) != null;
    }

    /** La forma del barco va a cambiar: las salas se numeran de otra manera. */
    void reshape() {
        memo.clear();
        if (ship.layout == null || pool == null) return;
        former = pool;
        formerX = ship.layout.ox;
        formerY = ship.layout.oy;
        formerZ = ship.layout.oz;
        pool = null;
        wait = 0;
    }

    /** La forma nueva ya esta: se vuelve a montar en el acto, sin que se vea ni un fotograma sin agua. */
    void refit() {
        if (former == null || ship.layout == null || ship.sim == null) return;
        choose(ship.layout);
        former = null;
    }

    void clear() {
        memo.clear();
        pool = former = null;
    }

    private final Vector3d tmp = new Vector3d(), eye = new Vector3d(), lean = new Vector3d(0, 1, 0);

    void tick(ClientLevel level, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        if (l == null || !ship.watched || !Config.SUPERFICIE.get()) {
            clear();
            return;
        }
        // Todo va en ejes de la rejilla del barco. La vertical es la que nota el agua: se echa hacia un lado si el barco gira o frena.
        pose.transformPositionInverse(eye.set(ear.x, ear.y, ear.z)).sub(l.ox, l.oy, l.oz);
        lean.set(ship.up).mul(9.81).add(ship.sway()).normalize();
        if (pool == null || --wait <= 0) {
            wait = 10;
            choose(l);
        }
        if (pool == null) return;
        stir(level, pose, l, pool.fluid);
        run(l, pose, pool);
        if (pool == null) return;
        if (Config.PARTICULAS.get()) spray(level, pose, l);
        roar(level, pose, l);
    }

    private boolean soggy(int room) {
        return room > 0 && ship.sim.water[room] > 0.03;
    }

    private boolean brimming(HullLayout l, int room) {
        return ship.sim.water[room] > (pool(room) != null ? 0.998 : 0.985) * l.roomCells[room];
    }

    /** Se queda con las salas mojadas mas cercanas y con las que tienen al lado, por donde el agua puede seguir. */
    private void choose(HullLayout l) {
        double[] far = new double[l.roomCount + 1];
        for (int r = 1; r <= l.roomCount; r++) {
            double best = 1e9;
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) best = Math.min(best, eye.distanceSquared(l.bx[b], l.by[b], l.bz[b]));
            far[r] = Math.sqrt(best);
        }
        boolean[] want = new boolean[l.roomCount + 1];
        for (int r = 1; r <= l.roomCount; r++) want[r] = soggy(r) && !brimming(l, r) && far[r] < REACH + (pool(r) != null ? 10 : 0);
        boolean[] beside = new boolean[l.roomCount + 1];
        for (int o = 0; o < l.openingCount; o++) {
            int a = l.oa[o], b = l.ob[o];
            if (l.crack[o] || a == 0 || b == 0) continue;
            // La que ya esta llena tambien cuenta si da a una que no lo esta: de ahi viene el agua.
            if (want[a] && !want[b] && far[b] < REACH) beside[b] = true;
            if (want[b] && !want[a] && far[a] < REACH) beside[a] = true;
        }
        List<Integer> order = new ArrayList<>();
        for (int r = 1; r <= l.roomCount; r++) if (want[r] || beside[r]) order.add(r);
        if (order.isEmpty()) {
            pool = null;
            return;
        }
        order.sort((a, b) -> Double.compare(far[a] + (want[a] ? 0 : 12), far[b] + (want[b] ? 0 : 12)));
        int columns = 0, n = 0;
        for (int r : order) {
            columns += l.roomCells[r] / 2 + 4;
            if (columns > 2 * BUDGET && n > 0) break;
            n++;
        }
        if (pool != null) {
            // Si las que hay bastan, no se toca nada: volver a montarlo cuesta.
            boolean enough = true;
            for (int k = 0; k < n && enough; k++) enough = pool.in[order.get(k)] || !want[order.get(k)] && far[order.get(k)] > 16;
            if (enough && (pool.rooms.length <= n + 30 || pool.age < 200)) return;
        }
        open(l, order.subList(0, n), -1);
    }

    private void open(HullLayout l, List<Integer> chosen, int axis) {
        Fluid f = null;
        int[] rooms = new int[0];
        for (int n = chosen.size(); n > 0 && f == null; n = n * 2 / 3) {
            rooms = chosen.subList(0, n).stream().mapToInt(r -> r).toArray();
            f = Fluid.of(l, rooms, lean.x, lean.y, lean.z, axis);
        }
        if (f == null) {
            pool = null;
            return;
        }
        Pool next = new Pool(f, rooms, l.roomCount);
        for (int o = 0; o < l.openingCount; o++) {
            // Por el lado de oa el hueco mira hacia dir, asi que la sala queda al contrario.
            if (l.oa[o] > 0 && next.in[l.oa[o]]) next.doors.put(o * 2, beside(l, f, o, -l.dir[o], l.oa[o]));
            if (l.ob[o] > 0 && next.in[l.ob[o]]) next.doors.put(o * 2 + 1, beside(l, f, o, l.dir[o], l.ob[o]));
        }
        boolean[] known = new boolean[l.roomCount + 1];
        if (former != null) f.inherit(former.fluid, formerX - l.ox, formerY - l.oy, formerZ - l.oz, known);
        else if (pool != null) f.inherit(pool.fluid, 0, 0, 0, known);
        // Las que no se estaban siguiendo empiezan en reposo, con el agua que diga el servidor.
        for (int r : rooms) if (!known[r]) still(f, r);
        f.keep();
        pool = next;
    }

    /** El agua de una sala en reposo: plana, y ni una gota mas de la que hay. */
    private void still(Fluid f, int room) {
        double water = ship.sim.water[room];
        f.fill(room, water < 0.02 ? 0 : water);
    }

    /** Los tramos de una sala pegados a un hueco. inside es el sentido, a lo largo de su eje, en el que queda la sala. */
    private static int[] beside(HullLayout l, Fluid f, int o, int inside, int room) {
        java.util.LinkedHashSet<Integer> found = new java.util.LinkedHashSet<>();
        int axis = l.axis[o];
        // El vano de una puerta tiene un bloque de fondo: puede ser de esta sala o de la otra.
        for (double shift = 0.55; shift < 2.6 && found.isEmpty(); shift++) for (int a = 0; a < 7; a++) for (int b = 0; b < 7; b++) {
            double s = (a + 0.5) / 3.5 - 1, t = (b + 0.5) / 3.5 - 1, in = shift * inside;
            double x = l.px[o] + (axis == 0 ? in : s * l.ex[o]), y = l.py[o] + (axis == 1 ? in : axis == 0 ? s * l.ey[o] : t * l.ey[o]), z = l.pz[o] + (axis == 2 ? in : t * l.ez[o]);
            int i = f.at(x, y, z);
            if (i >= 0 && f.room[i] == room) found.add(i);
        }
        return found.stream().mapToInt(Integer::intValue).toArray();
    }

    private boolean stirred;

    /** Quien anda o cae dentro del agua la mueve: deja estela y levanta olas que rebotan en las paredes. */
    private void stir(ClientLevel level, Pose3dc pose, HullLayout l, Fluid f) {
        int budget = 24;
        for (net.minecraft.world.entity.Entity e : level.entitiesForRendering()) {
            if (e.isSpectator() || e.isPassenger()) continue;
            pose.transformPositionInverse(tmp.set(e.getX(), e.getY() + 0.1, e.getZ())).sub(l.ox, l.oy, l.oz);
            if (tmp.distanceSquared(eye) > 24 * 24) continue;
            int i = f.at(tmp.x, tmp.y, tmp.z);
            if (i < 0 || f.depth[i] < 0.05 || f.sense * (f.axis == 0 ? tmp.x : f.axis == 1 ? tmp.y : tmp.z) > f.floor[i] + f.depth[i]) continue;
            Vec3 speed = e.getDeltaMovement();
            pose.orientation().transformInverse(tmp.set(speed.x, speed.y, speed.z)).mul(20);
            double du = f.axis == 0 ? tmp.z : tmp.x, dv = f.axis == 1 ? tmp.z : tmp.y, fall = Math.max(0, -speed.y * 20 - 4);
            if (du * du + dv * dv < 0.2 && fall == 0) continue;
            double limit = Math.min(1, 7 / Math.max(1, Math.hypot(du, dv)));
            stirred = true;
            f.stir(i, du * limit, dv * limit, Math.min(4, 0.6 * fall), Math.min(0.45, 0.35 * e.getBbWidth() + 0.05));
            if (--budget == 0) return;
        }
    }

    private void run(HullLayout l, Pose3dc pose, Pool pool) {
        Fluid f = pool.fluid;
        pool.age++;
        if (!f.tilt(lean.x, lean.y, lean.z)) {
            // El barco se ha tumbado: las columnas van ahora por otro eje.
            List<Integer> same = new ArrayList<>();
            for (int r : pool.rooms) same.add(r);
            open(l, same, -1);
            return;
        }
        f.keep();
        double dt = 0.05;
        boolean busy = f.fastest() > 0.04 || stirred;
        stirred = false;
        // Lo que entra del mar o de una sala que no esta aqui, donde rompe cada chorro, y lo que se va, por donde se va. Entre las demas ya pasa sola.
        for (WaterPayload.Jet jet : ship.jets) {
            boolean to = pool(jet.room()) != null, from = pool(jet.from()) != null;
            if (to == from && !(to && jet.crack())) continue;
            busy = true;
            if (from) take(l, pool, jet, jet.flow() * dt);
            if (to) give(l, pose, pool, jet, jet.flow() * dt);
        }
        f.volumes(pool.have);
        boolean off = false;
        for (int r : pool.rooms) {
            double wanted = ship.sim.water[r] < 0.02 ? 0 : ship.sim.water[r], gap = wanted - pool.have[r];
            pool.missing[r] = 0;
            pool.churn[r] = Math.min(1, ship.turbulence[r]);
            if (Math.abs(gap) < 0.02 + 0.002 * wanted) {
                pool.lost[r] = 0;
                continue;
            }
            off = busy = true;
            // Una sala que se queda muy atras, por ejemplo porque se ha abierto algo de golpe, se pone al dia mas deprisa.
            pool.lost[r] = Math.abs(gap) > 0.3 * wanted + 1.5 ? pool.lost[r] + 1 : 0;
            pool.missing[r] = gap * (pool.lost[r] > 60 ? 0.12 : 0.04);
            if (gap > 0 && pool.have[r] < 0.02 + 0.04 * gap) {
                // Todavia esta seca y ya deberia tener agua: aparece como un charco en lo mas bajo.
                pool.missing[r] = 0;
                if (pool.lost[r] > 30 || gap < 1.5) f.fill(r, Math.min(gap, 0.4 + pool.have[r]));
            }
        }
        if (!busy) {
            if (++pool.calm > 30 && ship.steady()) return;
        } else pool.calm = 0;
        if (off) f.adjust(pool.missing, 0.025);
        f.step(dt / 2);
        f.step(dt / 2);
        f.currents();
    }

    private void take(HullLayout l, Pool pool, WaterPayload.Jet jet, double amount) {
        int[] near = nodes(l, pool, jet, jet.from());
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
                spill(f, at, amount / hit, 0.5 * (f.axis == 0 ? tmp.z : tmp.x), 0.5 * (f.axis == 1 ? tmp.z : tmp.y));
            }
            if (hit > 0) return;
        }
        int[] near = nodes(l, pool, jet, jet.room());
        if (near.length == 0) return;
        double push = jet.axis() == f.axis ? 0 : Math.min(6, jet.speed()) * 0.5 * jet.dir();
        int au = f.axis == 0 ? 2 : 0;
        for (int i : near) spill(f, i, amount / near.length, jet.axis() == au ? push : 0, jet.axis() == au ? 0 : push);
    }

    /** Un chorro muy fuerte no cae entero en una sola columna, que se levantaria como un poste: se reparte con las de al lado. */
    private static void spill(Fluid f, int i, double amount, double pushU, double pushV) {
        double here = Math.min(amount, 0.12);
        f.pour(i, here, pushU, pushV);
        double left = amount - here;
        if (left <= 0) return;
        int n = 0;
        for (int w = 0; w < 4; w++) if (f.neighbor(i, w) >= 0) n++;
        if (n == 0) f.pour(i, left, 0, 0);
        else for (int w = 0; w < 4; w++) {
            int j = f.neighbor(i, w);
            if (j >= 0) f.pour(j, left / n, pushU, pushV);
        }
    }

    private int[] nodes(HullLayout l, Pool pool, WaterPayload.Jet jet, int room) {
        int o = opening(l, jet);
        int[] near = o < 0 ? null : pool.doors.get(l.oa[o] == room ? o * 2 : o * 2 + 1);
        return near == null ? new int[0] : near;
    }

    /** Huecos ya buscados para cada chorro, mientras el barco no cambie de forma. */
    private final Map<Long, Integer> memo = new HashMap<>();

    /** El hueco por el que sale un chorro, o el mas cercano entre las mismas dos salas. */
    private int opening(HullLayout l, WaterPayload.Jet jet) {
        long key = Stream.key(jet) * 31 + jet.room();
        Integer known = memo.get(key);
        if (known != null) return known;
        if (memo.size() > 4000) memo.clear();
        int best = search(l, jet);
        memo.put(key, best);
        return best;
    }

    private static int search(HullLayout l, WaterPayload.Jet jet) {
        int best = -1;
        double close = 4;
        for (int o = 0; o < l.openingCount; o++) {
            if (l.axis[o] != jet.axis() || !(l.oa[o] == jet.room() && l.ob[o] == jet.from() || l.ob[o] == jet.room() && l.oa[o] == jet.from())) continue;
            double d = Math.abs(l.px[o] - jet.x()) + Math.abs(l.py[o] - jet.y()) + Math.abs(l.pz[o] - jet.z());
            if (d < close) {
                close = d;
                best = o;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- consultas

    /** Altura del agua en el mundo sobre un punto de la rejilla; NaN si esa sala no tiene agua en marcha y muy baja si ahi esta seco. */
    double surfaceAt(int room, double x, double y, double z) {
        Pool pool = pool(room);
        if (pool == null) return Double.NaN;
        Fluid f = pool.fluid;
        int i = f.at(x, y, z);
        if (i < 0 || f.room[i] != room) return Double.NaN;
        if (f.depth[i] < 0.02) return -1e9;
        return ship.sim.origin() + f.height(f.axis == 0 ? z : x, f.axis == 1 ? z : y, f.floor[i] + Math.min(f.depth[i], f.cap[i]));
    }

    /** Altura del agua junto a un hueco. NaN si esa sala no tiene agua en marcha. */
    double surfaceBeside(int room, int opening) {
        Pool pool = pool(room);
        if (pool == null) return Double.NaN;
        int[] near = pool.doors.get(ship.layout.oa[opening] == room ? opening * 2 : opening * 2 + 1);
        if (near == null || near.length == 0) return Double.NaN;
        double best = -1e9;
        for (int i : near) if (pool.fluid.depth[i] > 0.02) best = Math.max(best, ship.sim.origin() + pool.fluid.surface(i));
        return best;
    }

    int openingOf(int room, WaterPayload.Jet jet) {
        return pool(room) == null ? -1 : opening(ship.layout, jet);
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
        for (Pool pool : all()) {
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
        for (Pool pool : all()) {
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
        return pool == null ? List.of() : List.of(pool);
    }
}
