package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** El agua que se mete por la borda y por las escotillas mientras un barco como los que construyen los jugadores se hunde: que caiga pegada al casco y no flote. */
final class PruebaCascadas {
    private static final int TOP = -3, LX = 13, LY = 14, LZ = 70;
    private static volatile Prueba.Hull hull;
    private static volatile boolean afloat, gone;
    private static int since, stage, shots, seen, floating, popped;
    private static final java.util.Map<Long, Float> BEFORE = new java.util.HashMap<>();

    private PruebaCascadas() {
    }

    private static int half(int z) {
        int bow = LZ - 1 - z;
        return Math.min(6, Math.min(bow / 2 + 1, z / 2 + 2));
    }

    /** Casco negro y rojo con cubierta, borda amarilla y casetas a medio hacer, como en las capturas. */
    private static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 6), w = half(z);
        if (off > w) return null;
        boolean rim = off == w || z == 0 || z == LZ - 1 || off > half(Math.max(0, z - 1)) || off > half(Math.min(LZ - 1, z + 1));
        boolean hatch = off < 2 && (z >= 14 && z <= 16 || z >= 50 && z <= 52);
        if (y < 8) {
            if (y == 7 && !rim) return hatch ? null : Blocks.SPRUCE_PLANKS.defaultBlockState();
            if (rim || y == 0) return (y < 3 ? Blocks.RED_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
            if (z == 20 || z == 46) return off == 0 && y < 3 && y > 0 ? null : Blocks.OAK_PLANKS.defaultBlockState();
            return (x + z) % 6 == 0 && y == 1 ? Blocks.IRON_BLOCK.defaultBlockState() : null;
        }
        if (y == 8 && rim) return Blocks.YELLOW_WOOL.defaultBlockState();
        boolean house = z >= 24 && z <= 44 && off <= 4 && (z == 24 || z == 44 || off == 4), tower = z >= 28 && z <= 33 && off <= 2 && (z == 28 || z == 33 || off == 2);
        if (y < 11 && house) return y == 9 && z % 5 == 0 && off == 4 ? null : Blocks.WHITE_WOOL.defaultBlockState();
        if (y < 13 && tower) return Blocks.LIGHT_GRAY_WOOL.defaultBlockState();
        return null;
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            Prueba.deep(level, 0, 0, 80, 130, TOP, true);
            hull = Prueba.build(level, new BlockPos(34, TOP - 3, 30), LX, LY, LZ, PruebaCascadas::shape);
            aim(level, new Vector3d(70, 12, 40), new Vector3d(40, TOP, 65));
        });
        if (tick < 60) return false;
        since++;
        if (tick % 5 == 0) server(level -> {
            Ship s = hull == null ? null : ShipManager.get(level, hull.body());
            if (s == null || s.sim() == null) return;
            afloat = s.exposed() < 0.95;
            gone = s.exposed() < 0.01;
        });
        if (stage == 0) {
            if (!afloat && since < 1200) {
                since = 0;
                return false;
            }
            if (since < 120) return false;
            stage = 1;
            since = 0;
            server(level -> {
                Config.VELOCIDAD.set(1.6);
                // Una brecha larga en una banda, cerca de proa: se hunde de cabeza y escorado.
                for (int z = 52; z < 62; z++) for (int y = 1; y < 4; y++) level.setBlock(hull.inPlot(6 + half(z), y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            return false;
        }
        check();
        if (since % 60 == 10) {
            int n = shots;
            server(level -> {
                Vector3d at = hull.world(6, 8, n % 2 == 0 ? 48 : 30), from = new Vector3d(at.x + (n % 4 < 2 ? 21 : 12), Math.max(at.y, TOP) + (n % 4 < 2 ? 9 : 6), at.z + (n % 4 < 2 ? -13 : 9));
                aim(level, from, at);
            });
        }
        if (since % 60 == 50) shot(mc, String.format("w%02d", shots++));
        if (gone && since % 60 == 55 || shots >= 34) {
            Hundimiento.LOG.info("[prueba] cascadas dibujadas {}, en el aire {}, que aparecen o se van de golpe {}", seen, floating, popped);
            return true;
        }
        return false;
    }

    /** Ninguna puede empezar por encima del agua de la que sale, ni encenderse o apagarse de un tick a otro. */
    private static void check() {
        java.util.Map<Long, Float> now = new java.util.HashMap<>();
        for (ClientShip ship : ClientShips.all()) for (var e : ship.streams.entrySet()) {
            Stream s = e.getValue();
            if (!s.shown()) continue;
            seen++;
            now.put(e.getKey(), s.strength);
            double top = ship.surface(s.jet.from());
            for (int i = 0; i <= s.columns; i++) if (s.y[i * Stream.ROWS] > top + 0.35) {
                floating++;
                break;
            }
            Float before = BEFORE.get(e.getKey());
            if (Math.abs(s.strength - (before == null ? 0 : before)) > 0.45f) popped++;
        }
        for (var e : BEFORE.entrySet()) if (!now.containsKey(e.getKey()) && e.getValue() > 0.45f) popped++;
        BEFORE.clear();
        BEFORE.putAll(now);
    }
}
