package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Una playa con arboles y faroles y un barco fondeado delante, a varias horas: para ver como queda un paquete de shaders. */
final class PruebaPaquete {
    private static final int TOP = Prueba.FLOOR + 32;
    private static volatile Hull hull;
    private static volatile Vector3d eye = new Vector3d(-14, TOP + 6, 96), look = new Vector3d(50, TOP + 3, 60);

    private PruebaPaquete() {
    }

    private static void see(double x, double y, double z, double tx, double ty, double tz) {
        eye = new Vector3d(x, y, z);
        look = new Vector3d(tx, ty, tz);
    }

    private static void put(ServerLevel level, int x, int y, int z, BlockState s) {
        level.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static int ground(int x, int z) {
        double slope = x < -14 ? 3 + 1.6 * Math.sin(x * 0.11) + 1.3 * Math.sin(z * 0.09 + x * 0.04) : x < 2 ? 3 - (x + 14) * 0.28 : -1.5 - (x - 2) * 0.62;
        return TOP + (int) Math.round(slope);
    }

    private static void coast(ServerLevel level) {
        for (int cx = -5; cx < 6; cx++) for (int cz = -1; cz < 9; cz++) level.setChunkForced(cx, cz, true);
        for (int x = -60; x < 26; x++) for (int z = 0; z < 124; z++) {
            int g = ground(x, z);
            if (g < Prueba.FLOOR + 7) continue;
            for (int y = Prueba.FLOOR; y <= g; y++) put(level, x, y, z, (y > g - 3 ? x < -13 ? y == g ? Blocks.GRASS_BLOCK : Blocks.DIRT : Blocks.SAND : Blocks.STONE).defaultBlockState());
            var random = level.random;
            if (x < -14) {
                int r = random.nextInt(100);
                if (r < 16) put(level, x, g + 1, z, Blocks.SHORT_GRASS.defaultBlockState());
                else if (r < 19) put(level, x, g + 1, z, (r == 16 ? Blocks.POPPY : r == 17 ? Blocks.CORNFLOWER : Blocks.DANDELION).defaultBlockState());
            } else if (g < TOP - 2 && random.nextInt(12) == 0) put(level, x, g + 1, z, Blocks.SEAGRASS.defaultBlockState());
        }
        for (int[] t : new int[][]{{-20, 88}, {-26, 74}, {-19, 60}, {-31, 95}, {-24, 45}, {-38, 80}, {-20, 30}}) tree(level, t[0], ground(t[0], t[1]) + 1, t[1]);
        for (int z = 40; z < 100; z += 14) {
            int g = ground(-13, z);
            for (int y = 1; y < 4; y++) put(level, -13, g + y, z, Blocks.OAK_FENCE.defaultBlockState());
            put(level, -13, g + 4, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        }
        // Un muro con todos los colores.
        Block[] wool = {Blocks.WHITE_WOOL, Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL, Blocks.GREEN_WOOL, Blocks.CYAN_WOOL, Blocks.LIGHT_BLUE_WOOL, Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL, Blocks.PINK_WOOL, Blocks.BROWN_WOOL, Blocks.GRAY_WOOL, Blocks.BLACK_WOOL};
        Block[] glass = {Blocks.RED_STAINED_GLASS, Blocks.YELLOW_STAINED_GLASS, Blocks.LIME_STAINED_GLASS, Blocks.CYAN_STAINED_GLASS, Blocks.BLUE_STAINED_GLASS, Blocks.PURPLE_STAINED_GLASS};
        for (int k = 0; k < wool.length; k++) for (int y = 1; y < 4; y++) put(level, -6, ground(-6, 100) + y, 98 + k, wool[k].defaultBlockState());
        for (int k = 0; k < 12; k++) for (int y = 4; y < 6; y++) put(level, -6, ground(-6, 100) + y, 98 + k, glass[k / 2].defaultBlockState());
        put(level, -9, ground(-9, 90) + 1, 90, Blocks.CAMPFIRE.defaultBlockState());
    }

    private static void tree(ServerLevel level, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = 0; dy < 5; dy++)
            if (dx * dx + dz * dz + (dy - 2) * (dy - 2) * 1.4 < 9.5) put(level, x + dx, y + 4 + dy, z + dz, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        for (int k = 0; k < 6; k++) put(level, x, y + k, z, Blocks.OAK_LOG.defaultBlockState());
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 90, 122, TOP, true);
            coast(level);
            hull = Prueba.build(level, new BlockPos(46, TOP - 2, 16), 13, 12, PruebaPecio.LZ, PruebaPecio::shape);
        });
        if (hull == null || tick < 60) return false;
        if (tick % 2 == 0 && tick < 1505) server(level -> aim(level, eye, look));
        if (tick == 1510 || tick == 1760) server(level -> java.util.List.copyOf(level.getServer().getPlayerList().getPlayers()).forEach(p -> {
            var there = level.getServer().getLevel(tick == 1510 ? net.minecraft.world.level.Level.NETHER : net.minecraft.world.level.Level.END);
            p.teleportTo(there, tick == 1510 ? 8 : 60, tick == 1510 ? 60 : 66, tick == 1510 ? 8 : 0, tick == 1510 ? 45 : 90, 8);
        }));
        if (tick == 1750) shot(mc, "s14-nether");
        if (tick == 1990) shot(mc, "s15-end");
        if (tick > 1104 && tick % 2 == 1) server(level -> {
            eye = hull.world(6.5, 2.6, 76.4);
            look = hull.world(5.5, 1.9, 86);
        });
        switch (tick) {
            case 260 -> shot(mc, "s01-mediodia");
            case 262 -> see(28, TOP + 7, 118, 52, TOP + 2, 84);
            case 340 -> shot(mc, "s02-el-barco-de-cerca");
            case 342 -> see(6, TOP + 9, 104, -7, TOP + 1, 100);
            case 420 -> shot(mc, "s03-colores");
            case 422 -> see(12, TOP + 13, 60, 2, TOP - 2, 50);
            case 500 -> shot(mc, "s04-la-orilla");
            case 502 -> see(30, TOP - 5, 96, 50, TOP - 4, 64);
            case 580 -> shot(mc, "s05-bajo-el-agua");
            case 582 -> see(16, TOP - 5, 70, 4, TOP - 12, 52);
            case 660 -> shot(mc, "s06-el-fondo");
            case 662 -> {
                server(level -> level.setDayTime(12650));
                see(72, TOP + 8, 90, -10, TOP + 9, 62);
            }
            case 740 -> shot(mc, "s07-ocaso");
            case 742 -> see(-26, TOP + 10, 106, 30, TOP + 3, 60);
            case 820 -> shot(mc, "s08-ocaso-desde-la-playa");
            case 822 -> {
                server(level -> level.setDayTime(18000));
                see(-4, TOP + 7, 104, -14, TOP + 4, 76);
            }
            case 900 -> shot(mc, "s09-noche");
            case 902 -> {
                server(level -> {
                    level.setDayTime(5000);
                    level.setWeatherParameters(0, 100_000, true, false);
                });
                see(-14, TOP + 6, 96, 50, TOP + 3, 60);
            }
            case 1100 -> shot(mc, "s10-lluvia");
            case 1102 -> {
                server(level -> {
                    level.setWeatherParameters(100_000, 0, false, false);
                    level.setBlock(hull.inPlot(6, 2, 86), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);
                    level.setBlock(hull.inPlot(6, 2, 81), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);
                    Config.VELOCIDAD.set(2.0);
                    for (int z = 82; z < 86; z += 2) for (int y = 0; y < 2; y++) for (int x = 8; x < 13; x++) if (level.getBlockState(hull.inPlot(x, y, z)).is(Blocks.RED_WOOL)) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                });
                server(level -> {
                    eye = hull.world(6.5, 6.2, 76.5);
                    look = hull.world(4, 3.4, 84);
                });
            }
            case 1180 -> shot(mc, "s11-agua-entrando");
            case 1300 -> shot(mc, "s12-sala-inundada");
            case 1500 -> shot(mc, "s13-sala-mas-inundada");
            default -> {
            }
        }
        return tick > 2010;
    }
}
