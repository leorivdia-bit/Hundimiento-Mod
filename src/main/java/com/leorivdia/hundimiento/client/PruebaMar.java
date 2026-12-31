package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** El mar: una explosion bajo el agua, el color segun la profundidad, y como hierve donde desaparece un barco, con dos botes en cubierta. */
final class PruebaMar {
    private static final int TOP = Prueba.FLOOR + 100;
    private static volatile Hull near, ship;
    private static volatile Vector3d eye = new Vector3d(74, TOP + 10, 6), look = new Vector3d(30, TOP + 9, 34);
    private static volatile boolean gone;
    private static int since = -1;
    private static final List<Boat> BOATS = new ArrayList<>();

    private PruebaMar() {
    }

    private static void see(double x, double y, double z, double tx, double ty, double tz) {
        eye = new Vector3d(x, y, z);
        look = new Vector3d(tx, ty, tz);
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(4500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            Prueba.deep(level, 0, 0, 80, 150, TOP, true);
            near = Prueba.build(level, new BlockPos(12, TOP - 2, 12), 9, 6, 31, (x, y, z) -> Prueba.box(x, y, z, 9, 6, 31, Blocks.RED_WOOL.defaultBlockState()));
            ship = Prueba.build(level, new BlockPos(38, TOP - 2, 56), 13, 12, PruebaPecio.LZ, PruebaPecio::shape);
        });
        if (ship == null || tick < 60) return false;
        // Con shaders el mundo tarda mas en aparecer: se le da tiempo.
        tick -= 160;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 140) server(level -> level.explode(null, 30, TOP - 9, 34, 4, Level.ExplosionInteraction.TNT));
        for (int k : new int[]{144, 150, 158, 166, 180, 200, 240}) if (tick == k) shot(mc, "m1-explosion-" + (k - 140));
        if (tick == 262) see(70, TOP - 2.5, 100, 40, TOP - 5, 70);
        if (tick == 300) shot(mc, "m2-a-2-metros");
        if (tick == 302) see(70, TOP - 15, 100, 40, TOP - 15, 70);
        if (tick == 340) shot(mc, "m2-a-15-metros");
        if (tick == 342) see(70, TOP - 45, 100, 40, TOP - 45, 70);
        if (tick == 380) shot(mc, "m2-a-45-metros");
        if (tick == 382) see(70, TOP - 88, 100, 40, TOP - 92, 70);
        if (tick == 420) {
            shot(mc, "m2-a-88-metros");
            server(level -> level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false))));
        }
        if (tick == 460) {
            shot(mc, "m2-a-88-metros-con-vision-nocturna");
            server(level -> level.players().forEach(q -> q.removeEffect(MobEffects.NIGHT_VISION)));
            see(60, TOP - 22, 60, 44, TOP, 80);
        }
        if (tick == 500) shot(mc, "m2-mirando-arriba");
        if (tick == 502) {
            see(76, TOP + 15, 118, 46, TOP, 92);
            server(level -> {
                // Con una maquina a bordo, lleva combustible.
                level.setBlock(ship.inPlot(6, 1, 40), Blocks.FURNACE.defaultBlockState(), Block.UPDATE_ALL);
                for (double z : new double[]{20, 74}) {
                    Vector3d p = ship.world(z < 30 ? 6.5 : 6.5, 8.3, z);
                    Boat b = new Boat(level, p.x, p.y, p.z);
                    level.addFreshEntity(b);
                    BOATS.add(b);
                }
            });
        }
        if (tick == 560) server(level -> {
            for (Boat b : BOATS) Hundimiento.LOG.info("[prueba] bote en cubierta: {} vivo {}", b.position(), b.isAlive());
            Config.VELOCIDAD.set(3.0);
            for (int z : new int[]{8, 22, 36, 37, 50, 51, 52, 64, 65, 66, 67, 68, 78, 79, 80, 81, 82, 85, 86}) for (int y = 1; y < 3; y++) for (int x = 0; x < 13; x++)
                if (level.getBlockState(ship.inPlot(x, y, z)).is(Blocks.RED_WOOL)) level.setBlock(ship.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        if (tick > 560 && tick % 10 == 0) server(level -> {
            Ship s = ShipManager.get(level, ship.body());
            if (s != null && s.sim() != null) gone = s.exposed() < 0.02;
        });
        if (tick > 560 && since < 0 && tick % 200 == 0 && tick < 3000) shot(mc, "m3-antes-" + tick);
        if (since < 0 && gone) since = 0;
        if (since >= 0) {
            since++;
            for (int k : new int[]{20, 100, 260, 600, 1200}) if (since == k) shot(mc, "m4-despues-" + k);
            if (since == 1200) server(level -> {
                for (Boat b : BOATS) Hundimiento.LOG.info("[prueba] bote al final: {} vivo {} a {} de la superficie, en el agua {}", b.position(), b.isAlive(), b.getY() - TOP, b.isInWater());
            });
        }
        return since > 1230 || tick > 9000;
    }
}
