package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** El mismo barco dos veces: uno con 16 TNT juntos bajo la quilla y otro con una raja larga como la de un iceberg. Para ver cual se parte y cual se hunde entero. */
final class PruebaRomper {
    private static final int TOP = 0, FUSE = 300, GASH = 1600;
    private static volatile Hull blown, gashed;
    private static volatile Vector3d eye = new Vector3d(66, TOP + 15, 86), look = new Vector3d(30, TOP + 3, 62);
    private static volatile boolean gone;
    private static int end = -1;

    private PruebaRomper() {
    }

    private static void report(net.minecraft.server.level.ServerLevel level, String name, Hull hull, int tick) {
        Ship s = ShipManager.get(level, hull.body());
        if (s == null || s.sim() == null) return;
        Hundimiento.LOG.info("[prueba] {} tick {}: trozos separados {}, esfuerzo {}, asoma {} %, cabeceo {}, escora {}, agua {}", name, tick, ShipManager.SPLITS.size(),
                Math.round(100 * s.backbone().ratio()) / 100.0, Math.round(100 * s.exposed()), Math.round(hull.trim()), Math.round(hull.list()), Math.round(s.sim().totalWater()));
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 150, 130, TOP, true);
            blown = Prueba.build(level, new BlockPos(24, TOP - 2, 18), PruebaPecio.LX, PruebaPecio.LY, PruebaPecio.LZ, PruebaPecio::plated);
            gashed = Prueba.build(level, new BlockPos(104, TOP - 2, 18), PruebaPecio.LX, PruebaPecio.LY, PruebaPecio.LZ, PruebaPecio::plated);
        });
        if (gashed == null || tick < 60) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));

        if (tick == FUSE - 10) shot(mc, "r1-tnt-antes");
        if (tick == FUSE) server(level -> {
            Vector3d p = blown.world(6.5, -2.5, 46);
            for (int i = 0; i < 16; i++) {
                PrimedTnt tnt = new PrimedTnt(level, p.x + (i % 4 - 1.5) * 0.5, p.y, p.z + (i / 4 - 1.5) * 0.5, null);
                tnt.setFuse(2);
                level.addFreshEntity(tnt);
            }
        });
        if (tick >= FUSE && tick < FUSE + 1000 && tick % 5 == 0) shot(mc, String.format("r1-tnt-video-%03d", (tick - FUSE) / 5));
        if (tick == FUSE + 1004) {
            eye = new Vector3d(58, TOP - 14, 92);
            look = new Vector3d(30, TOP - 12, 62);
        }
        for (int k : new int[]{1040, 1200}) if (tick == FUSE + k) shot(mc, "r1-tnt-debajo-" + k);
        if (tick >= FUSE && tick < GASH && tick % 40 == 0) server(level -> report(level, "tnt", blown, tick - FUSE));

        if (tick == GASH - 60) {
            eye = new Vector3d(141, TOP + 13, 104);
            look = new Vector3d(110, TOP + 1, 66);
        }
        if (tick == GASH - 5) shot(mc, "r2-raja-antes");
        if (tick == GASH) server(level -> {
            Config.VELOCIDAD.set(3.0);
            int open = 0;
            for (int z = 48; z < 86; z++) for (int x = 12; x > 6; x--) {
                BlockPos at = gashed.inPlot(x, 1, z);
                if (level.getBlockState(at).isAir()) continue;
                if (z % 3 != 0) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    open++;
                }
                break;
            }
            Hundimiento.LOG.info("[prueba] raja de {} bloques", open);
        });
        int since = tick - GASH;
        if (since > 0 && since % 40 == 0) server(level -> {
            report(level, "raja", gashed, since);
            Ship s = ShipManager.get(level, gashed.body());
            if (s != null && s.sim() != null) gone = s.exposed() < 0.02;
        });
        if (since > 0 && since % 100 == 0 && since <= 1200 && end < 0) shot(mc, String.format("r2-raja-%04d", since));
        if (end < 0 && since > 0 && (gone || since > 1200)) {
            end = since;
            server(level -> {
                Vector3d p = gashed.world(6, 6, 46);
                eye = new Vector3d(p.x + 32, p.y + 8, p.z + 30);
                look = p;
            });
        }
        if (end >= 0 && since > end && (since - end) % 100 == 0) shot(mc, "r3-raja-hundido-" + (since - end));
        return end >= 0 && since > end + 620;
    }
}
