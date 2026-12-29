package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Damage;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaChapa.LX;
import static com.leorivdia.hundimiento.client.PruebaChapa.LY;
import static com.leorivdia.hundimiento.client.PruebaChapa.LZ;
import static com.leorivdia.hundimiento.client.PruebaChapa.TOP;
import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un incendio en la caseta, una bomba al lado del costado, otra dentro, y el barco que se hunde ardiendo. */
final class PruebaFuego {
    private static volatile Prueba.Hull hull;
    private static volatile Vector3d eye, look;

    private PruebaFuego() {
    }

    private static void view(double lx, double ly, double lz, double out, double up, double along) {
        server(level -> {
            Vector3d p = hull.world(lx, ly, lz);
            look = p;
            eye = new Vector3d(p.x + out, p.y + up, p.z + along);
        });
    }

    /** El mismo casco, pero con el costado claro para que se vea el tizne. */
    private static BlockState shape(int x, int y, int z) {
        BlockState s = PruebaChapa.shape(x, y, z);
        return s != null && s.is(Blocks.BLACK_WOOL) && z > 40 ? Blocks.LIGHT_GRAY_WOOL.defaultBlockState() : s;
    }

    private static void light(int from, int to) {
        server(level -> {
            for (int z = from; z <= to; z++) for (int x = 5; x < 14; x += 2) {
                BlockPos at = hull.inPlot(x, 14, z);
                if (level.getBlockState(at).isAir()) level.setBlock(at, Blocks.FIRE.defaultBlockState(), 3);
            }
        });
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 90, 170, TOP, true);
            hull = Prueba.build(level, new BlockPos(36, TOP - 5, 40), LX, LY, LZ, PruebaFuego::shape);
            eye = new Vector3d(96, TOP + 22, 120);
            look = new Vector3d(46, TOP, 80);
        });
        if (hull == null) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 200) {
            // Dos ventanas rotas por las que sale el humo.
            server(level -> {
                for (int z : new int[]{31, 32, 34, 35}) level.setBlock(hull.inPlot(15, 16, z), Blocks.AIR.defaultBlockState(), 3);
            });
            light(27, 38);
        }
        if (tick > 200 && tick < 620 && tick % 60 == 0) light(27, 38);
        if (tick == 202) view(15, 17, 33, 14, 5, 7);
        if (tick == 300) shot(mc, "f1-ardiendo");
        if (tick == 600) shot(mc, "f2-tiznado");
        if (tick == 602) view(9, 17, 33, 1, -1, 5);
        if (tick == 640) shot(mc, "f3-por-dentro");
        if (tick == 645) server(level -> {
            Vector3d p = hull.world(20.5, 9, 60);
            level.explode(null, p.x, p.y, p.z, 4, Level.ExplosionInteraction.TNT);
        });
        if (tick == 646) view(18, 9, 60, 15, 4, 8);
        if (tick == 650) shot(mc, "f4-bomba");
        if (tick == 720) shot(mc, "f5-tras-la-bomba");
        if (tick == 722) view(18, 9, 60, 7, 1, 3);
        if (tick == 760) shot(mc, "f6-de-cerca");
        if (tick == 765) server(level -> {
            Vector3d p = hull.world(9, 16, 52);
            level.explode(null, p.x, p.y, p.z, 4, Level.ExplosionInteraction.TNT);
        });
        if (tick == 766) view(9, 16, 52, 18, 9, 10);
        if (tick == 850) shot(mc, "f7-bomba-en-la-caseta");
        // Y al fondo, ardiendo.
        if (tick == 860) {
            light(24, 58);
            server(level -> {
                Ship s = ShipManager.get(level, hull.body());
                Vector3d p = hull.world(40, 6, 40);
                for (int k = 0; k < 4 && s != null; k++) Damage.strike(s, Damage.Kind.TORPEDO, new Vec3(p.x, p.y, p.z));
                for (int z = 8; z < 76; z += 5) for (int x = 7; x < 12; x++) level.setBlock(hull.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), 3);
            });
        }
        if (tick > 860 && tick < 1300 && tick % 40 == 0) light(24, 58);
        if (tick == 862) {
            eye = new Vector3d(84, TOP + 16, 112);
            look = new Vector3d(46, TOP, 82);
        }
        if (tick > 860 && tick % 400 == 0) shot(mc, "f8-hundiendose-" + (tick - 860) / 400);
        return tick > 4100;
    }
}
