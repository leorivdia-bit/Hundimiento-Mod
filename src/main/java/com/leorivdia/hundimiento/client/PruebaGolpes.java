package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaChapa.LX;
import static com.leorivdia.hundimiento.client.PruebaChapa.LY;
import static com.leorivdia.hundimiento.client.PruebaChapa.LZ;
import static com.leorivdia.hundimiento.client.PruebaChapa.TOP;
import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** El mismo casco de PruebaChapa con golpes de todas las fuerzas: primero puestos a mano y despues de verdad, rozando una pared de roca y dando de frente contra ella. */
final class PruebaGolpes {
    private static volatile Prueba.Hull hull;
    private static volatile Vector3d eye, look;
    private static volatile boolean follow;

    private PruebaGolpes() {
    }

    private static void view(double lx, double ly, double lz, double out, double up, double along) {
        server(level -> {
            Vector3d p = hull.world(lx, ly, lz);
            look = p;
            eye = new Vector3d(p.x + out, p.y + up, p.z + along);
        });
    }

    private static void push(double x, double z) {
        server(level -> {
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(hull.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            handle.addLinearAndAngularVelocity(new Vector3d(x - v.x, 0, z - v.z), new Vector3d());
        });
    }

    private static void sample(Ship s) {
        int side = 18, in = 4;
        // Un roce largo, con la pintura saltada en dos filas.
        for (int z = 12; z < 34; z++) {
            s.bruise(hull.inPlot(side, 8, z), 0, in, 3, z < 15 || z > 30 ? 2 : 4 + (z & 1) * 2, 0);
            if (z > 16 && z < 28) s.bruise(hull.inPlot(side, 7, z), 0, in, 3, 2 + z % 3, 0);
        }
        // Una abolladura sin romper.
        int[][] dent = {{4, 38, 30}, {4, 39, 55}, {4, 40, 34}, {3, 38, 26}, {3, 39, 48}, {3, 40, 22}, {5, 39, 40}, {5, 38, 20}, {5, 40, 18}, {4, 37, 14}, {4, 41, 12}, {2, 39, 16}};
        for (int[] d : dent) s.bruise(hull.inPlot(side, d[0], d[1]), d[2] / 100f, in, 0, 0, 0);
        // Un mordisco, con la chapa abierta en el centro.
        int[][] bite = {{7, 46, 82}, {7, 47, 96}, {7, 48, 78}, {8, 46, 70}, {8, 47, 90}, {8, 48, 64}, {7, 49, 40}, {7, 45, 44}, {6, 47, 74}, {6, 46, 38}, {6, 48, 46}, {9, 47, 52}, {8, 45, 24}, {8, 49, 20}};
        for (int[] d : bite) s.bruise(hull.inPlot(side, d[0], d[1]), d[2] / 100f, in, 0, 0, 0);
        // Hollin alrededor de una ventana rajada.
        for (int z = 53; z < 62; z++) for (int y = 5; y < 15; y++) {
            double d = Math.hypot(z - 57, (y - 7) * 0.55);
            int soot = (int) Math.max(0, Math.min(7, 7.6 - 1.9 * d));
            if (soot > 0) s.bruise(hull.inPlot(side, y, z), z == 57 && y == 10 ? 0.7f : d < 1.4 ? 0.48f : 0, 7, 0, 0, soot);
        }
        int[] glass = {17, 22, 27, 32, 37, 42};
        for (int k = 0; k < glass.length; k++) s.bruise(hull.inPlot(side, 10, glass[k]), 0.12f + 0.16f * k, in, 0, 0, 0);
        // La cubierta de madera de la caseta, astillada desde arriba.
        int[][] deck = {{6, 40, 60}, {7, 40, 88}, {8, 40, 96}, {9, 40, 66}, {7, 41, 70}, {8, 41, 80}, {8, 39, 74}, {7, 39, 58}, {6, 41, 40}, {9, 41, 44}};
        for (int[] d : deck) s.bruise(hull.inPlot(d[0], 18, d[1]), d[2] / 100f, 0, 0, 0, 0);
        for (int z = 26; z < 37; z++) s.bruise(hull.inPlot(8, 18, z), 0, 0, 3, z < 28 ? 2 : 5, 0);
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 90, 230, TOP, true);
            // Una pared de roca junto al costado, para rozarla, y otra al fondo, para darle de frente.
            for (int z = 58; z < 96; z++) for (int y = TOP - 14; y < TOP + 6; y++) for (int x = 57 + (z * 7 + y * 3) % 5 / 4; x < 63; x++) level.setBlock(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), 2);
            for (int x = 30; x < 70; x++) for (int y = TOP - 14; y < TOP + 8; y++) for (int z = 190; z < 197; z++) level.setBlock(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), 2);
            hull = Prueba.build(level, new BlockPos(36, TOP - 5, 20), LX, LY, LZ, PruebaChapa::shape);
            eye = new Vector3d(96, TOP + 22, 100);
            look = new Vector3d(46, TOP, 60);
        });
        if (hull == null) return false;
        if (follow) server(level -> {
            Vector3d p = hull.world(18, 9, 60);
            look = p;
            eye = new Vector3d(p.x + 1, p.y + 26, p.z + 24);
        });
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 200) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            if (s != null) sample(s);
        });
        if (tick == 202) view(18, 8, 38, 26, 8, 6);
        if (tick == 290) shot(mc, "g0-costado");
        if (tick == 292) view(18, 8, 22, 9, 3, 5);
        if (tick == 330) shot(mc, "g1-aranazos");
        if (tick == 332) view(18, 4, 39, 7, 3, 4);
        if (tick == 370) shot(mc, "g2-abolladura");
        if (tick == 372) view(18, 7, 47, 6, 2, 3);
        if (tick == 410) shot(mc, "g3-mordisco");
        if (tick == 412) view(18, 9, 57, 9, 2, 4);
        if (tick == 450) shot(mc, "g4-hollin");
        if (tick == 452) view(18, 10, 30, 7, 1, 2);
        if (tick == 490) shot(mc, "g5-cristales");
        if (tick == 492) view(8, 18, 38, 5, 6, 7);
        if (tick == 530) shot(mc, "g6-madera");
        // Ahora de verdad: avanza pegado a la roca, primero suave y luego apretando.
        if (tick == 540) {
            follow = true;
            push(0.9, 3);
        }
        if (tick > 540 && tick < 690 && tick % 15 == 0) push(tick < 630 ? 0.35 : 0.9, tick < 630 ? 3 : 5);
        if (tick == 600 || tick == 640 || tick == 680) shot(mc, "h" + (tick - 540) / 40 + "-rozando");
        // De cerca, justo donde toca: chispas y trozos que saltan.
        if (tick == 682) follow = false;
        if (tick >= 682 && tick < 700) server(level -> {
            Vector3d p = hull.world(18, 9, 50);
            look = new Vector3d(p.x, TOP + 4, p.z + 4);
            eye = new Vector3d(p.x + 5, TOP + 9, p.z + 13);
        });
        if (tick == 688 || tick == 692 || tick == 696) shot(mc, "h4-de-cerca-" + (tick - 684) / 4);
        if (tick == 700) push(-3.5, 0);
        if (tick == 760) {
            follow = false;
            push(0, 0);
        }
        if (tick == 762) view(18, 9, 44, 11, 5, 14);
        if (tick == 800) shot(mc, "h5-tras-el-roce");
        if (tick == 802) view(18, 9, 40, 6, 2, 5);
        if (tick == 840) shot(mc, "h6-tras-el-roce-cerca");
        if (tick == 842) view(18, 9, 60, 7, 2, -5);
        if (tick == 880) shot(mc, "h7-tras-el-roce-proa");
        // Y de frente contra la pared del fondo.
        if (tick == 885) {
            follow = true;
            push(0, 8);
        }
        if (tick > 885 && tick < 1100 && tick % 5 == 0) server(level -> {
            // Solo hasta que llega: despues, lo que haga el choque.
            if (hull.world(9, 8, 83).z < 187.5) {
                var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(hull.body());
                Vector3d v = handle.getLinearVelocity(new Vector3d());
                handle.addLinearAndAngularVelocity(new Vector3d(-v.x, 0, 8 - v.z), new Vector3d());
            }
        });
        if (tick == 1120) follow = false;
        if (tick == 1122) view(16, 8, 78, 20, 7, -6);
        if (tick == 1170) shot(mc, "i1-proa-tras-el-choque");
        if (tick == 1172) view(16, 8, 80, 9, 3, -6);
        if (tick == 1210) shot(mc, "i2-proa-de-cerca");
        if (tick == 1212) view(10, 14, 80, 3, 14, -14);
        if (tick == 1250) shot(mc, "i3-proa-desde-arriba");
        return tick > 1255;
    }
}
