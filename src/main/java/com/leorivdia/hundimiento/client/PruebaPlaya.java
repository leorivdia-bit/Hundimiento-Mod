package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Dos barcos iguales a toda maquina contra la costa: uno contra una playa de arena y otro contra un bajo de roca. */
final class PruebaPlaya {
    private static final int TOP = Prueba.FLOOR + 30;
    private static volatile Hull sand, rock;
    private static volatile Vector3d eye = new Vector3d(56, TOP + 18, 14), look = new Vector3d(28, TOP, 34);
    private static double startA, startB;

    private PruebaPlaya() {
    }

    private static BlockState hull(int x, int y, int z) {
        // Proa hacia x baja, mas estrecha.
        int cut = Math.max(0, 5 - x), top = 7;
        if (z < cut || z > 10 - cut || y < Math.max(0, 3 - x / 2)) return null;
        boolean skin = z == cut || z == 10 - cut || y == Math.max(0, 3 - x / 2) || y == top || x == 47 || x < 5 && (z == Math.max(0, 5 - x - 1) + 1 || z == 10 - cut - 1 || z < Math.max(0, 5 - x + 1) || z > 10 - Math.max(0, 5 - x + 1)) || x % 12 == 6 || y < Math.max(0, 3 - (x - 1) / 2);
        return !skin ? y == 1 && x > 14 && x < 40 && z > 2 && z < 8 ? Blocks.IRON_BLOCK.defaultBlockState() : null : (y < 3 ? Blocks.RED_WOOL : y == top ? Blocks.OAK_PLANKS : Blocks.LIGHT_BLUE_WOOL).defaultBlockState();
    }

    private static void report(ServerLevel level, String who, Hull h, double from) {
        Ship s = ShipManager.get(level, h.body());
        if (s == null || s.sim() == null) return;
        Vector3d v = SubLevelPhysicsSystem.require(level).getPhysicsHandle(h.body()).getLinearVelocity(new Vector3d()), p = h.world(0, 0, 5), q = h.world(48, 0, 5);
        Hundimiento.LOG.info("[prueba] {}: ha avanzado {}, va a {} m/s, proa {} y popa {} de alto, cabeceo {}, bloques agrietados {}, agua {}, {}", who, Math.round(10 * (from - h.body().logicalPose().position().x())) / 10.0, Math.round(100 * v.length()) / 100.0, Math.round(10 * p.y) / 10.0,
                Math.round(10 * q.y) / 10.0, Math.round(10 * Math.toDegrees(Math.asin((p.y - q.y) / 48))) / 10.0, s.woundCount(), Math.round(s.sim().totalWater()), s.wreckState());
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 150, 110, TOP, true);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = 0; x < 60; x++) for (int z = 0; z < 111; z++) {
                int g = TOP + (int) Math.round(4 - x * 0.26);
                for (int y = Prueba.FLOOR; y <= g; y++) level.setBlock(p.set(x, y, z), (z < 56 ? y > g - 6 ? Blocks.SAND : Blocks.SANDSTONE : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            sand = Prueba.build(level, new BlockPos(84, TOP - 3, 24), 48, 8, 11, PruebaPlaya::hull);
            rock = Prueba.build(level, new BlockPos(84, TOP - 3, 76), 48, 8, 11, PruebaPlaya::hull);
        });
        if (rock == null || tick < 60) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 160) server(level -> {
            startA = sand.body().logicalPose().position().x();
            startB = rock.body().logicalPose().position().x();
            for (Hull h : new Hull[]{sand, rock}) {
                var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(h.body());
                handle.addLinearAndAngularVelocity(new Vector3d(-7, 0, 0).sub(handle.getLinearVelocity(new Vector3d())), new Vector3d());
            }
        });
        if (tick >= 160 && tick % 40 == 0 && tick < 700) server(level -> {
            report(level, "playa", sand, startA);
            report(level, "roca", rock, startB);
        });
        if (tick == 300) shot(mc, "y1-llegando");
        if (tick == 420) shot(mc, "y2-varado-en-la-arena");
        if (tick == 422) {
            eye = new Vector3d(12, TOP + 12, 12);
            look = new Vector3d(34, TOP + 1, 30);
        }
        if (tick == 460) shot(mc, "y3-la-proa-en-la-arena");
        if (tick == 462) {
            eye = new Vector3d(14, TOP + 11, 66);
            look = new Vector3d(36, TOP, 82);
        }
        if (tick == 500) shot(mc, "y4-en-la-roca");
        if (tick == 502) {
            eye = new Vector3d(30, TOP - 3, 68);
            look = new Vector3d(38, TOP - 4, 80);
        }
        if (tick == 540) shot(mc, "y5-la-roca-bajo-el-agua");
        if (tick == 542) {
            eye = new Vector3d(56, TOP + 18, 14);
            look = new Vector3d(28, TOP, 34);
        }
        if (tick == 1400) {
            shot(mc, "y6-un-minuto-despues");
            server(level -> {
                report(level, "playa", sand, startA);
                report(level, "roca", rock, startB);
            });
        }
        return tick > 1430;
    }
}
