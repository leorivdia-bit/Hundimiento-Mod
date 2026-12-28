package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

/**
 * La presion del mar. Un barco inundado baja entero: el agua empuja igual por dentro que por fuera. Solo cede una sala que se ha
 * quedado cerrada con aire, y cede por un sitio: primero gotea, despues se hunde un trozo de pared hacia dentro y se llena de golpe.
 * Por eso la proa del Titanic llego casi intacta y la popa, que bajo con aire, no.
 */
final class Pressure {
    private static final int TRIES = 20, SEAMS = 24;
    private final Vector3d tmp = new Vector3d();
    private int seams, implosions;
    private long quietUntil;

    void tick(ServerLevel level, Ship ship) {
        if (!Config.IMPLOSIONES.get() || level.getGameTime() < quietUntil) return;
        FloodSim sim = ship.sim();
        HullLayout l = sim.layout;
        if (implosions > 2 + Math.max(l.nx, l.nz) / 50) return;
        Pose3dc pose = ship.body.logicalPose();
        RandomSource random = level.random;
        for (int k = 0; k < TRIES && l.brickCount > 0; k++) {
            // Una celda al azar de una sala con aire, y desde ella una direccion hasta dar con la pared.
            int b = random.nextInt(l.brickCount);
            if (l.bn[b] < 1) continue;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(l.ox + (int) l.bx[b], l.oy + (int) l.by[b], l.oz + (int) l.bz[b]);
            int room = ship.roomAt(at);
            if (room == 0 || l.roomCells[room] < 12 || sim.fill(room) > 0.6) continue;
            Direction d = Direction.getRandom(random);
            int steps = 0;
            while (steps++ < 48 && ship.roomAt(at) == room) at.move(d);
            if (steps >= 48 || !ship.covers(at)) continue;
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
            if (thick == 0 || thick == 4 || state.getSoundType() == SoundType.GLASS) continue;
            pose.transformPosition(tmp.set(wall.getX() + 0.5, wall.getY() + 0.5, wall.getZ() + 0.5));
            double x = tmp.x, y = tmp.y, z = tmp.z, push = ship.headAt(at, x, y, z) - sim.headAt(room, y);
            hold *= 1.5 * Config.RESISTENCIA.get();
            if (push < 0.6 * hold || hold <= 0) continue;
            if (push < hold) {
                if (seams < SEAMS && random.nextInt(3) == 0) {
                    seams++;
                    ship.setWound(wall, Math.max(0.35f, Math.min(0.8f, ship.woundAt(wall) + 0.2f)));
                    level.playSound(null, x, y, z, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.8f, 0.5f);
                }
                continue;
            }
            implode(level, ship, wall, d.getOpposite(), state, x, y, z, random);
            return;
        }
    }

    private void implode(ServerLevel level, Ship ship, BlockPos wall, Direction inward, BlockState state, double x, double y, double z, RandomSource random) {
        implosions++;
        quietUntil = level.getGameTime() + 120;
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, y, z, 60, 1, 1, 1, 0.4);
        level.sendParticles(ParticleTypes.POOF, x, y, z, 10, 0.6, 0.6, 0.6, 0.05);
        level.playSound(null, x, y, z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.6f, 0.5f);
        // La plancha entera se mete hacia dentro; las de al lado se agrietan.
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            BlockPos cell = inward.getAxis() == Direction.Axis.X ? wall.offset(0, a, b) : inward.getAxis() == Direction.Axis.Y ? wall.offset(a, 0, b) : wall.offset(a, b, 0);
            if (!ship.isWall(cell)) continue;
            if (a == 0 && b == 0 || a * b == 0 && random.nextBoolean()) Breaker.dent(ship, cell, inward);
            else ship.setWound(cell, Math.max(0.45f, ship.woundAt(cell)));
        }
    }
}
