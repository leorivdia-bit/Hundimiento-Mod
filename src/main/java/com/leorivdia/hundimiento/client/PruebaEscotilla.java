package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/**
 * Lo que fallaba en las capturas del jugador: una bodega que se llena por debajo de una cubierta con una trampilla de rejas, otra con una maciza que se rompe, una ventana
 * entre dos salas con el agua a un lado, y un boquete en el fondo visto desde arriba.
 */
final class PruebaEscotilla {
    private static final int TOP = -3, LX = 21, LY = 16, LZ = 46, WALL = 26, DECK = 5;
    private static volatile Prueba.Hull hull;
    private static volatile boolean afloat;
    private static int since, stage, shots, step;

    /** Tick, desde donde y hacia donde se mira en coordenadas del barco, y que se hace o como se llama la foto. */
    private record Step(int at, double[] eye, double[] look, String what) {
    }

    private static final double[] REJA = {10.5, 7.9, 8.5}, A = {10.5, 5.5, 13.5}, TAPA = {10.5, 7.9, 30.5}, B = {10.5, 5.5, 35.5}, VENTANA = {12.5, 7.6, 33.5}, V = {10.5, 7.5, 26.5};
    private static final double[] FUERA = {31, 20, -9}, F = {12, 7, 9};
    private static final Step[] STEPS = {
            new Step(20, REJA, A, "e00-reja-seca"),
            new Step(24, REJA, A, "proa"), new Step(50, REJA, A, "e01-reja"), new Step(60, REJA, A, "proa"), new Step(100, REJA, A, "e02-reja"), new Step(110, REJA, A, "proa"), new Step(150, REJA, A, "e03-reja-llena"),
            new Step(155, REJA, A, "rompe proa"), new Step(175, REJA, A, "e04-reja-rebosa"), new Step(200, REJA, A, "e05-reja-rebosa"), new Step(260, REJA, A, "e06-reja-rebosa"),
            new Step(265, TAPA, B, "popa"), new Step(270, TAPA, B, "popa"), new Step(275, TAPA, B, "rompe popa"), new Step(330, TAPA, B, "e10-tapa-cerrada"), new Step(335, TAPA, B, "tapa"), new Step(338, TAPA, B, "e11-tapa-rota"),
            new Step(344, TAPA, B, "e12-tapa-rota"), new Step(354, TAPA, B, "e13-tapa-rota"), new Step(370, TAPA, B, "e14-tapa-rota"), new Step(400, TAPA, B, "e15-tapa-rota"), new Step(440, TAPA, B, "e16-tapa-rota"),
            new Step(445, VENTANA, V, "sala"), new Step(490, VENTANA, V, "e20-ventana"), new Step(495, VENTANA, V, "cristal"), new Step(499, VENTANA, V, "e21-ventana-rota"), new Step(510, VENTANA, V, "e22-ventana-rota"),
            new Step(540, VENTANA, V, "e23-ventana-rota"),
            new Step(550, FUERA, F, "e30-antes"), new Step(552, FUERA, F, "boquete"), new Step(558, FUERA, F, "e31-boquete"), new Step(575, FUERA, F, "e32-boquete"), new Step(620, FUERA, F, "e33-boquete"),
            new Step(660, new double[]{4, 24, -9}, F, "e34-boquete")};

    private PruebaEscotilla() {
    }

    private static BlockState shape(int x, int y, int z) {
        boolean side = x == 0 || x == LX - 1 || z == 0 || z == LZ - 1;
        if (y < 1) return Blocks.IRON_BLOCK.defaultBlockState();
        if (side) return y < LY ? (y < 4 ? Blocks.RED_WOOL : Blocks.LIGHT_GRAY_WOOL).defaultBlockState() : null;
        if (z == WALL && y < 10) return y == 7 && x >= 9 && x <= 11 ? Blocks.GLASS.defaultBlockState() : Blocks.LIGHT_GRAY_WOOL.defaultBlockState();
        if (y == DECK) {
            if (x == 10 && z == 13) return Blocks.BAMBOO_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.NORTH);
            if (x == 10 && z == 35) return Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.NORTH);
            return Blocks.BIRCH_PLANKS.defaultBlockState();
        }
        // Techo con dos patios abiertos para que salga el aire.
        if (y == 9) return z > 17 && z < 22 && x > 13 || z > 38 && z < 43 && x > 13 ? null : Blocks.BIRCH_PLANKS.defaultBlockState();
        return null;
    }

    private static void act(net.minecraft.server.level.ServerLevel level, String what) {
        Ship s = ShipManager.get(level, hull.body());
        switch (what) {
            case "rompe proa" -> {
                for (int z = 4; z < 7; z++) for (int y = 1; y < 3; y++) level.setBlock(hull.inPlot(0, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            case "rompe popa" -> {
                for (int z = 41; z < 44; z++) level.setBlock(hull.inPlot(0, 3, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            case "proa" -> s.pourWater(hull.inPlot(10, 3, 12), 19 * 25 * 4 * 0.36, false);
            case "popa" -> s.pourWater(hull.inPlot(10, 3, 30), 19 * 19 * 4 * 0.6, false);
            case "tapa" -> level.destroyBlock(hull.inPlot(10, DECK, 35), false);
            case "sala" -> s.pourWater(hull.inPlot(10, 7, 20), 19 * 25 * 2.6, false);
            case "cristal" -> {
                for (int x = 9; x < 12; x++) level.destroyBlock(hull.inPlot(x, 7, WALL), false);
            }
            case "boquete" -> {
                for (int x = 9; x < LX; x++) for (int z = 0; z < 15; z++) for (int y = 0; y < 10; y++) if (x > 11 + (z * 7 % 3) && z < 12 + (x * 5 % 4)) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            default -> {
            }
        }
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            Config.PUERTAS_CEDEN.set(false);
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 80, 110, TOP, true);
            hull = Prueba.build(level, new BlockPos(28, TOP - 5, 28), LX, LY, LZ, PruebaEscotilla::shape);
            aim(level, new Vector3d(64, 12, 30), new Vector3d(38, TOP, 50));
        });
        if (tick < 60) return false;
        since++;
        if (tick % 10 == 0) server(level -> {
            Ship s = hull == null ? null : ShipManager.get(level, hull.body());
            if (s == null || s.sim() == null) return;
            afloat = s.exposed() < 0.95;
            if (stage == 1 && tick % 40 == 0) Hundimiento.LOG.info("[prueba] {}: cubierta a {} del mar, {}", since, String.format(java.util.Locale.ROOT, "%.2f", hull.world(10, DECK, 20).y - TOP - 0.9), s.roomReport());
        });
        if (stage == 0) {
            if (!afloat && since < 1200 || since < 160) return false;
            stage = 1;
            since = 0;
            return false;
        }
        if (step >= STEPS.length) return since > STEPS[STEPS.length - 1].at + 5;
        Step now = STEPS[step];
        if (tick % 3 == 0) server(level -> aim(level, hull.world(now.eye[0], now.eye[1], now.eye[2]), hull.world(now.look[0], now.look[1], now.look[2])));
        if (since < now.at) return false;
        step++;
        if (now.what.startsWith("e")) shot(mc, now.what);
        else server(level -> act(level, now.what));
        return false;
    }
}
