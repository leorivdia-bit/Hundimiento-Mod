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
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Una bodega de transatlantico con columnas y escotillas a la que se le abre el costado, vista desde dentro, y despues la cubierta de arriba cuando el mar la tapa. */
final class PruebaInunda {
    private static final int TOP = Prueba.FLOOR + 40, LX = 27, LY = 15, LZ = 84, DECK = 4, OPEN = 10;
    private static volatile Prueba.Hull hull;
    private static volatile double[] view = {13, 7.8, 20, 13, 5, 40};
    private static volatile boolean outside;
    private static int since = -1, awash = -1, shots;

    private PruebaInunda() {
    }

    private static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 13), end = Math.min(z, LZ - 1 - z), w = Math.min(13, 4 + end);
        if (off > w) return null;
        boolean rim = off == w || end == 0 || off > Math.min(13, 4 + end - 1);
        if (rim || y == 0) return y >= LY - 2 ? null : (y < 6 ? Blocks.RED_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
        // Mamparos.
        if ((z == 14 || z == 60) && y < OPEN) return Blocks.GRAY_WOOL.defaultBlockState();
        if (y == DECK) {
            boolean hatch = off < 2 && (z >= 24 && z < 27 || z >= 48 && z < 51) || x >= 20 && x < 22 && z >= 34 && z < 37;
            return hatch ? null : Blocks.OAK_PLANKS.defaultBlockState();
        }
        if (y == OPEN) return x > 10 && x < 16 && z > 66 && z < 71 ? Blocks.SPRUCE_TRAPDOOR.defaultBlockState() : Blocks.BIRCH_PLANKS.defaultBlockState();
        if (y > OPEN) return y == OPEN + 1 && (x == 10 || x == 16) && z > 65 && z < 72 || y == OPEN + 1 && x > 9 && x < 17 && (z == 66 || z == 71) ? Blocks.SPRUCE_PLANKS.defaultBlockState() : null;
        if (y > DECK && (x == 5 || x == 21) && z % 7 < 2) return Blocks.GRAY_WOOL.defaultBlockState();
        if (y == OPEN - 1 && z % 8 == 4 && x % 8 == 5) return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        if (y == DECK - 1 && z % 8 == 4 && x % 8 == 5) return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        // Lastre, para que cale lo suyo.
        if (y == 1 && z > 5 && z < 79 && (z + x) % 2 == 0 && off < 12) return Blocks.IRON_BLOCK.defaultBlockState();
        if (y < DECK && z > 3 && z < 80 && off < 12 && (z < 14 || z > 60 || off > 8)) return Blocks.IRON_BLOCK.defaultBlockState();
        return null;
    }

    private static void see(double x, double y, double z, double tx, double ty, double tz) {
        view = new double[]{x, y, z, tx, ty, tz};
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Config.LASTRE.set(true);
            Prueba.deep(level, 0, 0, 80, 130, TOP, true);
            hull = Prueba.build(level, new BlockPos(26, TOP - 7, 22), LX, LY, LZ, PruebaInunda::shape);
        });
        if (hull == null || tick < 60) return false;
        if (tick % 2 == 0) server(level -> {
            double[] v = view;
            aim(level, outside ? new Vector3d(v[0], v[1], v[2]) : hull.world(v[0], v[1], v[2]), hull.world(v[3], v[4], v[5]));
        });
        if (tick == 300) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            // El boquete, de tres por cinco, en el costado y a la altura del agua.
            double line = TOP - hull.world(0, 0, 38).y;
            int y0 = Math.max(DECK + 1, (int) line - 3);
            Hundimiento.LOG.info("[prueba] flota a {} bloques del fondo; boquete desde {}", line, y0);
            for (int z = 34; z < 39; z++) for (int y = y0; y < y0 + 3; y++) level.setBlock(hull.inPlot(0, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        if (tick < 310) return false;
        since = tick - 310;
        if (since == 0) see(20, 8.3, 52, 4, 5.4, 34);
        if (since == 30) shot(mc, "i01-boquete");
        if (since == 70) shot(mc, "i02-boquete");
        if (since == 72) see(13, 7.4, 56, 13, 5.2, 30);
        if (since == 110) shot(mc, "i03-sala");
        if (since == 112) see(17.5, 8.6, 39.5, 21, 3.8, 35);
        if (since == 150) shot(mc, "i04-escotilla");
        if (since == 152) see(14, 2.9, 42, 21, 3.2, 35.5);
        if (since == 190) shot(mc, "i05-escotilla-desde-abajo");
        if (since == 192) see(9, 7.6, 40, 1, 5.8, 36);
        if (since == 230) shot(mc, "i06-boquete-de-cerca");
        if (since == 232) see(20, 8.3, 52, 4, 5.4, 34);
        if (since == 330) shot(mc, "i07-sala");
        if (since == 332) see(13, 7.0, 44, 12, 5.0, 49);
        if (since == 380) shot(mc, "i08-a-ras");
        if (since == 382) {
            outside = true;
            server(level -> {
                Vector3d c = hull.world(13, OPEN, 50);
                view = new double[]{c.x - 17, c.y + 13, c.z + 26, 13, OPEN, 48};
                // Lo demas se inunda para que la cubierta llegue al mar.
                for (int z : new int[]{8, 30, 44, 70, 76}) for (int x = 9; x < 18; x += 2) level.setBlock(hull.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                for (int z = 5; z < 79; z++) if (z < 13 || z > 62) for (int x = 6; x < 21; x++) for (int y = DECK + 1; y < OPEN; y++) level.setBlock(hull.inPlot(x, y, z), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            });
        }
        if (since > 382 && since % 10 == 0) server(level -> {
            double deck = hull.world(13, OPEN + 1, 42).y;
            if (since % 200 == 0) Hundimiento.LOG.info("[prueba] cubierta a {} sobre el mar", deck - TOP);
            // Si se queda a flote se le va echando peso, como a un barco que se sigue llenando.
            if (awash < 0 && since % 100 == 0 && since > 700) for (int z = 16; z < 58; z++) level.setBlock(hull.inPlot(8 + (since / 100) % 11, DECK + 1 + (since / 1100) % 4, z), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (awash < 0 && deck < TOP + 0.5) awash = 0;
            Vector3d c = hull.world(13, OPEN, 50);
            view = new double[]{c.x - 17, TOP + 14, c.z + 26, 13, OPEN, 48};
        });
        if (awash >= 0) {
            awash++;
            if (awash % 14 == 1 && shots < 8) shot(mc, String.format("j%02d-cubierta", ++shots));
        }
        return shots >= 8 || since > 4200;
    }
}
