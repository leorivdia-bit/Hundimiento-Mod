package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3d;

import java.util.function.Consumer;

/** Recorre una escena de prueba y guarda capturas. Solo se activa en desarrollo. */
final class PruebaCliente {
    private static int tick;
    private static boolean created;
    private static volatile Prueba.Hull hull;
    private static Prueba.Hull crash;

    private PruebaCliente() {
    }

    static void start() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> run(Minecraft.getInstance()));
    }

    private static void server(Consumer<ServerLevel> task) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> task.accept(server.overworld()));
    }

    /** Coloca la camara en un punto del barco (en sus propios ejes) mirando a otro. */
    private static void look(double x, double y, double z, double tx, double ty, double tz) {
        server(level -> {
            Vector3d from = hull.world(x, y, z), to = hull.world(tx, ty, tz);
            aim(level, from, to);
        });
    }

    private static void aim(ServerLevel level, Vector3d from, Vector3d to) {
        Vector3d d = to.sub(from, new Vector3d());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        for (ServerPlayer p : level.players()) {
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(level, from.x, from.y - p.getEyeHeight(), from.z, yaw, pitch);
        }
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Hundimiento.LOG.info("[prueba] {}", c.getString()));
        for (ClientShip s : ClientShips.all()) {
            if (s.layout == null) continue;
            double water = 0;
            for (float w : s.target) water += w;
            Hundimiento.LOG.info("[prueba] {}: salas {}, agua {}, chorros {}, mascara {}, fps {}", name, s.layout.roomCount, water, s.jets.length, SeaMask.isActive(), mc.getFps());
        }
    }

    private static void run(Minecraft mc) {
        if (!created) {
            if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                created = true;
                LevelSettings settings = new LevelSettings("prueba", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel("prueba", settings, new WorldOptions(1, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            return;
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (mc.screen != null) mc.setScreen(null);
        tick++;
        if (tick == 20) {
            server(level -> {
                level.setDayTime(3000);
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                Prueba.pool(level, 0, 0, 70, 60);
                BlockState hullWood = Blocks.SPRUCE_PLANKS.defaultBlockState(), deck = Blocks.OAK_PLANKS.defaultBlockState();
                int lx = 13, ly = 9, lz = 37;
                // Casco con forma de proa, cubierta con escotillas, dos mamparos y ventanas.
                hull = Prueba.build(level, new net.minecraft.core.BlockPos(25, Prueba.WATER_TOP - 1, 10), lx, ly, lz, (x, y, z) -> {
                    double half = 6.4 * Math.min(1, 0.15 + (lz - z) / 10.0) * Math.min(1, 0.55 + y / 6.0);
                    double off = Math.abs(x - 6);
                    if (off > half) return null;
                    boolean shell = off > half - 1.3 || y == 0 || z == 0 || z == lz - 1;
                    if (shell) return y == 5 && z % 4 == 2 && z > 3 && z < 26 && off > 5 ? Blocks.GLASS.defaultBlockState() : hullWood;
                    if (z == 13 || z == 25) return y < 7 ? hullWood : null;
                    if (y == 7) return off < 2 && z % 12 > 4 && z % 12 < 9 ? null : deck;
                    if (y == 1 && z % 6 == 0 && off == 3) return Blocks.SEA_LANTERN.defaultBlockState();
                    return null;
                });
                aim(level, new Vector3d(50, -20, 25), new Vector3d(31, -33, 28));
            });
        }
        if (tick >= 1701 && tick <= 1719) server(level -> {
            var handle = dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPhysicsHandle(crash.body());
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            if (com.leorivdia.hundimiento.ship.ShipManager.get(level, crash.body()).woundCount() == 0) handle.addLinearAndAngularVelocity(new Vector3d(-v.x, 0, 9 - v.z), new Vector3d());
        });
        switch (tick) {
            case 200 -> shot(mc, "01-a-flote");
            case 205 -> look(6.5, 5.5, 14.5, 6.5, 1, 24);
            case 240 -> shot(mc, "02-sala-seca-por-debajo-del-mar");
            case 245 -> look(6.5, 17, 6, 6.5, 2, 21);
            case 280 -> {
                shot(mc, "03-desde-arriba");
                server(level -> {
                    for (int y = 2; y < 4; y++) for (int z = 18; z < 20; z++) for (int x = 10; x < 13; x++) {
                        level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                });
            }
            case 285 -> look(3.5, 5, 15, 9.5, 2.5, 19.5);
            case 325 -> shot(mc, "04-chorro");
            case 380 -> shot(mc, "05-chorro-y-agua");
            case 385 -> look(5, 4.6, 23.5, 10.5, 2, 18.5);
            case 440 -> shot(mc, "06-sala-inundandose");
            case 445 -> look(27, 8, 40, 6, 2, 18);
            case 560 -> shot(mc, "07-escorado");
            case 565 -> look(6.5, 3.2, 24, 9, 2.5, 18);
            case 620 -> shot(mc, "08-dentro-casi-llena");
            case 625 -> server(level -> {
                for (int z = 5; z < 34; z += 5) for (int y = 1; y < 3; y++) level.setBlock(hull.inPlot(z < 27 ? 2 : 4, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                for (int z = 4; z < 34; z += 5) for (int x = 0; x < 6; x++) level.setBlock(hull.inPlot(x, 1, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            case 640 -> look(28, 12, 36, 6, 2, 18);
            case 900 -> shot(mc, "09-hundiendose");
            case 902 -> server(level -> {
                Vector3d p = new Vector3d(hull.body().logicalPose().position()).add(0, 22, 0);
                dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPipeline().teleport(hull.body(), p, new org.joml.Quaterniond(hull.body().logicalPose().orientation()));
            });
            case 906 -> look(30, 4, 34, 6, 1, 18);
            case 914 -> shot(mc, "09b-izado-desaguando");
            case 960 -> look(6.5, 18, 2, 6.5, 2, 20);
            case 1000 -> shot(mc, "10-cubierta");
            case 1005 -> look(27, 6, 40, 6, 2, 18);
            case 1500 -> shot(mc, "11-bajo-el-agua");
            // Un segundo barco contra un muelle de piedra, y despues partido en dos.
            case 1505 -> server(level -> {
                Prueba.pool(level, 80, 0, 130, 90);
                for (int x = 80; x <= 130; x++) for (int z = 62; z <= 66; z++) for (int y = Prueba.FLOOR; y <= Prueba.WATER_TOP + 7; y++) {
                    level.setBlock(new net.minecraft.core.BlockPos(x, y, z), (z == 62 && (x + y) % 5 == 0 ? Blocks.MOSSY_COBBLESTONE : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
                BlockState wood = Blocks.SPRUCE_PLANKS.defaultBlockState(), deck = Blocks.OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
                crash = Prueba.build(level, new net.minecraft.core.BlockPos(97, Prueba.WATER_TOP - 3, 8), 13, 10, 50, (x, y, z) -> {
                    double half = 6.4 * Math.min(1, 0.2 + (49 - z) / 11.0) * Math.min(1, 0.55 + y / 6.0), off = Math.abs(x - 6);
                    if (off > half) return null;
                    if (off > half - 1.3 || y == 0 || z == 0 || z == 49) return y == 3 ? iron : wood;
                    if (z % 12 == 0) return y < 8 ? wood : null;
                    if (y == 8 || y == 4) return off < 2 && z % 12 > 4 && z % 12 < 8 ? null : deck;
                    return null;
                });
            });
            case 1600 -> server(level -> {
                Vector3d p = crash.world(30, 13, 44), to = crash.world(6, 4, 51);
                aim(level, p, to);
            });
            case 1700 -> shot(mc, "12-antes-del-choque");
            case 1720 -> shot(mc, "13-choque");
            case 1732 -> shot(mc, "14-choque-despues");
            case 1800 -> {
                shot(mc, "15-proa-aplastada");
                server(level -> aim(level, crash.world(-9, 12, 30), crash.world(6, 4, 46)));
            }
            case 1840 -> {
                shot(mc, "16-proa-por-el-otro-lado");
                server(level -> {
                    com.leorivdia.hundimiento.ship.ShipManager.get(level, crash.body()).backbone().force();
                    aim(level, crash.world(34, 14, 25), crash.world(6, 3, 25));
                });
            }
            case 1860 -> shot(mc, "17-partiendose");
            case 1900 -> shot(mc, "18-partido");
            case 2060 -> shot(mc, "19-dos-mitades");
            case 2400 -> {
                shot(mc, "20-hundidas");
                server(level -> {
                    Vector3d p = crash.world(30, 8, 25), to = crash.world(6, 2, 20);
                    p.y = Math.min(p.y, Prueba.WATER_TOP - 4);
                    aim(level, p, to);
                });
            }
            case 2440 -> shot(mc, "21-en-el-fondo");
            case 2460 -> mc.stop();
            default -> {
            }
        }
    }
}
