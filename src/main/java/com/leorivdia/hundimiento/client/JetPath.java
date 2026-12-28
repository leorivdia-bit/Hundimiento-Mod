package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** Trayectoria del agua que cae por un hueco en una sala, en coordenadas del mundo. */
final class JetPath {
    private static final double GRAVITY = 9.81, STEP = 0.05;
    private static final int MAX = 48;

    final Vector3d start = new Vector3d(), side = new Vector3d();
    final Vector3d[] at = new Vector3d[MAX], velocity = new Vector3d[MAX];
    /** Segundos que lleva el agua fuera del hueco en cada punto. */
    final float[] time = new float[MAX];
    int points;
    double halfWidth, halfHeight, localX, localY, localZ;
    float speed, strength;
    /** Si el chorro acaba en agua (y no contra una pared). */
    boolean intoWater;
    boolean outside;

    /** Devuelve null si el hueco esta sumergido. El agua que sale de un barco levantado cae hasta el mar o el suelo. */
    static @Nullable JetPath trace(ClientShip ship, Pose3dc pose, WaterPayload.Jet jet) {
        if (jet.flow() < (jet.crack() ? 0.004f : 0.03f)) return null;
        boolean outside = jet.room() == 0;
        ClientLevel world = Minecraft.getInstance().level;
        HullLayout l = ship.layout;
        JetPath path = new JetPath();
        path.outside = outside;
        pose.transformPosition(path.start.set(l.ox + jet.x(), l.oy + jet.y(), l.oz + jet.z()));
        double level = !outside && ship.sim.water[jet.room()] > 1e-3 ? ship.sim.level[jet.room()] : -1e9;
        if (path.start.y < level + 0.05) return null;

        double sign = jet.dir();
        Vector3d normal = new Vector3d(jet.axis() == 0 ? sign : 0, jet.axis() == 1 ? sign : 0, jet.axis() == 2 ? sign : 0);
        Vector3d side = new Vector3d(jet.axis() == 2 || jet.axis() == 1 ? 1 : 0, 0, jet.axis() == 0 ? 1 : 0);
        path.halfWidth = jet.axis() == 0 ? jet.ez() : jet.ex();
        path.halfHeight = jet.axis() == 1 ? jet.ez() : jet.ey();
        path.localX = jet.x() + normal.x * 0.6;
        path.localY = jet.y() + normal.y * 0.6;
        path.localZ = jet.z() + normal.z * 0.6;
        pose.orientation().transform(normal);
        pose.orientation().transform(side, path.side);
        if (outside && isWater(world, path.start.x + normal.x * 0.7, path.start.y + normal.y * 0.7, path.start.z + normal.z * 0.7)) return null;
        path.speed = Math.max(0.8f, Math.min(18, jet.speed()));
        // Un hueco que solo gotea se ve fino; uno lleno, macizo.
        float full = (float) (4 * path.halfWidth * path.halfHeight * path.speed * 0.6);
        float ratio = Math.min(1, jet.flow() / Math.max(0.01f, full));
        path.halfHeight *= Math.sqrt(ratio);
        path.strength = 0.55f + 0.35f * ratio;
        if (jet.crack()) {
            // Por una costura sale un chorro fino a presion.
            path.halfWidth = path.halfHeight = Math.max(0.05, Math.min(0.16, 0.5 * Math.sqrt(jet.flow() / path.speed)));
            path.strength = 0.85f;
        }

        Vector3d p = new Vector3d(path.start), v = normal.mul(path.speed, new Vector3d()), local = new Vector3d();
        double travelled = 0, elapsed = 0;
        for (int k = 0; k < MAX; k++) {
            path.at[k] = new Vector3d(p);
            path.velocity[k] = new Vector3d(v);
            path.time[k] = (float) elapsed;
            path.points = k + 1;
            if (p.y <= level) {
                path.intoWater = true;
                break;
            }
            double dt = outside ? Math.max(STEP, 0.6 / Math.max(1, v.length())) : Math.min(STEP, 0.35 / Math.max(1, v.length()));
            v.y -= GRAVITY * dt;
            elapsed += dt;
            // Al salir del hueco todavia atraviesa el grosor del casco; despues resbala por escalones y paredes.
            if (outside) {
                BlockPos at = BlockPos.containing(p.x, p.y, p.z);
                if (!world.getFluidState(at).isEmpty()) {
                    path.intoWater = true;
                    break;
                }
                if (travelled > 0.9 && !world.getBlockState(at).getCollisionShape(world, at).isEmpty()) break;
            } else if (travelled > 0.9 && blocked(pose, l, p, v, dt, 1, 1, local)) {
                if (!blocked(pose, l, p, v, dt, 1, 0, local)) {
                    v.y = 0;
                    v.x *= 0.96;
                    v.z *= 0.96;
                    if (v.x * v.x + v.z * v.z < 0.3) break;
                } else if (!blocked(pose, l, p, v, dt, 0, 1, local)) {
                    v.x *= 0.05;
                    v.z *= 0.05;
                } else {
                    break;
                }
            }
            p.fma(dt, v);
            travelled += v.length() * dt;
            if (p.y < level) p.y = level;
        }
        return path.points < 2 ? null : path;
    }

    private static boolean isWater(ClientLevel world, double x, double y, double z) {
        return world.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
    }

    private static boolean blocked(Pose3dc pose, HullLayout l, Vector3d p, Vector3d v, double dt, int horizontal, int vertical, Vector3d tmp) {
        double reach = dt + 0.12 / Math.max(0.5, v.length());
        pose.transformPositionInverse(tmp.set(p.x + v.x * reach * horizontal, p.y + v.y * reach * vertical, p.z + v.z * reach * horizontal));
        return l.roomAtBlock((int) Math.floor(tmp.x), (int) Math.floor(tmp.y), (int) Math.floor(tmp.z)) == 0;
    }

    Vector3d end() {
        return at[points - 1];
    }
}
