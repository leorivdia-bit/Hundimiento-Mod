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
 * La presion del mar. Una sala seca a mucha profundidad acaba cediendo por su pared mas floja: primero cruje y se agrieta,
 * despues implosiona. Asi se destrozo la popa del Titanic, que bajo con aire dentro.
 */
final class Pressure {
    private static final int TRIES = 28;
    private final Vector3d tmp = new Vector3d();

    void tick(ServerLevel level, Ship ship) {
        if (!Config.IMPLOSIONES.get()) return;
        FloodSim sim = ship.sim();
        HullLayout l = sim.layout;
        Pose3dc pose = ship.body.logicalPose();
        RandomSource random = level.random;
        for (int k = 0; k < TRIES && l.brickCount > 0; k++) {
            // Una celda al azar de una sala, y desde ella una direccion hasta dar con la pared.
            int b = random.nextInt(l.brickCount);
            if (l.bn[b] < 1) continue;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(l.ox + (int) l.bx[b], l.oy + (int) l.by[b], l.oz + (int) l.bz[b]);
            int room = ship.roomAt(at);
            if (room == 0) continue;
            Direction d = Direction.getRandom(random);
            int steps = 0;
            while (steps++ < 48 && ship.roomAt(at) == room) at.move(d);
            if (steps >= 48 || !ship.covers(at)) continue;
            BlockPos wall = at.immutable();
            double hold = 0;
            int thick = 0;
            while (thick < 4 && ship.isWall(at)) {
                hold += Toughness.pressure(level.getBlockState(at)) * (1 - 0.6 * ship.woundAt(at));
                thick++;
                at.move(d);
            }
            if (thick == 0 || thick == 4) continue;
            pose.transformPosition(tmp.set(wall.getX() + 0.5, wall.getY() + 0.5, wall.getZ() + 0.5));
            double x = tmp.x, y = tmp.y, z = tmp.z;
            double outside = ship.headAt(at, x, y, z), inside = sim.headAt(room, y), push = outside - inside;
            hold *= Config.RESISTENCIA.get();
            if (push < 0.7 * hold || hold <= 0) continue;
            BlockState state = level.getBlockState(wall);
            if (push < hold) {
                ship.setWound(wall, Math.min(0.9f, ship.woundAt(wall) + 0.12f));
                if (random.nextInt(3) == 0) level.playSound(null, x, y, z, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.8f, 0.5f);
                continue;
            }
            implode(level, ship, wall, d.getOpposite(), state, x, y, z, random);
            return;
        }
    }

    private static void implode(ServerLevel level, Ship ship, BlockPos wall, Direction inward, BlockState state, double x, double y, double z, RandomSource random) {
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, y, z, 40, 1, 1, 1, 0.3);
        level.sendParticles(ParticleTypes.POOF, x, y, z, 12, 0.6, 0.6, 0.6, 0.05);
        level.playSound(null, x, y, z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.4f, 0.55f);
        for (Direction side : Direction.values()) {
            if (side.getAxis() == inward.getAxis()) continue;
            BlockPos next = wall.relative(side);
            if (ship.isWall(next)) ship.setWound(next, Math.min(0.95f, ship.woundAt(next) + 0.4f));
        }
        if (state.getSoundType() == SoundType.GLASS) {
            level.destroyBlock(wall, true);
            return;
        }
        Vector3d in = ship.body.logicalPose().orientation().transform(new Vector3d(inward.getStepX(), inward.getStepY(), inward.getStepZ())).mul(6);
        Breaker.dropLoose(ship, Breaker.tear(ship, wall, 1 + random.nextInt(3), in, random), in, random);
    }
}
