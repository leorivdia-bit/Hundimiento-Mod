package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Pruebas dentro del juego: construye barcos en una piscina, les abre huecos y mide lo que pasa. Solo se activa en desarrollo. */
public final class Prueba {
    public static final int FLOOR = -60, WATER_TOP = -34;
    /** todo, corta (sin los barcos mas grandes) o choques (solo las pruebas de golpes). */
    private static final String GUION = System.getProperty("hundimiento.guion", "todo");
    private static final List<String> REPORT = new ArrayList<>();
    private static int tick, step;
    private static boolean failed;

    private Prueba() {
    }

    public static void watch() {
        Vigia.start();
    }

    public static void start() {
        if (System.getProperty("hundimiento.prueba").equals("servidor")) {
            watch();
            NeoForge.EVENT_BUS.addListener((dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent e) -> nativeStart = System.nanoTime());
            NeoForge.EVENT_BUS.addListener((dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent e) -> nativeSum += System.nanoTime() - nativeStart);
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
                native_ += (nativeSum / 1e6 - native_) * 0.15;
                nativeSum = 0;
                try {
                    if (GUION.equals("red")) {
                        if (step != 99 && PruebaRed.run(e.getServer())) finish(e.getServer(), !failed);
                    } else run(e.getServer());
                } catch (Throwable t) {
                    Hundimiento.LOG.error("La prueba ha fallado", t);
                    log("FALLO excepcion: " + t);
                    finish(e.getServer(), false);
                }
            });
        }
    }

    // ---------------------------------------------------------------- piezas

    public static void pool(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (int cx = x0 - 2 >> 4; cx <= x1 + 2 >> 4; cx++) for (int cz = z0 - 2 >> 4; cz <= z1 + 2 >> 4; cz++) level.setChunkForced(cx, cz, true);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x < x0 || x > x1 || z < z0 || z > z1;
            for (int y = FLOOR; y <= WATER_TOP; y++) {
                level.setBlock(p.set(x, y, z), (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /** Piscina honda con fondo de arena ondulado; con water a false se vacia. */
    /** Fondo de las pruebas: arena, o arcilla mas honda si se pide. */
    private static final boolean CLAY = "arcilla".equals(System.getenv("PRUEBA_FONDO"));

    public static void deep(ServerLevel level, int x0, int z0, int x1, int z1, int top, boolean water) {
        for (int cx = x0 - 2 >> 4; cx <= x1 + 2 >> 4; cx++) for (int cz = z0 - 2 >> 4; cz <= z1 + 2 >> 4; cz++) level.setChunkForced(cx, cz, true);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean wall = x < x0 || x > x1 || z < z0 || z > z1;
            int bed = FLOOR + (CLAY ? 13 : 7) + (int) Math.round(1.2 * Math.sin(x * 0.11) + Math.cos(z * 0.07 + x * 0.05));
            for (int y = FLOOR; y <= top; y++) {
                p.set(x, y, z);
                if (!water) {
                    if (wall && y > FLOOR + 3 || !wall && !level.getFluidState(p).isEmpty()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    continue;
                }
                level.setBlock(p, (wall ? Blocks.STONE : y < bed ? CLAY ? Blocks.CLAY : Blocks.SAND : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /** Barco de prueba y la esquina que ocupaba en el mundo. */
    public record Hull(ServerSubLevel body, BlockPos corner, BlockPos anchor, int lx, int ly, int lz) {
        public BlockPos inPlot(int x, int y, int z) {
            return corner.offset(x, y, z).subtract(anchor).offset(body.getPlot().getCenterBlock());
        }

        public Vector3d world(double x, double y, double z) {
            BlockPos o = inPlot(0, 0, 0);
            return body.logicalPose().transformPosition(new Vector3d(o.getX() + x, o.getY() + y, o.getZ() + z));
        }

        /** Grados que baja la proa (extremo de z alta) y que cae la banda de x alta. */
        public double trim() {
            return Math.toDegrees(Math.asin(clamp((world(0, 0, 0).y - world(0, 0, lz).y) / lz)));
        }

        public double list() {
            return Math.toDegrees(Math.asin(clamp((world(0, 0, 0).y - world(lx, 0, 0).y) / lx)));
        }

        private static double clamp(double v) {
            return Math.max(-1, Math.min(1, v));
        }
    }

    public interface Shape {
        BlockState at(int x, int y, int z);
    }

    public static Hull build(ServerLevel level, BlockPos corner, int lx, int ly, int lz, Shape shape) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int y = 0; y < ly; y++) for (int z = 0; z < lz; z++) for (int x = 0; x < lx; x++) {
            BlockState state = shape.at(x, y, z);
            if (state == null) continue;
            BlockPos pos = corner.offset(x, y, z);
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            blocks.add(pos);
        }
        BlockPos anchor = blocks.getFirst();
        ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, anchor, blocks,
                new BoundingBox3i(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + lx - 1, corner.getY() + ly - 1, corner.getZ() + lz - 1));
        return new Hull(body, corner, anchor, lx, ly, lz);
    }

    public static BlockState box(int x, int y, int z, int lx, int ly, int lz, BlockState wall) {
        return x == 0 || y == 0 || z == 0 || x == lx - 1 || y == ly - 1 || z == lz - 1 ? wall : null;
    }

    // ---------------------------------------------------------------- guion del servidor

    private static final int[][] SIZES = {{36, 26, 280}, {60, 44, 500}, {90, 74, 800}};
    private static int[] size = SIZES[0];
    private static int round;
    private static Hull a, b, c, d, big, raft, block, stone, cabins;
    private static double before, trimMax, start, saved;
    private static Pig pig;
    private static boolean swam;
    private static Hull vaultWood, vaultIron;

    /** Caja de hierro con una puerta en el costado: se va al fondo. */
    private static Hull vault(ServerLevel level, BlockPos corner, Block door) {
        BlockState iron = Blocks.IRON_BLOCK.defaultBlockState();
        return build(level, corner, 5, 5, 7, (i, j, k) -> i == 0 && k == 3 && (j == 1 || j == 2)
                ? door.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, j == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER)
                : box(i, j, k, 5, 5, 7, iron));
    }

    private static boolean news;
    private static Perfil perfil;
    private static int waited;
    private static double usual;
    private static Vector3d home;
    private static long nativeStart, nativeSum;
    private static double native_;
    private static long timer;

    private static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        tick++;
        if (tick < 40) return;
        if (step == 0 && (GUION.equals("choques") || GUION.equals("estres") || GUION.equals("nuevas") || GUION.equals("solo"))) step = 50;
        if (step == 0 && GUION.equals("lana")) {
            if (PruebaLana.run(server, level)) finish(server, !failed);
            return;
        }
        if (step == 0 && GUION.equals("raros")) {
            if (PruebaRaros.run(server, level)) finish(server, !failed);
            return;
        }
        if (step == 0 && GUION.equals("medidas")) {
            if (PruebaMedidas.run(server, level)) finish(server, !failed);
            return;
        }
        if (step == 0 && GUION.equals("mapa")) {
            try {
                if (PruebaMapa.run(server, level)) finish(server, true);
            } catch (Exception e) {
                Hundimiento.LOG.error("[prueba] no se puede hacer el mapa", e);
                finish(server, false);
            }
            return;
        }
        if (step == 0 && GUION.equals("larga")) {
            if (PruebaLarga.run(server, level)) finish(server, !failed);
            return;
        }
        if (step == 0 && GUION.equals("grandes")) {
            Config.OLEAJE.set(0.0);
            step = 5;
        }
        if (step == 50) {
            Config.OLEAJE.set(0.0);
            Config.CHOQUES.set(true);
            if (!news && !GUION.equals("estres") && !GUION.equals("solo")) {
                news = PruebaNovedades.run(server, level);
                return;
            }
            if (!GUION.equals("nuevas") && !PruebaChoques.run(server, level)) return;
            if (GUION.equals("choques") || GUION.equals("estres") || GUION.equals("nuevas") || GUION.equals("solo")) {
                finish(server, !failed);
                return;
            }
            step = 5;
            tick = 40;
        }
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
        switch (step) {
            case 0 -> {
                Config.OLEAJE.set(0.0);
                // Estas pruebas miden la inundacion: los golpes contra el fondo tienen las suyas.
                Config.CHOQUES.set(false);
                pool(level, 0, 0, 100, 60);
                int y = WATER_TOP - 1;
                a = build(level, new BlockPos(6, y, 6), 9, 7, 17, (i, j, k) -> box(i, j, k, 9, 7, 17, planks));
                b = build(level, new BlockPos(24, y, 6), 9, 7, 31, (i, j, k) -> k % 10 == 0 && i > 0 && i < 8 && j < 6 ? planks : box(i, j, k, 9, 7, 31, planks));
                c = build(level, new BlockPos(42, y, 6), 11, 7, 25, (i, j, k) -> j == 6 && i > 0 && i < 10 && k > 0 && k < 24 ? null : box(i, j, k, 11, 7, 25, planks));
                // Solo se inunda la banda de estribor: tiene un mamparo a lo largo.
                d = build(level, new BlockPos(62, y, 6), 11, 7, 21, (i, j, k) -> i == 5 ? planks : box(i, j, k, 11, 7, 21, planks));
                raft = build(level, new BlockPos(80, y, 8), 5, 1, 5, (i, j, k) -> planks);
                block = build(level, new BlockPos(80, y, 20), 1, 1, 1, (i, j, k) -> planks);
                stone = build(level, new BlockPos(86, y, 20), 3, 3, 3, (i, j, k) -> Blocks.IRON_BLOCK.defaultBlockState());
                // Camarotes, pasillo, puertas y escalera en un barco cargado de hierro: la mitad queda bajo el agua y no hay huecos.
                BlockState door = Blocks.OAK_DOOR.defaultBlockState();
                cabins = build(level, new BlockPos(76, y, 30), 11, 9, 21, (i, j, k) -> {
                    if (i == 5 && k == 10 && j == 8) return null;
                    BlockState shell = box(i, j, k, 11, 9, 21, planks);
                    if (shell != null) return shell;
                    if (j == 1) return iron;
                    if (j == 5) return i == 5 && k > 8 && k < 12 ? null : planks;
                    if ((i == 4 || i == 6) && j < 5) {
                        if (k % 5 == 3 && j < 4) return door.setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, j == 2 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER)
                                .setValue(DoorBlock.OPEN, k > 9);
                        return planks;
                    }
                    if (k % 5 == 0 && j < 5 && i != 5) return planks;
                    if (i == 5 && j == 2 && k == 12) return Blocks.OAK_STAIRS.defaultBlockState();
                    if (i == 2 && j == 2 && k % 5 == 2) return Blocks.TORCH.defaultBlockState();
                    return null;
                });
                vaultWood = vault(level, new BlockPos(90, y, 40), Blocks.OAK_DOOR);
                vaultIron = vault(level, new BlockPos(90, y, 50), Blocks.IRON_DOOR);
                next(server, 300);
            }
            case 1 -> {
                describe(level, cabins, "camarotes");
                check(cabins.world(5, 5, 10).y < WATER_TOP + 1.5 && dry(level, cabins), "camarotes bajo el nivel del mar y sin huecos: secos, techo del pasillo a "
                        + num(cabins.world(5, 5, 10).y - WATER_TOP - 1) + " m");
                double r = raft.world(2.5, 0, 2.5).y - WATER_TOP - 1, o = block.body.logicalPose().position().y - 0.5 - WATER_TOP - 1;
                log("balsa a " + num(r) + ", bloque suelto a " + num(o) + ", hierro a " + num(stone.world(1.5, 0, 1.5).y - WATER_TOP - 1));
                check(Math.abs(r + 0.52) < 0.1 && Math.abs(o + 0.52) < 0.15, "la madera flota medio hundida, como en Sable");
                check(stone.world(1.5, 0, 1.5).y < FLOOR + 1.5, "un cubo de hierro macizo se va al fondo");
                for (Hull h : List.of(a, b, c, d)) describe(level, h, "a flote");
                check(sim(level, a).layout.roomCount == 1 && sim(level, b).layout.roomCount == 3 && sim(level, d).layout.roomCount == 2, "se reconocen las salas");
                check(sim(level, c).layout.roomCount >= 1, "un casco sin cubierta tambien tiene sala");
                check(dry(level, a) && dry(level, b) && dry(level, c) && dry(level, d), "ningun barco intacto hace agua");
                check(a.world(4.5, 7, 8.5).y > WATER_TOP + 2.5, "el casco vacio flota alto: cubierta a " + num(a.world(4.5, 7, 8.5).y - WATER_TOP - 1) + " m del agua");
                check(Math.abs(a.trim()) < 0.5 && Math.abs(a.list()) < 0.5 && Math.abs(b.list()) < 0.5 && Math.abs(c.list()) < 0.5, "y estan derechos");
                before = a.world(4.5, 0, 8.5).y;
                Vector3d in = b.world(4.5, 1.3, 5.5), out = b.world(-2, 1.3, 5.5);
                check(in.y < WATER_TOP + 0.5 && ShipWater.isDry(level, new Vec3(in.x, in.y, in.z)) && !ShipWater.isDry(level, new Vec3(out.x, out.y, out.z)),
                        "dentro del casco se esta en seco y fuera no, a " + num(in.y - WATER_TOP - 1) + " m del nivel del mar");
                pig = EntityType.PIG.create(level);
                pig.setNoAi(true);
                pig.moveTo(in.x, in.y, in.z);
                level.addFreshEntity(pig);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPosition(new Vec3(in.x, in.y, in.z)), "hundimiento");
                var orders = server.getCommands().getDispatcher().getRoot().getChild("hundimiento");
                List<String> names = orders.getChildren().stream().map(n -> n.getName() + (n.getChildren().isEmpty() ? "" : " ...")).sorted().toList();
                check(orders.getCommand() != null && names.equals(List.of("ayuda", "panel", "partir", "pronostico", "rajar")), "estan solo las ordenes acordadas: " + names);
                for (String order : List.of("ayuda", "pronostico"))
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPosition(new Vec3(in.x, in.y, in.z)), "hundimiento " + order);
                // Vuelve a flote si se empuja; despues, hueco bajo el agua en la proa.
                level.setBlock(a.inPlot(4, 1, 16), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(b.inPlot(4, 1, 30), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(d.inPlot(10, 1, 10), Blocks.AIR.defaultBlockState(), 3);
                step = 2;
                tick = 40;
                trimMax = 0;
                server.tickRateManager().requestGameToSprint(13100);
            }
            case 2 -> {
                trimMax = Math.max(trimMax, Math.max(Math.abs(a.trim()), Math.abs(a.list())));
                int t = tick - 40;
                if (t == 20) check(sim(level, a).totalWater() > 0, "un segundo despues ya entra agua: " + num(sim(level, a).totalWater()) + " m3");
                if (t == 40) check(!pig.isInWater(), "un cerdo en la bodega seca no nada");
                if (t % 600 == 0) describe(level, a, t / 20 + " s");
                if (t == 13000) {
                    describe(level, a, "final");
                    describe(level, b, "final");
                    describe(level, d, "final");
                    check(trimMax > 4, "el agua suelta lo inclina antes de hundirse: " + num(trimMax) + " grados");
                    check(a.world(4.5, 7, 8.5).y < WATER_TOP + 1, "acaba bajo el agua: cubierta a " + num(a.world(4.5, 7, 8.5).y - WATER_TOP - 1) + " m");
                    FloodSim sb = sim(level, b);
                    int wet = 0;
                    for (int r = 1; r <= sb.layout.roomCount; r++) if (sb.water[r] > 1) wet++;
                    check(wet == 1, "los mamparos contienen el agua en una sala");
                    check(b.world(4.5, 7, 0).y > WATER_TOP + 1 && b.trim() > 1, "con una sala inundada sigue a flote, hundido de proa " + num(b.trim()) + " grados");
                    check(d.list() > 3, "con una banda inundada escora hacia ella " + num(d.list()) + " grados");
                    check(dry(level, c), "el casco abierto sigue seco");
                    saved = sb.totalWater();
                    ShipManager.reload(level, b.body);
                    // Se tapa el hueco y se achica: vuelve a flotar.
                    step = 3;
                    tick = 40;
                    server.tickRateManager().requestGameToSprint(1200);
                }
            }
            case 3 -> {
                // Con el juego acelerado, el barco recien leido puede tardar mas ticks de la cuenta en estudiarse.
                if (tick == 70 && patience > 0 && !studied(level, b)) {
                    patience--;
                    tick = 69;
                    return;
                }
                if (tick == 70) {
                    FloodSim s = sim(level, b);
                    check(Math.abs(s.totalWater() - saved) < 0.1 * saved && s.layout.openingCount == 1,
                            "al guardar y cargar se conservan el agua y el hueco: " + num(saved) + " -> " + num(s.totalWater()) + " m3");
                    level.setBlock(b.inPlot(4, 1, 30), planks, 3);
                }
                if (tick == 90) ship(level, b).drain();
                if (tick == 100) {
                    check(dry(level, cabins), "los camarotes siguen secos despues de once minutos");
                    // Hueco en un camarote, y despues se iza el barco fuera del mar con el agua dentro.
                    level.setBlock(cabins.inPlot(0, 3, 7), Blocks.AIR.defaultBlockState(), 3);
                }
                if (tick == 500) {
                    FloodSim s = sim(level, cabins);
                    int room = s.layout.roomAtBlock(cabins.inPlot(2, 3, 7).getX(), cabins.inPlot(2, 3, 7).getY(), cabins.inPlot(2, 3, 7).getZ());
                    log("camarote roto: " + num(s.water[room]) + " de " + num(s.capacity(room)) + " m3; total " + num(s.totalWater()));
                    check(level.getBlockState(cabins.inPlot(2, 2, 7)).isAir(), "el agua se lleva la antorcha del camarote");
                    level.setBlock(cabins.inPlot(0, 3, 7), planks, 3);
                    Vector3d p = new Vector3d(cabins.body.logicalPose().position()).add(0, 40, 0);
                    dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPipeline().teleport(cabins.body, p, new org.joml.Quaterniond());
                    toggleLock(level, cabins);
                }
                if (tick == 540) {
                    Vector3d in = cabins.world(2.5, 2.2, 7.5);
                    pig.discard();
                    pig = EntityType.PIG.create(level);
                    pig.moveTo(in.x, in.y, in.z);
                    level.addFreshEntity(pig);
                }
                if (tick > 540 && tick < 559 && tick % 3 == 0) {
                    Vector3d floor = cabins.world(2.5, 2, 7.5);
                    log("cerdo a " + num(pig.getX() - floor.x) + " " + num(pig.getY() - floor.y) + " " + num(pig.getZ() - floor.z) + " del suelo, superficie a "
                            + num(ShipWater.surfaceAt(level, pig.getX(), pig.getY() + 0.05, pig.getZ()) - floor.y) + ", en agua " + pig.isInWater() + ", total " + num(sim(level, cabins).totalWater()));
                }
                // Al flotar asoma un instante por encima: basta con que nade en algun momento.
                if (tick >= 545 && tick <= 558) swam |= pig.isInWater() && pig.getY() > WATER_TOP + 20;
                if (tick == 560) {
                    BlockPos wet = cabins.inPlot(2, 2, 7), dryRoom = cabins.inPlot(2, 2, 13);
                    double was = sim(level, cabins).totalWater();
                    int out = PruebaTuberia.pull(level, wet.east(), Direction.WEST), none = PruebaTuberia.pull(level, dryRoom.east(), Direction.WEST);
                    double after = sim(level, cabins).totalWater();
                    check(out == 1000 && Math.abs(was - after - (out + none) / 1000.0) < 0.01, "una tuberia de Create achica las salas inundadas: " + out + " y " + none);
                    PruebaTuberia.push(level, dryRoom.east(), Direction.WEST);
                    check(sim(level, cabins).totalWater() > after + 0.99, "y tambien llena un tanque de lastre");
                    BlockPos side = cabins.inPlot(-1, 5, 7);
                    PruebaTuberia.push(level, side.east(), Direction.WEST);
                    check(level.getBlockState(side).isAir(), "al tirar agua por la borda no deja bloques de agua pegados al barco");

                    var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
                    Vector3d eye = cabins.world(2.5, 4.2, 7.5);
                    player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z, 0, 90);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BUCKET));
                    was = sim(level, cabins).totalWater();
                    var use = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(player, net.minecraft.world.InteractionHand.MAIN_HAND);
                    com.leorivdia.hundimiento.ship.Buckets.onUse(use);
                    check(use.isCanceled() && player.getMainHandItem().is(net.minecraft.world.item.Items.WATER_BUCKET) && Math.abs(was - sim(level, cabins).totalWater() - 1) < 0.01,
                            "un cubo vacio se llena con el agua del camarote");
                    check(level.getBlockState(vaultWood.inPlot(0, 1, 3)).isAir() && sim(level, vaultWood).totalWater() > 10, "a 20 m de profundidad la puerta de madera revienta");
                    check(BlockPos.betweenClosedStream(vaultIron.inPlot(-2, -2, -2), vaultIron.inPlot(vaultIron.lx() + 2, vaultIron.ly() + 2, vaultIron.lz() + 2)).anyMatch(at -> level.getBlockState(at).is(Blocks.IRON_DOOR)), "y a la de hierro le salta el cierre, pero no se rompe");
                    level.setBlock(cabins.inPlot(1, 2, 6), Blocks.SPONGE.defaultBlockState(), 3);
                }
                if (tick == 579) check(level.getBlockState(cabins.inPlot(1, 2, 6)).is(Blocks.WET_SPONGE), "una esponja se empapa");
                if (tick == 580) {
                    check(swam , "con el barco izado sobre el mar, el agua de dentro sigue siendo agua: el cerdo nada a " + num(pig.getY() - WATER_TOP - 1) + " m");
                    double was = sim(level, cabins).totalWater();
                    log("tras la esponja quedan " + num(was) + " m3, repartidos por las salas que filtra la puerta");
                    toggleLock(level, cabins);
                }
                if (tick == 700) {
                    describe(level, b, "reparado");
                    check(dry(level, b) && Math.abs(b.trim()) < 1.5, "reparado y achicado, vuelve a flotar derecho");
                    lockTest(level);
                    next(server, 200);
                }
            }
            case 4 -> {
                check(lockedDry(level), "con las fisicas paradas no entra agua");
                toggleLock(level, c);
                step = 50;
                tick = 40;
            }
            case 5 -> {
                // Barco grande: 280 de eslora, con cubiertas y mamparos.
                log("--- barco de " + size[2] + " de eslora, " + size[0] + " de manga y " + size[1] + " de puntal ---");
                int lx = size[0], ly = size[1], lz = size[2], mid = lz / 2, z0 = 80 + round * 100;
                pool(level, 0, z0, lz + 20, z0 + lx + 24);
                long t0 = System.nanoTime();
                big = build(level, new BlockPos(10 + mid, WATER_TOP - 8, z0 + 10), 1, 1, 1, (i, j, k) -> planks);
                // Se construye bloque a bloque a partir del primero, como en el juego.
                BlockPos o = big.inPlot(0, 0, 0);
                toggleLock(level, big);
                int count = 0;
                // Desde el centro hacia fuera: la parcela del barco solo crece junto a bloques ya puestos.
                int missed = 0;
                for (int j = 0; j < ly; j++) for (int q = 0; q < lz; q++) for (int i = 0; i < lx; i++) {
                    int k = mid + ((q & 1) == 0 ? -(q / 2) : q / 2 + 1);
                    if (k < 0 || k >= lz) continue;
                    boolean shell = i == 0 || i == lx - 1 || k == 0 || k == lz - 1 || j == 0;
                    boolean deck = j % 6 == 5 && !(k % 28 > 12 && k % 28 < 16 && Math.abs(i - lx / 2) < 2);
                    boolean bulk = k % 28 == 0 && j < ly - 6;
                    if (!shell && !deck && !bulk) continue;
                    // El barco va tumbado a lo largo de x.
                    BlockState there = level.getBlockState(o.offset(k - mid, j, i));
                    if (!level.setBlock(o.offset(k - mid, j, i), planks, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE) && count > 0 && missed++ % 20 == 0)
                        log("no se pone en rebanada " + k + ", alto " + j + ", ancho " + i + ": habia " + there + ", hay " + level.getBlockState(o.offset(k - mid, j, i)) + ", llevaba " + count);
                    count++;
                }
                log("bloques puestos uno a uno: " + count + " en " + (System.nanoTime() - t0) / 1_000_000 + " ms");
                check(missed == 0, "todos los bloques se han puesto, faltan " + missed);
                next(server, 400);
            }
            case 6 -> {
                FloodSim s = sim(level, big);
                log("tick medio con las fisicas paradas: " + num(server.getAverageTickTimeNanos() / 1e6) + " ms; memoria en uso "
                        + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20) + " MB");
                log("salas " + s.layout.roomCount + ", m3 " + s.layout.totalRoomCells() + ", analisis " + ship(level, big).analysisMillis() + " ms");
                check(s.layout.roomCount > 10, "salas del barco grande");
                toggleLock(level, big);
                timer = 0;
                step = 7;
                tick = 40;
            }
            case 7 -> {
                if (tick == 200) {
                    log("motor de fisicas de Sable: " + num(native_) + " ms por tick en el agua");
                    Vector3d p = new Vector3d(big.body.logicalPose().position());
                    home = new Vector3d(p);
                    dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPipeline().teleport(big.body, p.add(0, 120, 0), new org.joml.Quaterniond());
                }
                if (tick == 235) {
                    log("motor de fisicas de Sable: " + num(native_) + " ms por tick en el aire, a " + num(big.body.logicalPose().position().y));
                    dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level).getPipeline().teleport(big.body, home, new org.joml.Quaterniond());
                    dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle h = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(big.body);
                    h.addLinearAndAngularVelocity(h.getLinearVelocity(new Vector3d()).negate(), new Vector3d());
                }
                if (tick == 260) perfil = new Perfil(Thread.currentThread());
                if (tick == 400) perfil.stop().forEach(Prueba::log);
                if (tick == 240) {
                    int mid = size[2] / 2;
                    log("tick medio a flote: " + num(server.getAverageTickTimeNanos() / 1e6) + " ms; propio: " + num(ShipManager.averageMillis()) + " ms");
                    log("altura del casco " + num(big.body.logicalPose().position().y) + ", agua " + num(sim(level, big).totalWater()));
                    start = big.body.logicalPose().position().y;
                    BlockPos o = big.inPlot(0, 0, 0);
                    // Tajo largo bajo el agua que toca tres compartimentos de proa.
                    for (int k = mid + 60; k < mid + 130; k += 3) for (int j = 2; j < 4; j++) level.setBlock(o.offset(k - mid, j, 0), Blocks.AIR.defaultBlockState(), 3);
                }
                if (tick > 240 && tick % 200 == 0) {
                    FloodSim s = sim(level, big);
                    Vector3d up = big.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
                    log((tick - 240) / 20 + " s: agua " + num(s.totalWater()) + " m3, altura " + num(big.body.logicalPose().position().y)
                            + ", inclinacion " + num(Math.toDegrees(Math.acos(Math.min(1, up.y)))) + ", tick " + num(server.getAverageTickTimeNanos() / 1e6)
                            + " ms, propio " + num(ShipManager.averageMillis()) + " ms");
                }
                // Mientras se inunda, que es lo que dura; el golpe contra el fondo se mide aparte, y segun como caiga llega justo antes de partirlo.
                if (tick == 1640) usual = ShipManager.averageMillis();
                if (tick == 2240) {
                    ship(level, big).backbone().force();
                    ShipManager.SPLITS.clear();
                    timer = 0;
                    perfil = new Perfil(Thread.currentThread());
                }
                if (tick > 2240 && tick < 2400) {
                    long last = server.getTickTimesNanos()[(server.getTickCount() + 99) % 100];
                    timer = Math.max(timer, last);
                    if (last > 60_000_000) log("tick " + (tick - 2241) + " tras la rotura: " + last / 1_000_000 + " ms, " + (ShipManager.SPLITS.isEmpty() ? "separandose" : "ya separado"));
                }
                // En los mas grandes la separacion dura mas: se espera a que termine.
                if (tick == 2399 && (ShipManager.SPLITS.isEmpty() || ShipManager.get(level, big.body) == null || ShipManager.get(level, big.body).sim() == null) && waited++ < 2000) tick--;
                if (tick == 2400) {
                    log("separacion terminada en " + (160 + waited) + " ticks");
                    waited = 0;
                    perfil.stop().forEach(Prueba::log);
                    check(!ShipManager.SPLITS.isEmpty(), "el barco de " + size[2] + " se parte en dos; el tick mas largo ha tardado " + timer / 1_000_000 + " ms");
                    // El agua puede haberse ido casi toda con la otra mitad: cuentan las dos.
                    double water = sim(level, big).totalWater();
                    for (ServerSubLevel half : ShipManager.SPLITS.keySet()) if (ShipManager.get(level, half) != null && ShipManager.get(level, half).sim() != null) water += ShipManager.get(level, half).sim().totalWater();
                    ShipManager.SPLITS.keySet().forEach(ServerSubLevel::markRemoved);
                    check(water > 1000, "el barco grande se inunda: " + num(water) + " m3");
                    check(usual < 8, "el mod gasta poco: " + num(usual) + " ms por tick, y " + num(ShipManager.averageMillis()) + " recien partido");
                    if (++round < SIZES.length && !(GUION.equals("corta") || GUION.equals("grandes") && round > 1)) {
                        toggleLock(level, big);
                        big.body.markRemoved();
                        size = SIZES[round];
                        step = 5;
                        tick = 40;
                    } else {
                        finish(server, !failed);
                    }
                }
            }
            default -> {
            }
        }
    }

    private static void next(MinecraftServer server, int ticks) {
        step++;
        tick = 40 - ticks;
        server.tickRateManager().requestGameToSprint(ticks);
    }

    private static void lockTest(ServerLevel level) {
        if (!toggleLock(level, c)) log("(sin Create Aeronautics no se prueba el baston)");
        level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount() + 20,
                () -> level.setBlock(c.inPlot(5, 0, 12), Blocks.AIR.defaultBlockState(), 3)));
    }

    private static boolean lockedDry(ServerLevel level) {
        return !ship(level, c).isLocked() || dry(level, c) && level.getBlockState(c.inPlot(5, 0, 12)).isAir();
    }

    static boolean toggleLock(ServerLevel level, Hull hull) {
        try {
            Class<?> type = Class.forName("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler");
            type.getMethod("toggleLock", UUID.class).invoke(type.getMethod("get", ServerLevel.class).invoke(null, level), hull.body.getUniqueId());
            return true;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static int patience = 2000;

    private static boolean studied(ServerLevel level, Hull hull) {
        Ship ship = ShipManager.get(level, hull.body);
        return ship != null && ship.sim() != null;
    }

    public static Ship ship(ServerLevel level, Hull hull) {
        Ship ship = ShipManager.get(level, hull.body);
        if (ship == null || ship.sim() == null) throw new IllegalStateException("el barco no se ha analizado");
        return ship;
    }

    static FloodSim sim(ServerLevel level, Hull hull) {
        return ship(level, hull).sim();
    }

    private static boolean dry(ServerLevel level, Hull hull) {
        return sim(level, hull).totalWater() < 0.01;
    }

    private static void describe(ServerLevel level, Hull h, String when) {
        FloodSim s = sim(level, h);
        log(String.format(Locale.ROOT, "%s [%dx%dx%d]: agua %.1f de %d m3, fondo a %.2f, trimado %.1f, escora %.1f, huecos %d", when, h.lx, h.ly, h.lz,
                s.totalWater(), s.layout.totalRoomCells(), h.world(h.lx / 2.0, 0, h.lz / 2.0).y - WATER_TOP - 1, h.trim(), h.list(), s.layout.openingCount));
    }

    static String num(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    static void check(boolean ok, String what) {
        if (!ok) failed = true;
        log((ok ? "ok    " : "FALLO ") + what);
    }

    static void log(String line) {
        REPORT.add(line);
        Hundimiento.LOG.info("[prueba] {}", line);
    }

    private static void finish(MinecraftServer server, boolean ok) {
        step = 99;
        int errors = com.leorivdia.hundimiento.ship.ShipManager.failures();
        if (errors > 0) log("FALLO errores internos: " + errors);
        log(ok && errors == 0 ? "PRUEBA SUPERADA" : "PRUEBA FALLIDA");
        try {
            Files.write(Path.of("informe.txt"), REPORT);
        } catch (java.io.IOException e) {
            Hundimiento.LOG.error("No se puede escribir el informe", e);
        }
        server.halt(false);
    }
}
