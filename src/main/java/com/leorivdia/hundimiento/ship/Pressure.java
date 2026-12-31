package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * La presion del mar. Un barco inundado baja entero: el agua empuja igual por dentro que por fuera. Lo que no aguanta es el aire:
 * una sala cerrada y seca cruje, gotea y acaba hundiendose hacia dentro de golpe, y una bolsa de aire atrapada contra el techo, cada vez mas
 * comprimida, revienta la cubierta y sale. Por eso la proa del Titanic llego casi intacta y la popa, que bajo con aire, no.
 */
final class Pressure {
    private static final int ROOMS = 16, RAYS = 5, SEAMS = 30;
    private final Vector3d tmp = new Vector3d();
    private int seams, bursts, cursor;
    private long quietUntil;

    int bursts() {
        return bursts;
    }

    /** Pared que da una sala: donde esta, cuanta presion aguanta y que presion soporta, en metros de agua. */
    private record Wall(BlockPos at, Direction out, BlockState state, double hold, double push, double x, double y, double z) {
    }

    void tick(ServerLevel level, Ship ship) {
        FloodSim sim = ship.sim();
        HullLayout l = sim.layout;
        if (!Config.IMPLOSIONES.get() || level.getGameTime() < quietUntil || l.roomCount == 0 || bursts > (ship.torn() == null ? 4 : 10) + Math.max(l.nx, l.nz) / (ship.torn() == null ? 25 : 8)
                // Un barco a flote esta hecho para aguantar su propio calado, por hondo que sea.
                || ship.exposed() > 0.03) return;
        RandomSource random = level.random;
        for (int k = 0; k < Math.min(ROOMS, l.roomCount); k++) {
            cursor = cursor % l.roomCount + 1;
            int room = cursor;
            if (l.roomCells[room] < 10 || sim.vented[room] || sim.airIn(room) < 1.5) continue;
            // Cuanto mas grande es la sala, mas se comban sus paredes.
            double span = Math.max(0.6, Math.min(1.2, Math.sqrt(4.5 / Math.cbrt(l.roomCells[room]))));
            boolean dry = sim.fill(room) < 0.3;
            for (int ray = 0; ray < RAYS; ray++) {
                Wall wall = probe(level, ship, room, dry ? Direction.getRandom(random) : upwards(ship), span, random);
                if (wall == null) continue;
                double load = dry ? wall.push : sim.gauge[room] * (0.8 + 0.4 * ((room * 0.618) % 1));
                if (load < 0.6 * wall.hold) continue;
                if (load < wall.hold) {
                    strain(level, ship, wall, random);
                    continue;
                }
                if (dry) implode(level, ship, room, wall, random);
                else blowOut(level, ship, room, wall, random);
                return;
            }
        }
    }

    /** Desde una celda al azar de la sala, en una direccion, hasta dar con la pared. */
    private @Nullable Wall probe(ServerLevel level, Ship ship, int room, Direction d, double span, RandomSource random) {
        FloodSim sim = ship.sim();
        HullLayout l = sim.layout;
        int bricks = l.brickStart[room + 1] - l.brickStart[room];
        if (bricks <= 0) return null;
        int b = l.brickStart[room] + random.nextInt(bricks);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(l.ox + (int) l.bx[b], l.oy + (int) l.by[b], l.oz + (int) l.bz[b]);
        if (ship.roomAt(at) != room) return null;
        int steps = 0;
        while (steps++ < 48 && ship.roomAt(at) == room) at.move(d);
        if (steps >= 48 || !ship.covers(at)) return null;
        BlockPos wall = at.immutable();
        double hold = 0;
        int thick = 0;
        while (thick < 4 && ship.isWall(at)) {
            hold += Toughness.pressure(level.getBlockState(at)) * (1 - 0.35 * ship.woundAt(at));
            thick++;
            at.move(d);
        }
        // Los cristales los lleva Fittings.
        BlockState state = level.getBlockState(wall);
        if (thick == 0 || thick == 4 || state.getSoundType() == SoundType.GLASS) return null;
        Pose3dc pose = ship.body.logicalPose();
        pose.transformPosition(tmp.set(wall.getX() + 0.5, wall.getY() + 0.5, wall.getZ() + 0.5));
        double push = ship.headAt(at, tmp.x, tmp.y, tmp.z) - sim.headAt(room, tmp.y);
        return new Wall(wall, d, state, hold * 0.95 * span * Config.RESISTENCIA.get(), push, tmp.x, tmp.y, tmp.z);
    }

    /** La direccion del barco que ahora mira hacia arriba. */
    private static Direction upwards(Ship ship) {
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        return Direction.getNearest(up.x, up.y, up.z);
    }

    /** Avisa antes de ceder: cruje, gotea y se agrieta. */
    private void strain(ServerLevel level, Ship ship, Wall w, RandomSource random) {
        if (seams >= SEAMS || random.nextInt(3) != 0) return;
        seams++;
        rivets(level, ship, w, random);
        ship.setWound(w.at, Math.max(0.35f, Math.min(0.8f, ship.woundAt(w.at) + 0.2f)));
        boolean metal = Toughness.isPlating(w.state);
        level.playSound(null, w.x, w.y, w.z, metal ? Sounds.GROAN : Sounds.WOOD_GROAN, SoundSource.BLOCKS, 1.2f, 0.9f + 0.3f * random.nextFloat());
        level.playSound(null, w.x, w.y, w.z, w.state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.9f, 0.5f);
    }

    /** Antes de ceder saltan los remaches: salen como balas hacia dentro y repican por la sala. */
    private static void rivets(ServerLevel level, Ship ship, Wall w, RandomSource random) {
        if (!Toughness.isPlating(w.state)) return;
        Vector3d in = ship.body.logicalPose().orientation().transform(new Vector3d(-w.out.getStepX(), -w.out.getStepY(), -w.out.getStepZ()));
        for (int k = 2 + random.nextInt(4); k > 0; k--) {
            level.sendParticles(ParticleTypes.CRIT, w.x + in.x * 0.6 + random.nextDouble() - 0.5, w.y + in.y * 0.6 + random.nextDouble() - 0.5, w.z + in.z * 0.6 + random.nextDouble() - 0.5, 0, in.x, in.y + 0.1, in.z, 0.8);
            level.playSound(null, w.x + in.x, w.y + in.y, w.z + in.z, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.9f, 1.5f + 0.5f * random.nextFloat());
        }
    }

    /** Una sala seca cede: la pared se mete hacia dentro y el mar entra de golpe con toda la presion que tenia detras. */
    private void implode(ServerLevel level, Ship ship, int room, Wall w, RandomSource random) {
        Direction inward = w.out.getOpposite();
        int reach = ship.sim().layout.roomCells[room] > 150 ? 2 : 1;
        for (BlockPos cell : patch(w.at, inward.getAxis(), reach)) {
            if (!ship.isWall(cell)) continue;
            double d = Math.sqrt(cell.distSqr(w.at));
            if (d < 1.1 || d < reach + 0.3 && random.nextInt(3) > 0) Breaker.dent(ship, cell, inward);
            else ship.setWound(cell, Math.max(0.5f, ship.woundAt(cell)));
        }
        Vector3d into = ship.body.logicalPose().orientation().transform(new Vector3d(inward.getStepX(), inward.getStepY(), inward.getStepZ()));
        ship.plating().push(w.at, inward, 2.2 + 1.2 * reach, 0.7 + 0.3 * reach);
        ship.plating().hole(w.at, inward, reach + 0.6, reach + 0.4, 0.8);
        List<BlockPos> emptied = new ArrayList<>(Breaker.tear(ship, w.at, 1 + random.nextInt(2), new Vector3d(into).mul(7), random));
        Breaker.dropLoose(ship, emptied, new Vector3d(into).mul(4), random);
        // Quien este dentro recibe el golpe de agua.
        shock(level, ship, room, into, Math.min(18, 2 + 0.35 * w.push));
        boom(level, ship, w, 1 + reach * 0.5f);
    }

    /** Una bolsa de aire muy comprimida revienta el techo y sale hacia la superficie. */
    private void blowOut(ServerLevel level, Ship ship, int room, Wall w, RandomSource random) {
        FloodSim sim = ship.sim();
        double air = sim.airIn(room);
        Vector3d out = ship.body.logicalPose().orientation().transform(new Vector3d(w.out.getStepX(), w.out.getStepY(), w.out.getStepZ()));
        List<BlockPos> emptied = new ArrayList<>();
        for (BlockPos cell : patch(w.at, w.out.getAxis(), 1)) {
            if (!ship.isWall(cell)) continue;
            double d = Math.sqrt(cell.distSqr(w.at));
            if (d < 0.5 || d < 1.1 && random.nextInt(5) < 2) emptied.addAll(Breaker.tear(ship, cell, 1, new Vector3d(out).mul(5 + 4 * random.nextDouble()).add(random.nextDouble() - 0.5, 1, random.nextDouble() - 0.5), random));
            else ship.setWound(cell, Math.max(0.55f, ship.woundAt(cell)));
        }
        Breaker.dropLoose(ship, emptied, new Vector3d(out).mul(3), random);
        ship.plating().hole(w.at, w.out, 1.6, 1.4, 1.1);
        ship.spend(room);
        shock(level, ship, room, out, Math.min(14, 4 + 0.2 * sim.gauge[room]));
        boom(level, ship, w, (float) Math.min(2, 0.7 + air * 0.05));
    }

    private static List<BlockPos> patch(BlockPos center, Direction.Axis axis, int reach) {
        List<BlockPos> out = new ArrayList<>();
        for (int a = -reach; a <= reach; a++) for (int b = -reach; b <= reach; b++) {
            out.add(axis == Direction.Axis.X ? center.offset(0, a, b) : axis == Direction.Axis.Y ? center.offset(a, 0, b) : center.offset(a, b, 0));
        }
        return out;
    }

    /** El golpe de presion dentro de la sala. */
    private void shock(ServerLevel level, Ship ship, int room, Vector3d way, double damage) {
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            Vec3 p = player.position().add(0, 0.9, 0);
            if (!ship.body.boundingBox().contains(p.x, p.y, p.z)) continue;
            Vector3d local = ship.body.logicalPose().transformPositionInverse(new Vector3d(p.x, p.y, p.z));
            if (ship.roomAt(BlockPos.containing(local.x, local.y, local.z)) != room) continue;
            player.hurt(level.damageSources().generic(), (float) damage);
            player.push(way.x * 0.8, way.y * 0.8 + 0.1, way.z * 0.8);
            player.hurtMarked = true;
        }
    }

    private void boom(ServerLevel level, Ship ship, Wall w, float size) {
        bursts++;
        // Una sala que revienta sacude a las de al lado, que tampoco aguantan: en medio barco con aire dentro van cayendo en cadena.
        if (ship.body.isRemoved()) return;
        boolean chain = ship.torn() != null && ship.trapped() > 0.015;
        quietUntil = level.getGameTime() + (chain ? 4 + level.random.nextInt(14) : 50 + level.random.nextInt(60));
        // Con la sala se van las planchas del costado que la cerraban.
        for (int k = chain ? 1 + level.random.nextInt(3) : level.random.nextInt(2); k > 0; k--) {
            BlockPos p = w.at.offset(level.random.nextInt(7) - 3, level.random.nextInt(5) - 2, level.random.nextInt(7) - 3);
            if (!ship.isWall(p)) continue;
            Vector3d out = ship.body.logicalPose().orientation().transform(new Vector3d(w.out.getStepX(), w.out.getStepY(), w.out.getStepZ()));
            ship.ruin().rip(p, w.out.getAxis(), 3 + level.random.nextInt(4), 2 + level.random.nextInt(3), out.mul(3 + 2 * level.random.nextDouble()).add(0, 1.5, 0));
        }
        ship.hurt();
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, w.x, w.y, w.z, (int) (50 * size), 0.6 * size, 0.6 * size, 0.6 * size, 0.12);
        level.playSound(null, w.x, w.y, w.z, Sounds.BOOM, SoundSource.BLOCKS, 2 + size, 0.85f + 0.3f * level.random.nextFloat());
        level.playSound(null, w.x, w.y, w.z, Toughness.isPlating(w.state) ? Sounds.TEAR : Sounds.SPLINTER, SoundSource.BLOCKS, 1.8f, 0.8f);
        ship.gush(w.x, w.y, w.z, size);
    }
}
