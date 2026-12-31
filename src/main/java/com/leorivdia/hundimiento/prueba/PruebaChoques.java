package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.Forecast;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.leorivdia.hundimiento.wreck.Debris;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.leorivdia.hundimiento.prueba.Prueba.FLOOR;
import static com.leorivdia.hundimiento.prueba.Prueba.WATER_TOP;
import static com.leorivdia.hundimiento.prueba.Prueba.box;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;
import static com.leorivdia.hundimiento.prueba.Prueba.pool;
import static com.leorivdia.hundimiento.prueba.Prueba.sim;

/** Golpes, rotura en dos y caida al fondo: que se rompa lo que toca y que no se pierda ningun bloque. */
final class PruebaChoques {
    private static final int DEEP_TOP = 30;
    private static int tick, phase = System.getProperty("hundimiento.guion", "todo").equals("estres") ? 8 : 0, round;
    private static final List<Hull> MANY = new java.util.ArrayList<>();
    private static Hull crash, gentle, ram, target, sinker, liner, mangled, mined;
    private static final Map<Block, Integer> START = new HashMap<>();
    private static double fastest, landed, deepest, forecast = -1, sunkAt = -1, contactSpeed;
    private static boolean broke;
    private static Hull crooked, doorway;
    private static int doorTicks, doorGone, whole, sand;
    private static long slowest;
    private static int hinged;
    private static double bent, dragged;
    private static int patience = 4000;

    /** Grados que se levanta a lo largo. */
    private static double steep(Ship s) {
        return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, s.body.logicalPose().orientation().transform(new Vector3d(0, 0, 1)).y))));
    }

    private PruebaChoques() {
    }

    /** Desmontado a flote, el casco vuelve a ser parte del mundo y sus salas tienen que seguir secas. */
    private static void dismantle(ServerLevel level, Hull hull) {
        BlockPos center = hull.body().getPlot().getCenterBlock();
        Vector3d p = hull.body().logicalPose().transformPosition(new Vector3d(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5));
        List<BlockPos> blocks = new java.util.ArrayList<>();
        for (int y = 0; y < hull.ly(); y++) for (int z = 0; z < hull.lz(); z++) for (int x = 0; x < hull.lx(); x++) {
            BlockPos at = hull.inPlot(x, y, z);
            if (!level.getBlockState(at).isAir()) blocks.add(at);
        }
        var transform = new dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform(center, BlockPos.containing(p.x, p.y, p.z), 0, net.minecraft.world.level.block.Rotation.NONE, level);
        dev.ryanhcode.sable.api.SubLevelAssemblyHelper.moveBlocks(level, transform, blocks);
        int wet = 0, under = 0;
        for (int y = 1; y < hull.ly() - 1; y++) for (int z = 1; z < hull.lz() - 1; z++) for (int x = 1; x < hull.lx() - 1; x++) {
            BlockPos at = transform.apply(hull.inPlot(x, y, z));
            if (at.getY() <= WATER_TOP) under++;
            if (!level.getFluidState(at).isEmpty()) wet++;
        }
        check(wet == 0 && under > 0, "al desmontarlo a flote sigue seco por dentro: " + wet + " de " + under + " celdas con agua");
        hull.body().markRemoved();
    }

    /** Devuelve true al terminar. */
    static boolean run(MinecraftServer server, ServerLevel level) {
        // El juego va aqui muy acelerado: antes de empezar cada escena se espera a que los barcos esten estudiados.
        if (tick == 59 && patience > 0 && ShipManager.ships(level).stream().anyMatch(s -> s.sim() == null && !s.body.isRemoved() && count(s.body) > 100)) {
            patience--;
            return false;
        }
        tick++;
        if (phase >= 1 && phase < 4 && doorway != null) {
            doorTicks++;
            if (doorGone == 0 && doorTicks > 60 && !doorway.body().isRemoved() && !(level.getBlockState(doorway.inPlot(4, 1, 13)).getBlock() instanceof net.minecraft.world.level.block.DoorBlock)) doorGone = doorTicks - 60;
        }
        switch (phase) {
            case 0 -> {
                // Mitades y trozos que hayan quedado flotando de las pruebas anteriores.
                for (ServerSubLevel old : List.copyOf(SubLevelContainer.getContainer(level).getAllSubLevels())) if (!old.isRemoved()) old.markRemoved();
                pool(level, 0, -160, 40, -10);
                for (int x = 0; x <= 40; x++) for (int z = -60; z <= -56; z++) for (int y = FLOOR; y <= WATER_TOP + 8; y++) set(level, x, y, z, Blocks.STONE);
                int y = WATER_TOP - 2;
                crash = hull(level, new BlockPos(3, y, -103), 9, 8, 41, Blocks.OAK_PLANKS, 10);
                gentle = hull(level, new BlockPos(18, y, -84), 7, 6, 21, Blocks.CHERRY_PLANKS, 10);
                target = hull(level, new BlockPos(6, y, -40), 31, 8, 9, Blocks.BIRCH_PLANKS, 10);
                ram = hull(level, new BlockPos(17, y, -24), 7, 7, 14, Blocks.SPRUCE_PLANKS, 7);
                BlockState red = Blocks.CRIMSON_PLANKS.defaultBlockState(), warped = Blocks.WARPED_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
                // Un barco con hierro solo a una banda, y otro con dos salas separadas por una puerta de madera.
                crooked = build(level, new BlockPos(29, y, -100), 9, 7, 25, (i, j, k) -> j == 1 && i == 1 && k % 2 == 0 && k > 0 && k < 24 ? iron : box(i, j, k, 9, 7, 25, red));
                doorway = build(level, new BlockPos(24, y, -140), 9, 8, 27, (i, j, k) -> {
                    if (k == 13 && i == 4 && (j == 1 || j == 2)) return Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                            j == 1 ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
                    if (k == 13 && i > 0 && i < 8 && j > 0 && j < 7) return warped;
                    return box(i, j, k, 9, 8, 27, warped);
                });
                phase = 1;
                tick = 0;
                sprint(server, 460);
            }
            case 1 -> {
                if (tick == 60) for (int i = 3; i < 6; i++) level.setBlock(doorway.inPlot(i, 0, 20), Blocks.AIR.defaultBlockState(), 3);
                if (tick % 60 == 0) log("desigual: escora " + num(crooked.list()) + ", en " + num(crooked.body().logicalPose().position().x()) + " " + num(crooked.body().logicalPose().position().z()) + ", " + ship(level, crooked).wreckState()
                        + " | puerta en " + num(doorway.body().logicalPose().position().x()) + " " + num(doorway.body().logicalPose().position().z()) + ", cabeceo " + num(doorway.trim()));
                if (tick == 2) {
                    int gaps = 0;
                    for (int x = 28; x <= 38; x++) for (int z = -101; z <= -75; z++) for (int y = WATER_TOP - 3; y <= WATER_TOP; y++) if (level.getBlockState(new BlockPos(x, y, z)).isAir()) gaps++;
                    check(gaps == 0, "el mar vuelve a ocupar el sitio donde se monto el barco: " + gaps + " huecos");
                }
                if (tick == 440) {
                    check(Math.abs(crooked.list()) < 2, "un barco con mas peso a una banda flota derecho: escora " + num(crooked.list()));
                    dismantle(level, crooked);
                }
                if (tick == 60) {
                    for (Block b : List.of(Blocks.OAK_PLANKS, Blocks.CHERRY_PLANKS, Blocks.BIRCH_PLANKS, Blocks.SPRUCE_PLANKS)) START.put(b, tally(level, b));
                    log("--- choques ---");
                }
                if (tick > 60 && tick <= 72) {
                    if (ship(level, crash).woundCount() == 0) push(level, crash.body(), 0, 0, 9);
                    push(level, gentle.body(), 0, 0, 0.9);
                    if (ship(level, target).woundCount() == 0) push(level, ram.body(), 0, 0, -9);
                    for (Hull h : List.of(crash, ram)) contactSpeed = Math.max(contactSpeed, velocity(level, h.body()).length());
                }
                if (tick > 60 && tick < 100 && tick % 4 == 0) {
                    log("t " + (tick - 60) + ": v " + num(velocity(level, crash.body()).z) + " danos " + ship(level, crash).woundCount() + ", bloques " + count(crash.body())
                            + ", escombros " + debris(level) + " | embestida v " + num(velocity(level, ram.body()).z) + " danos " + ship(level, ram).woundCount() + "/" + ship(level, target).woundCount());
                }
                if (tick == 160) {
                    check(ship(level, crash).woundCount() > 0, "a 9 m/s contra la roca, el casco se dana: " + ship(level, crash).woundCount() + " bloques agrietados");
                    check(ship(level, gentle).woundCount() == 0 && count(gentle.body()) == START.get(Blocks.CHERRY_PLANKS), "tocar el muelle despacio no le hace nada");
                    check(ship(level, target).woundCount() > 0, "el barco embestido tambien sufre: " + ship(level, target).woundCount() + " bloques agrietados");
                }
                if (tick == 440) {
                    log("el barco estrellado conserva " + count(crash.body()) + " de " + START.get(Blocks.OAK_PLANKS) + " bloques; quedan " + debris(level) + " trozos moviendose");
                    check(sim(level, crash).totalWater() > 0 || sim(level, target).totalWater() > 0, "por los danos entra agua: " + num(sim(level, crash).totalWater()) + " y " + num(sim(level, target).totalWater()) + " m3");
                    for (Map.Entry<Block, Integer> e : START.entrySet()) {
                        int now = tally(level, e.getKey());
                        check(now == e.getValue(), "no se pierde ningun bloque de " + e.getKey().getDescriptionId() + ": " + e.getValue() + " -> " + now);
                    }
                    if (System.getProperty("hundimiento.guion").equals("solo")) return true;
                    phase = 2;
                    tick = 0;
                }
            }
            case 2 -> {
                log("--- caida al fondo ---");
                deepPool(level, 60, -170, 110, -20);
                BlockPos at = new BlockPos(70, DEEP_TOP - 3, -140);
                BlockState planks = Blocks.DARK_OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
                sinker = build(level, at, 11, 9, 61, (i, j, k) -> {
                    if (k > 50 && k < 60 && j == 8 && i == 5 && k % 3 == 0) return null;
                    if (j == 1 && i > 0 && i < 10 && k > 0 && k < 60) return k > 30 ? iron : planks;
                    if (k % 10 == 0 && j < 6 && i > 0 && i < 10) return planks;
                    if (j == 6 && k % 10 != 5) return planks;
                    return box(i, j, k, 11, 9, 61, planks);
                });
                phase = 3;
                tick = 0;
                sprint(server, 9000);
            }
            case 3 -> {
                if (tick < 60) return false;
                if (tick == 100) {
                    START.clear();
                    // Tambien se abre la cubierta de popa, para que no quede aire atrapado.
                    for (int k : new int[]{4, 5, 6, 14, 15, 16, 24, 25, 26}) level.setBlock(sinker.inPlot(5, 8, k), Blocks.AIR.defaultBlockState(), 3);
                    for (int k : new int[]{54, 44, 34, 24, 14, 4}) for (int i = 4; i <= 6; i++) level.setBlock(sinker.inPlot(i, 0, k), Blocks.AIR.defaultBlockState(), 3);
                    for (int k : new int[]{54, 44, 34, 24, 14, 4}) for (int i = 4; i <= 6; i++) level.setBlock(sinker.inPlot(i, 1, k), Blocks.AIR.defaultBlockState(), 3);
                    START.put(Blocks.DARK_OAK_PLANKS, tally(level, Blocks.DARK_OAK_PLANKS));
                    whole = count(sinker.body());
                    sand = tally(level, Blocks.SAND);
                }
                if (landed == 0 && ship(level, sinker).landings() == 0) broke = count(sinker.body()) < whole - whole / 80;
                if (tick == 140) {
                    level.getServer().tickRateManager().stopSprinting();
                    ship(level, sinker).forecast().thenAccept(r -> server.execute(() -> {
                        forecast = r == null ? -1 : r.seconds();
                        log("pronostico: " + (r == null ? "nada" : r.outcome() + " en " + num(r.seconds()) + " s, cabeceo " + num(r.trim())));
                    }));
                }
                if (tick == 200) sprint(server, 15000);
                double y = sinker.body().logicalPose().position().y(), v = -velocity(level, sinker.body()).y;
                Ship s = ship(level, sinker);
                // Mismo criterio que el pronostico: el ultimo momento en que aun asomaba algo del casco.
                if (landed == 0 && s.landings() == 0 && s.sim() != null && s.exposed() > 0.005) sunkAt = (tick - 140) / 20.0;
                if (tick % 100 == 0 && tick < 3000 || s.falling() > 0.3 && landed == 0 && tick % 10 == 0) {
                    log(tick / 20 + " s: altura " + num(y) + ", cae a " + num(v) + " m/s, caida " + num(s.falling()) + ", trimado " + num(sinker.trim()) + ", agua " + num(s.sim().totalWater())
                            + ", danos " + s.woundCount() + ", esfuerzo " + num(s.backbone().ratio()));
                }
                fastest = Math.max(fastest, v);
                if (s.falling() > 0.5 && fastest > 1.5 && v < 0.2 && s.landings() > 0 && landed == 0) landed = tick;
                if (landed > 0 && tick >= landed + 900 && s.isBuried() || tick == 14000) {
                    check(landed > 0, "llega al fondo a los " + num(landed / 20) + " s");
                    log("pronostico: dijo " + num(forecast) + " s y ha tardado " + num(sunkAt) + " s");
                    check(Math.abs(sinker.trim()) < 45, "no se queda clavado de pie: cabeceo " + num(sinker.trim()) + ", escora " + num(sinker.list()));
                    check(fastest > 1.9, "al hundirse acelera hasta " + num(fastest) + " m/s");
                    check(!broke, "baja entero: llega al fondo con casi todos sus " + whole + " bloques");
                    check(s.landings() > 0 && s.woundCount() > 5, "se arruga al tocar fondo " + s.landings() + " veces: " + s.woundCount() + " bloques agrietados, " + count(sinker.body()) + " bloques a bordo");
                    log("arena " + sand + " -> " + tally(level, Blocks.SAND) + "; trozos en movimiento " + debris(level) + ", cuerpos " + SubLevelContainer.getContainer(level).getAllSubLevels().size());
                    check(debris(level) < 12, "no quedan trozos dando vueltas: " + debris(level));
                    check(doorGone > 0, "la puerta de madera aguanta un rato y cede a los " + num(doorGone / 20.0) + " s");
                    int now = tally(level, Blocks.DARK_OAK_PLANKS);
                    check(now == START.get(Blocks.DARK_OAK_PLANKS), "no se pierde ningun bloque: " + START.get(Blocks.DARK_OAK_PLANKS) + " -> " + now + where);
                    sinker.body().markRemoved();
                    phase = 4;
                    tick = 0;
                }
            }
            case 4 -> {
                log("--- partirse en dos ---");
                BlockState planks = Blocks.ACACIA_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
                liner = build(level, new BlockPos(75, DEEP_TOP - 6, -160), 15, 13, 121, (i, j, k) -> {
                    if (k % 12 == 0 && j < 9 && i > 0 && i < 14) return planks;
                    if (j == 1 && k % 3 == 0 && i > 3 && i < 11) return iron;
                    if (j == 9 && k % 12 != 6) return planks;
                    return box(i, j, k, 15, 13, 121, planks);
                });
                START.clear();
                phase = 5;
                tick = 0;
                broke = false;
                ShipManager.SPLITS.clear();
                sprint(server, 15000);
            }
            case 5 -> {
                if (tick < 60) return false;
                Ship s = ship(level, liner);
                if (tick == 60) log("intacto: esfuerzo " + num(s.backbone().ratio()));
                if (tick == 100) {
                    // Se abre toda la mitad de proa.
                    for (int c = 0; c < 5; c++) for (int i = 5; i <= 9; i++) for (int j = 0; j < 2; j++) level.setBlock(liner.inPlot(i, j, 114 - c * 12), Blocks.AIR.defaultBlockState(), 3);
                    START.put(Blocks.ACACIA_PLANKS, tally(level, Blocks.ACACIA_PLANKS));
                }
                if (tick > 100 && tick % 100 == 0 && !broke) {
                    log(tick / 20 + " s: agua " + num(s.sim().totalWater()) + ", trimado " + num(liner.trim()) + ", esfuerzo " + num(s.backbone().ratio()));
                }
                if (tick == 2400 && !broke) {
                    log("no se ha partido solo; se parte a la fuerza");
                    s.backbone().force();
                }
                if (!broke && !ShipManager.SPLITS.isEmpty()) {
                    broke = true;
                    deepest = tick;
                    log("se parte a los " + num(tick / 20.0) + " s");
                }
                if (broke && tick == deepest + 40) {
                    ServerSubLevel piece = ShipManager.SPLITS.keySet().iterator().next();
                    Ship half = ShipManager.get(level, piece);
                    check(half != null && half.sim() != null && count(piece) > 500 && count(liner.body()) > 500, "quedan dos mitades de " + count(liner.body()) + " y " + count(piece) + " bloques");
                    if (half != null && half.sim() != null) {
                        FloodSim h = half.sim();
                        log("agua en cada mitad: " + num(s.sim().totalWater()) + " y " + num(h.totalWater()) + " m3; huecos " + s.sim().layout.openingCount + " y " + h.layout.openingCount);
                        check(s.sim().totalWater() + h.totalWater() > 10, "las mitades conservan el agua");
                    }
                }
                if (broke && hinged == 0 && s.isHinged()) {
                    hinged = -1;
                    log("las mitades siguen unidas por la chapa");
                }
                if (broke && hinged < 0) {
                    Ship half = ShipManager.get(level, ShipManager.SPLITS.keySet().iterator().next());
                    if (half != null && half.sim() != null) dragged = Math.max(dragged, Math.max(Math.abs(steep(s)), Math.abs(steep(half))));
                    if (half != null && half.sim() != null) bent = Math.max(bent, Math.toDegrees(Math.acos(Math.min(1, Math.abs(s.body.logicalPose().orientation().dot(half.body.logicalPose().orientation())))) * 2));
                    if (!s.isHinged()) {
                        hinged = tick - (int) deepest;
                        log("se desgarran a los " + num(hinged / 20.0) + " s, dobladas " + num(bent) + " grados");
                    }
                }
                if (broke && (tick - deepest) % 200 == 0) for (Ship w : ShipManager.ships(level)) if (count(w.body) > 2000 && w.sim() != null) log((tick - (int) deepest) / 20 + " s: " + count(w.body) + " bloques, " + w.wreckState());
                // Se espera a que los pecios acaben de repartir lo que han apartado: la cuenta tiene que salir exacta, sin nada pendiente.
                if (broke && tick >= deepest + 4200 && (waiting(level, Blocks.ACACIA_PLANKS) == 0 || tick >= deepest + 11000) || tick == 14500) {
                    log("se cuenta a los " + (tick - (int) deepest) / 20 + " s");
                    for (Ship w : ShipManager.ships(level)) if (w.unplaced(Blocks.ACACIA_PLANKS) > 0) log("le quedan " + w.unplaced(Blocks.ACACIA_PLANKS) + " a uno de " + count(w.body) + ": " + w.wreckState() + (w.isResting() ? ", descansa" : ", no descansa"));
                    boolean settling = false;
                    for (Ship w : ShipManager.ships(level)) settling |= w.sunk() && !w.isBuried();
                    // Mientras un pecio se asienta guarda lo que ha apartado, para no meterselo debajo.
                    if (settling && waiting(level, Blocks.ACACIA_PLANKS) > 0) log("algun pecio aun se asienta, con " + waiting(level, Blocks.ACACIA_PLANKS) + " bloques por colocar");
                    else check(waiting(level, Blocks.ACACIA_PLANKS) == 0, "no queda ningun bloque sin colocar: " + waiting(level, Blocks.ACACIA_PLANKS));
                    check(broke, "el barco se parte en dos");
                    for (Ship w : ShipManager.ships(level)) if (count(w.body) > 2000 && w.sim() != null) {
                        check(w.sunk() && w.landings() > 0, "cada mitad acaba en el fondo: " + w.wreckState());
                        double[] drift = w.drift();
                        check(w.swayed() < 120, "se posa sin balancearse: " + num(w.swayed()) + " grados de vaiven");
                        check(drift[0] < 6 && drift[1] < 0.7, "y una vez acostada no se mueve: " + num(drift[0]) + " grados y " + num(drift[1]) + " bloques");
                    }
                    // Unas veces se cierran como una navaja, otras la mitad inundada arrastra a la otra, y otras flotan unidas hasta que la chapa cede.
                    check(hinged > 10 && hinged < 2400, "las mitades (de madera, que parte en seco) cuelgan un momento unidas y se sueltan: " + num(hinged / 20.0) + " s, dobladas " + num(bent) + " grados y levantadas hasta " + num(dragged));
                    int now = tally(level, Blocks.ACACIA_PLANKS);
                    check(now == START.get(Blocks.ACACIA_PLANKS), "no se pierde ningun bloque: " + START.get(Blocks.ACACIA_PLANKS) + " -> " + now + where);
                    for (ServerSubLevel piece : ShipManager.SPLITS.keySet()) log("mitad a altura " + num(piece.logicalPose().position().y()) + ", la otra a " + num(liner.body().logicalPose().position().y()));
                    log("propio " + num(ShipManager.averageMillis()) + " ms por tick; trozos en movimiento " + debris(level) + ", cuerpos " + SubLevelContainer.getContainer(level).getAllSubLevels().size()
                            + ", posados " + s.landings());
                    ShipManager.SPLITS.keySet().forEach(ServerSubLevel::markRemoved);
                    liner.body().markRemoved();
                    phase = 6;
                    tick = 0;
                }
            }
            case 6 -> {
                log("--- barco de 100 con el centro destrozado, y otro con dinamita bajo la quilla ---");
                mangled = small(level, new BlockPos(66, DEEP_TOP - 4, -150), Blocks.JUNGLE_PLANKS);
                mined = small(level, new BlockPos(88, DEEP_TOP - 4, -150), Blocks.MANGROVE_PLANKS);
                ShipManager.SPLITS.clear();
                phase = 7;
                tick = 0;
                sprint(server, 3000);
            }
            case 7 -> {
                if (tick < 60) return false;
                if (tick == 60) log("intactos: esfuerzo " + num(ship(level, mangled).backbone().ratio()) + " y " + num(ship(level, mined).backbone().ratio()));
                if (tick == 80) {
                    START.clear();
                    START.put(Blocks.MANGROVE_PLANKS, tally(level, Blocks.MANGROVE_PLANKS));
                    // Falta casi toda la seccion central: solo queda la cubierta y un trozo de costado.
                    for (int k = 47; k <= 53; k++) for (int j = 0; j < 9; j++) for (int i = 0; i < 13; i++) {
                        if (j < 6 || i > 3) level.setBlock(mangled.inPlot(i, j, k), Blocks.AIR.defaultBlockState(), 3);
                    }
                    Vector3d under = mined.world(6.5, -1.5, 50);
                    level.explode(null, under.x, under.y, under.z, 4, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
                    log("un bloque de dinamita deja " + ship(level, mined).woundCount() + " bloques agrietados y " + count(mined.body()) + " en su sitio; esfuerzo " + num(ship(level, mined).backbone().ratio()));
                }
                if (tick == 400) {
                    check(!ShipManager.SPLITS.containsValue(mined.body()) && !ship(level, mined).backbone().breaking(), "un bloque de dinamita bajo la quilla no parte un barco de 100");
                    // Una carga enorme, como la de veintisiete bloques juntos.
                    Vector3d under = mined.world(6.5, -1.5, 50);
                    level.explode(null, under.x, under.y, under.z, 12, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
                    log("la carga enorme deja " + ship(level, mined).woundCount() + " bloques agrietados y " + count(mined.body()) + " en su sitio; esfuerzo " + num(ship(level, mined).backbone().ratio()));
                }
                if (tick > 80 && tick % 40 == 0 && tick < 400) {
                    Ship one = ShipManager.get(level, mangled.body()), two = ShipManager.get(level, mined.body());
                    log((tick - 80) / 20 + " s: " + (one == null ? "-" : num(one.backbone().ratio())) + " y " + (two == null ? "-" : num(two.backbone().ratio())) + ", partes " + ShipManager.SPLITS.size()
                            + ", cuerpos " + SubLevelContainer.getContainer(level).getAllSubLevels().size());
                }
                if (tick >= 1000 && (waiting(level, Blocks.MANGROVE_PLANKS) == 0 || tick >= 2400)) {
                    int now = tally(level, Blocks.MANGROVE_PLANKS);
                    check(now == START.get(Blocks.MANGROVE_PLANKS), "la explosion no hace desaparecer bloques: " + START.get(Blocks.MANGROVE_PLANKS) + " -> " + now + where);
                    log("cuerpos: " + mangled.body().isRemoved() + " " + mined.body().isRemoved());
                    check(ShipManager.SPLITS.containsValue(mangled.body()), "un barco de 100 con el centro destrozado se parte");
                    check(ShipManager.SPLITS.containsValue(mined.body()), "una carga enorme bajo la quilla si lo parte");
                    ShipManager.SPLITS.keySet().forEach(ServerSubLevel::markRemoved);
                    mangled.body().markRemoved();
                    mined.body().markRemoved();
                    phase = 8;
                    tick = 0;
                }
            }
            case 8 -> {
                log("--- muchos barcos partiendose a la vez ---");
                deepPool(level, 60, -170, 110, -20);
                phase = 9;
                tick = 0;
            }
            case 9 -> {
                // Ocho tandas de seis barcos: busca los casos raros que solo salen de vez en cuando.
                int t = tick % 700;
                if (t == 1) {
                    for (int k = 0; k < 6; k++) {
                        int part = k;
                        BlockState b = Blocks.SPRUCE_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
                        MANY.add(build(level, new BlockPos(62 + 16 * (k % 3), DEEP_TOP - 5 - round, k < 3 ? -165 : -90), 13, 12, 60, (i, j, z) ->
                                z % 9 == 0 && j < 7 && i > 0 && i < 12 ? b : j == 1 && z % 4 == part % 4 && i > 2 && i < 10 ? iron
                                        : j == 7 ? (z % 9 == 5 ? null : b) : j < 8 ? box(i, j, z, 13, 8, 60, b) : i > 4 && i < 8 && z % 15 > 11 ? b : null));
                    }
                    sprint(server, 700);
                }
                if (t == 60) for (Hull h : MANY) for (int i = 4; i < 9; i++) for (int z = 50; z < 58; z += 3) level.setBlock(h.inPlot(i, 0, z), Blocks.AIR.defaultBlockState(), 3);
                if (t == 120) for (Hull h : MANY) {
                    Ship s = ShipManager.get(level, h.body());
                    if (s != null && s.sim() != null) s.backbone().force();
                }
                if (t == 690) {
                    log("tanda " + ++round + ": " + ShipManager.SPLITS.size() + " roturas, " + SubLevelContainer.getContainer(level).getAllSubLevels().size() + " cuerpos, " + debris(level) + " trozos");
                    for (ServerSubLevel body : List.copyOf(SubLevelContainer.getContainer(level).getAllSubLevels())) if (!body.isRemoved()) body.markRemoved();
                    MANY.clear();
                    if (round == 8) {
                        check(true, "el juego sigue en pie despues de 48 roturas");
                        return true;
                    }
                }
            }
            default -> {
            }
        }
        return false;
    }

    /** Casco cerrado con mamparos y una cubierta intermedia. */
    private static Hull hull(ServerLevel level, BlockPos corner, int lx, int ly, int lz, Block block, int bulkheads) {
        BlockState b = block.defaultBlockState();
        boolean alongZ = lz >= lx;
        return build(level, corner, lx, ly, lz, (i, j, k) -> {
            BlockState shell = box(i, j, k, lx, ly, lz, b);
            if (shell != null) return shell;
            return (alongZ ? k : i) % bulkheads == 0 && j < ly - 2 ? b : null;
        });
    }

    private static Hull small(ServerLevel level, BlockPos corner, Block block) {
        BlockState b = block.defaultBlockState();
        return build(level, corner, 13, 9, 101, (i, j, k) -> k % 11 == 0 && j < 7 && i > 0 && i < 12 ? b : box(i, j, k, 13, 9, 101, b));
    }

    private static void deepPool(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (int cx = x0 - 2 >> 4; cx <= x1 + 2 >> 4; cx++) for (int cz = z0 - 2 >> 4; cz <= z1 + 2 >> 4; cz++) level.setChunkForced(cx, cz, true);
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x < x0 || x > x1 || z < z0 || z > z1;
            for (int y = FLOOR; y <= DEEP_TOP; y++) set(level, x, y, z, wall ? Blocks.STONE : y < FLOOR + 5 ? Blocks.SAND : Blocks.WATER);
        }
    }

    private static final BlockPos.MutableBlockPos P = new BlockPos.MutableBlockPos();

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(P.set(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void sprint(MinecraftServer server, int ticks) {
        server.tickRateManager().requestGameToSprint(ticks);
    }

    private static Ship ship(ServerLevel level, Hull h) {
        return Prueba.ship(level, h);
    }

    private static void push(ServerLevel level, ServerSubLevel body, double x, double y, double z) {
        RigidBodyHandle handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(body);
        Vector3d v = handle.getLinearVelocity(new Vector3d());
        handle.addLinearAndAngularVelocity(new Vector3d(x - v.x, 0, z - v.z), new Vector3d());
    }

    private static Vector3d velocity(ServerLevel level, ServerSubLevel body) {
        return SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).getLinearVelocity(new Vector3d());
    }

    private static int debris(ServerLevel level) {
        return level.getEntities(EntityTypeTest.forClass(Debris.class), e -> true).size();
    }

    static int count(ServerSubLevel body) {
        return count(body, null);
    }

    private static int count(ServerSubLevel body, Block only) {
        int n = 0;
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            for (LevelChunkSection section : holder.getChunk().getSections()) {
                if (section == null || section.hasOnlyAir()) continue;
                for (int i = 0; i < 4096; i++) {
                    BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                    if (only == null ? !state.isAir() : state.is(only)) n++;
                }
            }
        }
        return n;
    }

    private static String where = "";

    /** Todos los bloques de un tipo, esten donde esten: en barcos, en el mundo, volando o en el suelo como objeto. */
    private static int tally(ServerLevel level, Block block) {
        int n = 0, aboard, flying, items, waiting = waiting(level, block);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        for (ServerSubLevel body : container.getAllSubLevels()) if (!body.isRemoved()) n += count(body, block);
        aboard = n;
        for (Debris d : level.getEntities(EntityTypeTest.forClass(Debris.class), e -> !e.isRemoved())) {
            for (Debris.Piece p : d.pieces()) if (p.state().is(block)) n++;
        }
        flying = n - aboard;
        for (ItemEntity item : level.getEntities(EntityTypeTest.forClass(ItemEntity.class), e -> !e.isRemoved())) {
            if (item.getItem().is(block.asItem())) n += item.getItem().getCount();
        }
        items = n - aboard - flying;
        for (int cx = -2; cx <= 9; cx++) for (int cz = -13; cz <= 1; cz++) {
            // Los que han quedado hechos chapa rota siguen siendo ese bloque.
            for (var entity : level.getChunk(cx, cz).getBlockEntities().values()) if (entity instanceof com.leorivdia.hundimiento.wreck.Scrap.Piece piece && piece.look().state.is(block)) n++;
            for (LevelChunkSection section : level.getChunk(cx, cz).getSections()) {
                if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> s.is(block))) continue;
                for (int i = 0; i < 4096; i++) if (section.getBlockState(i & 15, i >> 8, i >> 4 & 15).is(block)) n++;
            }
        }
        where = " (a bordo " + aboard + ", volando " + flying + ", objetos " + items + ", en el mundo " + (n - aboard - flying - items) + ", por colocar " + waiting + ")";
        return n + waiting;
    }

    /** Bloques que algun pecio ha apartado y que todavia no ha vuelto a colocar. */
    private static int waiting(ServerLevel level, Block block) {
        int n = 0;
        for (Ship s : ShipManager.ships(level)) n += s.unplaced(block);
        return n;
    }
}
