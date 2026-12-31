package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.core.Wear;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Choques. El motor de fisicas frena el barco en seco; aqui se mide la energia que ha perdido y se gasta en destrozar los
 * bloques en contacto, empezando por el mas debil de cada pareja. Si sobra energia, se le devuelve al barco como velocidad y
 * sigue penetrando en el siguiente tick, capa a capa, igual que se aplasta la proa de un barco de verdad.
 */
public final class Impacts {
    /**
     * Un punto de contacto. Las celdas estan en la parcela del barco, o en el mundo si es terreno. slide es lo que resbalan una sobre otra, en m/s; si solo es un
     * roce, sin apretar, no gasta energia: arana y poco mas.
     */
    private record Contact(@Nullable Ship a, @Nullable Ship b, BlockPos cellA, BlockPos cellB, Vector3d inwardA, Vector3d inwardB, Vector3d point, double weight, Vector3d slide, double closing, boolean rub) {
        /** Si pasa de largo rozando en vez de dar de frente. */
        boolean glancing() {
            return slide.length() > 1.6 * Math.max(0.4, closing);
        }
    }

    private static final boolean DEBUG = System.getProperty("hundimiento.prueba") != null;
    private static final int MAX_CONTACTS = 1500;
    /** Parte de su aguante que un bloque recupera sin danarse. */
    private static final double ELASTIC = 0.15;

    private static final Map<ServerLevel, List<Contact>> PENDING = new HashMap<>();
    private static final Map<ServerLevel, Long2FloatOpenHashMap> GROUND = new HashMap<>();

    private Impacts() {
    }

    static void clear() {
        PENDING.clear();
        GROUND.clear();
    }

    /** Recibe los contactos del motor de fisicas: 15 numeros por punto, como los usa Sable para sus particulas. */
    public static void read(ServerLevel level, double[] c, IntFunction<ServerSubLevel> bodies) {
        SubLevelPhysicsSystem system = SubLevelPhysicsSystem.get(level);
        if (system == null || !Config.CHOQUES.get()) return;
        for (Ship ship : ShipManager.ships(level)) ship.closeStep(system);
        if (c.length == 0) return;
        List<Contact> list = PENDING.computeIfAbsent(level, l -> new ArrayList<>());
        int count = c.length / 15, step = Math.max(1, count / MAX_CONTACTS);
        Vector3d rel = new Vector3d(), tmp = new Vector3d();
        Set<Ship> known = new HashSet<>();
        for (int i = 0; i < count; i += step) {
            int k = i * 15;
            ServerSubLevel bodyA = bodies.apply((int) c[k]), bodyB = bodies.apply((int) c[k + 1]);
            Ship a = bodyA == null ? null : ShipManager.get(level, bodyA), b = bodyB == null ? null : ShipManager.get(level, bodyB);
            if (bodyA != null && (a == null || a.isLocked()) || bodyB != null && (b == null || b.isLocked())) continue;
            if (a == null && b == null || (a == null || a.lost <= 0) && (b == null || b.lost <= 0)) continue;
            // Las mitades de un mismo barco se rozan al separarse, pero no se muelen la una a la otra.
            if (a != null && b != null && a.family().equals(b.family())) continue;
            Vector3d normalA = new Vector3d(c[k + 3], c[k + 4], c[k + 5]), normalB = new Vector3d(c[k + 6], c[k + 7], c[k + 8]);
            Vector3d pointA = new Vector3d(c[k + 9], c[k + 10], c[k + 11]), pointB = new Vector3d(c[k + 12], c[k + 13], c[k + 14]);
            Vector3d world = new Vector3d(a != null ? pointA : pointB), out = new Vector3d(a != null ? normalA : normalB);
            Pose3dc pose = (a != null ? a : b).body.logicalPose();
            pose.orientation().transform(world).add(pose.position());
            pose.orientation().transform(out);
            // Velocidad con la que se acercan, justo antes del golpe.
            rel.zero();
            if (a != null) rel.add(a.speedBefore(world, tmp));
            if (b != null) rel.sub(b.speedBefore(world, tmp));
            if (a == null) rel.negate();
            double closing = rel.dot(out), total = rel.length();
            boolean heavy = a != null && b == null && a.flooding() || b != null && a == null && b.flooding();
            Vector3d slide = new Vector3d(rel).fma(-closing, out);
            boolean rub = closing < (heavy ? 0.15 : 0.6) && total < 2.5;
            if (rub && (heavy || slide.length() < RUB)) continue;
            BlockPos cellA = cell(level, a, pointA, normalA), cellB = cell(level, b, pointB, normalB);
            if (cellA == null || cellB == null) continue;
            // De un barco varado en la arena se encarga Strand.
            if (b == null && a.stranded() && Toughness.isSoil(level.getBlockState(cellB)) || a == null && b.stranded() && Toughness.isSoil(level.getBlockState(cellA))) continue;
            double weight = Math.max(Math.max(0, closing), 0.25 * total);
            list.add(new Contact(a, b, cellA, cellB, normalA.negate(), normalB.negate(), world, weight * weight, slide, closing, rub));
            if (rub) continue;
            if (a != null) known.add(a);
            if (b != null) known.add(b);
        }
        // El motor solo cuenta los primeros 100 puntos de contacto de todo el mundo: un pecio apoyado en el fondo los gasta todos y
        // los demas barcos chocarian sin que nadie se enterase. A esos se les busca el contacto a mano.
        if (count >= ENGINE_LIMIT) for (Ship ship : ShipManager.ships(level)) if (!known.contains(ship)) probe(level, ship, list);
    }

    private static final int ENGINE_LIMIT = 100, LOOKUPS = 20_000;
    /** Desde que velocidad deja marca un roce, en m/s. */
    private static final double RUB = 0.7;

    /** Busca que bloques del terreno tiene delante un barco que se ha frenado sin que el motor diga contra que. */
    private static void probe(ServerLevel level, Ship ship, List<Contact> list) {
        HullGrid g = ship.grid();
        long now = level.getGameTime();
        if (g == null || ship.lost <= 0 || ship.isLocked() || ship.stranded()) return;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d way = ship.speedBefore(pose.position(), new Vector3d());
        double speed = way.length();
        if (ship.flooding() ? speed < 0.2 || ship.landings() > 0 && speed < 0.7 : speed < 1 || ship.lost < 15) return;
        // Un frenazo claro se mira siempre; los roces, solo de vez en cuando.
        if (now < ship.nextProbe && ship.lost < 0.03 * ship.body.getMassTracker().getMass() * speed * speed) return;
        ship.nextProbe = now + (ship.flooding() ? 4 : 2);
        way.div(speed);
        Vector3d local = pose.orientation().transformInverse(new Vector3d(way)), p = new Vector3d(), v = new Vector3d(), u = new Vector3d();
        int layer = g.nx * g.nz;
        Direction face = Direction.getNearest(local.x, local.y, local.z);
        int ahead = face.getStepX() + face.getStepY() * layer + face.getStepZ() * g.nx, surface = 0;
        for (int i = 0; i < g.solid.length; i++) if (front(g, i, ahead)) surface++;
        int step = 1 + surface / LOOKUPS, seen = 0;
        Vector3d inward = new Vector3d(-face.getStepX(), -face.getStepY(), -face.getStepZ()), out = pose.orientation().transform(new Vector3d(inward)).negate();
        List<Contact> found = new ArrayList<>();
        List<Ship> near = new ArrayList<>();
        for (Ship other : ShipManager.ships(level)) if (other != ship && !other.isLocked() && !other.family().equals(ship.family()) && touching(other.body.boundingBox(), ship.body.boundingBox())) near.add(other);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < g.solid.length && found.size() < MAX_CONTACTS; i++) {
            if (!front(g, i, ahead) || seen++ % step != 0) continue;
            int x = g.ox + i % layer % g.nx, y = g.oy + i / layer, z = g.oz + i % layer / g.nx;
            pose.transformPosition(p.set(x + 0.5, y + 0.5, z + 0.5)).fma(0.95, way);
            at.set((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z));
            if (!solid(level, at)) {
                // Contra otro barco: la velocidad que cuenta es la de uno respecto al otro.
                for (Ship other : near) {
                    BlockPos hit = other.blockAt(p);
                    if (hit == null) continue;
                    double closing = Math.max(0, ship.speedBefore(p, v).sub(other.speedBefore(p, u)).dot(out)), weight = Math.max(closing, 0.25 * v.length());
                    if (closing < 0.6) break;
                    Vector3d theirs = other.body.logicalPose().orientation().transformInverse(new Vector3d(out));
                    found.add(new Contact(ship, other, new BlockPos(x, y, z), hit, new Vector3d(inward), theirs, new Vector3d(p), weight * weight, new Vector3d(v).sub(u).fma(-closing, out), closing, false));
                    break;
                }
                continue;
            }
            double closing = Math.max(0, ship.speedBefore(p, v).dot(out)), weight = Math.max(closing, 0.25 * v.length());
            found.add(new Contact(ship, null, new BlockPos(x, y, z), at.immutable(), new Vector3d(inward), new Vector3d(out), new Vector3d(p), weight * weight, new Vector3d(v).fma(-closing, out), closing, false));
        }
        list.addAll(found);
    }

    private static boolean touching(BoundingBox3dc a, BoundingBox3dc b) {
        return a.minX() < b.maxX() + 1 && b.minX() < a.maxX() + 1 && a.minY() < b.maxY() + 1 && b.minY() < a.maxY() + 1 && a.minZ() < b.maxZ() + 1 && b.minZ() < a.maxZ() + 1;
    }

    /** Bloque del casco que da al lado hacia el que se mueve. */
    private static boolean front(HullGrid g, int i, int ahead) {
        if (g.solid[i] == 0) return false;
        int next = i + ahead;
        return next < 0 || next >= g.solid.length || g.solid[next] == 0;
    }

    /** Bloque que recibe el golpe: el que queda justo detras de la superficie de contacto. */
    private static @Nullable BlockPos cell(ServerLevel level, @Nullable Ship ship, Vector3d point, Vector3d normal) {
        double x = point.x, y = point.y, z = point.z;
        if (ship != null) {
            Vector3dc c = ship.body.logicalPose().rotationPoint();
            x += c.x();
            y += c.y();
            z += c.z();
        }
        for (double depth : new double[]{0.2, 0.5, 0.02, 0.9}) {
            BlockPos at = BlockPos.containing(x - normal.x * depth, y - normal.y * depth, z - normal.z * depth);
            if (solid(level, at)) return at;
        }
        BlockPos near = BlockPos.containing(x, y, z);
        for (Direction d : Direction.values()) if (solid(level, near.relative(d))) return near.relative(d);
        return null;
    }

    private static boolean solid(ServerLevel level, BlockPos at) {
        return level.isLoaded(at) && !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    /** Se llama una vez por tick, con las fisicas ya calculadas. */
    static void process(ServerLevel level) {
        List<Contact> all = PENDING.remove(level);
        long now = level.getGameTime();
        Long2FloatOpenHashMap ground = GROUND.computeIfAbsent(level, l -> new Long2FloatOpenHashMap());
        if (now % 1200 == 0) ground.clear();
        if (all == null || all.isEmpty()) return;
        // Los barcos que se tocan entre si comparten la energia del choque.
        Map<Ship, Ship> group = new HashMap<>();
        for (Contact c : all) {
            if (c.a != null) group.putIfAbsent(c.a, c.a);
            if (c.b != null) group.putIfAbsent(c.b, c.b);
            if (c.a != null && c.b != null) group.put(root(group, c.a), root(group, c.b));
        }
        Map<Ship, List<Contact>> islands = new HashMap<>();
        for (Contact c : all) islands.computeIfAbsent(root(group, c.a != null ? c.a : c.b), s -> new ArrayList<>()).add(c);
        for (List<Contact> island : islands.values()) {
            try {
                resolve(level, island, ground);
            } catch (RuntimeException e) {
                // Un fallo aqui no debe tumbar la partida: se pierde el dano de este golpe y nada mas.
                Hundimiento.LOG.error("Fallo al calcular un choque", e);
            }
        }
    }

    private static Ship root(Map<Ship, Ship> group, Ship s) {
        while (group.get(s) != s) s = group.get(s);
        return s;
    }

    private static void resolve(ServerLevel level, List<Contact> contacts, Long2FloatOpenHashMap ground) {
        RandomSource random = level.random;
        contacts = settle(contacts);
        if (contacts.isEmpty()) return;
        scrape(level, contacts, random);
        contacts = contacts.stream().filter(c -> !c.rub).toList();
        if (contacts.isEmpty()) return;
        Set<Ship> ships = new HashSet<>();
        Map<Long, Contact> pairs = new HashMap<>();
        for (Contact c : contacts) {
            if (c.a != null) ships.add(c.a);
            if (c.b != null) ships.add(c.b);
            long key = c.cellA.asLong() * 31 + c.cellB.asLong();
            Contact old = pairs.get(key);
            if (old == null || old.weight < c.weight) pairs.put(key, c);
        }
        double energy = 0, weights = 0;
        for (Ship s : ships) energy += s.lost;
        if (energy < 15) return;
        for (Contact c : pairs.values()) weights += c.weight;
        if (weights <= 0) return;

        double resist = Config.RESISTENCIA.get(), used = 0, force = 0;
        Map<Ship, List<Failure>> failures = new HashMap<>();
        List<Contact> soil = new ArrayList<>();
        for (Contact c : pairs.values()) {
            double share = energy * c.weight / weights;
            BlockState stateA = level.getBlockState(c.cellA), stateB = level.getBlockState(c.cellB);
            double sa = strength(c.a, stateA) * resist, sb = strength(c.b, stateB) * resist;
            if (sa <= 0 || sb <= 0) continue;
            force += Math.min(sa, sb);
            // El mas debil de los dos se lleva casi todo el golpe.
            double partA = sb * sb / (sa * sa + sb * sb);
            double a = spend(c.a, c.cellA, share * partA, sa, ground), b = spend(c.b, c.cellB, share * (1 - partA), sb, ground);
            used += Math.abs(a) + Math.abs(b);
            // La marca del golpe: hacia donde ha hundido la chapa.
            if (c.a != null) c.a.trace(c.cellA, face(c.inwardA), 0, 0, 0);
            if (c.b != null) c.b.trace(c.cellB, face(c.inwardB), 0, 0, 0);
            // Un valor negativo indica que el bloque ha cedido.
            if (a < 0) fail(c, true, failures, soil);
            if (b < 0) fail(c, false, failures, soil);
            if (random.nextInt(4) == 0 && share > 20) {
                BlockState shown = c.a != null ? stateA : stateB;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, shown), c.point.x, c.point.y, c.point.z, 6, 0.3, 0.3, 0.3, 0.1);
            }
        }
        double left = Math.max(0, energy - used);
        boolean broke = !failures.isEmpty() || !soil.isEmpty();
        for (Ship s : ships) s.hit(energy, contactSlices(s, pairs.values()), Math.min(force, s.lostMomentum() / 0.05), broke, contacts.getFirst().point);
        if (!broke) {
            if (energy > 40) knock(level, contacts.getFirst(), energy, random);
            return;
        }
        sound(level, contacts.getFirst(), energy, random);

        for (Map.Entry<Ship, List<Failure>> e : failures.entrySet()) damage(level, e.getKey(), e.getValue(), left / pairs.size(), random);
        dig(level, soil, random);
        if (DEBUG) {
            Hundimiento.LOG.info("[choque] energia {} gastada {} contactos {} rotos {} suelo {} barcos {}", (long) energy, (long) used, pairs.size(),
                    failures.values().stream().mapToInt(List::size).sum(), soil.size(), ships.stream().map(Ship::describe).toList());
        }
        // Un barco pequeno puede haberse deshecho del todo.
        ships.removeIf(s -> !s.alive());
        // Lo que no se ha gastado en romper sigue siendo movimiento.
        if (left > 0.02 * energy) giveBack(ships, left);
    }

    /**
     * Un barco inundado que toca fondo, o un pecio que roza algo, no se desguaza bloque a bloque: se posa. Devuelve los contactos
     * que siguen siendo un choque normal.
     */
    private static List<Contact> settle(List<Contact> contacts) {
        Map<Ship, Contact> landed = new HashMap<>();
        List<Contact> rest = new ArrayList<>();
        for (Contact c : contacts) {
            Ship only = c.b == null ? c.a : c.a == null ? c.b : null;
            if (only != null && only.flooding()) {
                Vector3d out = only.body.logicalPose().orientation().transform(new Vector3d(only == c.a ? c.inwardA : c.inwardB)).negate();
                if (out.y < -0.4) {
                    Contact old = landed.get(only);
                    if (old == null || old.weight < c.weight) landed.put(only, c);
                    continue;
                }
            }
            if (c.a != null && c.a.sunk() || c.b != null && c.b.sunk()) continue;
            rest.add(c);
        }
        landed.forEach((ship, c) -> ship.touchdown(c.point, Math.max(0, ship.lost)));
        return landed.isEmpty() ? rest : rest.stream().filter(c -> !landed.containsKey(c.a) && !landed.containsKey(c.b)).toList();
    }

    private record Failure(BlockPos cell, Vector3d inward, Vector3d point, Vector3d slide, boolean glancing) {
    }

    private static void fail(Contact c, boolean first, Map<Ship, List<Failure>> failures, List<Contact> soil) {
        Ship ship = first ? c.a : c.b;
        if (ship == null) soil.add(c);
        else failures.computeIfAbsent(ship, s -> new ArrayList<>()).add(new Failure(first ? c.cellA : c.cellB, first ? c.inwardA : c.inwardB, c.point, c.slide, c.glancing()));
    }

    private static double strength(@Nullable Ship ship, BlockState state) {
        double e = Toughness.energy(state);
        if (ship != null || e >= Toughness.UNBREAKABLE) return e;
        // El terreno esta confinado: la roca madre de debajo lo sujeta.
        return Config.ROMPE_TERRENO.get() ? Toughness.isSoil(state) ? e : e * 2 : Toughness.UNBREAKABLE;
    }

    /** Gasta energia en un bloque. Devuelve la absorbida, en negativo si el bloque ha cedido. */
    private static double spend(@Nullable Ship ship, BlockPos cell, double energy, double strength, Long2FloatOpenHashMap ground) {
        if (strength >= Toughness.UNBREAKABLE) return 0;
        long key = cell.asLong();
        float before = ship != null ? ship.woundAt(cell) : ground.get(key);
        if (energy < ELASTIC * strength) return energy;
        double left = strength * (1 - before);
        if (energy >= left) {
            if (ship == null) ground.remove(key);
            return -Math.max(1, left);
        }
        float after = (float) (before + energy / strength);
        if (ship != null) ship.setWound(cell, after);
        else ground.put(key, after);
        return energy;
    }

    private static double[] contactSlices(Ship ship, Iterable<Contact> contacts) {
        double[] slices = ship.newSlices();
        if (slices == null) return null;
        double n = 0;
        for (Contact c : contacts) {
            BlockPos cell = c.a == ship ? c.cellA : c.b == ship ? c.cellB : null;
            if (cell == null) continue;
            int i = ship.sliceOf(cell);
            if (i >= 0 && i < slices.length) {
                slices[i]++;
                n++;
            }
        }
        if (n > 0) for (int i = 0; i < slices.length; i++) slices[i] /= n;
        return slices;
    }

    private static void damage(ServerLevel level, Ship ship, List<Failure> list, double spare, RandomSource random) {
        List<BlockPos> emptied = new ArrayList<>(), torn = new ArrayList<>();
        Vector3d velocity = new Vector3d(), kick = new Vector3d(), middle = new Vector3d();
        for (Failure f : list) middle.add(f.cell.getX() + 0.5, f.cell.getY() + 0.5, f.cell.getZ() + 0.5);
        middle.div(list.size());
        // Donde pega de lleno la chapa revienta, en un solo boquete; de ahi hacia fuera se hunde sin romperse.
        list.sort(java.util.Comparator.comparingDouble(f -> middle.distanceSquared(f.cell.getX() + 0.5, f.cell.getY() + 0.5, f.cell.getZ() + 0.5)));
        int budget = 260, flying = list.size() < 7 ? 0 : Math.min(9, list.size() / 6);
        for (Failure f : list) {
            if (budget-- <= 0) break;
            BlockState state = level.getBlockState(f.cell);
            if (state.isAir()) continue;
            Vector3d in = f.inward;
            Direction inward = Direction.getNearest(in.x, in.y, in.z);
            double strength = Toughness.energy(state);
            // De refilon no se abre un boquete: la chapa se raja a lo largo, una costura tras otra, como al Titanic.
            if (f.glancing && random.nextFloat() < 0.8f) {
                slit(ship, f, inward, random);
                continue;
            }
            // Las planchas vecinas se resienten y las costuras se abren: por ahi entrara el agua poco a poco.
            for (Direction d : Direction.values()) {
                if (d.getAxis() == inward.getAxis()) continue;
                BlockPos side = f.cell.relative(d);
                BlockState next = level.getBlockState(side);
                if (next.isAir()) continue;
                ship.trace(side, inward.get3DDataValue(), 0, 0, 0);
                ship.setWound(side, Math.min(0.95f, ship.woundAt(side) + 0.12f + 0.4f * random.nextFloat()));
            }
            // Casi todo se abolla hacia dentro; solo unos pocos trozos salen volando.
            if (flying <= 0 && Breaker.dent(ship, f.cell, inward)) {
                emptied.add(f.cell);
                continue;
            }
            if (flying-- <= 0) {
                ship.setWound(f.cell, 0.95f);
                continue;
            }
            // Sale despedido hacia fuera y hacia los lados, con parte de la velocidad del barco.
            ship.speedBefore(f.point, velocity).mul(0.5);
            ship.body.logicalPose().orientation().transform(kick.set(in).mul(-1.5 - 2.5 * random.nextDouble()));
            kick.add((random.nextDouble() - 0.5) * 3, random.nextDouble() * 2.5, (random.nextDouble() - 0.5) * 3);
            int size = 1 + random.nextInt(1 + (int) Math.min(5, 1 + spare / (0.3 * strength)));
            List<BlockPos> gone = Breaker.tear(ship, f.cell, Math.min(3, size), velocity.add(kick), random);
            emptied.addAll(gone);
            torn.addAll(gone);
        }
        dish(ship, list);
        if (torn.size() > 1) {
            Vector3d at = new Vector3d();
            for (BlockPos p : torn) at.add(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
            at.div(torn.size());
            double wide = 0.5 + Math.sqrt(torn.size() / Math.PI);
            ship.plating().hole(at.x, at.y, at.z, list.getFirst().inward, 1.2 * wide, wide, 0.9);
        }
        ship.speedBefore(list.getFirst().point, velocity).mul(0.6);
        Breaker.dropLoose(ship, emptied, velocity, random);
    }

    /** Una raja a lo largo del roce: los bloques siguen, pero abiertos, y por ellos entra el agua. */
    private static void slit(Ship ship, Failure f, Direction inward, RandomSource random) {
        Direction.Axis along = along(ship, f.slide, inward);
        ship.trace(f.cell, inward.get3DDataValue(), along.ordinal() + 1, 7, 0);
        ship.setWound(f.cell, Math.max(ship.woundAt(f.cell), 0.8f + 0.17f * random.nextFloat()));
        for (int side = -1; side <= 1; side += 2) {
            BlockPos next = f.cell.relative(along, side);
            if (ship.level().getBlockState(next).isAir()) continue;
            ship.trace(next, inward.get3DDataValue(), along.ordinal() + 1, 5, 0);
            ship.setWound(next, Math.min(0.9f, ship.woundAt(next) + 0.1f + 0.25f * random.nextFloat()));
        }
    }

    private static int face(Vector3d inward) {
        return Direction.getNearest(inward.x, inward.y, inward.z).get3DDataValue();
    }

    /** El eje del barco por el que pasa un roce, sin salirse de la chapa. */
    private static Direction.Axis along(Ship ship, Vector3d slide, Direction inward) {
        Vector3d local = ship.body.logicalPose().orientation().transformInverse(new Vector3d(slide));
        Direction.Axis best = null;
        double most = -1;
        for (Direction.Axis axis : Direction.Axis.values()) {
            double part = Math.abs(axis.choose(local.x, local.y, local.z));
            if (axis == inward.getAxis() || part <= most) continue;
            best = axis;
            most = part;
        }
        return best;
    }

    // ---------------------------------------------------------------- roces

    /** Lo que se rozan al resbalar: aranazos en la direccion del roce, pintura saltada, chispas entre metal y roca, y el chirrido. */
    private static void scrape(ServerLevel level, List<Contact> contacts, RandomSource random) {
        Contact loudest = null;
        int sparks = 14;
        for (Contact c : contacts) {
            double speed = c.slide.length();
            if (speed < RUB) continue;
            BlockState stateA = level.getBlockState(c.cellA), stateB = level.getBlockState(c.cellB);
            boolean soft = c.a == null && Toughness.isSoil(stateA) || c.b == null && Toughness.isSoil(stateB);
            // La arena y el barro solo pulen la pintura; la roca y otro casco la levantan.
            int much = (int) Math.min(soft ? 2 : 7, 1 + 0.5 * speed + 1.5 * Math.max(0, c.closing));
            for (int side = 0; side < 2; side++) {
                Ship ship = side == 0 ? c.a : c.b;
                if (ship == null) continue;
                BlockPos cell = side == 0 ? c.cellA : c.cellB;
                Vector3d in = side == 0 ? c.inwardA : c.inwardB;
                Direction inward = Direction.getNearest(in.x, in.y, in.z);
                int old = Traces.scrape(ship.traceAt(cell));
                // Cada pasada marca un poco mas.
                int now = Math.max(much, old > 0 && old < (soft ? 3 : 7) && random.nextInt(5) == 0 ? old + 1 : old);
                ship.trace(cell, inward.get3DDataValue(), along(ship, c.slide, inward).ordinal() + 1, now, 0);
                // De una roca se lleva el polvo; de otro barco, la pintura.
                BlockState other = side == 0 ? stateB : stateA;
                if (!soft && Toughness.kind(other) != Wear.GLASS) ship.smear(cell, other.getMapColor(level, side == 0 ? c.cellB : c.cellA).id);
                float wound = ship.woundAt(cell);
                if (!soft && wound < 0.2f && random.nextInt(4) == 0) ship.setWound(cell, wound + 0.02f);
            }
            if (loudest == null || speed > loudest.slide.length()) loudest = c;
            boolean hard = Toughness.kind(stateA) == Wear.METAL && Toughness.kind(stateB) != Wear.WOOD || Toughness.kind(stateB) == Wear.METAL && Toughness.kind(stateA) != Wear.WOOD;
            if (soft || !hard || speed < 1.5 || sparks <= 0 || !level.getFluidState(BlockPos.containing(c.point.x, c.point.y, c.point.z)).isEmpty()) continue;
            for (int k = 0; k < 2 + speed / 3 && sparks-- > 0; k++) {
                Vector3d fly = new Vector3d(c.slide).mul((c.a != null ? 0.045 : -0.045) * (0.5 + random.nextDouble())).add(0.1 * (random.nextDouble() - 0.5), 0.05 + 0.13 * random.nextDouble(), 0.1 * (random.nextDouble() - 0.5));
                level.sendParticles(random.nextInt(4) == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.SMALL_FLAME, c.point.x, c.point.y, c.point.z, 0, fly.x, fly.y, fly.z, 1);
            }
        }
        if (loudest == null) return;
        Ship ship = loudest.a != null ? loudest.a : loudest.b;
        if (!ship.mayGrind()) return;
        double speed = loudest.slide.length();
        BlockState mine = level.getBlockState(loudest.a != null ? loudest.cellA : loudest.cellB), other = level.getBlockState(loudest.a != null ? loudest.cellB : loudest.cellA);
        float volume = (float) Math.min(2.5, 0.25 + 0.16 * speed), pitch = (float) Math.min(0.95, 0.45 + 0.03 * speed) + 0.08f * random.nextFloat();
        Vector3d p = loudest.point;
        switch (Toughness.kind(mine)) {
            case Wear.WOOD -> level.playSound(null, p.x, p.y, p.z, Sounds.SPLINTER, SoundSource.BLOCKS, volume, pitch);
            case Wear.GLASS -> level.playSound(null, p.x, p.y, p.z, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, volume, pitch);
            default -> level.playSound(null, p.x, p.y, p.z, Toughness.isSoil(other) ? SoundEvents.GRAVEL_BREAK : Sounds.SCRAPE, SoundSource.BLOCKS, Toughness.isSoil(other) ? volume : 0.7f * volume, pitch);
        }
    }

    /** Un golpe que no rompe nada: el casco retumba, mas grave cuanto mas fuerte. */
    private static void knock(ServerLevel level, Contact c, double energy, RandomSource random) {
        Ship ship = c.a != null ? c.a : c.b;
        if (!ship.mayCrash()) return;
        BlockState state = level.getBlockState(c.a != null ? c.cellA : c.cellB);
        float volume = (float) Math.min(2.2, 0.3 + 0.2 * Math.log1p(energy / 60)), pitch = (float) Math.max(0.5, 0.95 - 0.07 * Math.log1p(energy / 60)) + 0.06f * random.nextFloat();
        if (Toughness.isPlating(state)) {
            level.playSound(null, c.point.x, c.point.y, c.point.z, Sounds.THUD, SoundSource.BLOCKS, volume, pitch);
        } else level.playSound(null, c.point.x, c.point.y, c.point.z, state.getSoundType().getHitSound(), SoundSource.BLOCKS, volume, pitch * 0.7f);
    }

    /** La chapa de alrededor del golpe se hunde con el, tanto mas cuanto mas grande ha sido. */
    private static void dish(Ship ship, List<Failure> list) {
        long now = ship.level().getGameTime();
        if (list.size() < 2 || now < ship.nextDish) return;
        ship.nextDish = now + 6;
        Vector3d at = new Vector3d(), in = new Vector3d();
        for (Failure f : list) {
            at.add(f.cell.getX() + 0.5, f.cell.getY() + 0.5, f.cell.getZ() + 0.5);
            in.add(f.inward);
        }
        at.div(list.size());
        double spread = 0;
        for (Failure f : list) spread += at.distanceSquared(f.cell.getX() + 0.5, f.cell.getY() + 0.5, f.cell.getZ() + 0.5);
        double radius = Math.min(9, 1.8 + 1.5 * Math.sqrt(spread / list.size())), force = Math.min(1.1, 0.3 + 0.12 * Math.sqrt(list.size()));
        ship.plating().push(at.x, at.y, at.z, in, radius, force);
        if (list.size() >= 4) ship.plating().accordion(at, in, radius, force);
        // Si no ha llegado a abrir un boquete, la chapa hundida se raja por el medio: por ahi entra el agua.
        if (list.size() >= 3 && list.size() < 7) ship.plating().gash(at.x, at.y, at.z, in, 1.2 + 0.6 * radius, 0.5 + 0.5 * force);
    }

    private static void dig(ServerLevel level, List<Contact> soil, RandomSource random) {
        int budget = 120;
        Vector3d away = new Vector3d(), velocity = new Vector3d();
        for (Contact c : soil) {
            if (budget-- <= 0) return;
            Ship ship = c.a != null ? c.a : c.b;
            BlockPos cell = c.a == null ? c.cellA : c.cellB;
            BlockState state = level.getBlockState(cell);
            if (state.isAir() || !state.getFluidState().isEmpty() && state.getCollisionShape(level, cell).isEmpty()) continue;
            Vector3dc center = ship.body.logicalPose().position();
            away.set(cell.getX() + 0.5 - center.x(), 0, cell.getZ() + 0.5 - center.z());
            if (away.lengthSquared() < 0.01) away.set(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5);
            away.normalize();
            ship.speedBefore(c.point, velocity);
            Seabed.cloud(level, cell, state, velocity.length());
            Seabed.yield(level, cell, state, away, velocity, random);
        }
    }

    /**
     * Devuelve parte de la velocidad perdida a todos los barcos del choque a la vez. Como a todos se les devuelve la misma
     * fraccion, la cantidad de movimiento se conserva.
     */
    private static void giveBack(Set<Ship> ships, double left) {
        double a = 0, b = 0;
        for (Ship s : ships) {
            double[] k = s.lossTerms();
            a += k[0];
            b += k[1];
        }
        if (a < 1e-9) return;
        double f = (-b + Math.sqrt(Math.max(0, b * b + 4 * a * left))) / (2 * a);
        f = Math.max(0, Math.min(0.97, f));
        for (Ship s : ships) s.giveBack(f);
    }

    private static void sound(ServerLevel level, Contact c, double energy, RandomSource random) {
        Ship ship = c.a != null ? c.a : c.b;
        if (!ship.mayCrash()) return;
        BlockState state = level.getBlockState(c.a != null ? c.cellA : c.cellB);
        float volume = (float) Math.min(3.5, 0.5 + 0.25 * Math.log1p(energy / 50));
        float pitch = (float) Math.max(0.5, 1.0 - 0.05 * Math.log1p(energy / 50)) + random.nextFloat() * 0.08f;
        if (Toughness.isPlating(state)) {
            level.playSound(null, c.point.x, c.point.y, c.point.z, Sounds.TEAR, SoundSource.BLOCKS, volume * 0.8f, pitch);
            // Un choque serio se oye en todo el barco: primero el golpe sordo y encima la chapa que canta.
            level.playSound(null, c.point.x, c.point.y, c.point.z, energy > 900 ? Sounds.CLANG : Sounds.THUD, SoundSource.BLOCKS, volume, pitch);
            if (energy > 12000) level.playSound(null, c.point.x, c.point.y, c.point.z, Sounds.BOOM, SoundSource.BLOCKS, volume, pitch);
        }
        else level.playSound(null, c.point.x, c.point.y, c.point.z, Sounds.SPLINTER, SoundSource.BLOCKS, volume, pitch);
        level.playSound(null, c.point.x, c.point.y, c.point.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, volume * 0.6f, pitch * 0.6f);
    }
}
