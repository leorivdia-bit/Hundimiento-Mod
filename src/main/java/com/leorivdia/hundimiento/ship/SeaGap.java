package com.leorivdia.hundimiento.ship;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * El hueco que deja un barco en el mar. Sable saca los bloques del mundo sin avisar al agua de al lado, que se queda quieta: debajo del
 * barco recien montado quedaria para siempre un agujero con su forma, y el casco se meteria en el y se tumbaria. Aqui el mar lo vuelve a
 * ocupar. Y al reves: al desmontarlo a flote, sus bodegas secas siguen secas en lugar de aparecer llenas del mar que tenian detras.
 */
public final class SeaGap {
    private static final int FIRST = 40_000, PASS = 12_000, MOST = 2_000_000;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final List<SeaGap> OPEN = new ArrayList<>();

    private final ServerLevel level;
    private final LongArrayFIFOQueue next = new LongArrayFIFOQueue();
    private int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, top, filled;

    private SeaGap(ServerLevel level) {
        this.level = level;
    }

    /** Rodea a la mudanza de bloques de Sable: del mundo a un barco, de un barco al mundo o de un barco a otro. */
    public static void around(ServerLevel level, AssemblyTransform transform, Iterable<BlockPos> blocks, Runnable move) {
        Iterator<BlockPos> it = blocks.iterator();
        if (!it.hasNext()) {
            move.run();
            return;
        }
        BlockPos first = it.next().immutable();
        boolean from = Sable.HELPER.getContaining(level, first) != null, to = Sable.HELPER.getContaining(transform.getLevel(), transform.apply(first)) != null;
        LongArrayList cells = from ? to ? null : dry(level, first, transform) : to ? new LongArrayList() : null;
        if (!from && to) for (BlockPos p : blocks) cells.add(p.asLong());
        move.run();
        if (cells == null || cells.isEmpty()) return;
        if (from) drain(transform.getLevel(), cells);
        else close(level, cells);
    }

    private static void close(ServerLevel level, LongArrayList cells) {
        SeaGap gap = new SeaGap(level);
        for (long key : cells) {
            int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
            gap.x0 = Math.min(gap.x0, x);
            gap.y0 = Math.min(gap.y0, y);
            gap.z0 = Math.min(gap.z0, z);
            gap.x1 = Math.max(gap.x1, x);
            gap.y1 = Math.max(gap.y1, y);
            gap.z1 = Math.max(gap.z1, z);
        }
        gap.top = gap.shore();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), side = new BlockPos.MutableBlockPos();
        if (gap.top >= gap.y0) {
            for (long key : cells) if (BlockPos.getY(key) <= gap.top && gap.fed(at.set(key), side)) gap.next.enqueue(key);
            if (!gap.fill(FIRST)) OPEN.add(gap);
        }
        // Lo que no era mar, como el agua de un deposito, que corra por donde pueda.
        for (long key : cells) {
            if (!level.getBlockState(at.set(key)).isAir()) continue;
            for (Direction d : Direction.values()) {
                FluidState fluid = level.getFluidState(side.setWithOffset(at, d));
                if (!fluid.isEmpty()) level.scheduleTick(side.immutable(), fluid.getType(), fluid.getType().getTickDelay(level));
            }
        }
    }

    /** Ultimo bloque de agua del mar que rodeaba al barco, mirando justo por fuera de el. */
    private int shore() {
        int best = Integer.MIN_VALUE, sx = Math.max(1, (x1 - x0) / 24), sz = Math.max(1, (z1 - z0) / 24);
        for (int x = x0 - 1; x <= x1 + 1; x += sx) best = Math.max(best, Math.max(surface(x, z0 - 1), surface(x, z1 + 1)));
        for (int z = z0 - 1; z <= z1 + 1; z += sz) best = Math.max(best, Math.max(surface(x0 - 1, z), surface(x1 + 1, z)));
        return best;
    }

    private int surface(int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = y1; y >= y0; y--) if (source(at.set(x, y, z))) return y;
        return Integer.MIN_VALUE;
    }

    private boolean source(BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.isSource() && fluid.is(FluidTags.WATER);
    }

    private boolean fed(BlockPos pos, BlockPos.MutableBlockPos side) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (source(side.setWithOffset(pos, d))) return true;
        return false;
    }

    /** Llena hasta un numero de bloques; devuelve true cuando ya no queda hueco. */
    private boolean fill(int most) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int n = 0; n < most && !next.isEmpty() && filled < MOST; ) {
            long key = next.dequeueLong();
            if (!level.getBlockState(at.set(key)).isAir()) continue;
            level.setBlock(at, Blocks.WATER.defaultBlockState(), QUIET);
            n++;
            filled++;
            int x = at.getX(), y = at.getY(), z = at.getZ();
            if (x > x0) next.enqueue(BlockPos.asLong(x - 1, y, z));
            if (x < x1) next.enqueue(BlockPos.asLong(x + 1, y, z));
            if (z > z0) next.enqueue(BlockPos.asLong(x, y, z - 1));
            if (z < z1) next.enqueue(BlockPos.asLong(x, y, z + 1));
        }
        return next.isEmpty() || filled >= MOST;
    }

    static void tick(ServerLevel level) {
        if (!OPEN.isEmpty()) OPEN.removeIf(gap -> gap.level == level && gap.fill(PASS));
    }

    static void clear() {
        OPEN.clear();
    }

    /** Celdas de las salas del barco a las que no llega el agua, ya en su sitio del mundo. */
    private static @Nullable LongArrayList dry(ServerLevel level, BlockPos first, AssemblyTransform transform) {
        Ship ship = ShipManager.at(level, first);
        if (ship == null || ship.sim() == null || ship.sim().layout.roomCount == 0) return null;
        LongArrayList cells = new LongArrayList();
        BoundingBox3ic box = ship.body.getPlot().getBoundingBox();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Vector3d p = new Vector3d();
        for (int y = box.minY(); y <= box.maxY(); y++) for (int z = box.minZ(); z <= box.maxZ(); z++) for (int x = box.minX(); x <= box.maxX(); x++) {
            int room = ship.roomAt(at.set(x, y, z));
            if (room == 0) continue;
            ship.body.logicalPose().transformPosition(p.set(x + 0.5, y + 0.5, z + 0.5));
            if (ship.sim().water[room] > 0.05 && ship.sim().level[room] > p.y) continue;
            cells.add(transform.apply(at).asLong());
        }
        return cells;
    }

    private static void drain(ServerLevel level, LongArrayList cells) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long key : cells) {
            BlockState state = level.getBlockState(at.set(key));
            Block block = state.getBlock();
            boolean sea = block instanceof LiquidBlock || block == Blocks.BUBBLE_COLUMN || block == Blocks.KELP || block == Blocks.KELP_PLANT || block == Blocks.SEAGRASS || block == Blocks.TALL_SEAGRASS;
            if (sea && state.getFluidState().is(FluidTags.WATER)) level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
        }
    }
}
