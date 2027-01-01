package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Blast;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Explosiones bajo el agua. En Minecraft el agua anula el dano a los bloques; en la realidad es al reves: el agua transmite la
 * onda, abre un boquete y agrieta la chapa de alrededor. La burbuja de gas empuja ademas el casco hacia arriba: con una carga muy
 * grande bajo la quilla lo parte, pero un barco sano aguanta entero la gran mayoria de los torpedos y las minas.
 */
public final class Blasts {
    private Blasts() {
    }

    private static boolean inside;

    /** Algo revienta dentro del casco, como una caldera: rompe lo de alrededor. Solo si es muy fuerte, como un panol de polvora, dobla el barco entero. */
    static void inside(ServerLevel level, Ship ship, Vector3d at, double power, boolean whip) {
        inside = true;
        try {
            level.explode(null, at.x, at.y, at.z, (float) power, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
        } finally {
            inside = false;
        }
        if (ship.sim() != null && !ship.isLocked()) strike(level, ship, new Vec3(at.x, at.y, at.z), power, whip);
    }

    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (inside) return;
        if (!(event.getLevel() instanceof ServerLevel level) || !Config.CHOQUES.get()) return;
        Vec3 at = event.getExplosion().center();
        double power = event.getExplosion().radius();
        if (power < 1) return;
        BlockPos center = BlockPos.containing(at);
        boolean sea = level.getFluidState(center).is(FluidTags.WATER) || level.getFluidState(center.above()).is(FluidTags.WATER);
        if (!sea) {
            // Al aire los bloques los rompe el juego; aqui van el tiznado, la metralla y los cristales.
            for (Ship ship : List.copyOf(ShipManager.ships(level))) {
                if (ship.isLocked() || ship.sim() == null || away(ship, at) > 25 * power * power) continue;
                Vector3d local = ship.body.logicalPose().transformPositionInverse(new Vector3d(at.x, at.y, at.z));
                scorch(level, ship, local, power, 1, true);
                scatter(level, ship, local, power);
                watch(level, ship, local, power);
                ship.fittings().shatter(level, ship, local, 6 * power);
            }
            return;
        }
        for (Ship ship : List.copyOf(ShipManager.ships(level))) {
            if (ship.isLocked() || ship.sim() == null) continue;
            if (away(ship, at) < 9 * power * power) strike(level, ship, at, power, true);
        }
        // Columna de agua que levanta la burbuja al llegar a la superficie.
        BlockPos.MutableBlockPos top = center.mutable();
        for (int k = 0; k < 40 && level.getFluidState(top).is(FluidTags.WATER); k++) top.move(0, 1, 0);
        double sky = top.getY() - 1 + level.getFluidState(top.below()).getHeight(level, top.below());
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(level, null, at.x, sky, at.z, 256, new com.leorivdia.hundimiento.net.SeaPayload(true, at.x, at.y, at.z, sky, (float) power, 1, 0));
        // El gas se pasa de grande, se encoge y vuelve a crecer varias veces, cada vez con menos fuerza (Willis): cada latido es otro golpe por debajo.
        double depth = Math.max(0, sky - at.y), beat = 1.1 * Math.max(0.5, power / 4) * Math.pow(20 / (depth + 10), 5 / 6.0);
        // Si esta tan cerca de la superficie que el gas se escapa, no late.
        if (depth > 1.2 * power) for (int n = 1; n <= 3; n++) {
            double pulses = beat * (n == 1 ? 1 : n == 2 ? 1.75 : 2.35);
            PULSES.add(new Pulse(level, at.add(0, Math.min(depth, 0.35 * n * power), 0), power * (n == 1 ? 0.45 : n == 2 ? 0.25 : 0.14), level.getGameTime() + Math.round(20 * pulses)));
        }
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.x, at.y, at.z, (int) (30 * power), power * 0.5, power * 0.5, power * 0.5, 0.3);
    }

    /** Chapa que hay alrededor de una explosion en el aire: en cuanto el juego quite los bloques que se ha llevado, se doblan los bordes del agujero. */
    private static final class Hole {
        final ServerLevel level;
        final Ship ship;
        final Vector3d from;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet walls = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        double power;
        long when;
        int blasts = 1;

        Hole(ServerLevel level, Ship ship, Vector3d from, double power) {
            this.level = level;
            this.ship = ship;
            this.from = from;
            this.power = power;
        }
    }

    private static final List<Hole> HOLES = new ArrayList<>();

    private static void watch(ServerLevel level, Ship ship, Vector3d from, double power) {
        int reach = (int) Math.ceil(1.8 * power) + 1;
        Hole hole = null;
        // Varias cargas a la vez hacen un solo agujero.
        for (Hole h : HOLES) if (h.ship == ship && h.from.distance(from) < 2 * power) hole = h;
        if (hole == null) HOLES.add(hole = new Hole(level, ship, new Vector3d(from), power));
        else {
            hole.from.mul(hole.blasts).add(from).div(++hole.blasts);
            hole.power = Math.max(hole.power, power);
        }
        hole.when = level.getGameTime() + 2;
        BlockPos middle = BlockPos.containing(from.x, from.y, from.z);
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach), middle.offset(reach, reach, reach)))
            if (ship.isWall(p) || level.getBlockState(p).getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate) hole.walls.add(p.asLong());
    }

    private static void open(ServerLevel level) {
        for (int k = HOLES.size() - 1; k >= 0; k--) {
            Hole h = HOLES.get(k);
            if (h.level != level || level.getGameTime() < h.when) continue;
            HOLES.remove(k);
            if (h.ship.body.isRemoved() || h.ship.sim() == null) continue;
            List<BlockPos> emptied = new ArrayList<>();
            h.walls.forEach((long p) -> {
                if (level.getBlockState(BlockPos.of(p)).isAir()) emptied.add(BlockPos.of(p));
            });
            mark(h.ship, h.from, emptied, h.power);
        }
    }

    /** Un latido de la burbuja que todavia no ha llegado. */
    private record Pulse(ServerLevel level, Vec3 at, double power, long when) {
    }

    private static final List<Pulse> PULSES = new ArrayList<>();

    /** Los latidos no rompen nada: levantan el casco de un empujon y lo hacen temblar entero. */
    public static void onLevelTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (PULSES.isEmpty() && HOLES.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        open(level);
        for (int k = PULSES.size() - 1; k >= 0; k--) {
            Pulse p = PULSES.get(k);
            if (p.level != level || level.getGameTime() < p.when) continue;
            PULSES.remove(k);
            level.playSound(null, p.at.x, p.at.y, p.at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, (float) Math.min(4, 1 + p.power), 0.45f);
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, p.at.x, p.at.y, p.at.z, (int) (20 * p.power), p.power * 0.6, p.power * 0.6, p.power * 0.6, 0.2);
            for (Ship ship : List.copyOf(ShipManager.ships(level))) if (!ship.isLocked() && ship.sim() != null && away(ship, p.at) < 60 * p.power * p.power) ship.heave(p.at, p.power);
        }
    }

    static void forget() {
        PULSES.clear();
        HOLES.clear();
    }

    /** Distancia al cuadrado de un punto a la caja del barco. */
    private static double away(Ship ship, Vec3 at) {
        BoundingBox3dc box = ship.body.boundingBox();
        double dx = Math.max(0, Math.max(box.minX() - at.x, at.x - box.maxX())), dy = Math.max(0, Math.max(box.minY() - at.y, at.y - box.maxY())),
                dz = Math.max(0, Math.max(box.minZ() - at.z, at.z - box.maxZ()));
        return dx * dx + dy * dy + dz * dz;
    }

    /** El cerco negro que deja alrededor. Bajo el agua la bola de fuego apenas toca la chapa: tizna mucho menos. */
    private static void scorch(ServerLevel level, Ship ship, Vector3d from, double power, double strength, boolean tear) {
        double crater = Blast.crater(power, 100), far = 2.8 * crater + 1.5;
        int reach = (int) Math.ceil(far);
        BlockPos middle = BlockPos.containing(from.x, from.y, from.z);
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach), middle.offset(reach, reach, reach))) {
            if (!ship.isWall(p)) continue;
            double dx = p.getX() + 0.5 - from.x, dy = p.getY() + 0.5 - from.y, dz = p.getZ() + 0.5 - from.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > far) continue;
            int soot = (int) Math.round(strength * (9.5 * (1 - Math.max(0, d - crater) / (far - crater)) + 2 * level.random.nextDouble() - 1));
            // Los bordes quedan desgarrados y con las costuras abiertas.
            double torn = tear ? 0.95 * (1.75 - d / (1.45 * power * Math.pow(57 / Math.max(57, Toughness.energy(level.getBlockState(p))), 0.25))) * (0.7 + 0.5 * level.random.nextDouble()) : 0;
            if (tear && torn > 0.12) {
                ship.trace(p.immutable(), Direction.getNearest(dx, dy, dz).get3DDataValue(), 0, 0, 0);
                ship.setWound(p.immutable(), (float) Math.min(0.93, Math.max(ship.woundAt(p), torn)));
            }
            if (soot > 0) ship.trace(p.immutable(), Direction.getNearest(dx, dy, dz).get3DDataValue(), 0, 0, Math.min(7, soot));
        }
    }

    /** Metralla: trozos que salen en todas direcciones y se clavan en lo primero que encuentran. */
    private static void scatter(ServerLevel level, Ship ship, Vector3d from, double power) {
        RandomSource random = level.random;
        int pieces = (int) Math.min(70, 6 + 8 * power);
        double far = 9 + 3 * power;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < pieces; k++) {
            double y = 2 * random.nextDouble() - 1, turn = 2 * Math.PI * random.nextDouble(), flat = Math.sqrt(1 - y * y), x = flat * Math.cos(turn), z = flat * Math.sin(turn);
            for (double d = 1; d < far; d += 0.4) {
                at.set((int) Math.floor(from.x + x * d), (int) Math.floor(from.y + y * d), (int) Math.floor(from.z + z * d));
                BlockState state = level.getBlockState(at);
                if (state.isAir() || state.canBeReplaced()) continue;
                BlockPos hit = at.immutable();
                if (state.getSoundType() == SoundType.GLASS) {
                    level.destroyBlock(hit, false);
                    continue;
                }
                float dose = (float) ((0.55 - 0.4 * d / far) * Math.min(1.6, Math.sqrt(300 / Math.max(20, Toughness.energy(state)))) * (0.6 + 0.8 * random.nextDouble()));
                ship.trace(hit, Direction.getNearest(x, y, z).get3DDataValue(), 0, 0, d < 5 ? 2 : 0);
                // Clavarse no es arrancar: por muchas que le den, el bloque sigue ahi. Las maquinas llevan su carcasa.
                float most = state.hasBlockEntity() ? 0.3f : 0.52f;
                if (ship.woundAt(hit) < most) ship.setWound(hit, Math.min(most, ship.woundAt(hit) + dose));
                break;
            }
        }
    }

    private static void strike(ServerLevel level, Ship ship, Vec3 at, double power, boolean bubble) {
        RandomSource random = level.random;
        Vector3d local = ship.body.logicalPose().transformPositionInverse(new Vector3d(at.x, at.y, at.z));
        int reach = (int) Math.ceil(Blast.reach(power, 57));
        double resist = Config.RESISTENCIA.get();
        List<BlockPos> emptied = new ArrayList<>();
        BlockPos middle = BlockPos.containing(local.x, local.y, local.z);
        double[] slices = ship.newSlices();
        int hit = 0;
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach), middle.offset(reach, reach, reach))) {
            // La chapa conformada no es estanca por si sola, pero la explosion se la lleva igual.
            if (!ship.isWall(p) && !(level.getBlockState(p).getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate)) continue;
            double dx = p.getX() + 0.5 - local.x, dy = p.getY() + 0.5 - local.y, dz = p.getZ() + 0.5 - local.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            BlockPos cell = p.immutable();
            BlockState state = level.getBlockState(cell);
            double crater = Blast.crater(power, Toughness.energy(state) * resist);
            if (d > 2 * crater) continue;
            hit++;
            int slice = ship.sliceOf(cell);
            if (slices != null && slice >= 0 && slice < slices.length) slices[slice]++;
            double dose = Blast.dose(d, crater) * (0.7 + 0.6 * random.nextDouble());
            float wound = ship.woundAt(cell);
            if (wound + dose < 1) {
                if (dose > 0.1) {
                    ship.trace(cell, Direction.getNearest(dx, dy, dz).get3DDataValue(), 0, 0, 0);
                    ship.setWound(cell, (float) (wound + dose));
                }
                continue;
            }
            // Lo de alrededor del hueco sale disparado hacia dentro del barco.
            Vector3d out = ship.body.logicalPose().orientation().transform(new Vector3d(dx, dy, dz).div(Math.max(0.5, d))).mul(3 + 1.5 * power * random.nextDouble());
            emptied.addAll(Breaker.tear(ship, cell, 1 + random.nextInt(3), out, random));
        }
        ship.magazine().shock(level, ship, local, power);
        ship.helm.steam.shaken(level, local, power);
        if (hit == 0) return;
        ship.hurt();
        mark(ship, local, emptied, power);
        scorch(level, ship, local, power, bubble ? 0.5 : 1, false);
        // El agua frena la metralla y se come la onda en los cristales secos; dentro del casco no hay nada que la pare.
        if (!bubble) scatter(level, ship, local, power);
        ship.fittings().shatter(level, ship, local, (bubble ? 3 : 6) * power);
        Breaker.dropLoose(ship, emptied, new Vector3d(0, 3, 0), random);
        if (slices == null || !bubble) return;
        for (int i = 0; i < slices.length; i++) slices[i] /= hit;
        // La burbuja empuja el casco hacia arriba y lo deja sin apoyo al deshacerse: el latigazo que rompe la quilla si la carga es muy grande.
        double whip = Blast.whip(power) * (inside(ship, middle) ? Blast.confined(power) : Math.min(1, power / Math.max(1, Math.abs(local.y - closest(ship, middle)))));
        ship.jolt(slices, whip);
    }

    /** El boquete queda con los bordes doblados hacia donde iba la explosion, y la chapa de alrededor hundida. */
    private static void mark(Ship ship, Vector3d from, List<BlockPos> emptied, double power) {
        if (emptied.isEmpty()) return;
        Vector3d at = new Vector3d();
        for (BlockPos p : emptied) at.add(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        at.div(emptied.size());
        double spread = 0;
        for (BlockPos p : emptied) spread += at.distanceSquared(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        double radius = Math.min(8, 1 + 1.2 * Math.sqrt(spread / emptied.size()));
        Vector3d way = new Vector3d(at).sub(from);
        if (way.length() < 0.3) return;
        Direction d = Direction.getNearest(way.x, way.y, way.z);
        way.set(d.getStepX(), d.getStepY(), d.getStepZ());
        ship.plating().edges(emptied, way, 0.7 + 0.14 * power);
        ship.plating().push(at.x, at.y, at.z, way, Math.min(10, 2.2 * radius), 0.3 + 0.1 * power);
    }

    private static boolean inside(Ship ship, BlockPos at) {
        return ship.roomAt(at) != 0;
    }

    private static double closest(Ship ship, BlockPos from) {
        for (int k = 0; k < 24; k++) if (ship.isWall(from.above(k))) return from.getY() + k;
        return from.getY() + 24;
    }
}
