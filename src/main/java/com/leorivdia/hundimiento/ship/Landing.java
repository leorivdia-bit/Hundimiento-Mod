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
import net.minecraft.world.item.ItemStack;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Un casco que toca fondo. Se clava en el terreno segun la energia que trae: el fondo se abre en un surco y se amontona alrededor,
 * y el casco se arruga, con las cubiertas desplomadas por el extremo roto. Dura unos segundos y no suelta bloques al mundo: los
 * recoloca. Asi quedaron la proa del Titanic, clavada en el barro, y su popa, con las cubiertas aplastadas.
 */
final class Landing {
    private static final int SOFT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record Hole(int x, int z, int top, int depth, double order) {
    }

    private record Heap(int x, int z, int from, int height) {
    }

    private final Ship ship;
    private final ServerLevel level;
    private final Crumple crumple;
    private final int ox, oy, oz, nx, layer;
    private final List<Hole> holes = new ArrayList<>();
    private final Map<Long, Integer> dug = new HashMap<>();
    private final ArrayDeque<BlockState> spoil = new ArrayDeque<>();
    private final double slideX, slideZ, power;
    private final List<Heap> heaps = new ArrayList<>();
    private int group, hole, heap, age, cracked, moved;

    /** Al final se amontona la tierra: antes hay que ver donde apoya el casco y medir el terreno de alrededor. */
    private enum Stage {
        CRUSH, SURVEY, SLOPE, PILE, TIDY, DONE
    }

    private Stage stage = Stage.CRUSH;
    private final Map<Long, Double> contact = new HashMap<>();
    private final Map<Long, Double> terrain = new HashMap<>();
    private final ArrayDeque<Long> survey = new ArrayDeque<>();
    private @Nullable CompletableFuture<Map<Long, Integer>> rim;
    private @Nullable CompletableFuture<List<Loose.Drop>> loose;
    private @Nullable ArrayDeque<PlotChunkHolder> unchecked;
    private int budget, base;

    private Landing(Ship ship, Crumple crumple, HullGrid g, Vector3dc slide, double power) {
        this.ship = ship;
        this.level = ship.level();
        this.crumple = crumple;
        this.power = power;
        ox = g.ox;
        oy = g.oy;
        oz = g.oz;
        nx = g.nx;
        layer = g.nx * g.nz;
        slideX = slide.x();
        slideZ = slide.z();
        Splitting.BUSY.add(ship.body);
    }

    /** Prepara el golpe. speed es la velocidad con la que baja y energy la que ha perdido, en kJ. Devuelve null si apenas roza. */
    static @Nullable Landing plan(Ship ship, Vector3d velocity, double speed, double energy) {
        ServerLevel level = ship.level();
        HullGrid g = ship.grid();
        RandomSource random = level.random;
        double strength = Config.DEFORMACION.get();
        speed = Math.min(12, speed);
        Pose3dc pose = ship.body.logicalPose();
        Vector3d up = pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        Crumple c = new Crumple(g, up.x, up.y, up.z, random.nextLong());
        int n = c.first.length, start = -1;
        float[] gap = new float[n], share = new float[n], force = new float[n], doneBelow = new float[n], doneAbove = new float[n], near = new float[n];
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
            share[k] = (float) (soft ? Math.max(0.35, Math.min(0.6, part)) : Math.max(0.7, Math.min(1, part)));
            force[k] = (float) Math.min(fh, fs);
        }
        double most = Math.min(0.45 * c.height, (1 + 1.3 * speed) * Math.max(0.3, Math.min(2.5, strength)));
        // El agua que arrastra el casco empuja casi tanto como el propio barco.
        double depth = c.penetration(gap, force, 2 * energy * strength, most);
        depth = Math.max(depth, Math.min(most, 0.7 * speed * strength));
        if (depth < 0.6) return null;

        int cu = c.axis == 0 ? g.oy : c.axis == 1 ? g.oz : g.ox, cv = c.axis == 0 ? g.oz : c.axis == 1 ? g.ox : g.oy;
        boolean alongX = ship.sim() != null && ship.sim().alongX;
        for (int k = 0; k < n; k++) {
            if (c.first[k] < 0) continue;
            long key = Ship.columnKey(c.axis, cu + k % c.nu, cv + k / c.nu);
            doneBelow[k] = ship.pressed.get(key);
            doneAbove[k] = ship.slumped.get(key);
            near[k] = ship.nearBreak(c.axis, cu + k % c.nu, cv + k / c.nu, alongX);
        }
        c.press(gap, share, depth, doneBelow);
        c.slump(near, Math.max(0, speed - 1) * Math.min(1.5, strength), doneAbove);
        for (int k = 0; k < n; k++) {
            if (c.bottom[k] == 0 && c.top[k] == 0) continue;
            long key = Ship.columnKey(c.axis, cu + k % c.nu, cv + k / c.nu);
            ship.pressed.addTo(key, c.bottom[k]);
            ship.slumped.addTo(key, c.top[k]);
        }
        c.run(start);

        Landing l = new Landing(ship, c, g, new Vector3d(velocity.x, 0, velocity.z), speed);
        Map<Long, Integer> where = new HashMap<>();
        double sx = Furrow.x(column[start]), sz = Furrow.z(column[start]);
        for (int k = 0; k < n; k++) {
            if (gap[k] > depth + 2) continue;
            int down = digs ? (int) Math.floor(Math.max(0, depth - gap[k]) * (1.6 - share[k]) + 0.6) : 0;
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
    private static int ground(ServerLevel level, int x, int z, int from, int to) {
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
        advance(end);
        if (age < 70) dust();
        if (stage == Stage.DONE && age > 40 || age > 1500) {
            stop();
            Hundimiento.LOG.info("El casco {} queda posado: {} bloques recolocados, {} agrietados, {} de terreno", ship.body.getUniqueId(), moved, cracked, heaps.size());
            return true;
        }
        return false;
    }

    private void advance(long end) {
        switch (stage) {
            // La tierra se amontona contra el casco cuando este ya se ha asentado en su hueco.
            case CRUSH -> {
                if (hole < holes.size() || group < crumple.groups() || age <= 20 || ship.motion().length() >= 0.25 && age <= 260) return;
                settled();
                stage = Stage.SURVEY;
            }
            case SURVEY -> {
                while (!survey.isEmpty() && System.nanoTime() < end) {
                    long key = survey.poll();
                    int top = ground(level, Furrow.x(key), Furrow.z(key), base + 9, base - 14);
                    terrain.put(key, top == Integer.MIN_VALUE ? Double.NaN : top);
                }
                if (!survey.isEmpty()) return;
                double peak = Math.min(4, 0.8 + 0.5 * holes.stream().mapToInt(Hole::depth).max().orElse(0));
                int volume = Math.max(0, budget), seed = level.random.nextInt(1024);
                rim = CompletableFuture.supplyAsync(() -> Furrow.rim(contact, (x, z) -> terrain.getOrDefault(Furrow.key(x, z), Double.NaN), volume, peak, slideX, slideZ, seed), ShipManager.WORKERS);
                stage = Stage.SLOPE;
            }
            case SLOPE -> {
                if (!rim.isDone()) return;
                rim.join().forEach((key, h) -> heaps.add(new Heap(Furrow.x(key), Furrow.z(key), base + 9, h)));
                java.util.Collections.shuffle(heaps, new java.util.Random(age));
                stage = Stage.PILE;
            }
            case PILE -> {
                int some = Math.max(20, heaps.size() / 25);
                for (int k = 0; k < some && heap < heaps.size() && System.nanoTime() < end; k++) pile(heaps.get(heap++));
                if (heap >= heaps.size()) stage = Stage.TIDY;
            }
            case TIDY -> {
                if (tidy(end)) stage = Stage.DONE;
            }
            default -> {
            }
        }
    }

    /** Nada se queda en el aire: lo que se ha soltado al arrugarse el casco cae sobre lo que tenga debajo, y las antorchas sin pared se desprenden. */
    private boolean tidy(long end) {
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
        return unchecked.isEmpty();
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
                if (!there.isAir()) level.destroyBlock(to, true);
                level.setBlock(to, p.state(), Breaker.QUIET);
                if (p.data() != null) restore(to, p.data());
                moved++;
                continue;
            }
            Vector3d at = pose.transformPosition(new Vector3d(p.offset().getX() + 0.5, p.offset().getY() + 0.5, p.offset().getZ() + 0.5));
            if (!Rubble.put(level, BlockPos.containing(at.x, at.y, at.z), new Debris.Piece(BlockPos.ZERO, p.state(), p.data()), level.random)) {
                ItemStack item = new ItemStack(p.state().getBlock());
                if (!item.isEmpty()) Block.popResource(level, BlockPos.containing(at.x, at.y, at.z), item);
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
                if (!state.isAir() && !state.canSurvive(level, at.set(x0 + x, y0 + y, z0 + z))) level.destroyBlock(at.immutable(), true);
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
            BlockPos from = at(crumple.moved(q)), to = at(crumple.moved(q + 1));
            BlockState state = level.getBlockState(from), there = level.getBlockState(to);
            if (state.isAir() || Toughness.energy(state) >= Toughness.UNBREAKABLE || !ship.hasRoomFor(to)) continue;
            if (!there.isAir()) {
                if (!there.canBeReplaced() && !there.getCollisionShape(level, to).isEmpty()) continue;
                level.destroyBlock(to, true);
            }
            CompoundTag data = Breaker.lift(level, from);
            level.setBlock(to, state, Breaker.QUIET);
            if (data != null) restore(to, data);
            moved++;
            if (cracked < 1500 && level.random.nextInt(4) == 0) {
                cracked++;
                ship.setWound(to, 0.35f + 0.4f * level.random.nextFloat());
            }
        }
    }

    private void restore(BlockPos to, CompoundTag data) {
        BlockEntity entity = level.getBlockEntity(to);
        if (entity == null) return;
        data.putInt("x", to.getX());
        data.putInt("y", to.getY());
        data.putInt("z", to.getZ());
        entity.loadWithComponents(data, level.registryAccess());
        entity.setChanged();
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
            if (state.hasBlockEntity()) level.destroyBlock(at, true);
            else if (!state.isAir() && state.getFluidState().isEmpty()) spoil.add(broken(state));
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

    /** Mira donde ha quedado el casco: rellena lo que asoma por debajo y apunta donde apoya, para amontonar el resto alrededor. */
    private void settled() {
        HullGrid g = ship.grid();
        Pose3dc pose = ship.body.logicalPose();
        Vector3d up = pose.orientation().transformInverse(new Vector3d(0, 1, 0)), p = new Vector3d();
        Crumple now = new Crumple(g, up.x, up.y, up.z, 0);
        Map<Long, Double> bottoms = new HashMap<>();
        double lowest = Double.MAX_VALUE;
        for (int k = 0; k < now.first.length; k++) {
            if (now.first[k] < 0) continue;
            int i = now.index(k, now.first[k]);
            BlockPos c = cell(g, i);
            half(p.set(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5), now);
            pose.transformPosition(p);
            lowest = Math.min(lowest, p.y);
            bottoms.merge(Furrow.key((int) Math.floor(p.x), (int) Math.floor(p.z)), p.y, Math::min);
        }
        budget = (int) (spoil.size() * 1.5);
        base = (int) Math.floor(lowest);
        for (Map.Entry<Long, Double> e : bottoms.entrySet()) {
            if (e.getValue() > lowest + 9) continue;
            int x = Furrow.x(e.getKey()), z = Furrow.z(e.getKey()), y = (int) Math.floor(e.getValue()), top = ground(level, x, z, y + 1, y - 8);
            if (top == Integer.MIN_VALUE) continue;
            double clear = e.getValue() - top;
            if (clear > 3.5) continue;
            contact.put(e.getKey(), Math.max(top, e.getValue()));
            // El barro rellena lo que queda hueco bajo la curva del casco.
            int under = (int) Math.floor(Math.min(3, clear) + 0.2);
            if (under > 0) heaps.add(new Heap(x, z, y + 1, under));
        }
        // Columnas de alrededor cuya altura hace falta conocer.
        Set<Long> seen = new HashSet<>(contact.keySet());
        List<Long> ring = new ArrayList<>(seen);
        for (int d = 0; d < 16; d++) {
            List<Long> next = new ArrayList<>();
            for (long k : ring) for (int s = 0; s < 4; s++) {
                long side = Furrow.key(Furrow.x(k) + (s == 0 ? 1 : s == 1 ? -1 : 0), Furrow.z(k) + (s == 2 ? 1 : s == 3 ? -1 : 0));
                if (seen.add(side)) next.add(side);
            }
            survey.addAll(next);
            ring = next;
        }
    }

    /** Con que se completa el monton cuando se acaba lo que ha sacado el casco: solo tierra, nunca restos del barco. */
    private @Nullable BlockState soil;

    private void pile(Heap h) {
        int top = ground(level, h.x, h.z, h.from, h.from - 40);
        if (top == Integer.MIN_VALUE) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < h.height; k++) {
            at.set(h.x, top + k, h.z);
            if (!level.getBlockState(at).canBeReplaced() && !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return;
            if (ship.overlaps(h.x + 0.5, top + k + 0.5, h.z + 0.5)) return;
            if (soil == null) soil = spoil.stream().filter(Toughness::isSoil).findFirst().orElse(Blocks.GRAVEL.defaultBlockState());
            level.setBlock(at, spoil.isEmpty() ? soil : spoil.poll(), SOFT);
        }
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
