package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.Hulls;
import com.leorivdia.hundimiento.prueba.Prueba;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** La proa de un transatlantico de los de remaches, quieta en el agua y con luz de sol: para juzgar los bloques del casco de lejos, de cerca y de refilon. */
final class PruebaAcero {
    private static final int TOP = Prueba.FLOOR + 32, X = 40, Z = 24, LONG = 78, HALF = 9, KEEL = TOP - 7, DECK = TOP + 11;
    private static final double[][] VIEWS = {
            {X - 34, TOP + 9, Z + 2, X, TOP + 3, Z + 34}, {X - 23, TOP + 4, Z + 46, X - 9, TOP + 3.5, Z + 46}, {X - 13.2, TOP + 5, Z + 47, X - 9, TOP + 4.2, Z + 47.6},
            {X - 10.6, TOP + 5.5, Z + 34, X - 9.6, TOP + 5, Z + 60}, {X - 8, TOP + 2, Z - 9, X, TOP + 8, Z + 8}, {X - 11.5, TOP + 9.4, Z + 60, X - 9, TOP + 8.6, Z + 56}};
    private static final String[] NAMES = {"entero", "costado", "de-cerca", "de-refilon", "proa", "blanco-de-cerca"};
    private static volatile double[] now = VIEWS[0];

    private PruebaAcero() {
    }

    private static int half(int y, int z) {
        double high = (double) (y - KEEL) / (DECK - KEEL), sharp = 30 - 9 * high, t = Math.min(1, (z + 0.5 - 4 * (1 - high) * 0.6) / sharp);
        if (t <= 0) return -1;
        double b = HALF * Math.pow(Math.sin(t * Math.PI / 2), 0.85);
        if (y < KEEL + 3) b -= (KEEL + 3 - y) * 1.1 * Math.min(1, t + 0.4);
        return b < 0 ? -1 : (int) Math.round(b);
    }

    private static BlockState skin(int y) {
        return Hulls.get(Hulls.Style.REMACHADA, y < TOP - 1 ? DyeColor.RED : y == TOP - 1 ? DyeColor.WHITE : y < DECK - 4 ? DyeColor.BLACK : y == DECK - 4 ? DyeColor.YELLOW : DyeColor.WHITE).defaultBlockState();
    }

    private static void build(ServerLevel level) {
        for (int cx = 0; cx < 6; cx++) for (int cz = -1; cz < 8; cz++) level.setChunkForced(cx, cz, true);
        for (int z = 0; z < LONG; z++) for (int y = KEEL; y <= DECK; y++) {
            int b = half(y, z);
            for (int x = -b; x <= b; x++) {
                boolean out = Math.abs(x) == b || y == KEEL || z == LONG - 1 || half(y, z - 1) < Math.abs(x) || y > KEEL && half(y - 1, z) < Math.abs(x);
                BlockState s = out ? skin(y) : y == DECK - 1 ? Hulls.get(Hulls.Style.TECA, null).defaultBlockState() : Blocks.AIR.defaultBlockState();
                boolean port = out && Math.abs(x) == b && b > 5 && (y == TOP + 2 || y == TOP + 5 || y == DECK - 2) && z % 5 == 2;
                if (port) s = Blocks.BLACK_STAINED_GLASS.defaultBlockState();
                if (y == DECK && !out) continue;
                level.setBlock(new BlockPos(X + x, y, Z + z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            // La cara de babor mira al sol de media manana.
            level.setDayTime(8200);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 90, 122, TOP, true);
            build(level);
        });
        if (tick < 60) return false;
        int k = Math.min(VIEWS.length * 2 - 1, (tick - 60) / 80), step = (tick - 60) % 80;
        now = VIEWS[k % VIEWS.length];
        if (tick % 2 == 0) server(level -> aim(level, new Vector3d(now[0], now[1], now[2]), new Vector3d(now[3], now[4], now[5])));
        if (tick == 60 + 80 * VIEWS.length) server(level -> level.setDayTime(11900));
        if (step == 76 && tick < 60 + 160 * VIEWS.length) shot(mc, "a" + (k < VIEWS.length ? "1" : "2") + k % VIEWS.length + "-" + NAMES[k % VIEWS.length] + (k < VIEWS.length ? "-dia" : "-tarde"));
        return tick > 60 + 160 * VIEWS.length + 10;
    }
}
