package com.leorivdia.hundimiento;

import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.tags.FluidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * El agua embarcada como si fuera agua del mundo, para cliente y servidor. No son bloques: la superficie se mantiene
 * horizontal aunque el barco escore, pero se nada, se flota y se ahoga uno en ella igual, tambien con el barco fuera del mar.
 */
public final class ShipWater {
    /** El punto no esta dentro de ninguna sala. */
    public static final double OUTSIDE = Double.NaN;
    /** El punto esta en una sala sin agua. */
    public static final double DRY = Double.NEGATIVE_INFINITY;

    public interface Source {
        /** Altura del agua en la sala que contiene el punto, DRY o OUTSIDE. */
        double surfaceAt(Level level, double x, double y, double z);

        /** Empuje de la corriente cerca de los huecos, en bloques por tick. */
        Vec3 currentAt(Level level, double x, double y, double z);

        /** Presion en metros de agua a una altura del mundo, medida en la celda de un barco que hay a un lado de una puerta. NaN si no es de un barco. */
        default double headAt(Level level, BlockPos cell, double x, double y, double z) {
            return Double.NaN;
        }

        /** Punto del mundo donde esta un punto de la parcela de un barco, o null si no es de ningun barco conocido. */
        default Vector3d worldOf(Level level, BlockPos cell, double x, double y, double z) {
            return null;
        }

        /** Si el agua tapa un bloque de un barco. */
        default boolean soaked(Level level, BlockPos block) {
            return false;
        }
    }

    private static final Source NONE = new Source() {
        @Override
        public double surfaceAt(Level level, double x, double y, double z) {
            return OUTSIDE;
        }

        @Override
        public Vec3 currentAt(Level level, double x, double y, double z) {
            return Vec3.ZERO;
        }
    };

    public static Source server = NONE, client = NONE;

    private ShipWater() {
    }

    public static Source source(Level level) {
        return level.isClientSide ? client : server;
    }

    public static double surfaceAt(Level level, double x, double y, double z) {
        return source(level).surfaceAt(level, x, y, z);
    }

    public static Vec3 currentAt(Level level, double x, double y, double z) {
        return source(level).currentAt(level, x, y, z);
    }

    /** Dentro de una sala y por encima de su agua. */
    public static boolean isDry(Level level, Vec3 p) {
        double surface = surfaceAt(level, p.x, p.y, p.z);
        return !Double.isNaN(surface) && p.y > surface;
    }

    /** Bajo el agua embarcada de una sala. */
    public static boolean isWet(Level level, Vec3 p) {
        return p.y < surfaceAt(level, p.x, p.y, p.z);
    }

    /** Bajo el agua, sea la del mar o la de una sala inundada. */
    public static boolean isUnder(Level level, double x, double y, double z) {
        double surface = surfaceAt(level, x, y, z);
        return Double.isNaN(surface) ? level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER) : y < surface;
    }

    /** Un soplo de vapor o de humo. Bajo el agua no hay nubes: solo burbujas que suben. */
    public static void puff(ServerLevel level, double x, double y, double z, int count, double sx, double sy, double sz, double speed) {
        boolean under = isUnder(level, x, y, z);
        level.sendParticles(under ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.CLOUD, x, y, z, under ? (count + 1) / 2 : count, sx, sy, sz, under ? Math.min(0.12, speed) : speed);
    }

    /** Un hueco empuja lo que tiene delante hacia dentro y atrae lo que tiene detras. */
    public static Vec3 current(HullLayout l, Pose3dc pose, WaterPayload.Jet[] jets, double x, double y, double z) {
        Vector3d hole = new Vector3d(), normal = new Vector3d();
        double px = 0, py = 0, pz = 0;
        for (WaterPayload.Jet jet : jets) {
            if (jet.flow() < 0.3f) continue;
            pose.transformPosition(hole.set(l.ox + jet.x(), l.oy + jet.y(), l.oz + jet.z()));
            double dx = x - hole.x, dy = y - hole.y, dz = z - hole.z, d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > 64) continue;
            normal.set(jet.axis() == 0 ? jet.dir() : 0, jet.axis() == 1 ? jet.dir() : 0, jet.axis() == 2 ? jet.dir() : 0);
            pose.orientation().transform(normal);
            double d = Math.sqrt(d2) + 0.01, ahead = (dx * normal.x + dy * normal.y + dz * normal.z) / d;
            double force = 0.02 * Math.min(4, jet.flow()) / (0.6 + d2 * 0.25);
            if (ahead > 0.35) {
                px += normal.x * force * ahead;
                py += normal.y * force * ahead;
                pz += normal.z * force * ahead;
            } else if (ahead < -0.2) {
                px -= dx / d * force * 0.5;
                py -= dy / d * force * 0.5;
                pz -= dz / d * force * 0.5;
            }
        }
        double size = Math.sqrt(px * px + py * py + pz * pz), k = size > 0.09 ? 0.09 / size : 1;
        return size == 0 ? Vec3.ZERO : new Vec3(px * k, py * k, pz * k);
    }
}
