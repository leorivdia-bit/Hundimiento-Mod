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

    private static volatile String wanted;

    static void start() {
        Prueba.watch();
        if (System.getProperty("hundimiento.guion", "todo").equals("red")) {
            // El servidor va diciendo por el chat cuando hay que hacer una foto.
            NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientChatReceivedEvent.System e) -> {
                String text = e.getMessage().getString();
                Hundimiento.LOG.info("[prueba] llega: {}", text);
                if (text.startsWith("[foto] ")) wanted = text.substring(7);
                if (text.equals("[fin]")) wanted = "fin";
            });
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.level != null && mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen)) mc.setScreen(null);
                if (wanted == null) return;
                String name = wanted;
                wanted = null;
                if (name.equals("fin")) mc.stop();
                else shot(mc, name);
            });
            return;
        }
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> run(Minecraft.getInstance()));
    }

    static void server(Consumer<ServerLevel> task) {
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

    static void aim(ServerLevel level, Vector3d from, Vector3d to) {
        Vector3d d = to.sub(from, new Vector3d());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        for (ServerPlayer p : level.players()) {
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(level, from.x, from.y - p.getEyeHeight(), from.z, yaw, pitch);
        }
    }

    static void shot(Minecraft mc, String name) {
        PruebaRayas.log(mc, name);
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> Hundimiento.LOG.info("[prueba] {}", c.getString()));
        for (ClientShip s : ClientShips.all()) {
            if (s.layout == null) continue;
            double water = 0;
            for (float w : s.target) water += w;
            java.util.List<com.leorivdia.hundimiento.net.WaterPayload.Jet> js = new java.util.ArrayList<>(java.util.List.of(s.jets));
            js.sort((p, q) -> Float.compare(q.flow() * q.speed(), p.flow() * p.speed()));
            StringBuilder top = new StringBuilder();
            net.minecraft.core.BlockPos zero = PruebaMapaVista.hull == null ? net.minecraft.core.BlockPos.ZERO : PruebaMapaVista.hull.inPlot(0, 0, 0);
            for (int k = 0; k < Math.min(9, js.size()); k++) {
                var j = js.get(k);
                top.append(String.format(" [%.1f %.1f %.1f eje %d %+d, %.1f m3/s a %.1f, de %d a %d]", s.layout.ox + j.x() - zero.getX(), s.layout.oy + j.y() - zero.getY(), s.layout.oz + j.z() - zero.getZ(), j.axis(), j.dir(), j.flow(), j.speed(), j.from(), j.room()));
            }
            Hundimiento.LOG.info("[prueba] chorros{}", top);
            Hundimiento.LOG.info("[prueba] {}: salas {}, agua {}, chorros {}, mascara {}, fps {}", name, s.layout.roomCount, water, s.jets.length, SeaMask.isActive(), mc.getFps());
        }
    }

    private static void run(Minecraft mc) {
        boolean map = System.getProperty("hundimiento.guion", "todo").equals("mapa");
        if (map && created && mc.level == null) PruebaMapaVista.open(mc);
        if (!created && map) {
            if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) created = true;
            return;
        }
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
        if (map) {
            if (PruebaMapaVista.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("mar")) {
            if (PruebaMar.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("paquete")) {
            if (PruebaPaquete.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("playa")) {
            if (PruebaPlaya.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("roces")) {
            if (PruebaRoces.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("estela")) {
            if (PruebaEstela.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("varado")) {
            if (PruebaVarado.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("salida")) {
            if (PruebaSalida.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("lana")) {
            if (PruebaCasco.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("britanico")) {
            if (PruebaBritanico.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("cascadas")) {
            if (PruebaCascadas.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("fondo")) {
            if (PruebaFondo.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("acero")) {
            if (PruebaAcero.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("inunda")) {
            if (PruebaInunda.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("romper")) {
            if (PruebaRomper.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("prototipo")) {
            if (PruebaPrototipo.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("escotilla")) {
            if (PruebaEscotilla.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("avalancha")) {
            if (PruebaAvalancha.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("fluido")) {
            if (PruebaFluido.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("chapa")) {
            if (PruebaChapa.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("agua")) {
            if (PruebaAgua.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("fuego")) {
            if (PruebaFuego.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("golpes")) {
            if (PruebaGolpes.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("pecio")) {
            if (PruebaPecio.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("helice")) {
            if (PruebaHelice.tick(mc, tick)) mc.stop();
            return;
        }
        if (System.getProperty("hundimiento.guion", "todo").equals("vista")) {
            if (PruebaVista.tick(mc, tick)) mc.stop();
            return;
        }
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
            case 1870 -> shot(mc, "17-partiendose");
            case 1955 -> shot(mc, "18-partido");
            // Un barco de pasajeros que hace agua por la proa, levanta la popa y se parte.
            case 1960 -> server(level -> {
                crash.body().markRemoved();
                com.leorivdia.hundimiento.ship.ShipManager.SPLITS.keySet().forEach(dev.ryanhcode.sable.sublevel.ServerSubLevel::markRemoved);
                com.leorivdia.hundimiento.Config.VELOCIDAD.set(3.0);
                Prueba.deep(level, 130, 0, 210, 150, 0, true);
                liner = Prueba.build(level, new net.minecraft.core.BlockPos(162, 0 - 5, 15), 15, 22, 110, PruebaCliente::liner);
            });
            case 2045 -> server(level -> {
                aim(level, liner.world(62, 22, 78), liner.world(7, 7, 52));
                for (int k : new int[]{100, 101, 88, 89, 76, 77, 64, 65}) for (int y = 1; y < 4; y++) for (int x : new int[]{0, 14, 1, 13}) level.setBlock(liner.inPlot(x, y, k), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            });
            case 2075 -> shot(mc, "19-titanic-1");
            case 2250 -> shot(mc, "20-titanic-2");
            default -> {
                if (tick > 2250 && tick < 12000 && liner != null) titanic(mc);
            }
        }
    }

    private static int breakTick, shots;

    private static void titanic(Minecraft mc) {
        if (breakTick == 0) {
            if (tick % 10 == 0) server(level -> {
                var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, liner.body());
                if (ship == null || ship.sim() == null || broken) return;
                double trim = liner.trim();
                if (tick % 200 == 0) Hundimiento.LOG.info("[prueba] trimado {} esfuerzo {} agua {}", trim, ship.backbone().ratio(), ship.sim().totalWater());
                if (trim > 17 || tick > 4300) {
                    broken = true;
                    ship.backbone().force();
                }
            });
            if (broken) {
                breakTick = tick;
                shot(mc, "21-titanic-3");
            }
            return;
        }
        int since = tick - breakTick, t = since;
        for (int moment : new int[]{8, 20, 32, 44, 56, 70, 90, 130, 200, 300}) if (t == moment) shot(mc, "22-titanic-" + (char) ('a' + shots++));
        // Ya en el fondo, se vacia la piscina para ver bien como ha quedado.
        if (drained == 0 && t > 600 && t % 20 == 0) server(level -> {
            int down = 0;
            if (since % 400 == 0) for (var ship : com.leorivdia.hundimiento.ship.ShipManager.ships(level)) if (ship.sim() != null && ship.isPiece() && ship.sim().layout.totalRoomCells() > 500) Hundimiento.LOG.info("[prueba] {} s: {}", since / 20, ship.wreckState());
            for (var ship : com.leorivdia.hundimiento.ship.ShipManager.ships(level)) if (ship.isPiece() && ship.sim() != null && ship.sim().layout.totalRoomCells() > 500 && ship.isResting() && ship.body.logicalPose().position().y() < Prueba.FLOOR + 30) down++;
            if (down >= 2 && ++calm > 20 || since > 5600) {
                Prueba.deep(level, 130, 0, 210, 150, 0, false);
                drained = -1;
            }
        });
        if (drained == -1) drained = t;
        if (drained <= 0) return;
        t = t - drained + 1300;
        for (int k = 0; k < 6; k++) {
            int view = k;
            if (t == 1400 + k * 60) server(level -> wreck(level, view));
            if (t == 1450 + k * 60) shot(mc, "23-pecio-" + k);
        }
        if (t == 1780) mc.stop();
    }

    private static volatile int drained, calm;

    /** Vistas de las dos mitades posadas en el fondo. */
    private static void wreck(net.minecraft.server.level.ServerLevel level, int view) {
        var splits = com.leorivdia.hundimiento.ship.ShipManager.SPLITS.keySet();
        var body = view < 3 || splits.isEmpty() ? liner.body() : splits.iterator().next();
        var box = body.boundingBox();
        Vector3d c = new Vector3d((box.minX() + box.maxX()) / 2, (box.minY() + box.maxY()) / 2, (box.minZ() + box.maxZ()) / 2);
        double[][] from = {{34, 16, 8}, {-22, 13, 34}, {-20, 12, -36}};
        double[] f = from[view % 3];
        aim(level, new Vector3d(c).add(f[0], f[1], f[2]), c);
    }

    private static volatile boolean broken;
    private static volatile Prueba.Hull liner;

    /** Transatlantico de 110: casco negro, superestructura blanca y tres chimeneas. */
    static BlockState liner(int x, int y, int z) {
        BlockState black = Blocks.DARK_OAK_PLANKS.defaultBlockState(), red = Blocks.MANGROVE_PLANKS.defaultBlockState(), white = Blocks.BIRCH_PLANKS.defaultBlockState(),
                deck = Blocks.OAK_PLANKS.defaultBlockState(), glass = Blocks.GLASS.defaultBlockState();
        double bow = Math.min(1, 0.12 + (109 - z) / 16.0), stern = Math.min(1, 0.45 + z / 14.0), half = 7.4 * bow * stern * Math.min(1, 0.62 + y / 8.0), off = Math.abs(x - 7);
        if (y < 11) {
            if (off > half) return null;
            boolean shell = off > half - 1.25 || y == 0 || z == 0 || z == 109;
            if (shell) return y < 5 ? red : y == 8 && z % 3 == 1 && off > 2 ? glass : black;
            if (z % 12 == 0 && y < 8) return black;
            if (y == 8 || y == 10) return z % 12 > 5 && z % 12 < 8 && off < 2 ? null : deck;
            return null;
        }
        if (z > 26 && z < 86 && off <= 4 && y < 15) {
            boolean wall = off == 4 || z == 27 || z == 85 || y == 14;
            return wall ? y == 12 && z % 2 == 0 && y != 14 ? glass : white : null;
        }
        for (int c : new int[]{38, 56, 74}) {
            double d = Math.hypot(x - 7, z - c - (y - 15) * -0.15);
            if (y >= 15 && y < 22 && d < 2.3 && d > 1.2) return y > 19 ? Blocks.BLACK_WOOL.defaultBlockState() : Blocks.ORANGE_TERRACOTTA.defaultBlockState();
        }
        return null;
    }
}
