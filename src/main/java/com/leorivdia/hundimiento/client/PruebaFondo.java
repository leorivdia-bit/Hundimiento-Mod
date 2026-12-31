package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un hundimiento entero, sin trampas: se va de proa, la camara baja con el y se ve como da contra el fondo del mar. */
final class PruebaFondo {
    private static final int TOP = 50;
    private static volatile Prueba.Hull hull;
    private static volatile double out = 1, was;
    private static volatile boolean fast;
    private static volatile int landings;
    private static volatile Vector3d eye = new Vector3d(96, TOP + 20, 150), look = new Vector3d(32, TOP + 2, 96);
    private static int stage, since, shots, last;

    private PruebaFondo() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 110, 190, TOP, true);
            hull = Prueba.build(level, new BlockPos(26, TOP - 2, 50), PruebaPecio.LX, PruebaPecio.LY, PruebaPecio.LZ, PruebaPecio::plated);
        });
        Haze.clear = true;
        if (hull == null || tick < 60) return false;
        server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            if (s == null || s.sim() == null) return;
            out = s.exposed();
            landings = s.landings();
            double y = hull.world(6, 0, 46).y;
            if (tick % 10 == 0) {
                fast = Math.abs(y - was) > 0.4 || out < 0.2;
                was = y;
            }
            if (stage > 0) {
                // Baja con el barco, de lado y un poco por delante, y no se mete en la arena.
                Vector3d p = hull.world(6, 5, stage == 3 ? 60 : 50);
                double near = stage == 3 ? 40 : 56, t = 0.08;
                Vector3d to = out > 0.12 ? new Vector3d(96, TOP + 16, p.z + 46) : new Vector3d(Math.min(106, p.x + near), Math.max(-44, p.y + 6), p.z + 20);
                eye = new Vector3d(eye).lerp(to, t);
                look = new Vector3d(look).lerp(p, 0.2);
            }
            aim(level, eye, look);
            if (tick % 40 == 0) Hundimiento.LOG.info("[prueba] fondo tick {}: etapa {}, asoma {} %, cabeceo {}, escora {}, proa a {}, popa a {}, {}", tick, stage, Math.round(100 * out), Math.round(hull.trim()), Math.round(hull.list()), Math.round(hull.world(6, 0, 91).y), Math.round(hull.world(6, 0, 0).y), s.motionReport());
        });
        since++;
        if (stage == 0) {
            if (since < 260) return false;
            server(level -> {
                Config.VELOCIDAD.set(5.0);
                for (int z : new int[]{8, 22, 36, 37, 50, 51, 52, 64, 65, 66, 67, 68, 78, 79, 80, 81, 82, 85, 86}) for (int y = 1; y < 3; y++) for (int x = z < 40 ? 6 : 0; x < PruebaPecio.LX; x++)
                    if (!level.getBlockState(hull.inPlot(x, y, z)).isAir()) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            stage = 1;
            since = 0;
            return false;
        }
        if (stage == 1) {
            // Mientras se llena, una foto por segundo; cuando ya se va, diez.
            if (since % (fast ? 4 : 30) == 0 && shots < 800) shot(mc, String.format("s-%04d", shots++));
            if (out < 0.2 && last == 0) {
                last = 1;
                server(level -> Config.VELOCIDAD.set(1.0));
            }
            if (landings > 0) {
                Hundimiento.LOG.info("[prueba] fondo: toca en la foto {}", shots);
                stage = 2;
                since = 0;
            }
            return since > 12000;
        }
        if (since % 3 == 0 && shots < 1100) shot(mc, String.format("s-%04d", shots++));
        if (since == 420) stage = 3;
        return since > 640;
    }
}
