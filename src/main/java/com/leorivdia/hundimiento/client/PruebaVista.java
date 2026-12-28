package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Damage;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Capturas de lo mas nuevo: estela, cuadro de averias, luces, incendio, apagon, restos, pecio con vida y barco que se dobla. */
final class PruebaVista {
    private static final int TOP = -18;
    private static volatile Prueba.Hull ship, liner;
    private static volatile boolean pushing;
    private static volatile int broke;
    private static int since;

    private PruebaVista() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (pushing) server(level -> {
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(ship.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            handle.addLinearAndAngularVelocity(new Vector3d(0, 0, 7 - v.z), new Vector3d());
        });
        switch (tick) {
            case 20 -> server(level -> {
                level.setDayTime(3000);
                Prueba.deep(level, 0, 0, 70, 150, TOP, true);
                ship = Prueba.build(level, new BlockPos(28, TOP - 3, 8), 13, 11, 45, PruebaVista::steamer);
                aim(level, new Vector3d(60, TOP + 16, 20), new Vector3d(34, TOP, 38));
            });
            case 150 -> {
                pushing = true;
                command(mc, "hundimiento panel");
            }
            case 215 -> server(level -> aim(level, ship.world(30, 20, -16), ship.world(6, 4, 24)));
            case 222 -> shot(mc, "n01-estela");
            case 224 -> server(level -> aim(level, ship.world(-14, 7, 62), ship.world(6, 4, 30)));
            case 231 -> {
                shot(mc, "n02-proa");
                pushing = false;
            }
            case 300 -> server(level -> aim(level, ship.world(6.5, 4.4, 26), ship.world(6.5, 3.2, 40)));
            case 340 -> {
                mc.options.hideGui = false;
                server(level -> Damage.strike(ShipManager.get(level, ship.body()), Damage.Kind.FUEGO, new net.minecraft.world.phys.Vec3(ship.world(6.5, 3, 34).x, ship.world(6.5, 3, 34).y, ship.world(6.5, 3, 34).z)));
            }
            case 345 -> shot(mc, "n03-dentro-con-luz");
            case 430 -> shot(mc, "n04-fuego-dentro");
            case 520 -> {
                shot(mc, "n05-humo-dentro");
                server(level -> aim(level, ship.world(34, 14, 10), ship.world(6, 6, 30)));
            }
            case 560 -> shot(mc, "n06-humo-fuera");
            case 562 -> server(level -> {
                Damage.strike(ShipManager.get(level, ship.body()), Damage.Kind.TORPEDO, new net.minecraft.world.phys.Vec3(ship.world(40, 3, 20).x, ship.world(40, 3, 20).y, ship.world(40, 3, 20).z));
                Damage.strike(ShipManager.get(level, ship.body()), Damage.Kind.ICEBERG, new net.minecraft.world.phys.Vec3(ship.world(40, 3, 20).x, ship.world(40, 3, 20).y, ship.world(40, 3, 20).z));
            });
            case 575 -> shot(mc, "n07-torpedo");
            case 640 -> {
                shot(mc, "n08-escorado");
                server(level -> aim(level, ship.world(6.5, 4.4, 26), ship.world(6.5, 3.2, 12)));
            }
            case 700 -> shot(mc, "n09-dentro-inundado");
            case 705 -> server(level -> {
                for (int z = 3; z < 42; z += 3) for (int x = 3; x < 10; x++) level.setBlock(ship.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            case 900 -> shot(mc, "n10-a-oscuras");
            case 905 -> server(level -> aim(level, new Vector3d(62, TOP + 9, 60), new Vector3d(34, TOP, 36)));
            case 1150 -> shot(mc, "n11-restos");
            case 1155 -> server(level -> {
                Vector3d p = ship.world(6, 0, 22);
                aim(level, new Vector3d(p.x + 9, TOP + 3, p.z), new Vector3d(p.x, TOP + 0.5, p.z + 4));
            });
            case 1190 -> {
                shot(mc, "n12-restos-de-cerca");
                server(level -> Config.VIDA.set(45.0));
            }
            case 1700 -> server(level -> {
                Vector3d p = ship.world(6, 5, 22);
                Hundimiento.LOG.info("[prueba] pecio: {}", ShipManager.get(level, ship.body()).wreckState());
                level.players().forEach(q -> q.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 4000)));
                aim(level, new Vector3d(p.x + 17, p.y + 9, p.z - 12), p);
            });
            case 1740 -> shot(mc, "n13-pecio-con-vida");
            // Un transatlantico que se parte: las mitades se doblan antes de soltarse.
            case 1745 -> server(level -> {
                ship.body().markRemoved();
                level.players().forEach(q -> q.removeAllEffects());
                Prueba.deep(level, 100, 0, 170, 150, 0, true);
                liner = Prueba.build(level, new BlockPos(130, -5, 20), 15, 22, 110, PruebaCliente::liner);
                aim(level, new Vector3d(185, 20, 75), new Vector3d(137, 2, 75));
            });
            case 1850 -> server(level -> {
                for (int k : new int[]{100, 101, 88, 89, 76, 77, 64, 65}) for (int y = 1; y < 4; y++) for (int x : new int[]{0, 14, 1, 13}) level.setBlock(liner.inPlot(x, y, k), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                Config.VELOCIDAD.set(3.0);
            });
            default -> {
            }
        }
        if (tick <= 1850) return false;
        if (broke == 0 && tick % 5 == 0) server(level -> {
            Ship s = ShipManager.get(level, liner.body());
            if (s == null || s.sim() == null) return;
            if (!ShipManager.SPLITS.isEmpty()) broke = 1;
            else if ((liner.trim() > 11 || tick > 3400) && !s.backbone().breaking()) s.backbone().force();
        });
        if (broke == 0) return tick > 5000;
        since++;
        for (int k = 0; k < 8; k++) if (since == 5 + 30 * k) {
            shot(mc, "n14-bisagra-" + k);
            server(level -> {
                for (ServerSubLevel piece : ShipManager.SPLITS.keySet()) {
                    Ship s = ShipManager.get(level, liner.body());
                    double angle = Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(liner.body().logicalPose().orientation().dot(piece.logicalPose().orientation())))));
                    Hundimiento.LOG.info("[prueba] bisagra: unidas {}, dobladas {} grados", s != null && s.isHinged(), Math.round(angle));
                }
            });
        }
        return since > 260;
    }

    private static void command(Minecraft mc, String line) {
        if (mc.player != null) mc.player.connection.sendCommand(line);
    }

    /** Vapor de 45 metros con bodega, camarotes, puertas, chimenea hueca y luces. */
    private static BlockState steamer(int x, int y, int z) {
        BlockState hull = Blocks.DARK_OAK_PLANKS.defaultBlockState(), deck = Blocks.OAK_PLANKS.defaultBlockState(), white = Blocks.BIRCH_PLANKS.defaultBlockState(), lamp = Blocks.SEA_LANTERN.defaultBlockState();
        double bow = Math.min(1, 0.15 + (44 - z) / 11.0), stern = Math.min(1, 0.5 + z / 8.0), half = 6.4 * bow * stern * Math.min(1, 0.6 + y / 5.0), off = Math.abs(x - 6);
        if (y < 7) {
            if (off > half) return null;
            if (off > half - 1.25 || y == 0 || z == 0 || z == 44) return y == 4 && z % 4 == 1 && off > 3 ? Blocks.GLASS.defaultBlockState() : y < 3 ? Blocks.MANGROVE_PLANKS.defaultBlockState() : hull;
            if (y == 6) return off < 2 && z == 30 || off < 1 && z > 17 && z < 20 ? null : deck;
            if (z == 22 || z == 10) {
                if (x == 6 && (y == 1 || y == 2)) return Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
                return white;
            }
            if (y == 5 && off == 3 && z % 6 == 2) return lamp;
            if (y == 1 && z == 5 && off == 2) return Blocks.FURNACE.defaultBlockState();
            if (y == 1 && z > 24 && z < 40 && off == 3 && z % 3 == 0) return Blocks.BARREL.defaultBlockState();
            return null;
        }
        if (y < 10 && z > 14 && z < 34 && off < 4) {
            boolean wall = off == 3 || z == 15 || z == 33 || y == 9;
            if (z == 18 && x == 6 && y == 9) return null;
            if (z == 33 && x == 6 && y < 9) return null;
            return wall ? y == 8 && z % 2 == 0 && y != 9 ? Blocks.GLASS.defaultBlockState() : white : null;
        }
        return null;
    }
}
