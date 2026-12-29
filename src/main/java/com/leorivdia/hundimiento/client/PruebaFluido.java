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

/** Un barco escorado al que le entra agua en la bodega: tiene que subir por la escotilla, correr por la cubierta hasta el costado y amontonarse alli. */
final class PruebaFluido {
    private static final int TOP = -3, LX = 13, LY = 11, LZ = 64;
    private static volatile Prueba.Hull hull;
    private static volatile boolean afloat;
    private static int since, stage, shots, upper;
    private static double arrived = -1, first = -1;

    private PruebaFluido() {
    }

    private static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 6), bow = LZ - 1 - z, w = Math.min(6, Math.min(bow / 2 + 1, z / 2 + 2));
        if (off > w) return null;
        boolean rim = off == w || z == 0 || z == LZ - 1 || off > Math.min(6, Math.min((bow + 1) / 2 + 1, z / 2 + 2)) || off > Math.min(6, Math.min(bow / 2 + 1, (z - 1) / 2 + 2)) || off > Math.min(6, Math.min((bow - 1) / 2 + 1, z / 2 + 2));
        if (rim || y == 0) return (y < 3 ? Blocks.RED_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
        if (y == 5) return off < 2 && z >= 20 && z <= 22 ? null : Blocks.OAK_PLANKS.defaultBlockState();
        if (y == LY - 1) return (z % 8 == 4 && off == 2 ? Blocks.SEA_LANTERN : Blocks.SPRUCE_PLANKS).defaultBlockState();
        // Peso a una banda, para que escore.
        if (y == 1 && x == 10 && z > 10 && z < 50 && z % 3 != 0) return Blocks.IRON_BLOCK.defaultBlockState();
        return null;
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            Config.LASTRE.set(false);
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 70, 120, TOP, true);
            hull = Prueba.build(level, new BlockPos(28, TOP - 2, 28), LX, LY, LZ, PruebaFluido::shape);
            aim(level, new Vector3d(60, 12, 40), new Vector3d(35, TOP, 60));
        });
        if (tick < 60) return false;
        since++;
        if (tick % 5 == 0) server(level -> {
            Ship s = hull == null ? null : ShipManager.get(level, hull.body());
            if (s != null && s.sim() != null) afloat = s.exposed() < 0.95;
        });
        if (stage == 0) {
            if (!afloat && since < 1200) {
                since = 0;
                return false;
            }
            if (since < 160) return false;
            stage = 1;
            since = 0;
            server(level -> {
                for (int z = 40; z < 43; z++) for (int x = 5; x < 8; x++) level.setBlock(hull.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            return false;
        }
        if (tick % 4 == 0) server(level -> aim(level, hull.world(2.4, 9.2, 34), hull.world(8.5, 5.5, 20)));
        ClientShip ship = ClientShips.all().stream().findFirst().orElse(null);
        if (ship == null || ship.layout == null || ship.sim == null) return since > 4000;
        BlockPos on = hull.inPlot(9, 7, 21);
        upper = ship.layout.roomAtBlock(on.getX(), on.getY(), on.getZ());
        double water = upper == 0 ? 0 : ship.sim.water[upper];
        RoomWater.Pool pool = upper == 0 ? null : ship.running.pool(upper);
        if (first < 0 && water > 0.05) {
            first = since;
            Hundimiento.LOG.info("[prueba] empieza a entrar en la cubierta de arriba a los {} s, escora {}", since / 20.0, hull.list());
        }
        if (first < 0) return since > 5000;
        double t = since - first;
        if (pool != null && t % 20 == 0) {
            Fluid f = pool.fluid;
            // Lo que hay junto al costado bajo, cerca de la escotilla y lejos de ella.
            double near = 0, far = 0, wet = 0, drawn = 0;
            for (int i = 0; i < f.count; i++) {
                if (f.room[i] != upper) continue;
                drawn += f.depth[i];
                int x = f.axis == 0 ? 0 : f.u[i] + ship.layout.ox - hull.inPlot(0, 0, 0).getX(), z = f.v[i] + ship.layout.oz - hull.inPlot(0, 0, 0).getZ();
                if (f.depth[i] > 0.02) wet++;
                if (x < 10) continue;
                if (Math.abs(z - 21) < 6) near = Math.max(near, f.depth[i]);
                if (z > 44) far = Math.max(far, f.depth[i]);
            }
            if (arrived < 0 && near > 0.05) arrived = t;
            Hundimiento.LOG.info("[prueba] a los {} s: agua {} (dibujada {}), {} de {} columnas mojadas, junto a la escotilla {}, lejos {}, rapidez {}, escora {}", t / 20, water, drawn, (int) wet, f.count, near, far, f.fastest(), hull.list());
        }
        if (t < 320 ? t % 20 == 10 : t % 80 == 10) shot(mc, String.format("f%02d", shots++));
        if (shots >= 28) {
            Hundimiento.LOG.info("[prueba] llega al costado {} s despues de empezar a subir", arrived / 20);
            return true;
        }
        return since > 6000;
    }
}
