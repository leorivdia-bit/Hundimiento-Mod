package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un casco alto de lana y madera al que se le hacen abolladuras, arrugas, grietas y boquetes, para ver de cerca como se dibujan. */
final class PruebaChapa {
    private static final int LX = 19, LY = 19, LZ = 84, TOP = 30;
    private static volatile Prueba.Hull hull;
    private static volatile Vector3d eye, look;

    private PruebaChapa() {
    }

    private static int half(int y, int z) {
        int bow = LZ - 1 - z;
        return Math.min(9, Math.min((bow + y / 3) / 2 + (y > 8 ? 1 : 0), z / 2 + 3));
    }

    private static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 9), w = half(Math.min(y, 13), z);
        if (y < 14) {
            if (off > w) return null;
            boolean rim = y == 0 || off == w || z == 0 || z == LZ - 1 || off > half(y, Math.max(0, z - 1)) || off > half(y, Math.min(LZ - 1, z + 1)) || off > half(y - 1, z);
            if (rim) {
                if (y == 10 && z % 5 == 2 && z > 8 && z < 74) return Blocks.GLASS.defaultBlockState();
                return (y < 6 ? Blocks.RED_WOOL : y == 13 ? Blocks.YELLOW_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
            }
            if (z % 14 == 0) return Blocks.GRAY_CONCRETE.defaultBlockState();
            return y == 13 || y == 9 || y == 5 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : null;
        }
        if (y == 14 && off == w) return Blocks.WHITE_WOOL.defaultBlockState();
        if (z > 22 && z < 60 && off <= 6) {
            if (y < 18) return off == 6 || z == 23 || z == 59 ? (y == 16 && z % 3 != 0 ? Blocks.GLASS : Blocks.WHITE_CONCRETE).defaultBlockState() : null;
            return y == 18 ? Blocks.OAK_PLANKS.defaultBlockState() : null;
        }
        return null;
    }

    private static void view(double lx, double ly, double lz, double out, double up, double along) {
        server(level -> {
            Vector3d p = hull.world(lx, ly, lz);
            look = p;
            eye = new Vector3d(p.x + out, p.y + up, p.z + along);
        });
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 90, 170, TOP, true);
            hull = Prueba.build(level, new BlockPos(36, TOP - 5, 40), LX, LY, LZ, PruebaChapa::shape);
            eye = new Vector3d(96, TOP + 22, 120);
            look = new Vector3d(46, TOP, 80);
        });
        if (hull == null) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 200) shot(mc, "c0-entero");
        if (tick == 205) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            if (s != null) s.batter(hull.inPlot(18, 8, 40));
        });
        if (tick == 300) shot(mc, "c1-abollado");
        if (tick == 302) view(18, 8, 24, 16, 5, -4);
        if (tick == 340) shot(mc, "c2-arrugas");
        if (tick == 342) view(18, 8, 42, 15, 3, 6);
        if (tick == 380) shot(mc, "c3-grieta");
        if (tick == 382) view(18, 9, 58, 14, 4, 8);
        if (tick == 420) shot(mc, "c4-hueco");
        if (tick == 422) view(18, 9, 58, 9, 1, -9);
        if (tick == 460) shot(mc, "c5-de-refilon");
        if (tick == 462) view(9, 18, 40, 20, 14, 26);
        if (tick == 500) shot(mc, "c6-cubierta");
        if (tick == 502) view(9, 6, 42, 5, 1, 3);
        if (tick == 540) shot(mc, "c7-desde-dentro");
        if (tick == 545) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            if (s != null) s.grow(0.3);
        });
        if (tick == 546) view(18, 8, 50, 24, 7, 10);
        if (tick == 700) shot(mc, "d1-a-los-30-anos");
        if (tick == 705) server(level -> ShipManager.get(level, hull.body()).grow(0.6));
        if (tick == 860) shot(mc, "d2-a-los-60-anos");
        if (tick == 865) server(level -> ShipManager.get(level, hull.body()).grow(1));
        if (tick == 1020) shot(mc, "d3-a-los-100-anos");
        if (tick == 1022) view(18, 12, 30, 12, 9, 10);
        if (tick == 1060) shot(mc, "d4-de-cerca");
        if (tick == 1062) {
            eye = new Vector3d(96, TOP + 22, 120);
            look = new Vector3d(46, TOP, 80);
        }
        if (tick == 1100) shot(mc, "d5-entero");
        return tick > 1110;
    }
}
