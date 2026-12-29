package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.prueba.Prueba.Hull;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.leorivdia.hundimiento.prueba.Prueba.FLOOR;
import static com.leorivdia.hundimiento.prueba.Prueba.build;
import static com.leorivdia.hundimiento.prueba.Prueba.check;
import static com.leorivdia.hundimiento.prueba.Prueba.log;
import static com.leorivdia.hundimiento.prueba.Prueba.num;

/** Un barco de lana ligero y alto, simetrico, como los que se construyen sin pensar en el peso: tiene que navegar derecho y quedar bien posado al hundirse. */
public final class PruebaLana {
    public static final int LX = 9, LY = 10, LZ = 58, TOP = -18;
    private static int tick, last;
    private static Hull hull;
    private static double list, trim, righted, dug;
    private static final Map<Long, Integer> BED = new HashMap<>();
    private static final int COPIES = 3;

    private PruebaLana() {
    }

    private static int width(int z) {
        int k = LZ - 1 - z;
        if (z < 0 || k < 0) return -1;
        int bow = k < 2 ? 0 : k < 4 ? 1 : k < 7 ? 2 : k < 10 ? 3 : 4;
        return Math.min(bow, z == 0 ? 2 : z == 1 ? 3 : 4);
    }

    /** deck: con cubierta de tablones a un bloque del borde. half: a medio construir, sin costados negros a popa y con refuerzos por dentro a proa. */
    public static @Nullable BlockState shape(int x, int y, int z, boolean deck, boolean half) {
        int w = width(z), off = Math.abs(x - 4);
        if (off > w) return null;
        boolean side = off == w || off > width(z - 1) || off > width(z + 1);
        if (half && y > 3 && z < 5) return null;
        if (half && y > 3 && y < 6 && z > LZ - 14 && off >= w - 1) side = true;
        if (deck && y == LY - 2 && !side) return Blocks.OAK_PLANKS.defaultBlockState();
        if (y != 0 && !side) return null;
        return (y < 4 ? Blocks.RED_WOOL : y < 9 ? Blocks.BLACK_WOOL : Blocks.YELLOW_WOOL).defaultBlockState();
    }

    static boolean run(MinecraftServer server, ServerLevel level) {
        tick++;
        if (tick == 1) {
            log("--- barco de lana ligero y alto ---");
            // En mar abierto el oleaje es el triple que en esta piscina.
            Config.OLEAJE.set(3.3);
            Prueba.deep(level, 0, 0, 70, 120, TOP, true);
            BED.clear();
            survey(level, 0, 70, 120);
            hull = build(level, new BlockPos(30, TOP - 1, 32), LX, LY, LZ, (x, y, z) -> shape(x, y, z, false, false));
            server.tickRateManager().requestGameToSprint(6000);
            return false;
        }
        if (tick < 60) return false;
        Ship s = ShipManager.get(level, hull.body());
        if (tick < 1500) {
            if (s == null || s.sim() == null) return false;
            list = Math.max(list, Math.abs(hull.list()));
            trim = Math.max(trim, Math.abs(hull.trim()));
        }
        var physics = SubLevelPhysicsSystem.require(level);
        if (tick == 300) {
            log("sin cubierta: " + s.wreckState());
            check(list < 6, "un casco simetrico sin cubierta se mece poco: " + num(list) + " grados de escora y " + num(trim) + " de cabeceo");
            list = trim = 0;
            // La cubierta se le pone ya a flote, de golpe, como con WorldEdit.
            for (int z = 0; z < LZ; z++) for (int x = 0; x < LX; x++) {
                BlockState state = shape(x, LY - 2, z, true, false);
                if (state != null && state.is(BlockTags.PLANKS)) level.setBlock(hull.inPlot(x, LY - 2, z), state, Block.UPDATE_ALL);
            }
        }
        if (tick > 300 && tick < 1100 && tick % 100 == 0) log("con cubierta: escora " + num(hull.list()) + ", " + s.wreckState());
        if (tick == 1080) screw(level);
        if (tick == 1100) {
            check(list < 8, "con la cubierta de tablones sigue derecho: " + num(list) + " grados de escora como mucho");
            check(s.sim().totalWater() < 1, "y no entra agua: " + num(s.sim().totalWater()) + " m3");
            // Un golpe que lo tumba 35 grados: tiene que volver.
            tilt(physics, 35);
        }
        if (tick == 1108) righted = Math.abs(hull.list());
        if (tick == 1450) {
            check(Math.abs(hull.list()) < 10, "tumbado " + num(righted) + " grados se endereza solo: queda a " + num(hull.list()));
            check(s.sim().totalWater() < 1, "sin meter agua: " + num(s.sim().totalWater()) + " m3");
        }
        // Cada rotura sale distinta: se repite con otros tres barcos iguales, cada uno en su piscina.
        if (tick >= 1200 && tick < 1200 + 40 * COPIES && tick % 40 == 0) {
            int x0 = 100 * (1 + (tick - 1200) / 40);
            Prueba.deep(level, x0, 0, x0 + 70, 120, TOP, true);
            survey(level, x0, 70, 120);
            build(level, new BlockPos(x0 + 30, TOP - 1, 32), LX, LY, LZ, (x, y, z) -> shape(x, y, z, true, false));
        }
        if (tick == 1500) {
            for (Ship one : pieces(level)) one.backbone().force();
            log("se parten a flote " + pieces(level).size());
        }
        if (tick <= 1500) return false;
        List<Ship> pieces = pieces(level);
        boolean resting = pieces.size() > 1 + COPIES;
        for (Ship p : pieces) resting &= p.isResting() && p.isBuried() && !p.backbone().breaking();
        last = resting ? last + 1 : 0;
        if ((tick - 1500) % 400 == 0) for (Ship p : pieces) log((tick - 1500) / 20 + " s: " + p.wreckState());
        if (last < 200 && tick < 20000) return false;
        log("en el fondo a los " + (tick - 1500) / 20 + " s, en " + pieces.size() + " trozos grandes");
        check(resting, "todos los trozos acaban quietos en el fondo");
        for (Ship p : ShipManager.ships(level)) if (blocks(p) <= 300) log("trozo de " + Math.round(blocks(p)) + ": " + p.wreckState());
        for (Ship p : pieces) inspect(level, p);
        check(dug / pieces.size() > 0.8, "y medio metido en la arena: " + num(dug / pieces.size()) + " bloques de media");
        mound(level);
        for (Ship p : ShipManager.ships(level)) p.body.markRemoved();
        Config.OLEAJE.set(0.0);
        return true;
    }

    /** Una helice de Create Aeronautics en la quilla y otra encima de la cubierta. */
    private static void screw(ServerLevel level) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("aeronautics", "wooden_propeller"));
        BlockPos low = hull.inPlot(4, 0, -1), high = hull.inPlot(4, LY + 2, 20);
        double[] push = new double[2];
        for (int k = 0; k < 2; k++) {
            BlockPos at = k == 0 ? low : high;
            level.setBlock(at, block.defaultBlockState(), Block.UPDATE_ALL);
            push[k] = level.getBlockEntity(at) instanceof BlockEntityPropeller p ? p.getCurrentAirPressure() : -1;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        check(push[1] > 0.9 && Math.abs(push[0] / push[1] - Config.HELICES.get()) < 0.2, "una helice empuja mas en el agua: " + num(push[0]) + " bajo la quilla y " + num(push[1]) + " en el aire");
    }

    private static void tilt(SubLevelPhysicsSystem physics, double degrees) {
        Pose3dc pose = hull.body().logicalPose();
        Vector3d along = pose.orientation().transform(new Vector3d(0, 0, 1));
        Quaterniond turned = new Quaterniond().rotateAxis(Math.toRadians(degrees), along).mul(pose.orientation());
        var handle = physics.getPhysicsHandle(hull.body());
        handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), handle.getAngularVelocity(new Vector3d()).negate());
        physics.getPipeline().teleport(hull.body(), new Vector3d(pose.position()), turned);
    }

    private static List<Ship> pieces(ServerLevel level) {
        List<Ship> out = new ArrayList<>();
        for (Ship p : ShipManager.ships(level)) if (blocks(p) > 300) out.add(p);
        return out;
    }

    private static double blocks(Ship p) {
        double n = 0;
        if (p.sim() != null) for (float b : p.sim().layout.solids.blocks) n += b;
        return n;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Apunta como estaba el fondo antes de que caiga nada. */
    public static void survey(ServerLevel level, int x0, int nx, int nz) {
        for (int x = x0; x <= x0 + nx; x++) for (int z = 0; z <= nz; z++) BED.put(key(x, z), bed(level, x, z));
    }

    /** Primer bloque firme del fondo visto desde arriba; los restos del barco no cuentan. */
    private static int bed(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, TOP, z);
        while (at.getY() > FLOOR && !level.getBlockState(at).is(BlockTags.SAND) && !level.getBlockState(at).is(Blocks.CLAY)) at.move(0, -1, 0);
        return at.getY() + 1;
    }

    /** Cuanto casco toca el fondo, cuanto cuelga y cuanto se ha enterrado. */
    public static String inspect(ServerLevel level, Ship p) {
        ServerSubLevel body = p.body;
        BoundingBox3dc box = body.boundingBox();
        Map<Long, Double> low = new HashMap<>();
        var plot = body.getPlot().getBoundingBox();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Vector3d v = new Vector3d();
        for (int y = plot.minY(); y <= plot.maxY(); y++) for (int z = plot.minZ(); z <= plot.maxZ(); z++) for (int x = plot.minX(); x <= plot.maxX(); x++) {
            if (level.getBlockState(at.set(x, y, z)).isAir()) continue;
            body.logicalPose().transformPosition(v.set(x + 0.5, y + 0.5, z + 0.5));
            low.merge(key((int) Math.floor(v.x), (int) Math.floor(v.z)), v.y - 0.5, Math::min);
        }
        int near = 0, buried = 0, hanging = 0;
        double worst = 0, deep = 0;
        for (Map.Entry<Long, Double> e : low.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            double gap = e.getValue() - bed(level, x, z);
            if (gap < 1.2) near++;
            if (e.getValue() < BED.getOrDefault(e.getKey(), -1000) - 0.4) buried++;
            deep = Math.max(deep, BED.getOrDefault(e.getKey(), -1000) - e.getValue());
            if (gap > 2.5) hanging++;
            worst = Math.max(worst, gap);
        }
        double n = Math.max(1, low.size());
        String text = "de " + Math.round(blocks(p)) + " bloques: toca el fondo el " + Math.round(100 * near / n) + "% de su planta, enterrado el " + Math.round(100 * buried / n) + "% hasta " + num(deep) + " m, cuelga el "
                + Math.round(100 * hanging / n) + "% (como mucho a " + num(worst) + " m), alto " + num(box.maxY() - box.minY());
        log("pecio " + text + "; " + p.wreckState());
        draw(level, p);
        dug += deep;
        check(near / n > 0.5 && hanging / n < 0.35, "el pecio esta apoyado en el fondo y no en el aire: " + text);
        double[] drift = p.drift();
        check(p.swayed() < 120, "se posa sin balancearse: " + num(p.swayed()) + " grados de vaiven");
        check(drift[0] < 6 && drift[1] < 0.7, "y una vez acostado no se mueve: " + num(drift[0]) + " grados y " + num(drift[1]) + " bloques");
        return text;
    }

    /** Dos cortes del pecio en el informe, a lo largo y a lo ancho: # casco, s arena, o otro bloque. */
    private static void draw(ServerLevel level, Ship p) {
        BoundingBox3dc box = p.body.boundingBox();
        Vector3d c = new Vector3d(p.body.logicalPose().position()), along = p.body.logicalPose().orientation().transform(new Vector3d(0, 0, 1));
        along.y = 0;
        if (along.length() < 0.3) along.set(0, 0, 1);
        along.normalize();
        for (int cut = 0; cut < 2; cut++) {
            Vector3d way = cut == 0 ? along : new Vector3d(-along.z, 0, along.x);
            int reach = cut == 0 ? 24 : 12;
            for (int y = (int) Math.floor(box.maxY()); y >= (int) Math.floor(box.minY()) - 3; y--) {
                StringBuilder row = new StringBuilder();
                for (int t = -reach; t <= reach; t++) {
                    double x = c.x + way.x * t, z = c.z + way.z * t;
                    BlockState state = level.getBlockState(BlockPos.containing(x, y + 0.5, z));
                    boolean other = false;
                    for (Ship q : ShipManager.ships(level)) other |= q != p && q.overlaps(x, y + 0.5, z, 0);
                    row.append(p.overlaps(x, y + 0.5, z, 0) ? '#' : other ? '+' : state.is(BlockTags.SAND) ? 's' : state.getFluidState().isEmpty() && !state.isAir() || state.blocksMotion() ? 'o' : '.');
                }
                log((cut == 0 ? "largo " : "ancho ") + y + " " + row);
            }
        }
    }

    /** Lo que ha subido la arena sobre el fondo que habia. */
    private static void mound(ServerLevel level) {
        int high = 0, moved = 0, dug = 0;
        for (Map.Entry<Long, Integer> e : BED.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), now = bed(level, x, z) - e.getValue();
            high = Math.max(high, now);
            if (now > 0) moved += now;
            else dug -= now;
        }
        check(high <= ("arcilla".equals(System.getenv("PRUEBA_FONDO")) ? 7 : 4), "la arena se aparta sin hacer una montana: sube " + high + " bloques como mucho, " + moved + " bloques amontonados y " + dug + " excavados");
    }
}
