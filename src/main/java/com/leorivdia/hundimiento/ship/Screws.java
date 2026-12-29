package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ShipWater;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Helices y timones. Dentro del agua muerden mas que en el aire; y una helice de barco que se queda al aire, porque la popa se levanta al
 * hundirse, gira como loca y no empuja nada. Las de los aviones, que nunca han estado sumergidas, funcionan como siempre.
 */
public final class Screws {
    /** Pasos de fisica bajo el agua para considerarla helice de barco, y lo que empuja una de esas fuera del agua. */
    private static final int MARINE = 240;
    private static final double SPINNING = 0.06, FIN = 2.5;

    /** Cuanto tiempo ha estado sumergida cada helice del barco. */
    private final Long2IntOpenHashMap soaked = new Long2IntOpenHashMap();

    private double bite(BlockPos pos, double wet, double gain, boolean piece) {
        long key = pos.asLong();
        int time = soaked.get(key);
        if (wet > 0.9 && time < MARINE) {
            if (soaked.size() > 400) soaked.clear();
            soaked.put(key, time + 1);
        }
        double dry = piece || time >= MARINE ? SPINNING : 1;
        return dry + (gain - dry) * wet;
    }

    /** Lo densa que es para una helice el agua o el aire en el que gira, contando la altura como hace Sable. */
    public static double pressure(Level level, BlockPos pos, Direction facing, double radius) {
        Vector3d at = Sable.HELPER.projectOutOfSubLevel(level, JOMLConversion.atCenterOf(pos));
        double air = DimensionPhysicsData.getAirPressure(level, at), gain = Config.HELICES.get();
        if (gain <= 0) return air;
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body == null) return air;
        double wet = wet(level, body.logicalPose(), pos, facing, radius);
        Ship ship = level instanceof ServerLevel server ? ShipManager.at(server, pos) : null;
        return air * (ship == null ? 1 + (gain - 1) * wet : ship.screws.bite(pos, wet, gain, ship.isPiece()));
    }

    /** Parte de la helice que esta bajo el agua, de 0 a 1. */
    private static double wet(Level level, Pose3dc pose, BlockPos pos, Direction facing, double radius) {
        double reach = Math.min(6, 0.6 * radius);
        int under = 0;
        for (int k = -1; k <= 1; k++) {
            Vector3d p = pose.transformPosition(new Vector3d(pos.getX() + 0.5 + 0.8 * facing.getStepX(), pos.getY() + 0.5 + 0.8 * facing.getStepY(), pos.getZ() + 0.5 + 0.8 * facing.getStepZ()));
            if (ShipWater.isUnder(level, p.x, p.y + k * reach, p.z)) under++;
        }
        return under / 3.0;
    }

    /** Una pala de timon o una aleta sin curvatura desvia mucha mas fuerza en el agua que en el aire. Las alas no cambian. */
    public static double fin(ServerSubLevel body, @Nullable Pose3dc contraption, BlockPos pos, double lift) {
        if (lift > 0 || Config.HELICES.get() <= 0) return 1;
        Vector3d p = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (contraption != null) contraption.transformPosition(p);
        body.logicalPose().transformPosition(p);
        return ShipWater.isUnder(body.getLevel(), p.x, p.y, p.z) ? FIN : 1;
    }

    /** Bajo el agua no sopla viento: la helice deja detras un chorro de burbujas. Devuelve false si esta fuera del agua. Solo en el cliente. */
    public static boolean wash(Level level, BlockPos pos, Vector3dc push, double radius, double speed) {
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        Vector3d at = JOMLConversion.atCenterOf(pos), way = new Vector3d(push);
        if (body != null) {
            body.logicalPose().transformPosition(at);
            body.logicalPose().orientation().transform(way);
        }
        if (!ShipWater.isUnder(level, at.x, at.y, at.z)) return false;
        RandomSource random = level.random;
        double strong = Math.min(1, Math.abs(speed) / 1.5), flow = Math.max(-1.2, Math.min(1.2, speed));
        int count = (int) Math.min(10, 1 + strong * (2 + 2 * radius));
        for (int i = 0; i < count; i++) {
            // Las burbujas salen sobre todo de la punta de las palas.
            double angle = random.nextDouble() * 2 * Math.PI, r = radius * Math.sqrt(0.3 + 0.7 * random.nextDouble()), along = random.nextDouble() * 1.5 * Math.signum(flow);
            Vector3d side = Math.abs(way.y) > 0.9 ? new Vector3d(1, 0, 0) : new Vector3d(0, 1, 0).cross(way).normalize(), up = way.cross(side, new Vector3d());
            Vector3d p = new Vector3d(at).fma(r * Math.cos(angle), side).fma(r * Math.sin(angle), up).fma(along, way);
            level.addParticle(random.nextInt(3) == 0 ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.BUBBLE, p.x, p.y, p.z, way.x * flow, way.y * flow, way.z * flow);
        }
        return true;
    }
}
