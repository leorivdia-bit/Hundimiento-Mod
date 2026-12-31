package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static com.leorivdia.hundimiento.prueba.Prueba.FLOOR;
import static com.leorivdia.hundimiento.prueba.Prueba.box;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;

/** Cascos que nadie dibujaria en un manual: balsas, botes de diez bloques, catamaranes, submarinos, torres y rosquillas. Ninguno puede volverse loco. */
final class PruebaRaros {
    private static final int TOP = FLOOR + 50;
    private static final List<Odd> ALL = new ArrayList<>();
    private static int tick;

    private PruebaRaros() {
    }

    private static final class Odd {
        final String name;
        final Prueba.Hull hull;
        final boolean floats;
        double fastest, spin, lean, highest = -1e9;
        boolean crazy, gone;
        double calm, turn;

        Odd(String name, Prueba.Hull hull, boolean floats) {
            this.name = name;
            this.hull = hull;
            this.floats = floats;
        }
    }

    private static void add(ServerLevel level, String name, int x, int z, int lx, int ly, int lz, int deep, boolean floats, Prueba.Shape shape) {
        ALL.add(new Odd(name, build(level, new BlockPos(x, TOP + 1 - deep, z), lx, ly, lz, shape), floats));
    }

    static boolean run(MinecraftServer server, ServerLevel level) {
        tick++;
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState(), wool = Blocks.WHITE_WOOL.defaultBlockState(), glass = Blocks.GLASS.defaultBlockState();
        if (tick == 1) {
            Config.OLEAJE.set(1.0);
            Prueba.deep(level, 0, 0, 200, 90, TOP, true);
            add(level, "balsa de 25", 4, 4, 5, 1, 5, 1, true, (i, j, k) -> planks);
            add(level, "bote de 11", 14, 4, 3, 2, 5, 1, true, (i, j, k) -> j == 0 ? k > 0 && k < 4 && i == 1 ? planks : null : (i != 1 || k == 0 || k == 4) && !(i != 1 && (k == 0 || k == 4)) ? planks : null);
            add(level, "dos bloques", 22, 4, 1, 1, 2, 1, true, (i, j, k) -> planks);
            add(level, "catamaran", 28, 4, 13, 6, 27, 2, true, (i, j, k) -> j == 5 ? planks : i < 3 ? box(i, j, k, 3, 6, 27, wool) : i > 9 ? box(i - 10, j, k, 3, 6, 27, wool) : null);
            add(level, "submarino", 46, 4, 7, 7, 29, 5, true, (i, j, k) -> {
                int di = Math.abs(i - 3), dj = Math.abs(j - 3);
                if (di + dj > 4) return null;
                return di == 3 || dj == 3 || di + dj == 4 || k == 0 || k == 28 ? planks : j == 1 && k > 4 && k < 24 && di < 2 ? iron : null;
            });
            add(level, "torre alta", 58, 4, 7, 26, 7, 4, true, (i, j, k) -> box(i, j, k, 7, 26, 7, wool) != null ? wool : j < 3 ? iron : null);
            add(level, "casco en L", 70, 4, 21, 6, 27, 2, true, (i, j, k) -> i < 8 ? i == 7 && k > 0 && k < 8 && j > 0 && j < 5 ? null : box(i, j, k, 8, 6, 27, planks) : k < 9 ? box(i - 7, j, k, 14, 6, 9, planks) : null);
            add(level, "rosquilla", 96, 4, 21, 6, 21, 2, true, (i, j, k) -> {
                int a = Math.max(Math.abs(i - 10), Math.abs(k - 10));
                return a < 5 ? null : a == 10 || a == 5 || j == 0 || j == 5 ? planks : null;
            });
            add(level, "caja de cristal", 122, 4, 9, 9, 9, 3, false, (i, j, k) -> box(i, j, k, 9, 9, 9, glass));
            add(level, "gabarra abierta", 136, 4, 11, 5, 31, 2, true, (i, j, k) -> j == 4 && i > 0 && i < 10 && k > 0 && k < 30 ? null : box(i, j, k, 11, 5, 31, planks));
            add(level, "lingote", 152, 4, 5, 5, 5, 1, false, (i, j, k) -> iron);
            add(level, "aguja de 60", 162, 4, 3, 3, 60, 1, true, (i, j, k) -> wool);
            add(level, "plato", 4, 40, 25, 2, 25, 1, true, (i, j, k) -> (i - 12) * (i - 12) + (k - 12) * (k - 12) < 150 ? j == 0 || (i - 12) * (i - 12) + (k - 12) * (k - 12) > 120 ? planks : null : null);
            add(level, "todo vallas", 36, 40, 7, 4, 7, 1, true, (i, j, k) -> j == 0 ? planks : Blocks.OAK_FENCE.defaultBlockState());
            add(level, "laberinto", 50, 40, 21, 13, 41, 6, true, (i, j, k) -> box(i, j, k, 21, 13, 41, planks) != null || j % 4 == 0 && (i + k) % 7 != 3 || i % 5 == 0 && (j + k) % 5 != 2 || k % 5 == 0 && (i + j) % 6 != 1 ? planks : null);
            server.tickRateManager().requestGameToSprint(9000);
            return false;
        }
        if (tick < 40) return false;
        for (Odd o : ALL) {
            if (o.hull.body().isRemoved()) {
                if (!o.gone) log(o.name + ": desaparece en el tick " + tick);
                o.gone = true;
                continue;
            }
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(o.hull.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d()), w = handle.getAngularVelocity(new Vector3d());
            var p = o.hull.body().logicalPose().position();
            o.crazy |= !v.isFinite() || !w.isFinite() || p.y() > TOP + 40 || p.x() < -5 || p.x() > 206 || p.z() < -5 || p.z() > 96;
            o.fastest = Math.max(o.fastest, v.length());
            o.spin = Math.max(o.spin, w.length());
            if (tick > 700 && tick < 900) {
                o.calm = Math.max(o.calm, v.length());
                o.turn = Math.max(o.turn, w.length());
            }
        }
        if (tick == 900) {
            for (Odd o : ALL) {
                Ship s = o.gone ? null : ShipManager.get(level, o.hull.body());
                double y = o.gone ? 0 : o.hull.body().logicalPose().position().y() - TOP - 1;
                Vector3d up = o.gone ? new Vector3d(0, 1, 0) : o.hull.body().logicalPose().orientation().transform(new Vector3d(0, 1, 0));
                log(o.name + ": a flote, centro a " + num(y) + ", inclinado " + num(Math.toDegrees(Math.acos(Math.min(1, up.y)))) + ", se mueve a " + num(o.calm) + " m/s y gira a " + num(Math.toDegrees(o.turn)) + " grados/s, "
                        + (s == null || s.sim() == null ? "sin salas" : s.sim().layout.roomCount + " salas, agua " + num(s.sim().totalWater())));
                check(!o.crazy && !o.gone, o.name + " no se vuelve loco");
                if (o.floats) check(y > -9 && o.calm < 0.6 && o.turn < 0.25, o.name + " flota tranquilo");
            }
            // Y ahora, agujeros en el fondo de todos.
            for (Odd o : ALL) {
                o.fastest = o.spin = 0;
                if (o.gone) continue;
                for (int i = 1; i < o.hull.lx(); i += 3) for (int k = 1; k < o.hull.lz(); k += 5) for (int j = 0; j < 2; j++) level.setBlock(o.hull.inPlot(i, j, k), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (tick == 5200) {
            for (Odd o : ALL) {
                Ship s = o.gone ? null : ShipManager.get(level, o.hull.body());
                log(o.name + ": agujereado, lo mas rapido " + num(o.fastest) + " m/s, giro " + num(Math.toDegrees(o.spin)) + " grados/s; " + (s == null ? "ya no esta" : s.wreckState()));
                check(!o.crazy, o.name + " agujereado no se vuelve loco");
                check(o.fastest < 16 && o.spin < 6, o.name + " ni sale disparado ni da vueltas sin parar");
            }
            return true;
        }
        return false;
    }
}
