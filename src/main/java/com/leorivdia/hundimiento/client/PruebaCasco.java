package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.PruebaLana;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;
import static com.leorivdia.hundimiento.prueba.PruebaLana.LX;
import static com.leorivdia.hundimiento.prueba.PruebaLana.LY;
import static com.leorivdia.hundimiento.prueba.PruebaLana.LZ;
import static com.leorivdia.hundimiento.prueba.PruebaLana.TOP;

/** Las mismas vistas que las capturas de un jugador: un casco abierto con el suelo a ras del mar, como navega con cubierta, como se hunde y como queda el pecio. */
final class PruebaCasco {
    private static volatile Prueba.Hull half, hull;
    private static volatile double roll = Double.NaN, pitch, rocking;
    private static volatile Prueba.Hull held;
    private static volatile java.util.function.Supplier<Vector3d[]> view;
    private static volatile int broke, rested;
    private static int mark, phase;

    private PruebaCasco() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (!Double.isNaN(roll)) server(level -> {
            hold(level);
            Vector3d[] v = view.get();
            aim(level, v[0], v[1]);
        });
        switch (tick) {
            case 20 -> server(level -> {
                level.setDayTime(3000);
                Config.OLEAJE.set(0.0);
                Prueba.deep(level, 0, 0, 110, 120, TOP, true);
                PruebaLana.survey(level, 0, 110, 120);
                half = Prueba.build(level, new BlockPos(20, TOP - 1, 32), LX, LY, LZ, (x, y, z) -> PruebaLana.shape(x, y, z, false, true));
                hull = Prueba.build(level, new BlockPos(70, TOP - 1, 32), LX, LY, LZ, (x, y, z) -> PruebaLana.shape(x, y, z, false, false));
                aim(level, half.world(4.5, 14, LZ + 8), half.world(4.5, 1, 30));
            });
            case 400 -> pose(half, -3, 0.35, () -> new Vector3d[]{half.world(3, 6.3, LZ - 5), half.world(5.4, 1, LZ - 24)});
            case 470 -> shot(mc, "c01-a-medio-construir");
            case 475 -> pose(half, 3, 0.35, () -> new Vector3d[]{half.world(5.2, 11.6, LZ - 13), half.world(4.6, 1, LZ - 5)});
            case 530 -> shot(mc, "c02-proa-con-refuerzos");
            case 535 -> pose(hull, 3, 0.35, () -> new Vector3d[]{hull.world(5.2, 11.6, LZ - 13), hull.world(4.6, 1, LZ - 5)});
            case 590 -> shot(mc, "c03-proa");
            case 592 -> pose(hull, 0.8, 0.5, () -> new Vector3d[]{hull.world(4.5, 12.5, 40), hull.world(4.5, 1, 26)});
            case 650 -> shot(mc, "c04-desde-arriba");
            case 652 -> pose(hull, 0.3, 1.2, () -> new Vector3d[]{hull.world(4.5, 2.7, 50), hull.world(4.5, 1.2, 20)});
            case 710 -> {
                shot(mc, "c05-dentro-a-ras");
                // Un tercio de la bodega con agua y el barco dando bandazos: el agua tiene que ir de un lado a otro con retraso.
                pose(hull, 0, 0.6, () -> new Vector3d[]{hull.world(4.5, 7.4, 46), hull.world(4.5, 2, 24)});
                server(level -> {
                    var sim = ShipManager.get(level, hull.body()).sim();
                    for (int r = 1; r <= sim.layout.roomCount; r++) sim.changeWater(r, 0.28 * sim.layout.roomCells[r]);
                });
                rocking = 9;
            }
            case 830 -> shot(mc, "c05-chapoteo-1");
            case 855 -> shot(mc, "c05-chapoteo-2");
            case 880 -> shot(mc, "c05-chapoteo-3");
            case 905 -> {
                shot(mc, "c05-chapoteo-4");
                rocking = 0;
                roll = Double.NaN;
                server(level -> {
                    var sim = ShipManager.get(level, hull.body()).sim();
                    for (int r = 1; r <= sim.layout.roomCount; r++) sim.changeWater(r, -sim.water[r]);
                    Config.OLEAJE.set(3.3);
                    half.body().markRemoved();
                    for (int z = 0; z < LZ; z++) for (int x = 0; x < LX; x++) {
                        BlockState state = PruebaLana.shape(x, LY - 2, z, true, false);
                        if (state != null && state.is(BlockTags.PLANKS)) level.setBlock(hull.inPlot(x, LY - 2, z), state, Block.UPDATE_ALL);
                    }
                    aim(level, hull.world(-16, 14, LZ + 14), hull.world(4.5, 5, 38));
                });
            }
            case 1240 -> server(level -> aim(level, hull.world(-16, 14, LZ + 14), hull.world(4.5, 5, 38)));
            case 1270 -> {
                shot(mc, "c06-con-cubierta");
                server(level -> {
                    Hundimiento.LOG.info("[prueba] con cubierta: escora {}, {}", hull.list(), ShipManager.get(level, hull.body()).wreckState());
                    ShipManager.get(level, hull.body()).backbone().force();
                });
            }
            default -> {
            }
        }
        if (tick < 1290) return false;
        if (broke == 0) {
            mark = tick;
            if (tick % 5 == 0) server(level -> {
                if (!ShipManager.SPLITS.isEmpty()) broke = 1;
            });
            return tick > 3500;
        }
        if (phase != broke) {
            phase = broke;
            mark = tick;
        }
        int step = tick - mark;
        // Mientras se hunde, desde el agua y de cerca.
        if (broke == 1) {
            if (step % 80 == 20) server(level -> {
                level.players().forEach(p -> p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20000)));
                List<Ship> all = pieces(level);
                if (all.isEmpty()) return;
                Ship one = all.get((step / 80) % all.size());
                // De frente al extremo roto, un poco de lado.
                Vector3d[] end = one.torn();
                if (end != null) {
                    Vector3d from = new Vector3d(end[0]).fma(17, end[1]).add(step / 80 % 4 < 2 ? 9 : -9, 4, 0);
                    from.y = Math.min(from.y, TOP - 1.5);
                    aim(level, from, end[0]);
                }
                boolean done = true;
                for (Ship p : all) done &= p.isResting();
                if (done && all.size() > 1) broke = 2;
                Hundimiento.LOG.info("[prueba] a los {} s: {}", step / 20, one.wreckState());
            });
            if (step % 80 == 60 && step < 1300) shot(mc, "c07-bajo-el-agua-" + step / 80);
            if (step > 4200) broke = 2;
            return false;
        }
        for (int k = 0; k < 8; k++) {
            int n = k;
            if (step == 60 + 50 * k) server(level -> {
                List<Ship> all = pieces(level);
                if (all.isEmpty()) return;
                Ship one = all.get(n / 4 % all.size());
                if (n % 4 == 0) PruebaLana.inspect(level, one);
                Vector3d c = new Vector3d(one.body.logicalPose().position()), side = new Vector3d(n % 4 == 0 ? 20 : n % 4 == 1 ? -20 : n % 4 == 2 ? 4 : -6, n % 4 == 3 ? 20 : 5, n % 4 == 2 ? 26 : n % 4 == 3 ? 8 : 8);
                aim(level, new Vector3d(c).add(side), c);
            });
            if (step == 95 + 50 * k) shot(mc, "c08-pecio-" + k);
        }
        return step > 470;
    }

    private static List<Ship> pieces(ServerLevel level) {
        List<Ship> out = new ArrayList<>();
        for (Ship p : ShipManager.ships(level)) {
            double n = 0;
            if (p.sim() != null) for (float b : p.sim().layout.solids.blocks) n += b;
            if (n > 300) out.add(p);
        }
        return out;
    }

    /** Fija el barco con el suelo de la bodega a ras del mar y un poco tumbado, y despues coloca la camara. */
    private static void pose(Prueba.Hull which, double list, double trim, java.util.function.Supplier<Vector3d[]> from) {
        held = which;
        view = from;
        pitch = trim;
        roll = list;
    }

    private static void hold(ServerLevel level) {
        Prueba.Hull h = held;
        if (h == null || Double.isNaN(roll) || h.body().isRemoved()) return;
        Pose3dc pose = h.body().logicalPose();
        Quaterniond turn = new Quaterniond().rotateZ(Math.toRadians(-roll - rocking * Math.sin(level.getGameTime() * 2 * Math.PI / 100))).rotateX(Math.toRadians(pitch));
        BlockPos o = h.inPlot(0, 0, 0);
        Vector3d arm = turn.transform(new Vector3d(o.getX() + 4.5, o.getY() + 1, o.getZ() + LZ / 2.0).sub(pose.rotationPoint()));
        Vector3d at = new Vector3d(h.corner().getX() + 4.5, TOP + 8 / 9.0 - 0.03, h.corner().getZ() + LZ / 2.0).sub(arm);
        var physics = SubLevelPhysicsSystem.require(level);
        var handle = physics.getPhysicsHandle(h.body());
        handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), handle.getAngularVelocity(new Vector3d()).negate());
        physics.getPipeline().teleport(h.body(), at, turn);
    }
}
