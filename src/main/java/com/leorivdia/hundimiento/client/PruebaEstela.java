package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un barco a varias velocidades: la ola de proa, la espuma de los costados y la estela. */
final class PruebaEstela {
    private static final int TOP = Prueba.FLOOR + 26;
    private static volatile Hull hull;
    private static volatile double speed, turn, bx = 40, by = 26, bz = -60, lz = 30;

    private PruebaEstela() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 150, 620, TOP, true);
            hull = Prueba.build(level, new BlockPos(60, TOP - 4, 20), 13, 12, PruebaPecio.LZ, PruebaPecio::shape);
        });
        if (hull == null || tick < 60) return false;
        server(level -> {
            Vector3d at = hull.world(6.5, 6, lz);
            aim(level, new Vector3d(at.x + bx, TOP + by, at.z + bz), new Vector3d(at.x, TOP + 1, at.z));
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(hull.body());
            Vector3d bow = hull.body().logicalPose().orientation().transform(new Vector3d(0, 0, 1)), v = handle.getLinearVelocity(new Vector3d()), w = handle.getAngularVelocity(new Vector3d());
            double push = Math.max(-0.05, Math.min(0.05, speed - v.dot(bow)));
            handle.addLinearAndAngularVelocity(bow.mul(push), new Vector3d(0, 0.1 * (turn - w.y), 0));
        });
        switch (tick) {
            case 200 -> speed = 4;
            case 400 -> shot(mc, "e1-a-4-metros-por-segundo");
            case 410 -> speed = 9;
            case 700 -> shot(mc, "e2-a-9-metros-por-segundo");
            case 705 -> set(17, 6, 14, PruebaPecio.LZ - 10);
            case 760 -> shot(mc, "e3-la-proa");
            case 765 -> set(-15, 8, -34, 6);
            case 820 -> shot(mc, "e4-la-popa");
            case 825 -> set(13, 9, -12, PruebaPecio.LZ - 14);
            case 880 -> shot(mc, "e5-desde-la-borda");
            case 885 -> {
                turn = 0.06;
                set(-50, 60, -20, 40);
            }
            case 1050 -> shot(mc, "e6-girando");
            case 1060 -> {
                speed = 0;
                turn = 0;
            }
            default -> {
            }
        }
        return tick > 1070;
    }

    private static void set(double x, double y, double z, double at) {
        bx = x;
        by = y;
        bz = z;
        lz = at;
    }
}
