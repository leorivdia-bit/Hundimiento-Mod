package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Crumple;
import com.leorivdia.hundimiento.core.Furrow;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Loose;
import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Un casco que toca fondo. Se clava en el terreno segun la energia que trae: el fondo se abre en un surco y el casco se arruga, con las
 * cubiertas desplomadas por el extremo roto. Dura unos segundos y no suelta bloques al mundo: los recoloca. Asi quedaron la proa del
 * Titanic, clavada en el barro, y su popa, con las cubiertas aplastadas. Como entra en un fondo blando es cosa de Mire.
 */
final class Landing {
    private static final int SOFT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Hole(int x, int z, int top, int depth, double order) {
    }

    private final Ship ship;
    private final ServerLevel level;
    private final Crumple crumple;
    private final int ox, oy, oz, nx, layer;
    /** Donde estaba la rejilla cuando empezo; solo se usa su origen y su tamano. */
    private final HullGrid box;
    private final List<Hole> holes = new ArrayList<>();
    private final Map<Long, Integer> dug = new HashMap<>();
    private final ArrayDeque<BlockState> spoil = new ArrayDeque<>();
    private final double power;
    private int group, hole, age, cracked, moved;
    private boolean tidying, done, shaped, rock;
    /** En un fondo blando, lo que se clava cada columna: el casco no se aplasta. */
    private float @Nullable [] sunk;
    private @Nullable CompletableFuture<List<Loose.Drop>> loose;
    private @Nullable ArrayDeque<PlotChunkHolder> unchecked;

    private Landing(Ship ship, Crumple crumple, HullGrid g, double power) {
        this.ship = ship;
        this.level = ship.level();
        this.crumple = crumple;
        this.power = power;
        box = g;
        ox = g.ox;
        oy = g.oy;
        oz = g.oz;
        nx = g.nx;
        layer = g.nx * g.nz;
        size = new int[]{g.nx, g.ny, g.nz};
        Splitting.BUSY.add(ship.body);
        for (int i : faces((x, y, z) -> g.solid[g.index(x, y, z)] != 0)) if (i >= 0) skin.set(i);
    }

    // ---------------------------------------------------------------- la chapa de fuera

    /** Celdas que ocupan ahora los bloques que antes del golpe eran la chapa de fuera, vista de costado. */
    private final BitSet skin = new BitSet();
    private final int[] size;

    private interface Solid {
        boolean at(int x, int y, int z);
    }

    /** Lo primero que se ve del barco mirandolo de costado, por un lado y por el otro: la celda de cada punto, o -1. */
    private int[] faces(Solid solid) {
        int high = crumple.axis, p = (high + 1) % 3, q = (high + 2) % 3, along = size[p] >= size[q] ? p : q, across = 3 - high - along, n = size[along] * size[high];
        int[] out = new int[2 * n], c = new int[3];
        for (int side = 0; side < 2; side++) for (int h = 0; h < size[high]; h++) for (int a = 0; a < size[along]; a++) {
            int found = -1;
            c[high] = h;
            c[along] = a;
            for (int d = 0; d < size[across] / 2 + 1 && found < 0; d++) {
                c[across] = side == 0 ? d : size[across] - 1 - d;
                if (solid.at(c[0], c[1], c[2])) found = c[0] + c[2] * nx + c[1] * layer;
            }
            out[side * n + a + h * size[along]] = found;
        }
        return out;
    }

    /**
     * Al arrugarse, por algun hueco de la chapa asoma el canto de una cubierta o de un mamparo, y el costado queda salpicado de cubos de otro color.
     * Ahi iria la chapa doblada, no el suelo de un camarote: se cambia por un trozo de chapa que haya quedado aplastado dentro.
     */
    private void mend() {
        int[] seen = faces((x, y, z) -> plate(level.getBlockState(new BlockPos(ox + x, oy + y, oz + z))));
        int high = crumple.axis, p = (high + 1) % 3, q = (high + 2) % 3, along = size[p] >= size[q] ? p : q, across = 3 - high - along, wide = size[along], n = seen.length / 2, mended = 0;
        Map<Block, ArrayDeque<BlockPos>> spare = new HashMap<>();
        BitSet outside = new BitSet();
        for (int i : seen) if (i >= 0) outside.set(i);
        for (int i = skin.nextSetBit(0); i >= 0; i = skin.nextSetBit(i + 1)) if (!outside.get(i)) {
            BlockPos at = at(i);
            spare.computeIfAbsent(level.getBlockState(at).getBlock(), k -> new ArrayDeque<>()).add(at);
        }
        for (int k = 0; k < seen.length; k++) {
            if (seen[k] < 0 || skin.get(seen[k])) continue;
            BlockPos here = at(seen[k]);
            BlockState odd = level.getBlockState(here);
            if (odd.hasBlockEntity() || !odd.isSolidRender(level, here)) continue;
            int m = k % n, a = m % wide, h = m / wide, alike = 0, most = 0;
            BlockState hull = null;
            BlockState[] around = new BlockState[8];
            for (int e = 0, c = 0; e < 9; e++) {
                if (e == 4) continue;
                int a2 = a + e % 3 - 1, h2 = h + e / 3 - 1;
                if (a2 < 0 || a2 >= wide || h2 < 0 || h2 >= size[high]) continue;
                int there = seen[k - m + a2 + h2 * wide];
                if (there < 0 || !skin.get(there) || Math.abs(depth(there, across) - depth(seen[k], across)) > 2) continue;
                BlockState s = around[c++] = level.getBlockState(at(there));
                if (s.is(odd.getBlock())) alike++;
                int same = 0;
                for (int b = 0; b < c; b++) if (around[b].is(s.getBlock())) same++;
                if (same > most) {
                    most = same;
                    hull = s;
                }
            }
            // Si alrededor hay mas como el, es parte del dibujo del casco: una franja, una ventana o el nombre del barco.
            if (hull == null || alike > 0 || most < 3 || hull.hasBlockEntity() || !hull.isSolidRender(level, here)) continue;
            ArrayDeque<BlockPos> from = spare.get(hull.getBlock());
            BlockPos inside = null;
            while (from != null && !from.isEmpty() && inside == null) {
                BlockPos b = from.poll();
                if (level.getBlockState(b).is(hull.getBlock())) inside = b;
            }
            if (inside != null) level.setBlock(inside, odd, Breaker.QUIET);
            else if (ship.litter().removeFirstOccurrence(hull)) ship.litter().add(odd);
            else continue;
            level.setBlock(here, hull, Breaker.QUIET);
            skin.set(seen[k]);
            mended++;
        }
        if (mended > 0) Hundimiento.LOG.info("El casco {} queda con {} huecos de la chapa tapados con chapa aplastada", ship.body.getUniqueId(), mended);
    }

    private static boolean plate(BlockState state) {
        return !state.isAir() && (state.canOcclude() || state.is(net.minecraft.tags.BlockTags.IMPERMEABLE));
    }

    private int depth(int i, int axis) {
        int rest = i % layer;
        return axis == 0 ? rest % nx : axis == 1 ? i / layer : rest / nx;
    }

    /** Prepara el golpe. speed es la velocidad con la que baja y energy la que ha perdido, en kJ. Devuelve null si apenas roza. */
    static @Nullable Landing plan(Ship ship, Vector3d velocity, double speed, double energy, boolean mud) {
        ServerLevel level = ship.level();
        HullGrid g = ship.grid();
        RandomSource random = level.random;
        double strength = Config.DEFORMACION.get();
        speed = Math.min(12, speed);
        Pose3dc pose = ship.body.logicalPose();
        Vector3d up = pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        Crumple c = new Crumple(g, up.x, up.y, up.z, random.nextLong());
        int n = c.first.length, start = -1;
        float[] gap = new float[n], share = new float[n], force = new float[n], doneBelow = new float[n];
        long[] column = new long[n];
        int[] tops = new int[n];
        Vector3d p = new Vector3d();
        Map<Long, Integer> known = new HashMap<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double lowest = Double.MAX_VALUE, under = Double.MAX_VALUE;
        double[] heights = new double[n];
        for (int k = 0; k < n; k++) {
            gap[k] = Float.MAX_VALUE;
            if (c.first[k] < 0) continue;
            int i = c.index(k, c.first[k]);
            half(p.set(g.ox + i % (g.nx * g.nz) % g.nx + 0.5, g.oy + i / (g.nx * g.nz) + 0.5, g.oz + i % (g.nx * g.nz) / g.nx + 0.5), c);
            pose.transformPosition(p);
            heights[k] = p.y;
            column[k] = Furrow.key((int) Math.floor(p.x), (int) Math.floor(p.z));
            under = Math.min(under, p.y);
        }
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0 || heights[k] > under + 20) continue;
            int y = (int) Math.floor(heights[k]);
            int top = known.computeIfAbsent(column[k], key -> ground(level, Furrow.x(key), Furrow.z(key), y + 5, y - 14));
            tops[k] = top;
            if (top == Integer.MIN_VALUE) continue;
            gap[k] = (float) (heights[k] - top);
            if (gap[k] < lowest) {
                lowest = gap[k];
                start = k;
            }
        }
        if (start < 0) return null;
        double resist = Config.RESISTENCIA.get();
        boolean digs = Config.ROMPE_TERRENO.get();
        for (int k = 0; k < n; k++) {
            if (gap[k] == Float.MAX_VALUE) continue;
            gap[k] -= (float) Math.max(-0.5, Math.min(2, lowest));
            if (gap[k] > 12) continue;
            BlockState soil = level.getBlockState(at.set(Furrow.x(column[k]), tops[k] - 1, Furrow.z(column[k])));
            int i = c.index(k, c.first[k]);
            BlockState hull = level.getBlockState(cell(g, i));
            double fh = Math.max(40, Math.min(1200, Toughness.energy(hull) * 0.3)) * resist, fs = !digs ? 1e7 : give(soil);
            boolean soft = digs && Toughness.isSoil(soil);
            // Cada uno cede en proporcion a lo blando que es, pero siempre se nota en los dos.
            double part = fs / (fs + fh);
            share[k] = (float) (soft ? Math.max(mud ? 0.08 : 0.35, Math.min(0.6, part)) : Math.max(0.7, Math.min(1, part)));
            force[k] = (float) Math.min(fh, fs);
        }
        // Cuando todo el barco descansa en la punta de la proa, la chapa cede mucho mas que si apoya a lo largo de la quilla.
        int touching = 0, sole = 0;
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0) continue;
            sole++;
            if (gap[k] < 1.5 + 0.7 * speed) touching++;
        }
        // Cuanto mas pequeno es un casco, mas gruesa es su chapa para lo que mide: un bote o una caja llegan a la arena sin arrugarse.
        double small = mud ? Math.max(0.05, Math.min(1, (Math.min(g.nx, g.nz) - 6) / 8.0)) : 1;
        for (int k = 0; k < n; k++) share[k] *= (float) (Math.min(1.1, ship.ruin().frail()) * small);
        double focus = 1 - Math.min(1, touching / (0.25 * Math.max(1, sole)));
        // Contra el barro, algo mucho mas duro que el, como una caja de hierro, entra sin arrugarse por mucho que apoye en una esquina.
        for (int k = 0; k < n; k++) if (share[k] > 0) share[k] = (float) Math.min(1, share[k] + 0.3 * focus * small * (mud ? Math.min(1, share[k] / 0.3) : 1));
        double most = Math.min(0.45 * c.height, (1 + 1.3 * speed) * (1 + 0.5 * focus) * Math.max(0.3, Math.min(2.5, strength)));
        // El agua que arrastra el casco empuja casi tanto como el propio barco.
        double depth = c.penetration(gap, force, 2 * energy * strength, most);
        // Que hay justo donde pega: en barro o arena el que se abre es el fondo, y el casco llega casi entero, como en los pecios de verdad. Solo la roca lo aplasta.
        BlockState under0 = level.getBlockState(at.set(Furrow.x(column[start]), tops[start] - 1, Furrow.z(column[start])));
        boolean rock = digs && !mud && !Toughness.isSoil(under0) && !Toughness.isSnow(under0) || !digs;
        // En un fondo blando el que cede es el barro, no una caja de hierro: solo se arruga lo que es mas debil que el suelo.
        depth = Math.max(depth, Math.min(most, (mud ? 0.4 : 0.7) * speed * strength));
        if (depth < 0.6) return null;

        int cu = c.axis == 0 ? g.oy : c.axis == 1 ? g.oz : g.ox, cv = c.axis == 0 ? g.oz : c.axis == 1 ? g.ox : g.oy;
        boolean alongX = ship.sim() != null && ship.sim().alongX;
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0) continue;
            long key = Ship.columnKey(c.axis, cu + k % c.nu, cv + k / c.nu);
            doneBelow[k] = ship.pressed.get(key);
        }
        if (rock && !Config.ARMAZON.get()) c.press(gap, share, Math.min(depth, 5), doneBelow, start, 1 - focus);
        // Las cubiertas que ceden no bajan cubo a cubo: caen en panos y en laminas, y eso lo pone Scars.
        for (int k = 0; k < n; k++) {
            if (c.bottom[k] == 0 && c.top[k] == 0) continue;
            long key = Ship.columnKey(c.axis, cu + k % c.nu, cv + k / c.nu);
            ship.pressed.addTo(key, c.bottom[k]);
            ship.slumped.addTo(key, c.top[k]);
        }
        c.run(start);

        Landing l = new Landing(ship, c, g, speed);
        l.rock = rock;
        if (!rock) {
            l.sunk = new float[n];
            for (int k = 0; k < n; k++) if (c.first[k] >= 0 && gap[k] < depth) l.sunk[k] = (float) Math.min(depth, depth - gap[k]);
        }
        // Como se reparte por el casco el golpe del fondo, y su fuerza: se para en unas decimas de segundo con toda el agua que lleva dentro.
        if (ship.sim() != null) {
            double total = 0;
            l.slices = new double[alongX ? g.nx : g.nz];
            for (int k = 0; k < n; k++) {
                if (gap[k] >= depth) continue;
                double part = (depth - Math.max(gap[k], -0.5)) * force[k];
                int slot = ship.sliceOf(cell(g, c.index(k, c.first[k])));
                if (slot < 0 || slot >= l.slices.length) continue;
                l.slices[slot] += part;
                total += part;
            }
            if (total <= 0) l.slices = null;
            else for (int i = 0; i < l.slices.length; i++) l.slices[i] /= total;
            l.pressed = depth;
        }
        Map<Long, Integer> where = new HashMap<>();
        double sx = Furrow.x(column[start]), sz = Furrow.z(column[start]);
        for (int k = 0; k < n; k++) {
            if (gap[k] > depth + 2) continue;
            int down = digs && !mud ? (int) Math.floor(Math.max(0, depth - gap[k]) * (1.6 - share[k]) + 0.6) : 0;
            if (down <= 0) continue;
            l.dug.merge(column[k], down, Math::max);
            where.put(column[k], tops[k]);
        }
        l.dug.forEach((key, down) -> l.holes.add(new Hole(Furrow.x(key), Furrow.z(key), where.get(key), down, Math.hypot(Furrow.x(key) - sx, Furrow.z(key) - sz))));
        l.holes.sort(Comparator.comparingDouble(Hole::order));
        l.thud(sx, tops[start], sz);
        Hundimiento.LOG.info("El casco {} toca fondo a {} m/s: se clava {} bloques, {} columnas de casco y {} de terreno", ship.body.getUniqueId(),
                num(speed), num(depth), c.groups(), l.holes.size());
        return l;
    }

    private static double num(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** Centro de la cara de abajo de una celda. */
    private static void half(Vector3d p, Crumple c) {
        double d = -0.5 * c.sense;
        if (c.axis == 0) p.x += d;
        else if (c.axis == 1) p.y += d;
        else p.z += d;
    }

    private static BlockPos cell(HullGrid g, int i) {
        int layer = g.nx * g.nz, rest = i % layer;
        return new BlockPos(g.ox + rest % g.nx, g.oy + i / layer, g.oz + rest / g.nx);
    }

    /** Lo que cuesta apartar un metro de terreno, en kN por metro cuadrado. */
    private static double give(BlockState soil) {
        if (Toughness.isSoil(soil) || Toughness.isSnow(soil)) return 140;
        double e = Toughness.energy(soil);
        return e >= Toughness.UNBREAKABLE ? 1e7 : Math.max(500, Math.min(4000, 2 * e));
    }

    /** Altura del suelo en una columna: la cara de arriba del primer bloque firme, o MIN_VALUE. */
    static int ground(ServerLevel level, int x, int z, int from, int to) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, from, z);
        if (!level.isLoaded(at)) return Integer.MIN_VALUE;
        for (int y = from; y >= Math.max(to, level.getMinBuildHeight()); y--) {
            if (firm(level, at.set(x, y, z))) return y + 1;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean firm(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        return !state.isAir() && !state.canBeReplaced() && !state.getCollisionShape(level, at).isEmpty();
    }

    // ---------------------------------------------------------------- avance

    /** Devuelve true cuando el casco ya esta posado. */
    boolean tick() {
        age++;
        if (group < crumple.groups()) {
            int most = Math.max(24, crumple.groups() / 40);
            Splitting.bulk(level, ship.body, () -> {
                long end = System.nanoTime() + 8_000_000;
                ship.moving = true;
                try {
                    for (int k = 0; k < most && group < crumple.groups() && System.nanoTime() < end; k++) fold(group++);
                } finally {
                    ship.moving = false;
                }
            });
            if (age % 7 == 1) groan();
        }
        long end = System.nanoTime() + 4_000_000;
        int most = Math.max(30, holes.size() / 30);
        for (int k = 0; k < most && hole < holes.size() && System.nanoTime() < end; k++) dig(holes.get(hole++));
        if (!shaped && group >= crumple.groups()) {
            shaped = true;
            if (!Config.ARMAZON.get()) ship.plating().landing(crumple, box, power, rock, sunk);
        }
        // Cuando ya se ha arrugado, lo que se ha quedado suelto cae en su sitio.
        if (hole >= holes.size() && group >= crumple.groups() && age > (crumple.groups() == 0 ? 2 : 20)) tidying = true;
        if (tidying && !done) done = tidy(end);
        if (age < 70) dust();
        if (done && age > (crumple.groups() == 0 ? 4 : 40) || age > 1500) {
            stop();
            Hundimiento.LOG.info("El casco {} ha tocado fondo: {} bloques recolocados, {} agrietados, {} de terreno", ship.body.getUniqueId(), moved, cracked, spoil.size());
            return true;
        }
        return false;
    }

    /** La tierra que ha arrancado, para arropar el pecio cuando se quede quieto. */
    ArrayDeque<BlockState> spoil() {
        return spoil;
    }

    private double @Nullable [] slices;
    private double pressed;

    double @Nullable [] slices() {
        return slices;
    }

    /** Lo que se ha clavado, en bloques. */
    double pressed() {
        return pressed;
    }

    double height() {
        return crumple.height;
    }

    double speed() {
        return power;
    }

    /** Nada se queda en el aire: lo que se ha soltado al arrugarse el casco cae sobre lo que tenga debajo, y las antorchas sin pared se desprenden. */
    private boolean tidy(long end) {
        // De lo que se suelta se encarga el armazon.
        if (ship.isMoulding()) return true;
        if (loose == null) {
            HullGrid copy = ship.grid().copy();
            Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
            double ax = Math.abs(up.x), ay = Math.abs(up.y), az = Math.abs(up.z);
            int axis = ay >= ax && ay >= az ? 1 : ax >= az ? 0 : 2, sense = (axis == 0 ? up.x : axis == 1 ? up.y : up.z) >= 0 ? 1 : -1;
            loose = CompletableFuture.supplyAsync(() -> Loose.find(copy, axis, sense), ShipManager.WORKERS).thenApply(all -> {
                corner = new BlockPos(copy.ox, copy.oy, copy.oz);
                row = copy.nx;
                floor = copy.nx * copy.nz;
                fall = new BlockPos(axis == 0 ? -sense : 0, axis == 1 ? -sense : 0, axis == 2 ? -sense : 0);
                return all;
            });
            return false;
        }
        if (!loose.isDone()) return false;
        if (unchecked == null) {
            unchecked = new ArrayDeque<>();
            for (PlotChunkHolder holder : ship.body.getPlot().getLoadedChunks()) unchecked.add(holder);
            List<Loose.Drop> all = loose.join();
            if (!all.isEmpty()) Splitting.bulk(level, ship.body, () -> {
                ship.moving = true;
                try {
                    for (Loose.Drop drop : all) let(drop);
                } finally {
                    ship.moving = false;
                }
            });
            return false;
        }
        while (!unchecked.isEmpty() && System.nanoTime() < end) unsupported(unchecked.poll());
        if (!unchecked.isEmpty()) return false;
        Splitting.bulk(level, ship.body, () -> {
            ship.moving = true;
            try {
                if (!Config.ARMAZON.get()) mend();
            } finally {
                ship.moving = false;
            }
        });
        return true;
    }

    private volatile BlockPos corner = BlockPos.ZERO, fall = BlockPos.ZERO;
    private volatile int row, floor;

    /** Deja caer un trozo suelto entero, sin deshacerlo. */
    private void let(Loose.Drop drop) {
        List<Debris.Piece> pieces = new ArrayList<>();
        for (int i : drop.cells()) {
            BlockPos from = corner.offset(i % floor % row, i / floor, i % floor / row);
            BlockState state = level.getBlockState(from);
            if (!state.isAir() && Toughness.energy(state) < Toughness.UNBREAKABLE) pieces.add(new Debris.Piece(from, state, Breaker.lift(level, from)));
        }
        Pose3dc pose = ship.body.logicalPose();
        for (Debris.Piece p : pieces) {
            BlockPos to = p.offset().offset(fall.multiply(Math.max(0, drop.steps())));
            BlockState there = level.getBlockState(to);
            if (drop.steps() >= 0 && (there.isAir() || there.canBeReplaced() || there.getCollisionShape(level, to).isEmpty())) {
                if (!there.isAir()) Spill.smash(level, to);
                level.setBlock(to, p.state(), Breaker.QUIET);
                if (p.data() != null) restore(to, p.data());
                moved++;
                continue;
            }
            Vector3d at = pose.transformPosition(new Vector3d(p.offset().getX() + 0.5, p.offset().getY() + 0.5, p.offset().getZ() + 0.5));
            if (!Rubble.put(level, BlockPos.containing(at.x, at.y, at.z), new Debris.Piece(BlockPos.ZERO, p.state(), p.data()), level.random)) {
                Spill.leave(level, BlockPos.containing(at.x, at.y, at.z), p.state());
            }
        }
    }

    /** Antorchas, faroles, railes y puertas que se han quedado sin la pared o el suelo que los sujetaba. */
    private void unsupported(PlotChunkHolder holder) {
        LevelChunk chunk = holder.getChunk();
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < sections.length; i++) {
            if (sections[i] == null || sections[i].hasOnlyAir()) continue;
            int x0 = chunk.getPos().getMinBlockX(), y0 = chunk.getSectionYFromSectionIndex(i) << 4, z0 = chunk.getPos().getMinBlockZ();
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState state = sections[i].getBlockState(x, y, z);
                if (!state.isAir() && !state.canSurvive(level, at.set(x0 + x, y0 + y, z0 + z))) Spill.smash(level, at.immutable());
            }
        }
    }

    void stop() {
        Splitting.BUSY.remove(ship.body);
    }

    private BlockPos at(int i) {
        int rest = i % layer;
        return new BlockPos(ox + rest % nx, oy + i / layer, oz + rest / nx);
    }

    /** Recoloca los bloques de una columna. */
    private void fold(int k) {
        for (int q = crumple.from(k); q < crumple.until(k); q += 2) {
            BlockPos from = at(crumple.moved(q));
            BlockState state = level.getBlockState(from);
            if (crumple.moved(q + 1) < 0) {
                skin.clear(crumple.moved(q));
                fallOff(from, state);
                continue;
            }
            BlockPos to = at(crumple.moved(q + 1));
            BlockState there = level.getBlockState(to);
            if (state.isAir() || Toughness.energy(state) >= Toughness.UNBREAKABLE || !ship.hasRoomFor(to)) continue;
            if (!there.isAir()) {
                if (!there.canBeReplaced() && !there.getCollisionShape(level, to).isEmpty()) continue;
                Spill.smash(level, to);
            }
            CompoundTag data = Breaker.lift(level, from);
            level.setBlock(to, state, Breaker.QUIET);
            if (data != null) restore(to, data);
            moved++;
            skin.set(crumple.moved(q + 1), skin.get(crumple.moved(q)));
            skin.clear(crumple.moved(q));
            if (cracked < 1500 && crumple.crease(crumple.moved(q + 1)) && level.random.nextInt(3) == 0) {
                cracked++;
                ship.setWound(to, 0.35f + 0.4f * level.random.nextFloat());
            }
        }
    }

    /** Un trozo aplastado para el que no queda sitio a bordo: acaba en el fondo, junto al pecio. */
    private void fallOff(BlockPos from, BlockState state) {
        if (state.isAir() || Toughness.energy(state) >= Toughness.UNBREAKABLE) return;
        if (state.hasBlockEntity() || state.getCollisionShape(level, from).isEmpty()) {
            Spill.smash(level, from);
            return;
        }
        level.setBlock(from, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
        ship.litter().add(state);
    }

    private void restore(BlockPos to, CompoundTag data) {
        Breaker.restore(level, to, data);
    }

    // ---------------------------------------------------------------- terreno

    private void dig(Hole h) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(h.x, h.top, h.z);
        // Algas y plantas de encima.
        for (int k = 0; k < 24; k++, at.move(0, 1, 0)) {
            BlockState plant = level.getBlockState(at);
            if (plant.isAir() || plant.is(Blocks.WATER) || !plant.getCollisionShape(level, at).isEmpty()) break;
            level.setBlock(at, plant.getFluidState().createLegacyBlock(), SOFT);
        }
        boolean wet = !level.getFluidState(at.set(h.x, h.top, h.z)).isEmpty();
        BlockState empty = wet ? Fluids.WATER.defaultFluidState().createLegacyBlock() : Blocks.AIR.defaultBlockState();
        for (int y = h.top - 1; y >= h.top - h.depth; y--) {
            BlockState state = level.getBlockState(at.set(h.x, y, h.z));
            if (Toughness.energy(state) >= Toughness.UNBREAKABLE) return;
            state = com.leorivdia.hundimiento.wreck.Scrap.origin(level, at, state);
            if (state.hasBlockEntity()) Spill.smash(level, at);
            else if (Rubble.isLoose(level, at) && !state.isAir() && state.getFluidState().isEmpty()) {
                ship.litter().add(state);
                Rubble.pick(level, at);
            } else if (!state.isAir() && state.getFluidState().isEmpty()) spoil.add(broken(state));
            level.setBlock(at, empty, SOFT);
        }
    }

    /** Como queda un bloque de terreno al arrancarlo. */
    private static BlockState broken(BlockState state) {
        if (state.is(Blocks.STONE)) return Blocks.COBBLESTONE.defaultBlockState();
        if (state.is(Blocks.DEEPSLATE)) return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM) || state.is(Blocks.PODZOL)) return Blocks.DIRT.defaultBlockState();
        return state;
    }

    // ---------------------------------------------------------------- efectos

    /** Nube de barro que se levanta y tarda en posarse. */
    private void dust() {
        if (holes.isEmpty()) return;
        RandomSource random = level.random;
        int count = age < 25 ? 5 : 2;
        for (int k = 0; k < count; k++) {
            Hole h = holes.get(random.nextInt(holes.size()));
            BlockPos at = new BlockPos(h.x + random.nextInt(7) - 3, h.top - 1 + random.nextInt(2), h.z + random.nextInt(7) - 3);
            if (!level.isLoaded(at)) continue;
            BlockState state = level.getBlockState(at.below());
            if (state.isAir() || !state.getFluidState().isEmpty()) state = Blocks.SAND.defaultBlockState();
            Seabed.cloud(level, at, state, power);
        }
    }

    private void thud(double x, double y, double z) {
        float volume = (float) Math.min(4, 1 + power * 0.7);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, volume * 0.6f, 0.5f);
        level.playSound(null, x, y, z, SoundEvents.WARDEN_STEP, SoundSource.BLOCKS, volume, 0.5f);
    }

    private void groan() {
        if (ship.sim() == null || ship.sim().layout.solids.count == 0) return;
        Vector3d p = ship.somewhere(level.random);
        boolean metal = ship.isMetal();
        level.playSound(null, p.x, p.y, p.z, metal ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, metal ? 1.6f : 0.6f, 0.5f + 0.1f * level.random.nextFloat());
    }
}
