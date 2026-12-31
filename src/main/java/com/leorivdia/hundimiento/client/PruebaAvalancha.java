package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Fluid;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Una puerta que cede con la sala de detras llena: el agua tiene que salir en avalancha por el pasillo, chocar con el fondo y volver. */
final class PruebaAvalancha {
    private static final int TOP = -3, LX = 13, LY = 9, LZ = 60, DOOR = 17, END = 54;
    private static final int[] WHEN = {2, 4, 6, 8, 11, 14, 18, 22, 27, 33, 40, 50, 65, 85, 120, 170};
    private static volatile Prueba.Hull hull;
    private static volatile boolean afloat, full;
    private static int since, stage, shots;
    private static long opened;

    private PruebaAvalancha() {
    }

    private static BlockState shape(int x, int y, int z) {
        boolean rim = x == 0 || x == LX - 1 || z == 0 || z == LZ - 1 || y == 0 || y == LY - 1;
        if (rim) return (y < 3 ? Blocks.RED_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
        // La sala de las calderas, con el agua; delante, un mamparo con la puerta; y un pasillo de cinco de ancho con lamparas y puertas a los lados.
        if (z < DOOR) return null;
        if (z == DOOR) return x >= 5 && x <= 7 && y <= 3 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.IRON_BLOCK.defaultBlockState();
        if (z > END) return Blocks.SMOOTH_STONE.defaultBlockState();
        if (x < 4 || x > 8) return (y == 1 ? Blocks.DARK_OAK_PLANKS : y == 4 && z % 8 == 4 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK).defaultBlockState();
        if (y >= 5) return Blocks.BIRCH_PLANKS.defaultBlockState();
        return null;
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            Config.PUERTAS_CEDEN.set(false);
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 70, 120, TOP, true);
            hull = Prueba.build(level, new BlockPos(28, TOP - 2, 28), LX, LY, LZ, PruebaAvalancha::shape);
            aim(level, new Vector3d(60, 12, 40), new Vector3d(35, TOP, 60));
        });
        if (tick < 60) return false;
        since++;
        if (tick % 5 == 0) server(level -> {
            Ship s = hull == null ? null : ShipManager.get(level, hull.body());
            if (s != null && s.sim() != null) {
                afloat = s.exposed() < 0.95;
                if (stage == 1 && !full) full = s.pourWater(hull.inPlot(6, 2, 8), 11 * 3.6 * (DOOR - 1), false);
            }
        });
        if (stage == 0) {
            if (!afloat && since < 1200) return false;
            stage = 1;
            since = 0;
            return false;
        }
        if (tick % 4 == 0) server(level -> aim(level, hull.world(6.5, 2.9, 38), hull.world(6.4, 2.0, 20)));
        if (stage == 1) {
            if (!full || since < 140) return since > 2000;
            shot(mc, "a00-antes");
            stage = 2;
            since = 0;
            server(level -> {
                for (int x = 5; x <= 7; x++) for (int y = 1; y <= 3; y++) level.setBlock(hull.inPlot(x, y, DOOR), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                opened = level.getGameTime();
            });
            return false;
        }
        ClientShip ship = ClientShips.all().stream().findFirst().orElse(null);
        if (ship != null && ship.layout != null) {
            BlockPos on = hull.inPlot(6, 1, 30);
            int room = ship.layout.roomAtBlock(on.getX(), on.getY(), on.getZ());
            RoomWater.Pool pool = room == 0 ? null : ship.running.pool(room);
            if (since <= 200 && since % 2 == 0) {
                double front = -1, tall = 0;
                if (pool != null) {
                    Fluid f = pool.fluid;
                    int oz = hull.inPlot(0, 0, 0).getZ();
                    for (int i = 0; i < f.count; i++) if (f.depth[i] > 0.05) {
                        int z = f.v[i] + ship.layout.oz - oz;
                        if (z <= DOOR) continue;
                        front = Math.max(front, z - DOOR);
                        if (z > 24 && z < 32) tall = Math.max(tall, f.depth[i]);
                    }
                }
                Hundimiento.LOG.info("[prueba] {} s: frente a {} m, {} de alto entre 7 y 15 m, rapidez {}, servidor {} m3 en el pasillo", since / 20.0, front, tall, pool == null ? -1 : pool.fluid.fastest(), room == 0 ? -1 : ship.target(room));
            }
        }
        if (shots < WHEN.length && since == WHEN[shots]) shot(mc, String.format("a%02d-%d", ++shots, since));
        return shots >= WHEN.length || since > 1000;
    }
}
