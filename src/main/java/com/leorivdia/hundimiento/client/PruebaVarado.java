package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un barco que se hunde donde no hay agua para taparlo: se queda sentado en el fondo con media obra muerta fuera, como tantos pecios de playa. */
final class PruebaVarado {
    private static final int TOP = Prueba.FLOOR + 14;
    private static volatile Hull hull;
    private static volatile Vector3d eye, look;

    private PruebaVarado() {
    }

    private static void view(double lx, double ly, double lz, double dx, double dy, double dz) {
        server(level -> {
            look = hull.world(lx, ly, lz);
            eye = new Vector3d(look.x + dx, look.y + dy, look.z + dz);
        });
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 90, 190, TOP, true);
            hull = Prueba.build(level, new BlockPos(40, TOP - 2, 46), 13, 12, PruebaPecio.LZ, PruebaPecio::shape);
            eye = new Vector3d(92, TOP + 20, 140);
            look = new Vector3d(46, TOP, 92);
        });
        if (hull == null || tick < 60) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick % 200 == 0) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            Hundimiento.LOG.info("[prueba] tick {}: {}, asoma {}, hundido {}, posado {}, enterrado {}, edad {}", tick, s.wreckState(), s.exposed(), s.sunk(), s.landings(), s.isBuried(), s.isResting());
        });
        if (tick == 200) shot(mc, "v0-a-flote");
        if (tick == 210) server(level -> {
            Config.VELOCIDAD.set(3.0);
            for (int z : new int[]{8, 22, 36, 37, 51, 52, 65, 66, 78, 79}) for (int y = 1; y < 3; y++) for (int x = 0; x < 13; x++) {
                if (level.getBlockState(hull.inPlot(x, y, z)).is(Blocks.RED_WOOL)) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
        if (tick == 500 || tick == 800 || tick == 1200) shot(mc, "v1-hundiendose-" + tick);
        if (tick == 2000) shot(mc, "v2-posado");
        if (tick == 2010) server(level -> {
            level.getServer().tickRateManager().setTickRate(120);
            Config.VELOCIDAD.set(1.0);
        });
        if (tick == 3500) server(level -> ShipManager.get(level, hull.body()).grow(0.6));
        if (tick == 5200) view(6, 6, 46, 30, 12, 26);
        if (tick == 5400) shot(mc, "v3-con-los-anos");
        if (tick == 5405) view(6, 8, 66, -14, 5, 14);
        if (tick == 5600) shot(mc, "v4-de-cerca");
        if (tick == 5605) view(6, 8, 20, 10, 9, -16);
        if (tick == 5800) shot(mc, "v5-la-popa");
        if (tick == 5805) view(6, 1, 50, 16, 1, 8);
        if (tick == 6000) shot(mc, "v6-bajo-el-agua");
        if (tick == 6005) server(level -> level.getServer().tickRateManager().setTickRate(20));
        return tick > 6020;
    }
}
