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

import static com.leorivdia.hundimiento.client.PruebaChapa.LX;
import static com.leorivdia.hundimiento.client.PruebaChapa.LY;
import static com.leorivdia.hundimiento.client.PruebaChapa.LZ;
import static com.leorivdia.hundimiento.client.PruebaChapa.TOP;
import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Lo de dentro y lo de fuera de un casco viejo: algas, percebes y oxido por fuera; muebles que flotan, aceite, goteras y la marca del agua por dentro. */
final class PruebaAgua {
    private static volatile Prueba.Hull hull;
    private static volatile Vector3d eye, look;

    private PruebaAgua() {
    }

    private static void view(double lx, double ly, double lz, double out, double up, double along) {
        server(level -> {
            look = hull.world(lx, ly, lz);
            eye = hull.world(lx + out, ly + up, lz + along);
        });
    }

    private static BlockState shape(int x, int y, int z) {
        BlockState s = PruebaChapa.shape(x, y, z);
        // Una bodega amueblada entre dos mamparos, y al lado la sala de maquinas.
        if (s == null && y == 1 && z > 29 && z < 41) {
            if (x == 3 && z % 3 == 0) return Blocks.BARREL.defaultBlockState();
            if (x == 15 && z % 2 == 0) return Blocks.BOOKSHELF.defaultBlockState();
            if (x > 6 && x < 12 && z % 4 == 1) return Blocks.SPRUCE_STAIRS.defaultBlockState();
        }
        if (s == null && y == 1 && z > 43 && z < 54 && x > 5 && x < 13 && z % 4 == 0) return Blocks.FURNACE.defaultBlockState();
        return s;
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 90, 170, TOP, true);
            hull = Prueba.build(level, new BlockPos(36, TOP - 5, 40), LX, LY, LZ, PruebaAgua::shape);
            eye = new Vector3d(96, TOP + 22, 120);
            look = new Vector3d(46, TOP, 80);
        });
        if (hull == null) return false;
        if (tick % 2 == 0) server(level -> aim(level, eye, look));
        if (tick == 200) server(level -> ShipManager.get(level, hull.body()).barnacle(0.45));
        if (tick == 202) view(18, 4, 50, 16, 3, 8);
        if (tick == 320) shot(mc, "a1-casco-sucio");
        if (tick == 325) server(level -> ShipManager.get(level, hull.body()).barnacle(1));
        if (tick == 440) shot(mc, "a2-casco-muy-sucio");
        if (tick == 442) view(18, 1.5, 46, 9, -3, 6);
        if (tick == 480) shot(mc, "a3-bajo-el-agua");
        // Agua en la bodega y en la de maquinas: se abre el fondo, se cierra y se achica.
        if (tick == 485) server(level -> {
            for (int z : new int[]{35, 36, 48, 49}) level.setBlock(hull.inPlot(9, 0, z), Blocks.AIR.defaultBlockState(), 3);
        });
        if (tick == 490) view(9, 1.8, 33, 3, 2.1, 7);
        if (tick > 485 && tick < 1000 && tick % 80 == 0) shot(mc, "a4-bodega-" + tick);
        if (tick == 1000) view(9, 1.8, 52, 3, 2.1, -7);
        if (tick == 1050) shot(mc, "a5-maquinas");
        if (tick == 1052) {
            // La sala de encima, llena hasta la mitad: el techo de la de abajo gotea.
            server(level -> ShipManager.get(level, hull.body()).flood(hull.inPlot(9, 7, 36), 0.5));
            view(9, 4.9, 38, 2, -1.2, -6);
        }
        if (tick == 1130) shot(mc, "a6-goteras");
        if (tick == 1132) server(level -> {
            for (int z : new int[]{35, 36, 48, 49}) level.setBlock(hull.inPlot(9, 0, z), Blocks.RED_WOOL.defaultBlockState(), 3);
            Ship s = ShipManager.get(level, hull.body());
            s.pump(0.75);
        });
        if (tick == 1134) view(9, 1.8, 33, 3, 2.1, 7);
        if (tick == 1260) shot(mc, "a7-marca-del-agua");
        return tick > 1270;
    }
}
