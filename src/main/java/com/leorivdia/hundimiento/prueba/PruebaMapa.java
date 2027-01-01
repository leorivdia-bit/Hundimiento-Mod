package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Construye el mapa: lee los planos del transatlantico, lo monta y lo deja flotando en el mar. */
public final class PruebaMapa {
    static int lx, ly, lz;
    private static BlockState[] palette;
    private static short[] cells;
    private static Prueba.Hull hull;
    private static int tick;
    private static final int SEA = 972, HIGH = 1200;
    private static final double DRAFT = 9.9;
    /** Hasta donde se genera mar de antemano: para hundirlo basta con el de alrededor. */
    private static final boolean SINK = System.getenv("MAPA_HUNDIR") != null && !System.getenv("MAPA_HUNDIR").isEmpty();
    private static final int FARX = SINK ? 7 : 22, FARZ = SINK ? 18 : 28;

    private PruebaMapa() {
    }

    private static void read(ServerLevel level) throws Exception {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(Files.newInputStream(Path.of(System.getenv("MAPA_BARCO"))))))) {
            lz = in.readInt();
            ly = in.readInt();
            lx = in.readInt();
            palette = new BlockState[in.readInt()];
            for (int i = 0; i < palette.length; i++) {
                byte[] name = new byte[in.readUnsignedShort()];
                in.readFully(name);
                String text = new String(name, "UTF-8");
                try {
                    palette[i] = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
                } catch (Exception e) {
                    Hundimiento.LOG.error("[prueba] no existe {}: {}", text, e.getMessage());
                    palette[i] = Blocks.OAK_PLANKS.defaultBlockState();
                }
            }
            cells = new short[lx * ly * lz];
            for (int i = 0; i < cells.length; i++) cells[i] = in.readShort();
        }
    }

    static boolean run(MinecraftServer server, ServerLevel level) throws Exception {
        tick++;
        if (tick == 1) {
            read(level);
            level.setDayTime(5500);
            var rules = level.getGameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
            rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, server);
            for (int cx = -FARX; cx <= FARX; cx++) for (int cz = -FARZ; cz <= FARZ; cz++) level.setChunkForced(cx, cz, true);
            Hundimiento.LOG.info("[prueba] mundo de {} a {}, planos de {} x {} x {}", level.getMinBuildHeight(), level.getMaxBuildHeight(), lx, ly, lz);
        }
        if (tick == 200) {
            for (int x : new int[]{-40, 0, 60}) Hundimiento.LOG.info("[prueba] fondo en {}: {}, superficie {}", x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, 0), level.getHeight(Heightmap.Types.WORLD_SURFACE, x, 0));
            long t = System.nanoTime();
            hull = Prueba.build(level, new BlockPos(-15, HIGH, -134), lx, ly, lz, (x, y, z) -> {
                int c = cells[x + lx * (y + ly * z)] & 0xFFFF;
                return c == 0 ? null : palette[c];
            });
            Hundimiento.LOG.info("[prueba] montado en {} ms, masa {}", (System.nanoTime() - t) / 1_000_000, hull.body().getMassTracker().getMass());
            var pose = hull.body().logicalPose();
            double low = hull.world(0, 0, 0).y;
            SubLevelPhysicsSystem.require(level).getPipeline().teleport(hull.body(), new Vector3d(pose.position()).add(0, SEA - DRAFT - low, 0), new Quaterniond(pose.orientation()));
        }
        if (tick > 200 && tick % 100 == 0) {
            Ship s = ShipManager.get(level, hull.body());
            Vector3d v = SubLevelPhysicsSystem.require(level).getPhysicsHandle(hull.body()).getLinearVelocity(new Vector3d());
            Hundimiento.LOG.info("[prueba] {} s: quilla a {} bajo el mar, cabeceo {}, escora {}, v {}, salas {}, huecos {}, agua {}, chimeneas {}, mod {} ms, tick {} ms", (tick - 200) / 20, SEA - hull.world(15.5, 0, 134.5).y, hull.trim(), hull.list(),
                    v.length(), s == null || s.sim() == null ? -1 : s.sim().layout.roomCount, s == null || s.sim() == null ? -1 : s.sim().layout.openingCount, s == null || s.sim() == null ? -1 : s.sim().totalWater(), "?", ShipManager.averageMillis(), server.getAverageTickTimeNanos() / 1e6);
        }
        if (tick == 260) platform(level);
        if (tick == 1190) for (int cx = -FARX; cx <= FARX; cx++) for (int cz = -FARZ; cz <= FARZ; cz++) if (Math.abs(cx) > 7 || Math.abs(cz) > 18) level.setChunkForced(cx, cz, false);
        if (tick == 1200) {
            functions(level);
            if ((System.getenv("MAPA_HUNDIR") == null || System.getenv("MAPA_HUNDIR").isEmpty())) return end(server, level);
            server.getPackRepository().reload();
            server.reloadResources(server.getPackRepository().getSelectedIds());
        }
        if (tick == 1299) {
            com.leorivdia.hundimiento.ship.Vigil.always = true;
            com.leorivdia.hundimiento.Config.VEJEZ.set(0.03);
        }
        if (tick == 1300) {
            boolean own = "rajar".equals(System.getenv("MAPA_HUNDIR"));
            var who = server.createCommandSourceStack().withPosition(net.minecraft.world.phys.Vec3.atCenterOf(new BlockPos(48, SEA + 1, 70)));
            server.getCommands().performPrefixedCommand(who, own ? "hundimiento rajar" : "function mapa:" + ("torpedo".equals(System.getenv("MAPA_HUNDIR")) ? "torpedo" : "iceberg"));
        }
        if (tick > 1300) {
            Ship s = ShipManager.get(level, hull.body());
            if (tick % 600 == 0 && s != null && s.sim() != null) Hundimiento.LOG.info("[prueba] hundiendose {} s: proa {} popa {}, cabeceo {}, escora {}, agua {} de {}, chimeneas caidas {}, {}, mod {} ms, tick {} ms", (tick - 1300) / 20, hull.world(15, 25, 268).y - SEA,
                    hull.world(15, 25, 0).y - SEA, hull.trim(), hull.list(), s.sim().totalWater(), s.sim().layout.totalRoomCells(), s.felled(), s.wreckState(), ShipManager.averageMillis(), server.getAverageTickTimeNanos() / 1e6);
            if (tick % 2400 == 0 && s != null && s.sim() != null && s.landings() == 0) {
                rooms(s);
                double now = s.sim().totalWater();
                if (now > 500 && now < 60000 && Math.abs(now - lastWater) < 1) {
                    Hundimiento.LOG.info("[prueba] se queda a flote con {} m3", now);
                    return true;
                }
                lastWater = now;
            }
            if (tick == 1301) server.tickRateManager().requestGameToSprint(400000);
            if (REAL) pace(server, level);
            boolean cut = System.getenv("MAPA_PARTIR") != null && !System.getenv("MAPA_PARTIR").isEmpty();
            if (cut && s != null && !split && s.sim() != null && s.sim().totalWater() > 0.45 * s.sim().layout.totalRoomCells()) {
                split = true;
                s.backbone().force();
                Hundimiento.LOG.info("[prueba] se le obliga a partirse");
            }
            for (Ship o : ShipManager.ships(level)) {
                if (o.isTower() || o.sim() == null || o.sim().layout.totalRoomCells() < 4000) continue;
                String who = o.body.getUniqueId().toString().substring(0, 4);
                int[] v = volcados.computeIfAbsent(who, k -> new int[]{-1, 0, 0});
                if (volcados.size() < 2) continue;
                if (v[0] < 0) v[0] = tick;
                int since = tick - v[0];
                if (since == 1 || since == 100 || since == 500) com.leorivdia.hundimiento.ship.Volcado.save(o, who + "-roto-" + since);
                if (o.landings() > 0 && v[1] == 0) v[1] = tick;
                if (v[1] > 0 && v[2] < 3 && (tick - v[1] == 1 || tick - v[1] == 120 || tick - v[1] == 600)) com.leorivdia.hundimiento.ship.Volcado.save(o, who + "-golpe-" + v[2]++);
            }
            if (tick % 100 == 0) for (Ship o : ShipManager.ships(level)) {
                if (o.isTower() || o.sim() == null || o.sim().layout.totalRoomCells() < 4000 || o.landings() > 0 && tick % 1200 != 0) continue;
                Hundimiento.LOG.info("[prueba] trozo {} a {} m, en {} {}: {}, tick {} ms", o.body.getUniqueId().toString().substring(0, 6), Math.round(SEA - o.body.logicalPose().position().y()), Math.round(o.body.logicalPose().position().x()), Math.round(o.body.logicalPose().position().z()), o.wreckState(), server.getAverageTickTimeNanos() / 1e6);
            }
            if (s != null && s.landings() > 0 && ++sinceDown == 40) perfil = new Perfil(Thread.currentThread());
            if (sinceDown == 60 || sinceDown == 200 || sinceDown == 400) {
                java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
                for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                    String what = e instanceof net.minecraft.world.entity.item.ItemEntity i ? "objeto " + i.getItem().getItem() : e instanceof net.minecraft.world.entity.item.FallingBlockEntity f ? "cae " + f.getBlockState().getBlock() : e.getType().toShortString();
                    kinds.merge(what, 1, Integer::sum);
                }
                Hundimiento.LOG.info("[prueba] entidades al llegar: {}", kinds);
            }
            if (sinceDown == 440 && perfil != null) {
                perfil.stop().forEach(t -> Hundimiento.LOG.info("[prueba] al llegar: {}", t));
                perfil = null;
            }
            boolean down = s != null && s.isResting() && s.landings() > 0;
            if (down && ++calm == 200) perfil = new Perfil(Thread.currentThread());
            if (calm == 500 && perfil != null) {
                perfil.stop().forEach(Hundimiento.LOG::info);
                perfil = null;
            }
            if (down && s.isBuried() && ++buried == 100) perfil = new Perfil(Thread.currentThread());
            if (buried == 400 && perfil != null) {
                perfil.stop().forEach(Hundimiento.LOG::info);
                perfil = null;
            }
            // Con el barco partido hay que esperar tambien a la popa.
            for (Ship o : ShipManager.ships(level)) {
                if (o.isTower() || o.sim() == null || o.sim().layout.totalRoomCells() < 4000 || o.isResting()) continue;
                buried = Math.min(buried, 450);
                calm = Math.min(calm, 9000);
            }
            if (LLEVAR && s != null && (buried > 600 || carried > 0) && carried < 900) {
                carried++;
                if (carried < 120) com.leorivdia.hundimiento.ship.Volcado.carry(s, 3);
                if (carried == 120) com.leorivdia.hundimiento.ship.Volcado.carry(s, 0);
                if (carried % 60 == 0) Hundimiento.LOG.info("[prueba] llevado {}: a {} de alto, clavado {}, {}", carried, Math.round(10 * s.body.logicalPose().position().y()) / 10.0, s.isBuried(), s.wreckState());
                return false;
            }
            return tick > 300000 || buried > 600 || calm > 11000;
        }
        return false;
    }

    /** La caida y el golpe, a la velocidad a la que se juega: a camara rapida el juego espera a los calculos, y ahi no se ven los fallos de ir justo. */
    private static final boolean REAL = System.getenv("MAPA_REAL") != null && !System.getenv("MAPA_REAL").isEmpty();
    private static final boolean LLEVAR = false;
    private static int carried;
    private static final java.util.Map<String, int[]> volcados = new java.util.HashMap<>();
    private static boolean slowed;
    private static double lastWater;

    /** Sala por sala, en el centro de cada compartimento y cubierta: cuanto tiene de agua y si le queda aire encerrado. */
    private static void rooms(Ship s) {
        int[] cuts = {269, 255, 241, 226, 210, 194, 176, 159, 142, 123, 113, 92, 72, 55, 39, 21, 4};
        String[] name = {"pique", "B1", "B2", "B3", "C6", "C5", "C4", "C3", "C2", "C1", "maq", "turb", "elec", "tun", "tun2", "popa"};
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < name.length; k++) {
            b.append(' ').append(name[k]).append(':');
            for (int y : new int[]{3, 6, 9, 12, 15, 18}) {
                int r = 0;
                for (int x = 15; x < 24 && r == 0; x++) r = s.roomAt(hull.inPlot(x, y, (cuts[k] + cuts[k + 1]) / 2 + 1));
                b.append(r == 0 ? " -" : " " + r + "=" + Math.round(100 * s.sim().water[r] / Math.max(1, s.sim().layout.roomCells[r])) + (s.sim().vented[r] ? "%" : "%a"));
            }
        }
        Hundimiento.LOG.info("[prueba] compartimentos (fondo, sollado, G, F, E, D):{}", b);
    }

    private static void pace(MinecraftServer server, ServerLevel level) {
        boolean falling = false;
        for (Ship o : ShipManager.ships(level)) {
            if (o.isTower() || o.sim() == null || o.sim().layout.totalRoomCells() < 4000 || o.isResting() && o.landings() > 0) continue;
            falling |= o.landings() > 0 || SubLevelPhysicsSystem.require(level).getPhysicsHandle(o.body).getLinearVelocity(new Vector3d()).y < -2;
        }
        if (falling == slowed) return;
        slowed = falling;
        if (falling) server.tickRateManager().stopSprinting();
        else server.tickRateManager().requestGameToSprint(400000);
        Hundimiento.LOG.info("[prueba] a velocidad {}", falling ? "real" : "rapida");
    }

    private static int calm, buried, sinceDown;
    private static boolean split;
    private static Perfil perfil;

    private static boolean end(MinecraftServer server, ServerLevel level) {
        // Las zonas del barco se quedan siempre cargadas: Sable no lo hace aparecer hasta que estan todas, y mide mas que la distancia de simulacion normal.
        return true;
    }

    /** Un pequeno embarcadero flotante junto a la amura, para aparecer sin caerse al agua. */
    private static void platform(ServerLevel level) {
        int px = 48, pz = 70;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            boolean rim = Math.abs(x) == 4 || Math.abs(z) == 4;
            level.setBlock(new BlockPos(px + x, SEA, pz + z), (rim ? Blocks.STRIPPED_SPRUCE_WOOD : Blocks.SPRUCE_PLANKS).defaultBlockState(), Block.UPDATE_ALL);
            if (Math.abs(x) == 4 && Math.abs(z) == 4) {
                level.setBlock(new BlockPos(px + x, SEA + 1, pz + z), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(new BlockPos(px + x, SEA + 2, pz + z), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        level.setDefaultSpawnPos(new BlockPos(px, SEA + 1, pz), 120);
    }

    /** Las ordenes del mapa. Los agujeros van en las coordenadas del propio barco, que no cambian aunque se mueva. */
    private static void functions(ServerLevel level) throws IOException {
        Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.DATAPACK_DIR).resolve("mapa/data/mapa/function");
        Files.createDirectories(dir);
        List<String> small = new ArrayList<>(), large = new ArrayList<>(), blast = new ArrayList<>();
        // Los seis primeros compartimentos, por la banda de estribor y cuatro metros y pico por debajo del agua, como en el Titanic.
        int[][] at = {{8, 12}, {17, 26}, {30, 41}, {45, 57}, {61, 73}, {76, 79}};
        for (int[] c : at) for (int k = 0; k < 3; k++) {
            int s = c[0] + (c[1] - c[0]) * k / 2, z = lz - 1 - s;
            for (int y = 5; y <= 6; y++) {
                int x = 0;
                while (x < lx && cells[x + lx * (y + ly * z)] == 0) x++;
                for (int depth = 0; depth < 5 && x + depth < lx / 2 && cells[x + depth + lx * (y + ly * z)] != 0; depth++) {
                    BlockPos p = hull.inPlot(x + depth, y, z);
                    String order = "setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air destroy";
                    if (k == 1 && y == 5) small.add(order);
                    large.add(order);
                }
            }
        }
        // Y como fue de verdad: un metro y pico cuadrado en total, por las costuras que se abrieron. Son doce, de un decimetro cuadrado cada una y las chapas de fuera quitadas donde hay dos.
        List<String> real = new ArrayList<>();
        for (int[] c : at) for (int k = 1; k <= 2; k++) {
            int s = c[0] + (c[1] - c[0]) * k / 3, z = lz - 1 - s, y = 5, x = 0;
            while (x < lx && cells[x + lx * (y + ly * z)] == 0) x++;
            int last = x;
            while (last + 1 < lx / 2 && last - x < 5 && cells[last + 1 + lx * (y + ly * z)] != 0) last++;
            for (; x < last; x++) {
                BlockPos p = hull.inPlot(x, y, z);
                real.add("setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air");
            }
            BlockPos p = hull.inPlot(last, y, z);
            real.add("hundimiento rajar " + p.getX() + " " + p.getY() + " " + p.getZ());
        }
        Files.write(dir.resolve("iceberg_real.mcfunction"), join(real, List.of("title @a actionbar {\"text\":\"El iceberg ha abierto las costuras de seis compartimentos\",\"color\":\"aqua\"}")));
        // Una brecha corrida de quince metros por compartimento, en nueve seguidos.
        int[][] torn = {{8, 12}, {17, 26}, {30, 41}, {45, 57}, {61, 73}, {77, 91}, {95, 108}, {112, 125}, {129, 144}};
        for (int[] c : torn) {
            int z0 = lz - 1 - c[1], z1 = lz - 1 - c[0];
            for (int y = 4; y <= 8; y++) for (int z = z0; z <= z1; z++) {
                int x = 0;
                while (x < lx && cells[x + lx * (y + ly * z)] == 0) x++;
                if ((y == 4 || y == 8) && (z * 7 + y) % 3 != 0) continue;
                for (int depth = 0; depth < 5 && x + depth < lx / 2 && (depth < 2 || cells[x + depth + lx * (y + ly * z)] != 0); depth++) {
                    BlockPos p = hull.inPlot(x + depth, y, z);
                    blast.add("setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air" + ((z * 5 + y) % 9 == 0 ? " destroy" : ""));
                }
            }
        }
        String done = "playsound minecraft:entity.generic.explode master @a ~ ~ ~ 0.6 0.5";
        Files.write(dir.resolve("iceberg.mcfunction"), join(small, List.of("title @a actionbar {\"text\":\"El casco se ha abierto por estribor en seis compartimentos\",\"color\":\"aqua\"}")));
        Files.write(dir.resolve("iceberg_grande.mcfunction"), join(large, List.of("title @a actionbar {\"text\":\"Una brecha enorme por estribor\",\"color\":\"red\"}")));
        Files.write(dir.resolve("torpedo.mcfunction"), join(blast, List.of("playsound minecraft:entity.generic.explode master @a ~ ~ ~ 1 0.5", "title @a actionbar {\"text\":\"Todo el costado de estribor, abierto\",\"color\":\"dark_red\"}")));
        Files.write(dir.resolve("ver.mcfunction"), List.of("effect give @a minecraft:night_vision infinite 0 true", "effect give @a minecraft:water_breathing infinite 0 true", "effect give @a minecraft:conduit_power infinite 0 true"));
        Files.write(dir.resolve("normal.mcfunction"), List.of("effect clear @a"));
        Files.write(dir.resolve("ayuda.mcfunction"), List.of(
                "tellraw @a {\"text\":\"El Titanic, a tamano real, con mil metros de agua debajo. Pulsa una orden:\",\"color\":\"gold\"}",
                button("Ver en la oscuridad y respirar bajo el agua", "/function mapa:ver", "green"),
                button("Quitar los efectos", "/function mapa:normal", "gray"),
                button("Iceberg de verdad (las costuras abiertas, como en 1912: tarda horas)", "/function mapa:iceberg_real", "white"),
                button("Iceberg rapido (se parte a los veinte minutos)", "/function mapa:iceberg", "aqua"),
                button("Brecha enorme (se hunde deprisa)", "/function mapa:iceberg_grande", "red"),
                button("Costado abierto de punta a punta (se hunde muy deprisa)", "/function mapa:torpedo", "dark_red")));
        BlockPos o = hull.inPlot(0, 0, 0);
        Files.writeString(level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("barco.txt"), o.getX() + " " + o.getY() + " " + o.getZ() + " " + hull.body().getUniqueId());
        Hundimiento.LOG.info("[prueba] ordenes escritas en {}, origen {}", dir, o);
    }

    private static String button(String text, String order, String color) {
        return "tellraw @a {\"text\":\" > " + text + "\",\"color\":\"" + color + "\",\"clickEvent\":{\"action\":\"run_command\",\"value\":\"" + order + "\"}}";
    }

    private static List<String> join(List<String> a, List<String> b) {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }
}
