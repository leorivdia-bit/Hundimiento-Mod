package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Furrow;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Lo que le pasa a un pecio despues del golpe. Si se ha quedado de pie, clavado por un extremo, la arena que lo sujeta se escurre hasta que
 * su peso lo tumba. Despues se decide como va a quedar, tendido a lo largo del fondo y un poco escorado, y la arena cede de una vez con esa
 * forma: el casco baja despacio a su hueco, sin balancearse, y al final la arena vuelve a cerrarse a su alrededor y el resto lo arropa en un
 * reborde bajo. Si algo lo sujeta y no baja, la arena vuelve a su sitio: nunca se queda colgado sobre un agujero.
 */
final class Bedding {
    private static final int SOFT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int TRIES = 4;
    private static final long SLICE = 4_000_000;

    private enum Stage {
        LIE, AIM, SETTLE, FILL, SHAPE, PILE, DONE
    }

    /** El bloque mas bajo de cada columna del casco, tal como esta apoyado: indices de la rejilla. */
    private record Sole(int axis, int sense, int ox, int oy, int oz, int nx, int layer, int[] cells) {
    }

    private final Ship ship;
    private final ServerLevel level;
    /** Lo que ya ha apartado el casco al chocar y lo que se saca ahora. */
    private final ArrayDeque<BlockState> spoil;
    private Stage stage = Stage.LIE;
    private int tries, layers, moved, wait, age;

    private @Nullable CompletableFuture<Sole> studying;
    private @Nullable Sole sole;
    private int cursor;
    private boolean measured;
    /** Altura del casco y del terreno en cada columna del mundo que queda debajo del pecio. */
    private final Long2DoubleOpenHashMap bottom = new Long2DoubleOpenHashMap(), ground = new Long2DoubleOpenHashMap();
    private final LongArrayList columns = new LongArrayList();

    private final ArrayDeque<int[]> digging = new ArrayDeque<>(), heaps = new ArrayDeque<>();
    private final LongArrayList ring = new LongArrayList();
    private @Nullable CompletableFuture<Map<Long, Integer>> bank;

    Bedding(Ship ship, ArrayDeque<BlockState> spoil, double height, double speed) {
        this.ship = ship;
        this.level = ship.level();
        this.spoil = spoil;
        layers = (int) Math.max(1, Math.min(5, Math.round((0.17 * height + 0.15 * speed) * Math.min(1.5, Config.DEFORMACION.get()))));
    }

    /** Devuelve true cuando el pecio ya esta en su sitio definitivo. */
    boolean tick() {
        age++;
        long end = System.nanoTime() + SLICE;
        // Primero se termina lo que haya a medias: cavar y amontonar van por partes.
        while (!digging.isEmpty() && System.nanoTime() < end) dig(digging.poll());
        if (!digging.isEmpty()) return false;
        while (!heaps.isEmpty() && System.nanoTime() < end) pile(heaps.poll());
        if (!heaps.isEmpty()) return false;
        if (stage == Stage.PILE) stage = Stage.DONE;
        if (stage == Stage.DONE || age > 6000) {
            Hundimiento.LOG.info("El pecio {} queda acostado: {} bloques de fondo movidos, {} intentos, {} capas, a {} de lo previsto", ship.body.getUniqueId(), moved, tries, sunken ? layers : 0,
                    sunken ? Math.round(10 * (ship.body.boundingBox().minY() - goal)) / 10.0 : "nada");
            return true;
        }
        if (wait > 0) wait--;
        if (stage == Stage.SHAPE) {
            shape(end);
            return false;
        }
        if (stage == Stage.SETTLE) {
            // Baja despacio, frenado por el barro, hasta descansar en el hueco que se le ha abierto.
            if (idle++ == 0) dugAt = System.nanoTime();
            boolean budged = budged();
            if (!budged && idle >= 50 && System.nanoTime() - dugAt >= 1_500_000_000L) {
                Hundimiento.LOG.info("El pecio {} no baja aunque se le ha abierto sitio: {}", ship.body.getUniqueId(), holding());
            } else if ((!budged || ship.stillFor() < 20) && idle < 900) return false;
            stage = Stage.FILL;
        }
        // Todo lo demas se decide con el pecio quieto.
        if (wait > 0 || ship.stillFor() < (stage == Stage.FILL ? 10 : 20)) {
            sole = null;
            studying = null;
            measured = false;
            return false;
        }
        if (!measure(end)) return false;
        measured = false;
        switch (stage) {
            case LIE -> lie();
            case AIM -> carve();
            case FILL -> fill();
            default -> {
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- medir

    private boolean measure(long end) {
        if (measured) return true;
        if (sole == null) {
            if (studying == null) {
                HullGrid copy = ship.grid().copy();
                Vector3d up = upward();
                studying = CompletableFuture.supplyAsync(() -> study(copy, up), ShipManager.WORKERS);
                return false;
            }
            if (!studying.isDone()) return false;
            sole = studying.join();
            studying = null;
            cursor = 0;
            bottom.clear();
            ground.clear();
            columns.clear();
        }
        Pose3dc pose = ship.body.logicalPose();
        // Para abrir el hueco se mide el casco como va a quedar, no como esta.
        Quaterniond turned = stage == Stage.AIM ? turn : null;
        Vector3d p = new Vector3d(), middle = new Vector3d(pose.position());
        int n = sole.cells.length, above = turned == null ? 2 : 14;
        double half = -0.5 * sole.sense;
        for (; cursor < n; cursor++) {
            if ((cursor & 63) == 63 && System.nanoTime() > end) return false;
            int i = sole.cells[cursor], rest = i % sole.layer;
            // El centro y las cuatro esquinas de la cara de abajo: un casco girado pisa tambien las columnas de al lado.
            for (int k = 0; k < 5; k++) {
                double a = k == 0 ? 0 : k < 3 ? -0.46 : 0.46, b = k == 0 ? 0 : k % 2 == 0 ? -0.46 : 0.46;
                p.set(sole.ox + rest % sole.nx + 0.5 + (sole.axis == 0 ? half : a), sole.oy + i / sole.layer + 0.5 + (sole.axis == 1 ? half : sole.axis == 0 ? a : b), sole.oz + rest / sole.nx + 0.5 + (sole.axis == 2 ? half : b));
                pose.transformPosition(p);
                if (turned != null) turned.transform(p.sub(middle)).add(middle);
                long key = Furrow.key((int) Math.floor(p.x), (int) Math.floor(p.z));
                if (!bottom.containsKey(key)) {
                    bottom.put(key, p.y);
                    columns.add(key);
                } else if (p.y < bottom.get(key)) bottom.put(key, p.y);
            }
        }
        for (; cursor < n + columns.size(); cursor++) {
            if ((cursor & 63) == 63 && System.nanoTime() > end) return false;
            long key = columns.getLong(cursor - n);
            int y = (int) Math.floor(bottom.get(key)), top = Landing.ground(level, Furrow.x(key), Furrow.z(key), y + above, y - 24);
            ground.put(key, top == Integer.MIN_VALUE ? Double.NaN : top);
        }
        sole = null;
        measured = true;
        return true;
    }

    private static Sole study(HullGrid g, Vector3d up) {
        double ax = Math.abs(up.x), ay = Math.abs(up.y), az = Math.abs(up.z);
        int axis = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2, sense = (axis == 0 ? up.x : axis == 1 ? up.y : up.z) >= 0 ? 1 : -1;
        int[] size = {g.nx, g.ny, g.nz}, stride = {1, g.nx * g.nz, g.nx};
        int u = (axis + 1) % 3, v = (axis + 2) % 3, n = 0;
        int[] cells = new int[size[u] * size[v]];
        for (int b = 0; b < size[v]; b++) for (int a = 0; a < size[u]; a++) {
            for (int t = 0; t < size[axis]; t++) {
                int i = a * stride[u] + b * stride[v] + (sense > 0 ? t : size[axis] - 1 - t) * stride[axis];
                if (g.solid[i] == 0) continue;
                cells[n++] = i;
                break;
            }
        }
        return new Sole(axis, sense, g.ox, g.oy, g.oz, g.nx, g.nx * g.nz, java.util.Arrays.copyOf(cells, n));
    }

    private double gap(long key) {
        double top = ground.get(key);
        return Double.isNaN(top) ? 1e9 : bottom.get(key) - top;
    }

    // ---------------------------------------------------------------- acostarse

    private void lie() {
        Vector3d center = new Vector3d(ship.body.logicalPose().position());
        double low = Double.MAX_VALUE;
        Vector3d pivot = new Vector3d(), aloft = new Vector3d();
        int touching = 0, hanging = 0;
        double[] reach = new double[16];
        java.util.Arrays.fill(reach, -1e9);
        for (long key : columns) {
            double gap = gap(key);
            if (gap > 2.2) {
                hanging++;
                aloft.add(Furrow.x(key) + 0.5, 0, Furrow.z(key) + 0.5);
            }
            if (gap > 0.9) continue;
            touching++;
            pivot.add(Furrow.x(key) + 0.5, bottom.get(key), Furrow.z(key) + 0.5);
            low = Math.min(low, bottom.get(key));
            double dx = Furrow.x(key) + 0.5 - center.x, dz = Furrow.z(key) + 0.5 - center.z;
            for (int k = 0; k < 16; k++) reach[k] = Math.max(reach[k], dx * Math.cos(k * Math.PI / 8) + dz * Math.sin(k * Math.PI / 8));
        }
        // Encima de otro pecio: ahi se queda.
        if (touching == 0 && atop()) {
            stage = Stage.DONE;
            return;
        }
        int worst = 0;
        for (int k = 1; k < 16; k++) if (reach[k] < reach[worst]) worst = k;
        if (touching > 0) pivot.div(touching);
        else {
            pivot.set(center);
            low = ship.body.boundingBox().minY();
        }
        boolean standing = standing();
        if (!standing || tries >= TRIES) {
            // Tendido, este como este apoyado, no se le empuja: lo que cede es la arena.
            if (standing || layers <= 0 || !soft()) stage = Stage.FILL;
            else {
                aim(center);
                stage = Stage.AIM;
            }
            return;
        }
        boolean perched = hanging > 0.42 * columns.size();
        tries++;
        Vector3d way = new Vector3d(Math.cos(worst * Math.PI / 8), 0, Math.sin(worst * Math.PI / 8));
        if (perched) {
            // Hacia el lado que esta en el aire.
            Vector3d lean = aloft.div(hanging).sub(pivot);
            lean.y = 0;
            if (lean.length() > 0.5) way.set(lean.normalize());
        }
        loosen(low, way);
        // El peso hace el resto; el empujon solo rompe el equilibrio.
        Vector3d spin = new Vector3d(0, 1, 0).cross(way).mul(0.14 + 0.05 * tries);
        // Gira sobre el punto en el que se apoya, no sobre su centro.
        Vector3d swing = new Vector3d(spin).cross(new Vector3d(center).sub(pivot));
        SubLevelPhysicsSystem.require(level).getPhysicsHandle(ship.body).addLinearAndAngularVelocity(swing.length() > 4 ? swing.normalize(4) : swing, spin);
        ship.stir();
        wait = 15;
    }

    /** Si hay otro casco pegado a este. */
    private boolean atop() {
        dev.ryanhcode.sable.companion.math.BoundingBox3dc a = ship.body.boundingBox();
        for (Ship other : ShipManager.ships(level)) {
            if (other == ship || other.body.isRemoved()) continue;
            dev.ryanhcode.sable.companion.math.BoundingBox3dc b = other.body.boundingBox();
            if (a.minX() < b.maxX() + 1 && b.minX() < a.maxX() + 1 && a.minY() < b.maxY() + 1 && b.minY() < a.maxY() + 1 && a.minZ() < b.maxZ() + 1 && b.minZ() < a.maxZ() + 1) return true;
        }
        return false;
    }

    /** Se escurre la arena que tiene al lado y la del sitio donde va a caer, hasta la altura del punto mas bajo del casco. */
    private void loosen(double low, Vector3d way) {
        int floor = (int) Math.floor(low + 0.3);
        LongOpenHashSet seen = new LongOpenHashSet();
        double length = 4 + 0.35 * Math.sqrt(columns.size());
        for (long key : columns) {
            if (gap(key) > 2.5) continue;
            int x = Furrow.x(key), z = Furrow.z(key);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (seen.add(Furrow.key(x + dx, z + dz))) scoop(x + dx, z + dz, floor);
            for (double d = 2.5; d < length; d += 0.7) {
                int sx = (int) Math.floor(x + 0.5 + way.x * d), sz = (int) Math.floor(z + 0.5 + way.z * d);
                if (seen.add(Furrow.key(sx, sz))) scoop(sx, sz, floor);
            }
            if (digging.size() > 4000) return;
        }
    }

    private void scoop(int x, int z, int floor) {
        int top = Landing.ground(level, x, z, floor + 8, floor - 1);
        // Una ladera o una roca no se quitan de en medio.
        if (top != Integer.MIN_VALUE && top > floor && top < floor + 7) digging.add(new int[]{x, z, top, top - floor});
    }

    /** Si lo que tiene debajo es terreno blando en su mayor parte: en la roca no se hunde. */
    private boolean soft() {
        if (!Config.ROMPE_TERRENO.get()) return false;
        int soil = 0, rock = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        // Encajado entre las paredes de su propio hueco no toca lo que tiene debajo: cuenta lo mas cercano.
        double near = 0.9;
        for (long key : columns) near = Math.min(near, gap(key));
        if (near >= 0.9) {
            near = 1e8;
            for (long key : columns) near = Math.min(near, gap(key));
        } else near = 0;
        for (long key : columns) {
            if (gap(key) > near + 0.9) continue;
            if (Toughness.isSoil(level.getBlockState(at.set(Furrow.x(key), (int) Math.floor(ground.get(key)) - 1, Furrow.z(key)))) || Rubble.isLoose(level, at)) soil++;
            else rock++;
        }
        return soil > 3 * rock;
    }

    // ---------------------------------------------------------------- hundirse en el fondo

    /** Si es claramente mas largo que ancho: un trozo casi cuadrado no tiene un largo sobre el que tenderse. */
    private boolean slender() {
        HullGrid g = ship.grid();
        double most = Math.max(g.nx, g.nz) - 2, least = Math.min(g.nx, g.nz) - 2;
        return most > 1.5 * least && most > 1.25 * (g.ny - 2);
    }

    /** Direccion en el mundo de la eslora. */
    private Vector3d lengthwise() {
        HullGrid g = ship.grid();
        return ship.body.logicalPose().orientation().transform(g.nx >= g.nz ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1));
    }

    private boolean standing() {
        return slender() && Math.abs(lengthwise().y) > 0.6;
    }

    /** Hacia donde esta arriba en ejes del casco. Tendido, nunca cuenta como suelo un extremo. */
    private Vector3d upward() {
        HullGrid g = ship.grid();
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        if (slender() && !standing()) {
            if (g.nx >= g.nz) up.x = 0;
            else up.z = 0;
        }
        return up;
    }

    /** Giro que lleva al pecio desde como esta ahora hasta como va a quedar. */
    private @Nullable Quaterniond turn;

    /** Decide como va a quedar: a lo largo de la pendiente del fondo, con una escora pequena hacia el lado que ya tenia. */
    private void aim(Vector3d center) {
        Vector3d n = slope(center), length = lengthwise(), up = upward();
        HullGrid g = ship.grid();
        double ax = Math.abs(up.x), ay = Math.abs(up.y), az = Math.abs(up.z);
        // Cara del casco que mira hacia arriba, tal como ha caido: la cubierta, o un costado si esta tumbado.
        Vector3d face = ay >= ax && ay >= az ? new Vector3d(0, Math.signum(up.y), 0) : ax >= az ? new Vector3d(Math.signum(up.x), 0, 0) : new Vector3d(0, 0, Math.signum(up.z));
        ship.body.logicalPose().orientation().transform(face);
        Quaterniond first = new Quaterniond();
        if (slender()) {
            Vector3d flat = new Vector3d(length).fma(-length.dot(n), n);
            if (flat.lengthSquared() > 0.05) first.rotationTo(length, flat.normalize());
        }
        first.transform(face);
        // Cuanto mas ancho es, menos se puede escorar sin quedarse con un lado en el aire.
        double wide = (slender() ? Math.min(g.nx, g.nz) : Math.max(g.nx, g.nz)) - 2, list = face.angle(n);
        double most = Math.min(Math.toRadians(4 + 12 * level.random.nextDouble()), Math.asin(Math.min(1, 3.5 / Math.max(1, wide))));
        Quaterniond second = new Quaterniond();
        Vector3d axis = face.cross(n, new Vector3d());
        if (list > most && axis.lengthSquared() > 1e-8) {
            axis.normalize();
            second.rotationAxis(list - most, axis.x, axis.y, axis.z);
        }
        turn = second.mul(first);
    }

    /** Vertical del terreno alrededor del pecio: sin contar lo que ya ha removido el, ni paredes ni escombros. */
    private Vector3d slope(Vector3d center) {
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (long key : columns) {
            x0 = Math.min(x0, Furrow.x(key));
            x1 = Math.max(x1, Furrow.x(key));
            z0 = Math.min(z0, Furrow.z(key));
            z1 = Math.max(z1, Furrow.z(key));
        }
        int step = Math.max(2, (int) Math.sqrt((x1 - x0 + 17.0) * (z1 - z0 + 17.0) / 400)), base = (int) Math.floor(ship.body.boundingBox().minY());
        LongArrayList spots = new LongArrayList();
        it.unimi.dsi.fastutil.doubles.DoubleArrayList tops = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = x0 - 8; x <= x1 + 8; x += step) for (int z = z0 - 8; z <= z1 + 8; z += step) {
            long key = Furrow.key(x, z);
            if (bottom.containsKey(key)) continue;
            int top = Landing.ground(level, x, z, base + 14, base - 14);
            if (top == Integer.MIN_VALUE) continue;
            while (Rubble.isLoose(level, at.set(x, top - 1, z))) top--;
            spots.add(key);
            tops.add(top);
        }
        int n = tops.size();
        if (n < 12) return new Vector3d(0, 1, 0);
        double[] sorted = tops.toDoubleArray();
        java.util.Arrays.sort(sorted);
        double middle = sorted[n / 2], mx = 0, mz = 0, mh = 0, count = 0;
        for (int i = 0; i < n; i++) {
            if (Math.abs(tops.getDouble(i) - middle) > 6) continue;
            mx += Furrow.x(spots.getLong(i));
            mz += Furrow.z(spots.getLong(i));
            mh += tops.getDouble(i);
            count++;
        }
        mx /= count;
        mz /= count;
        mh /= count;
        double xx = 0, zz = 0, xz = 0, xh = 0, zh = 0;
        for (int i = 0; i < n; i++) {
            if (Math.abs(tops.getDouble(i) - middle) > 6) continue;
            double x = Furrow.x(spots.getLong(i)) - mx, z = Furrow.z(spots.getLong(i)) - mz, h = tops.getDouble(i) - mh;
            xx += x * x;
            zz += z * z;
            xz += x * z;
            xh += x * h;
            zh += z * h;
        }
        double det = xx * zz - xz * xz;
        if (det < 1e-6) return new Vector3d(0, 1, 0);
        double a = (xh * zz - zh * xz) / det, b = (zh * xx - xh * xz) / det, steep = Math.hypot(a, b), limit = steep > 0.3 ? 0.3 / steep : 1;
        return new Vector3d(-a * limit, 1, -b * limit).normalize();
    }

    /** Si se ha movido desde que se le abrio el hueco. */
    private boolean budged() {
        Pose3dc pose = ship.body.logicalPose();
        return lastAt.distance(pose.position()) > 0.15 || Math.abs(lastTurn.dot(pose.orientation())) < 0.99998;
    }

    private double goal;
    private int idle;
    private long dugAt;
    private boolean sunken;
    private final Vector3d lastAt = new Vector3d();
    private final Quaterniond lastTurn = new Quaterniond();
    /** Altura que tenia el fondo en cada columna que se ha cavado: al final se vuelve a rellenar hasta ahi o hasta la chapa. */
    private final Long2IntOpenHashMap cut = new Long2IntOpenHashMap();

    /** Mientras baja a su hueco el barro lo frena mucho: se hunde despacio y no se balancea. */
    boolean settling() {
        return stage == Stage.SETTLE;
    }

    /** Abre de una vez el hueco donde va a quedar el casco, con su forma. */
    private void carve() {
        double[] diff = new double[columns.size()];
        int n = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long key : columns) {
            double top = ground.get(key);
            if (Double.isNaN(top)) continue;
            // El fondo de verdad, sin los escombros sueltos.
            int y = (int) Math.floor(top) - 1;
            while (Rubble.isLoose(level, at.set(Furrow.x(key), y, Furrow.z(key)))) y--;
            diff[n++] = y + 1 - bottom.get(key);
        }
        if (n == 0) {
            stage = Stage.FILL;
            return;
        }
        java.util.Arrays.sort(diff, 0, n);
        double off = Math.max(-12, Math.min(0, diff[n / 2] - layers));
        goal = Double.MAX_VALUE;
        Long2DoubleOpenHashMap edge = new Long2DoubleOpenHashMap();
        edge.defaultReturnValue(Double.MAX_VALUE);
        for (long key : columns) {
            double low = bottom.get(key) + off;
            goal = Math.min(goal, low);
            clear(key, ground.get(key), low);
            // Una columna mas por cada lado, para que no se quede encajado entre las paredes de arena.
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long side = Furrow.key(Furrow.x(key) + dx, Furrow.z(key) + dz);
                if (!bottom.containsKey(side) && low < edge.get(side)) edge.put(side, low);
            }
        }
        edge.forEach((key, low) -> {
            int y = (int) Math.floor(low), top = Landing.ground(level, Furrow.x((long) key), Furrow.z((long) key), y + 14, y - 2);
            if (top != Integer.MIN_VALUE) clear(key, top, low);
        });
        Pose3dc pose = ship.body.logicalPose();
        lastAt.set(pose.position());
        lastTurn.set(pose.orientation());
        idle = 0;
        sunken = true;
        stage = Stage.SETTLE;
        BlockPos under = BlockPos.containing(pose.position().x(), 0, pose.position().z());
        level.playSound(null, under.getX(), ship.body.boundingBox().minY(), under.getZ(), SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 2.5f, 0.5f);
        ship.stir();
    }

    private void clear(long key, double ground, double low) {
        if (Double.isNaN(ground)) return;
        int top = (int) Math.floor(ground), down = top - (int) Math.floor(low + 0.02);
        if (down <= 0) return;
        digging.add(new int[]{Furrow.x(key), Furrow.z(key), top, Math.min(18, down)});
        cut.put(key, top);
    }

    /** Que lo sujeta, para el registro: cuantos bloques firmes del mundo tocan la parte baja del casco. */
    private String holding() {
        dev.ryanhcode.sable.companion.math.BoundingBox3dc box = ship.body.boundingBox();
        int n = 0;
        StringBuilder names = new StringBuilder();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(box.minY()) - 1; y < box.minY() + 6; y++) for (int x = (int) Math.floor(box.minX()); x <= box.maxX(); x++) for (int z = (int) Math.floor(box.minZ()); z <= box.maxZ(); z++) {
            BlockState state = level.getBlockState(at.set(x, y, z));
            if (state.isAir() || state.canBeReplaced() || state.getCollisionShape(level, at).isEmpty() || !ship.overlaps(x + 0.5, y + 0.5, z + 0.5, 0.56)) continue;
            if (n++ < 4) names.append(' ').append(state.getBlock().getDescriptionId().replace("block.minecraft.", "")).append('@').append(x).append(',').append(y).append(',').append(z);
        }
        return n + " bloques de fondo tocan el casco" + names + (atop() ? "; pegado a otro casco" : "") + "; " + ship.wreckState();
    }

    private void dig(int[] h) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(h[0], h[2], h[1]);
        for (int k = 0; k < 24; k++, at.move(0, 1, 0)) {
            BlockState plant = level.getBlockState(at);
            if (plant.isAir() || plant.is(Blocks.WATER) || !plant.getCollisionShape(level, at).isEmpty()) break;
            level.setBlock(at, plant.getFluidState().createLegacyBlock(), SOFT);
        }
        boolean wet = !level.getFluidState(at.set(h[0], h[2], h[1])).isEmpty();
        BlockState empty = wet ? Fluids.WATER.defaultFluidState().createLegacyBlock() : Blocks.AIR.defaultBlockState();
        for (int y = h[2] - 1; y >= h[2] - h[3]; y--) {
            BlockState state = level.getBlockState(at.set(h[0], y, h[1]));
            boolean loose = Rubble.isLoose(level, at) && !state.isAir() && state.getFluidState().isEmpty();
            if (state.hasBlockEntity() || !loose && !Toughness.isSoil(state)) return;
            // Los escombros que pilla debajo acaban en el reborde, medio enterrados.
            if (loose) {
                ship.litter().add(state);
                Rubble.pick(level, at);
            } else spoil.add(state);
            level.setBlock(at, empty, SOFT);
            if (moved++ % 40 == 0) Seabed.cloud(level, at.immutable(), state, 1.5);
        }
    }

    // ---------------------------------------------------------------- arropar

    /** Rellena los huecos bajos entre el casco y el fondo, y apunta el terreno de alrededor para amontonar el resto. */
    private void fill() {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList edge = new LongArrayList();
        for (long key : columns) {
            double gap = gap(key);
            if (gap > 2.4) continue;
            seen.add(key);
            edge.add(key);
            int up = (int) Math.floor(gap + 0.15);
            if (up > 0 && !cut.containsKey(key)) heaps.add(new int[]{Furrow.x(key), Furrow.z(key), (int) Math.floor(ground.get(key)), up});
        }
        // La arena vuelve a cerrarse alrededor del casco, hasta donde llegaba antes o hasta tocar la chapa.
        cut.forEach((key, before) -> {
            int x = Furrow.x((long) key), z = Furrow.z((long) key), top = Landing.ground(level, x, z, before + 1, before - 24);
            double gap = bottom.containsKey((long) key) ? bottom.get((long) key) - top : 0;
            int up = Math.max(before - top, gap <= 2.4 ? (int) Math.floor(gap + 0.15) : 0);
            if (top != Integer.MIN_VALUE && up > 0) heaps.add(new int[]{x, z, top, up});
        });
        footprint.addAll(edge);
        for (int d = 0; d < 11; d++) {
            LongArrayList next = new LongArrayList();
            for (long k : edge) for (int s = 0; s < 4; s++) {
                long side = Furrow.key(Furrow.x(k) + (s == 0 ? 1 : s == 1 ? -1 : 0), Furrow.z(k) + (s == 2 ? 1 : s == 3 ? -1 : 0));
                if (seen.add(side)) next.add(side);
            }
            ring.addAll(next);
            edge = next;
        }
        base = (int) Math.floor(ship.body.boundingBox().minY());
        ground.clear();
        cursor = 0;
        stage = Stage.SHAPE;
    }

    private final LongArrayList footprint = new LongArrayList();
    private int base;

    private void shape(long end) {
        if (bank == null) {
            for (; cursor < ring.size(); cursor++) {
                if ((cursor & 63) == 63 && System.nanoTime() > end) return;
                long key = ring.getLong(cursor);
                int top = Landing.ground(level, Furrow.x(key), Furrow.z(key), base + 12, base - 12);
                ground.put(key, top == Integer.MIN_VALUE ? Double.NaN : top);
            }
            Long2DoubleOpenHashMap terrain = new Long2DoubleOpenHashMap(ground);
            terrain.defaultReturnValue(Double.NaN);
            long[] foot = footprint.toLongArray();
            // Buena parte de lo que aparta queda apretado bajo el casco: el reborde es bajo, no una montana.
            int volume = (int) (spoil.size() * 0.7), seed = level.random.nextInt(1024);
            double peak = Math.min(2.3, 1 + 0.06 * Math.sqrt(spoil.size()));
            bank = CompletableFuture.supplyAsync(() -> Furrow.bank(foot, (x, z) -> terrain.get(Furrow.key(x, z)), volume, peak, seed), ShipManager.WORKERS);
            return;
        }
        if (!bank.isDone()) return;
        bank.join().forEach((key, n) -> heaps.add(new int[]{Furrow.x(key), Furrow.z(key), (int) Math.floor(ground.get((long) key)), n}));
        stage = Stage.PILE;
    }

    private @Nullable BlockState soil;

    /** Sube una columna de terreno sin meterse en el casco. */
    private void pile(int[] h) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < h[3]; k++) {
            at.set(h[0], h[2] + k, h[1]);
            BlockState there = level.getBlockState(at);
            if (!there.canBeReplaced() && !there.getCollisionShape(level, at).isEmpty()) return;
            // Ni una esquina de ningun pecio: las fisicas lo echarian fuera de un salto.
            for (Ship other : ShipManager.ships(level)) if (other.jams(h[0] + 0.5, h[2] + k + 0.5, h[1] + 0.5)) return;
            if (soil == null) soil = spoil.stream().filter(Toughness::isSoil).findFirst().orElse(Blocks.SAND.defaultBlockState());
            BlockState scrap = ship.litter().poll(), next = scrap != null ? scrap : spoil.poll();
            level.setBlock(at, next == null || scrap == null && !Toughness.isSoil(next) ? soil : next, SOFT);
            if (scrap != null) Rubble.scatter(level, at);
            moved++;
        }
    }
}
