package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static com.leorivdia.hundimiento.prueba.Prueba.FLOOR;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;

/** No aprueba ni suspende: mide lo que hace un barco y lo pone al lado de lo que dan las formulas de los barcos de verdad. */
final class PruebaMedidas {
    private static final int LX = 15, LY = 13, LZ = 100, TOP = FLOOR + 110, MID = LX / 2;
    private static int tick;
    private static final List<Probe> PROBES = new ArrayList<>();

    private PruebaMedidas() {
    }

    private static int width(int z) {
        int k = LZ - 1 - z;
        if (z < 0 || k < 0) return -1;
        return Math.min(MID, Math.min(1 + k * 2 / 5, 3 + z));
    }

    private static @Nullable BlockState shape(int x, int y, int z, boolean loaded) {
        int w = width(z), off = Math.abs(x - MID);
        if (off > w) return null;
        boolean side = off == w || off > width(z - 1) || off > width(z + 1);
        if (loaded && y < 2 && !side && off < 5) return Blocks.IRON_BLOCK.defaultBlockState();
        if (y == 0 || side) return (y < 5 ? Blocks.RED_WOOL : y < 11 ? Blocks.BLACK_WOOL : Blocks.WHITE_WOOL).defaultBlockState();
        if (y == LY - 2) return Blocks.OAK_PLANKS.defaultBlockState();
        if (y < 8 && z % 14 == 0) return Blocks.GRAY_WOOL.defaultBlockState();
        return null;
    }

    static boolean run(MinecraftServer server, ServerLevel level) {
        tick++;
        if (tick == 1) {
            Config.OLEAJE.set(0.0);
            Prueba.deep(level, 0, 0, 100, 500, TOP, true);
            PROBES.add(new Probe("lana", build(level, new BlockPos(16, TOP - 2, 14), LX, LY, LZ, (x, y, z) -> shape(x, y, z, false))));
            PROBES.add(new Probe("lastrado", build(level, new BlockPos(66, TOP - 6, 14), LX, LY, LZ, (x, y, z) -> shape(x, y, z, true))));
            server.tickRateManager().requestGameToSprint(14000);
            return false;
        }
        boolean done = tick > 400;
        for (Probe p : PROBES) done &= p.step(level);
        return done || tick > 15000;
    }

    private static final class Probe {
        private final String name;
        private final Hull hull;
        private final List<Double> peaks = new ArrayList<>();
        private double before, older, start, top, fastest, water;
        private Vector3d from;
        private int opened, under, touched, half, tenth;

        private Probe(String name, Hull hull) {
            this.name = name;
            this.hull = hull;
        }

        private void say(String line) {
            log(name + ": " + line);
        }

        private boolean step(ServerLevel level) {
            Ship s = ShipManager.get(level, hull.body());
            if (tick < 300 || s == null || s.sim() == null) return tick > 15000;
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(hull.body());
            double g = DimensionPhysicsData.getGravity(level).length(), mass = hull.body().getMassTracker().getMass(), now = tick / 20.0;
            if (tick == 300) {
                double draft = TOP + 1 - hull.world(MID + 0.5, 0, LZ / 2.0).y, area = 0, inertia = 0;
                for (int z = 0; z < LZ; z++) {
                    double b = 2 * width(z) + 1;
                    area += b;
                    inertia += b * b * b / 12;
                }
                double volume = area * draft, kg = hull.body().getMassTracker().getCenterOfMass().y() - hull.inPlot(0, 0, 0).getY(), gm = draft / 2 + inertia / volume - kg;
                say("gravedad " + num(g) + ", masa " + num(mass) + ", calado " + num(draft) + ", desplaza " + num(volume) + " m3");
                say("KG " + num(kg) + ", BM " + num(inertia / volume) + ", GM " + num(gm) + ": un barco asi se mece cada " + num(2 * Math.PI * 0.4 * LX / Math.sqrt(9.81 * Math.max(0.01, gm))) + " s");
                handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(0, 0, 0.25));
            }
            if (tick > 300 && tick < 1200) {
                double at = hull.list();
                if (before != 0 && (before - older) * (at - before) < 0 && Math.abs(before) > 0.05) {
                    peaks.add(now - 0.05);
                    peaks.add(before);
                }
                older = before;
                before = at;
            }
            if (tick == 1200) {
                StringBuilder b = new StringBuilder("balanceo: ");
                for (int i = 0; i + 1 < peaks.size() && i < 24; i += 2) b.append(num(peaks.get(i) - 15)).append(" s ").append(num(peaks.get(i + 1))).append(" grados, ");
                say(b.toString());
                handle.addLinearAndAngularVelocity(new Vector3d(0, 0, 9), new Vector3d());
                from = hull.world(MID, 0, LZ / 2.0);
                start = now;
            }
            if (tick > 1200 && tick < 1204) say(s.motionReport());
            if (tick > 1203 && tick < 2700) {
                double v = handle.getLinearVelocity(new Vector3d()).z;
                double far = hull.world(MID, 0, LZ / 2.0).distance(from);
                if (half == 0 && v < 4.5) {
                    half = tick;
                    say("sin motor, pierde la mitad de la velocidad en " + num(now - start) + " s y " + num(far) + " m, " + num(far / LZ) + " esloras");
                }
                if (tenth == 0 && v < 0.9) {
                    tenth = tick;
                    say("y casi se para en " + num(now - start) + " s y " + num(far) + " m, " + num(far / LZ) + " esloras");
                }
            }
            if (tick == 2700) {
                say("a los " + num(now - start) + " s va a " + num(handle.getLinearVelocity(new Vector3d()).z) + " m/s y ha recorrido " + num(hull.world(MID, 0, LZ / 2.0).distance(from)));
                Vector3d stop = handle.getLinearVelocity(new Vector3d()).negate();
                handle.addLinearAndAngularVelocity(stop, new Vector3d());
                // Un boquete de un bloque en el fondo.
                level.setBlock(hull.inPlot(MID, 0, 50), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(hull.inPlot(MID, 1, 50), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            if (tick == 2740) water = s.sim().totalWater();
            if (tick == 2840) {
                double deep = TOP + 1 - hull.world(MID, 0.5, 50.5).y, real = 0.6 * Math.sqrt(2 * 9.81 * Math.max(0, deep));
                say("por un agujero de 1 m2 a " + num(deep) + " m entran " + num((s.sim().totalWater() - water) / 5) + " m3/s; por la formula del desague, " + num(real) + " m3/s (velocidad de inundacion " + Config.VELOCIDAD.get() + ")");
                opened = tick;
                for (int z = 8; z < LZ - 12; z += 14) for (int x = MID - 1; x <= MID + 1; x++) for (int y = 0; y < 2; y++) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            if (tick <= 2840) return false;
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            double y = hull.world(MID, LY / 2.0, LZ / 2.0).y;
            if (touched == 0 && (under == 0 ? tick % 600 == 0 : tick % 20 == 0)) {
                say(num((tick - opened) / 20.0) + " s: " + s.motionReport() + "; agua " + num(s.sim().totalWater()) + " de " + s.sim().layout.totalRoomCells() + ", trimado " + num(hull.trim()) + ", escora " + num(hull.list()) + ", baja a " + num(-v.y) + " m/s, a " + num(TOP + 1 - y) + " m");
            }
            if (name.equals("lastrado") && touched == 0 && tick % 1200 == 0) say(s.roomReport());
            if (under == 0 && s.exposed() < 0.01) {
                under = tick;
                top = y;
                say("tarda en desaparecer " + num((under - opened) / 20.0) + " s con " + 3 * ((LZ - 21) / 14 + 1) + " m2 abiertos");
            }
            if (under > 0 && touched == 0) {
                fastest = Math.max(fastest, -v.y);
                if (s.landings() > 0) {
                    touched = tick;
                    say("cae " + num(top - y) + " m en " + num((touched - under) / 20.0) + " s; lo mas rapido, " + num(fastest) + " m/s. La proa del Titanic, casi tres veces mas larga, llego a unos 10 o 15 m/s");
                }
            }
            return touched > 0 && tick > touched + 400;
        }
    }
}
