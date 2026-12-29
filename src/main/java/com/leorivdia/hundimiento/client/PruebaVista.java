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

/** Capturas de lo mas nuevo: estela, luces y apagon de noche, restos en la superficie, pecio con vida y barco que se dobla. */
final class PruebaVista {
    private static final int TOP = -18;
    private static volatile Prueba.Hull ship, liner, torch;
    private static volatile boolean pushing;
    private static volatile int broke, stage;
    private static int since, mark, held;
    private static volatile boolean blown, ready, smoky;

    private PruebaVista() {
    }

    static boolean tick(Minecraft mc, int clock) {
        // La piscina tarda en llenarse: no se empieza hasta que los dos barcos flotan de verdad.
        if (clock - held == 128 && !ready && held < 900) {
            if (held++ % 5 == 0) server(level -> {
                Ship a = ship == null ? null : ShipManager.get(level, ship.body()), b = torch == null ? null : ShipManager.get(level, torch.body());
                ready = a != null && b != null && a.sim() != null && b.sim() != null && a.exposed() < 0.95 && b.exposed() < 0.95;
            });
            return false;
        }
        // Y a que la bodega tenga bastante humo.
        if (clock - held == 372 && !smoky && held < 2600) {
            if (held++ % 5 == 0) server(level -> {
                Ship s = ShipManager.get(level, torch.body());
                double most = 0;
                if (s != null && s.sim() != null) for (int r = 1; r <= s.sim().layout.roomCount; r++) most = Math.max(most, s.smokeIn(r));
                smoky = s == null || most > 0.4;
            });
            return false;
        }
        // Se espera a que el fuego llegue a la polvora.
        if (clock - held == 407 && !blown && held < 3400) {
            if (held++ % 5 == 0) server(level -> {
                Ship s = ShipManager.get(level, torch.body());
                blown = s == null || s.blown() > 0;
            });
            return false;
        }
        int tick = clock - held;
        if (pushing || tick > 330 && tick < 440) server(level -> {
            var handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(ship.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            handle.addLinearAndAngularVelocity(new Vector3d(-v.x, 0, (pushing ? 6.5 : 0) - v.z), handle.getAngularVelocity(new Vector3d()).negate());
        });
        if (tick > 290 && tick < 324) server(level -> aim(level, ship.world(34, 24, -34), ship.world(6, 0, 4)));
        switch (tick) {
            case 20 -> server(level -> {
                level.setDayTime(3000);
                Prueba.deep(level, 0, 0, 60, 200, TOP, true);
                ship = Prueba.build(level, new BlockPos(24, TOP - 3, 6), 13, 11, 45, PruebaVista::steamer);
                BlockState spruce = Blocks.SPRUCE_PLANKS.defaultBlockState();
                torch = Prueba.build(level, new BlockPos(4, TOP - 1, 120), 11, 7, 24, (x, y, z) -> y == 6 && x > 3 && x < 7 && z > 8 && z < 13 ? null
                        : y == 0 && x > 3 && x < 8 && z > 7 && z < 13 ? Blocks.NETHERRACK.defaultBlockState() : Prueba.box(x, y, z, 11, 7, 24, spruce));
                aim(level, new Vector3d(56, TOP + 16, 20), new Vector3d(30, TOP, 38));
            });
            case 130 -> {
                pushing = true;
                command(mc, "hundimiento panel");
                server(level -> {
                    for (int z = 9; z < 12; z++) for (int x = 5; x < 7; x++) level.setBlock(torch.inPlot(x, 1, z), Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
                });
            }
            case 324 -> {
                shot(mc, "n01-estela");
                pushing = false;
                server(level -> aim(level, torch.world(-8, 12, -9), torch.world(5, 7, 12)));
            }
            case 378 -> {
                shot(mc, "n01-humo-fuera");
                server(level -> aim(level, torch.world(5.5, 1.7, 21), torch.world(5.5, 2.9, 8)));
            }
            case 404 -> {
                shot(mc, "n01-humo-dentro");
                server(level -> {
                    powder(level);
                    aim(level, torch.world(-9, 14, -9), torch.world(5, 4, 12));
                });
            }
            case 410 -> shot(mc, "n01-polvora");
            case 440 -> shot(mc, "n01-polvora-despues");
            case 442 -> server(level -> {
                for (ServerSubLevel old : java.util.List.copyOf(dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels())) if (old != ship.body() && !old.isRemoved()) old.markRemoved();
                level.setDayTime(18000);
                aim(level, ship.world(6.5, 3.4, 25), ship.world(6.5, 2.6, 40));
            });
            case 500 -> {
                mc.options.hideGui = false;
                shot(mc, "n02-de-noche-con-luz");
                server(level -> {
                    for (int z = 3; z < 9; z++) for (int x = 4; x < 9; x++) level.setBlock(ship.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                });
            }
            case 880 -> {
                server(level -> {
                    Hundimiento.LOG.info("[prueba] energia: {}", ShipManager.get(level, ship.body()).powerState());
                    aim(level, ship.world(6.5, 3.4, 25), ship.world(6.5, 2.6, 40));
                });
            }
            case 910 -> {
                shot(mc, "n03-a-oscuras");
                server(level -> {
                    level.setDayTime(3000);
                    Config.VELOCIDAD.set(2.5);
                    for (int z = 12; z < 42; z += 2) for (int x = 3; x < 10; x++) level.setBlock(ship.inPlot(x, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    aim(level, ship.world(30, 15, 0), ship.world(6, 4, 22));
                });
            }
            default -> {
            }
        }
        if (tick <= 920) return false;
        // Desde aqui manda lo que le pase al barco.
        int step = tick - mark;
        if (stage == 0) {
            mark = tick;
            server(level -> {
                Ship s = ShipManager.get(level, ship.body());
                if (stage == 0 && s != null && s.sim() != null && s.exposed() < 0.02) stage = 1;
            });
            if (tick > 2700) stage = 1;
            return false;
        }
        if (stage == 1) {
            if (step == 40 || step == 90) server(level -> {
                Vector3d p = ship.world(6, 0, 22);
                aim(level, new Vector3d(p.x + 13, TOP + 9, p.z - 13), new Vector3d(p.x, TOP + 0.5, p.z));
            });
            if (step == 130) {
                shot(mc, "n04-restos");
                server(level -> {
                    Vector3d p = ship.world(6, 0, 22);
                    aim(level, new Vector3d(p.x + 5, TOP + 3, p.z - 4), new Vector3d(p.x, TOP + 0.8, p.z + 1));
                });
            }
            if (step == 170) shot(mc, "n05-restos-de-cerca");
            if (step == 175) {
                stage = 2;
                mark = tick;
            }
            return false;
        }
        if (stage == 2) {
            mark = tick;
            server(level -> {
                Ship s = ShipManager.get(level, ship.body());
                if (stage == 2 && s != null && s.isResting()) {
                    Hundimiento.LOG.info("[prueba] pecio: {}", s.wreckState());
                    Config.VIDA.set(45.0);
                    level.players().forEach(q -> q.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 4000)));
                    stage = 3;
                }
            });
            if (tick > 5300) stage = 3;
            return false;
        }
        if (stage == 3) {
            if (step == 640) server(level -> {
                Vector3d p = ship.world(6, 5, 22);
                Hundimiento.LOG.info("[prueba] pecio: {}", ShipManager.get(level, ship.body()).wreckState());
                aim(level, new Vector3d(p.x + 17, p.y + 9, p.z - 14), p);
            });
            if (step == 720) {
                shot(mc, "n06-pecio-con-vida");
                server(level -> {
                    Vector3d p = ship.world(6, 8, 30);
                    aim(level, new Vector3d(p.x - 7, p.y + 4, p.z + 7), p);
                });
            }
            if (step == 760) shot(mc, "n07-pecio-de-cerca");
            // Un transatlantico que se parte: las mitades se doblan antes de soltarse.
            if (step == 765) server(level -> {
                for (ServerSubLevel old : java.util.List.copyOf(dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels())) if (!old.isRemoved()) old.markRemoved();
                ShipManager.SPLITS.clear();
                level.players().forEach(q -> q.removeAllEffects());
                Prueba.deep(level, 100, 0, 150, 140, -10, true);
                liner = Prueba.build(level, new BlockPos(118, -15, 15), 15, 22, 110, PruebaCliente::liner);
                aim(level, new Vector3d(180, 14, 70), new Vector3d(125, -8, 70));
            });
            if (step == 960) server(level -> {
                Config.VELOCIDAD.set(1.0);
                Vector3d p = liner.world(-6, 2, 55);
                Damage.strike(ShipManager.get(level, liner.body()), Damage.Kind.MINA, new net.minecraft.world.phys.Vec3(p.x, p.y, p.z));
            });
            if (step == 970) {
                stage = 4;
                mark = tick;
            }
            return false;
        }
        if (broke == 0 && tick % 5 == 0) server(level -> {
            Ship s = ShipManager.get(level, liner.body());
            if (s == null || s.sim() == null) return;
            if (!ShipManager.SPLITS.isEmpty()) broke = 1;
            else if (step > 200 && !s.backbone().breaking()) s.backbone().force();
        });
        if (broke == 0) return step > 3500;
        since++;
        for (int k = 0; k < 9; k++) if (since == 5 + 60 * k) {
            shot(mc, "n08-bisagra-" + k);
            server(level -> {
                for (ServerSubLevel piece : ShipManager.SPLITS.keySet()) {
                    Ship s = ShipManager.get(level, liner.body());
                    double angle = Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(liner.body().logicalPose().orientation().dot(piece.logicalPose().orientation())))));
                    Hundimiento.LOG.info("[prueba] bisagra: unidas {}, dobladas {} grados, a {} m; {}", s != null && s.isHinged(), Math.round(angle),
                            Math.round(liner.body().logicalPose().position().distance(piece.logicalPose().position())), s == null ? "" : s.wreckState());
                }
            });
        }
        // Se sale con la luz y el terreno a medio calcular: asi es como se quedaba colgado guardando el mundo.
        if (since == 500) server(level -> {
            Prueba.deep(level, 100, 0, 150, 140, -10, false);
            Prueba.deep(level, 0, 0, 60, 200, TOP, false);
            aim(level, new Vector3d(1500, 60, 1500), new Vector3d(1520, 40, 1500));
        });
        return since > 515;
    }

    /** Un barril de polvora junto a las llamas. */
    private static void powder(net.minecraft.server.level.ServerLevel level) {
        for (int z = 1; z < 23; z++) for (int x = 1; x < 10; x++) {
            if (!(level.getBlockState(torch.inPlot(x, 1, z)).getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock)) continue;
            BlockPos at = torch.inPlot(x > 5 ? x - 1 : x + 1, 1, z);
            level.setBlock(at, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
                barrel.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GUNPOWDER, 64));
            }
            return;
        }
        Hundimiento.LOG.info("[prueba] no queda fuego en la barcaza");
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
            if (y == 1 && z > 11 && z < 38 && z != 22 && off < 3 && z % 2 == 0) return Blocks.IRON_BLOCK.defaultBlockState();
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
