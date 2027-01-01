package com.leorivdia.hundimiento.plate;

import com.leorivdia.hundimiento.core.Rise;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** La cubierta que se ve sube con el arrufo, y la que se pisa tiene que ser la misma: lo que choca contra un bloque de un barco choca con el donde esta dibujado. */
public final class Sheer {
    /** En el cliente, la curva es la misma con la que se dibuja, y no hay ninguna si se ha elegido ver los bloques. Ese ajuste es del cliente: un servidor no lo tiene, y preguntarlo lo tira. */
    public static @Nullable Function<BlockPos, Rise> client;

    private record Known(@Nullable Rise rise, int size) {
    }

    private static final Map<UUID, Known> KNOWN = new ConcurrentHashMap<>();
    /** La altura se cuenta en treintaidosavos: asi unas pocas formas valen para toda la cubierta. */
    private static final int PARTS = 32;

    private static final class Walk {
        @Nullable Level level;
        long patch = Long.MIN_VALUE;
        @Nullable Rise rise;
        final IdentityHashMap<VoxelShape, VoxelShape[]> moved = new IdentityHashMap<>();
    }

    private static final ThreadLocal<Walk> WALK = ThreadLocal.withInitial(Walk::new);

    private Sheer() {
    }

    /** Empieza a moverse algo en ese mundo. */
    public static void enter(Level level) {
        Walk w = WALK.get();
        w.level = level;
        w.patch = Long.MIN_VALUE;
    }

    public static void leave() {
        WALK.get().level = null;
    }

    /** La forma de un bloque de un barco, subida a donde se ve. */
    public static VoxelShape shift(VoxelShape shape, BlockPos pos) {
        Walk w = WALK.get();
        if (w.level == null || shape.isEmpty()) return shape;
        long patch = BlockPos.asLong(pos.getX() >> 4, 0, pos.getZ() >> 4);
        if (patch != w.patch) {
            w.patch = patch;
            w.rise = rise(w.level, pos);
        }
        if (w.rise == null) return shape;
        int up = (int) Math.round(PARTS * w.rise.lift(pos.getY() + 1, w.rise.alongX ? pos.getX() : pos.getZ(), 0.5));
        if (up == 0 || Math.abs(up) > PARTS) return shape;
        if (w.moved.size() > 2000) w.moved.clear();
        VoxelShape[] all = w.moved.computeIfAbsent(shape, k -> new VoxelShape[2 * PARTS + 1]);
        VoxelShape m = all[up + PARTS];
        return m != null ? m : (all[up + PARTS] = shape.move(0, up / (double) PARTS, 0));
    }

    private static @Nullable Rise rise(Level level, BlockPos pos) {
        if (level.isClientSide) return client == null ? null : client.apply(pos);
        SubLevel body = Sable.HELPER.getContaining(level, pos);
        if (body == null) return null;
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        if (box == null || box.equals(BoundingBox3i.EMPTY)) return null;
        int nx = box.maxX() - box.minX() + 1, nz = box.maxZ() - box.minZ() + 1, size = nx * 31 + nz * 1009 + box.maxY() - box.minY();
        Known known = KNOWN.get(body.getUniqueId());
        // La forma de un barco no cambia porque se vaya rompiendo: con una vez basta. Si aun no tenia filete, se vuelve a mirar cuando crece.
        if (known != null && (known.rise != null || known.size == size)) return known.rise;
        if (KNOWN.size() > 64) KNOWN.clear();
        boolean alongX = nx > nz;
        Rise rise = Rise.of(alongX, alongX ? box.minX() : box.minZ(), heights(level::getBlockState, box, alongX));
        KNOWN.put(body.getUniqueId(), new Known(rise, size));
        return rise;
    }

    /** Si la amurada que va encima de esa chapa es la ultima hilada negra del costado: lleva su negro, el filete y el blanco. */
    public static boolean banded(BlockState below) {
        return below.getBlock() instanceof HullBlock h && h.style.plated && h.dark();
    }

    /** Por cada rebanada, a que altura va el filete que recorre el casco por encima de todo: se busca desde los costados hacia dentro. */
    public static int[] heights(Function<BlockPos, BlockState> level, BoundingBox3ic box, boolean alongX) {
        int nx = box.maxX() - box.minX() + 1, nz = box.maxZ() - box.minZ() + 1, n = Math.max(nx, nz), across = Math.min(nx, nz);
        int first = alongX ? box.minX() : box.minZ(), side = alongX ? box.minZ() : box.minX();
        int[] high = new int[n];
        java.util.Arrays.fill(high, Integer.MIN_VALUE);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int k = 0; k < n; k++) for (int c = 0; c <= across / 2 && high[k] == Integer.MIN_VALUE; c++) for (int s = 0; s < 2 && high[k] == Integer.MIN_VALUE; s++) {
            int q = side + (s == 0 ? c : across - 1 - c);
            for (int y = box.maxY(); y >= box.minY(); y--) {
                BlockState b = level.apply(p.set(alongX ? first + k : q, y, alongX ? q : first + k));
                // En los pozos, el filete va pintado en la amurada.
                if (!(b.getBlock() instanceof HullBlock h && h.mark == HullBlock.Mark.STRIPE || b.getBlock() instanceof TrimBlock t && t.kind == TrimBlock.Kind.BULWARK && banded(level.apply(p.setY(y - 1))))) continue;
                high[k] = y;
                break;
            }
        }
        return high;
    }
}
