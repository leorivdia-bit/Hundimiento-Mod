package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Damage;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;

/** Un servidor aparte y un jugador que se conecta por la red, como al jugar con amigos: lo que ve el cliente tiene que ser lo que pasa en el servidor. */
final class PruebaRed {
    private static final int TOP = 30, LX = 15, LY = 11, LZ = 60;
    private static int tick, alone, waited;
    private static Hull hull;
    private static Vector3d eye, look;

    private PruebaRed() {
    }

    private static BlockState shape(int x, int y, int z) {
        BlockState wall = (y < 4 ? Blocks.RED_WOOL : y < 9 ? Blocks.BLACK_WOOL : Blocks.WHITE_WOOL).defaultBlockState();
        // La proa y la popa se afinan.
        int cut = Math.max(0, Math.max(6 - z, z - (LZ - 5)));
        if (x < cut || x > LX - 1 - cut) return null;
        if (x == cut || x == LX - 1 - cut || y == 0 || z == 0 || z == LZ - 1) return y == 6 && z % 5 == 2 && z > 8 && z < 50 ? Blocks.GLASS.defaultBlockState() : wall;
        if (y == 9) return x > 5 && x < 9 && z > 26 && z < 32 ? null : Blocks.SPRUCE_PLANKS.defaultBlockState();
        if (y == 10) return null;
        if (z == 20 || z == 40) return Blocks.GRAY_CONCRETE.defaultBlockState();
        if (y == 8 && x == 7 && z % 6 == 3) return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        return y == 1 && x == cut + 2 && z % 4 == 0 ? Blocks.BARREL.defaultBlockState() : null;
    }

    private static void say(MinecraftServer server, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(text), false);
        Ship s = ShipManager.get(server.overworld(), hull.body());
        if (s != null && s.sim() != null) log(text + " servidor: salas " + s.sim().layout.roomCount + ", agua " + num(s.sim().totalWater()) + ", " + s.wreckState());
    }

    private static void view(double x, double y, double z, double out, double up, double along) {
        look = hull.world(x, y, z);
        eye = hull.world(x + out, y + up, z + along);
    }

    static boolean run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (server.getPlayerList().getPlayers().isEmpty()) {
            if (tick >= 2640) return true;
            if (tick > 0) {
                check(false, "el jugador se ha ido antes de tiempo, en el tick " + tick);
                return true;
            }
            return ++alone > 12000;
        }
        tick++;
        // Con el barco a medio hundir se espera a que entre el segundo.
        if (tick == 1500 && server.getPlayerList().getPlayers().size() < 2 && ++waited < 3000) tick--;
        if (tick == 40) {
            log("--- un servidor y un jugador que llega por la red ---");
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, server);
            Prueba.deep(level, 0, 0, 70, 110, TOP, true);
            hull = Prueba.build(level, new BlockPos(28, TOP - 4, 25), LX, LY, LZ, PruebaRed::shape);
            eye = new Vector3d(66, TOP + 14, 90);
            look = new Vector3d(35, TOP, 55);
        }
        if (hull == null) return false;
        if (tick % 2 == 0) for (ServerPlayer p : level.players()) {
            Vector3d d = look.sub(eye, new Vector3d());
            p.setGameMode(GameType.SPECTATOR);
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false));
            p.teleportTo(level, eye.x, eye.y - p.getEyeHeight(), eye.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
        }
        if (tick == 240) say(server, "[foto] r1-a-flote");
        if (tick == 250) {
            Vector3d p = hull.world(LX + 6, 2, 28);
            check(Damage.strike(ShipManager.get(level, hull.body()), Damage.Kind.TORPEDO, new Vec3(p.x, p.y, p.z)), "se le puede dar con un torpedo");
        }
        if (tick == 262) say(server, "[foto] r2-torpedo");
        if (tick == 300) view(7, 2, 34, 0, 3, -8);
        if (tick == 340 || tick == 420 || tick == 520) say(server, "[foto] r3-dentro-" + tick);
        if (tick >= 530 && tick < 2600) view(7, 5, 30, 26, 9, 20);
        if (tick > 530 && tick < 2600 && tick % 200 == 0) say(server, "[foto] r4-hundiendose-" + tick);
        // Si aguanta demasiado, se le ayuda.
        if (tick > 900 && tick < 2000 && tick % 20 == 0) for (int z : new int[]{10, 30, 50}) ShipManager.get(level, hull.body()).flood(hull.inPlot(7, 2, z), Math.min(1, (tick - 900) / 700.0));
        if (tick == 2620) {
            Ship s = ShipManager.get(level, hull.body());
            say(server, "[foto] r5-pecio");
            check(s != null && s.landings() > 0, "el barco llega al fondo: " + (s == null ? "sin barco" : s.wreckState()));
        }
        if (tick == 2640) server.getPlayerList().broadcastSystemMessage(Component.literal("[fin]"), false);
        return tick > 2660;
    }
}
