package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Abolla el casco, le arranca trozos y suelta lo que se queda sin sujecion. Los bloques se mueven: nunca se borran. */
final class Breaker {
    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** Cuantos bloques seguidos puede empujar una chapa antes de romperse. */
    private static final int MAX_STACK = 3;

    private Breaker() {
    }

    /**
     * Mete un bloque hacia dentro, empujando a los que tenga detras, como una chapa que se abolla. Devuelve false si detras
     * no hay hueco o hay maquinas que no se pueden mover.
     */
    static boolean dent(Ship ship, BlockPos cell, Direction inward) {
        ServerLevel level = ship.level();
        BlockPos.MutableBlockPos at = cell.mutable();
        int run = 0;
        while (true) {
            BlockState state = level.getBlockState(at);
            if (state.canBeReplaced()) break;
            if (++run > MAX_STACK || state.hasBlockEntity() || Toughness.energy(state) >= Toughness.UNBREAKABLE) return false;
            at.move(inward);
        }
        if (run == 0 || !ship.covers(at)) return false;
        for (int k = run; k >= 1; k--) {
            BlockPos to = cell.relative(inward, k), from = cell.relative(inward, k - 1);
            float wound = ship.woundAt(from);
            int mark = ship.traceAt(from);
            level.setBlock(to, level.getBlockState(from), QUIET);
            ship.trace(to, inward.get3DDataValue(), Traces.axis(mark), Traces.scrape(mark), Traces.soot(mark));
            ship.setWound(to, Math.min(0.9f, Math.max(0.35f, wound * 0.6f)));
            ship.plating().shoved(to, inward);
        }
        level.setBlock(cell, Blocks.AIR.defaultBlockState(), QUIET);
        return true;
    }

    /** Arranca un trozo de hasta size bloques alrededor de una celda y lo lanza. Devuelve las celdas vaciadas. */
    static List<BlockPos> tear(Ship ship, BlockPos cell, int size, Vector3d velocity, RandomSource random) {
        ServerLevel level = ship.level();
        List<BlockPos> cells = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        List<BlockPos> frontier = new ArrayList<>();
        frontier.add(cell);
        seen.add(cell.asLong());
        while (!frontier.isEmpty() && cells.size() < size) {
            // Al azar, para que el trozo salga irregular.
            BlockPos at = frontier.remove(random.nextInt(frontier.size()));
            BlockState state = level.getBlockState(at);
            if (state.isAir() || Toughness.energy(state) >= Toughness.UNBREAKABLE) continue;
            cells.add(at);
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                if (seen.add(next.asLong()) && random.nextFloat() < 0.75f) frontier.add(next);
            }
        }
        launch(ship, cells, velocity, random);
        return cells;
    }

    /** Convierte unas celdas del barco en un escombro suelto, conservando el contenido de cofres y maquinas. */
    static void launch(Ship ship, List<BlockPos> cells, Vector3d velocity, RandomSource random) {
        launch(ship.level(), ship.body, cells, velocity, random);
    }

    private static void launch(ServerLevel level, ServerSubLevel body, List<BlockPos> cells, Vector3d velocity, RandomSource random) {
        if (cells.isEmpty()) return;
        double mx = 0, my = 0, mz = 0;
        for (BlockPos p : cells) {
            mx += p.getX();
            my += p.getY();
            mz += p.getZ();
        }
        int n = cells.size();
        BlockPos middle = BlockPos.containing(Math.round(mx / n) + 0.5, Math.round(my / n) + 0.5, Math.round(mz / n) + 0.5);
        List<Debris.Piece> pieces = new ArrayList<>(n);
        for (BlockPos p : cells) {
            BlockState state = level.getBlockState(p);
            if (state.isAir()) continue;
            pieces.add(new Debris.Piece(p.subtract(middle), state, lift(level, p)));
        }
        Pose3dc pose = body.logicalPose();
        Vector3d center = pose.transformPosition(new Vector3d(mx / n + 0.5, my / n + 0.5, mz / n + 0.5));
        Debris.spawn(level, pieces, center, new Quaternionf(pose.orientation()), velocity, random);
    }

    /**
     * Un trocito que Sable ha separado del casco: en lugar de un cuerpo solido mas, pasa a ser un escombro. Tan pequeno y aplastado
     * entre dos mitades de barco, como cuerpo solido saldria disparado sin control.
     */
    static void crumble(ServerLevel level, ServerSubLevel body, RandomSource random, boolean sunk) {
        if (sunk) {
            Rubble.bake(level, body);
            return;
        }
        List<BlockPos> cells = new ArrayList<>();
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!level.getBlockState(p).isAir()) cells.add(p.immutable());
        }
        Vector3d velocity = SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).getLinearVelocity(new Vector3d());
        if (!velocity.isFinite() || velocity.length() > 12) velocity.zero();
        launch(level, body, cells, velocity, random);
        if (!body.isRemoved()) body.markRemoved();
    }

    /** Quita un bloque sin que suelte nada y devuelve los datos que guardaba. */
    static CompoundTag lift(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        CompoundTag data = null;
        if (entity != null) {
            data = entity.saveWithoutMetadata(level.registryAccess());
            level.removeBlockEntity(pos);
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
        return data;
    }

    /** Devuelve a un bloque recolocado lo que guardaba. */
    static void restore(ServerLevel level, BlockPos to, CompoundTag data) {
        BlockEntity entity = level.getBlockEntity(to);
        if (entity == null) return;
        data.putInt("x", to.getX());
        data.putInt("y", to.getY());
        data.putInt("z", to.getZ());
        entity.loadWithComponents(data, level.registryAccess());
        entity.setChanged();
    }

    /** Lo que ha quedado en el aire tras un golpe se desprende. Sable tambien separaria los trozos grandes, pero mas tarde. */
    static void dropLoose(Ship ship, Collection<BlockPos> emptied, Vector3d velocity, RandomSource random) {
        ServerLevel level = ship.level();
        LongOpenHashSet safe = new LongOpenHashSet();
        int budget = 400;
        for (BlockPos hole : emptied) {
            for (Direction d : Direction.values()) {
                if (budget-- <= 0) return;
                BlockPos start = hole.relative(d);
                if (safe.contains(start.asLong()) || level.getBlockState(start).isAir()) continue;
                LongOpenHashSet seen = new LongOpenHashSet();
                LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
                List<BlockPos> island = new ArrayList<>();
                seen.add(start.asLong());
                queue.enqueue(start.asLong());
                boolean held = false;
                while (!queue.isEmpty() && !held) {
                    BlockPos at = BlockPos.of(queue.dequeueLong());
                    island.add(at);
                    if (island.size() > Debris.MAX_PIECES * 2) held = true;
                    // Sable une los bloques por caras y por aristas.
                    for (int dx = -1; dx <= 1 && !held; dx++) for (int dy = -1; dy <= 1 && !held; dy++) for (int dz = -1; dz <= 1; dz++) {
                        int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                        if (steps == 0 || steps == 3) continue;
                        BlockPos next = at.offset(dx, dy, dz);
                        if (safe.contains(next.asLong())) {
                            held = true;
                            break;
                        }
                        if (!level.getBlockState(next).isAir() && seen.add(next.asLong())) queue.enqueue(next.asLong());
                    }
                }
                if (held) {
                    safe.addAll(seen);
                    continue;
                }
                for (int from = 0; from < island.size(); from += Debris.MAX_PIECES) {
                    launch(ship, island.subList(from, Math.min(island.size(), from + Debris.MAX_PIECES)), velocity, random);
                }
            }
        }
    }
}
