package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Corners;
import com.leorivdia.hundimiento.core.Plates;
import com.leorivdia.hundimiento.core.Rise;
import com.leorivdia.hundimiento.core.Skin;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
import com.leorivdia.hundimiento.plate.TrimBlock;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** La sala de galibos: el casco entero de cada barco, del que cada bloque saca el trozo que le toca dibujar. */
public final class Loft {
    /** Lo que se sabe de un barco: su arrufo y por donde va la crujia. */
    record Hull(@Nullable Rise rise, boolean alongX, double middle, int stripes) {
    }

    private static final Hull NONE = new Hull(null, false, Double.NaN, 0);
    private static final Map<UUID, Hull> HULLS = new ConcurrentHashMap<>();
    private static final AtomicInteger CHANGES = new AtomicInteger(), STRIPES = new AtomicInteger();

    /** Lo ya mirado por cada hilo. En cuanto cambia un bloque de casco se olvida. */
    private static final class Memo {
        int changes = -1;
        long born;
        Hull hull;
        Plates plates;
        final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockAndTintGetter near;

        int cell(int x, int y, int z) {
            long key = BlockPos.asLong(x, y, z);
            int c = cells.get(key);
            if (c == -1) cells.put(key, c = SkinLook.code(SkinLook.at(near, at.set(x, y, z))));
            return c;
        }
    }

    private static final ThreadLocal<Memo> MEMO = ThreadLocal.withInitial(() -> {
        Memo m = new Memo();
        m.cells.defaultReturnValue(-1);
        return m;
    });

    private Loft() {
    }

    public static boolean concerns(BlockState s) {
        return s.getBlock() instanceof HullBlock || s.getBlock() instanceof TrimBlock;
    }

    /** Un bloque de casco ha cambiado. */
    public static void changed(BlockState before, BlockState after) {
        CHANGES.incrementAndGet();
        if (stripe(before) || stripe(after)) STRIPES.incrementAndGet();
    }

    private static boolean stripe(BlockState s) {
        return s.getBlock() instanceof HullBlock h && h.mark == HullBlock.Mark.STRIPE;
    }

    static int version() {
        return CHANGES.get();
    }

    static Hull hull(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return NONE;
        SubLevel body;
        try {
            body = Sable.HELPER.getContaining(level, pos);
        } catch (RuntimeException e) {
            return NONE;
        }
        if (body == null) return NONE;
        Hull known = HULLS.get(body.getUniqueId());
        int now = STRIPES.get();
        if (known != null && known.stripes == now) return known;
        if (HULLS.size() > 64) HULLS.clear();
        Hull made = survey(level, body, now);
        // El filete se va rompiendo mientras se hunde; la forma del barco, no cambia por eso.
        if (known != null && known.rise != null && (made.rise == null || made.alongX == known.alongX)) made = new Hull(known.rise, known.alongX, known.middle, now);
        HULLS.put(body.getUniqueId(), made);
        return made;
    }

    private static Hull survey(ClientLevel level, SubLevel body, int now) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        if (box == null || box.equals(BoundingBox3i.EMPTY)) return NONE;
        int nx = box.maxX() - box.minX() + 1, nz = box.maxZ() - box.minZ() + 1;
        boolean alongX = nx > nz;
        int first = alongX ? box.minX() : box.minZ(), n = Math.max(nx, nz);
        double middle = alongX ? (box.minZ() + box.maxZ() + 1) / 2.0 : (box.minX() + box.maxX() + 1) / 2.0;
        int[] high = new int[n];
        java.util.Arrays.fill(high, Integer.MIN_VALUE);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int across = Math.min(nx, nz), side = alongX ? box.minZ() : box.minX();
        // Por cada rebanada, el filete por encima de todo: se busca desde los costados hacia dentro.
        for (int k = 0; k < n; k++) for (int c = 0; c <= across / 2 && high[k] == Integer.MIN_VALUE; c++) for (int s = 0; s < 2 && high[k] == Integer.MIN_VALUE; s++) {
            int q = side + (s == 0 ? c : across - 1 - c);
            for (int y = box.maxY(); y >= box.minY(); y--)
                if (stripe(SkinLook.at(level, p.set(alongX ? first + k : q, y, alongX ? q : first + k)))) {
                    high[k] = y;
                    break;
                }
        }
        return new Hull(com.leorivdia.hundimiento.Config.CASCO_CURVO.get() ? Rise.of(alongX, first, high) : null, alongX, middle, now);
    }

    private static Memo memo(BlockAndTintGetter near, BlockPos pos) {
        Memo m = MEMO.get();
        int now = CHANGES.get();
        long clock = System.nanoTime();
        Hull hull = hull(pos);
        if (m.changes != now || clock - m.born > 500_000_000L || m.hull != hull || m.cells.size() > 400_000) {
            m.changes = now;
            m.born = clock;
            m.hull = hull;
            m.cells.clear();
            m.plates = new Plates(m::cell, hull.rise, com.leorivdia.hundimiento.Config.CASCO_CURVO.get());
        }
        m.near = near;
        return m;
    }

    static Plates plates(BlockAndTintGetter near, BlockPos pos) {
        return memo(near, pos).plates;
    }

    static int plane(Hull h, BlockPos pos) {
        return h.alongX ? pos.getX() : pos.getZ();
    }

    /** Lo que sube por el arrufo un punto de ese bloque; x, y, z contados desde su esquina. */
    static float lift(Hull h, BlockPos pos, double x, double y, double z) {
        return h.rise == null ? 0 : (float) h.rise.lift(pos.getY() + y, plane(h, pos), h.alongX ? x : z);
    }

    /** Si esa cara del bloque mira hacia la crujia: es la de dentro del casco. */
    static boolean inward(Hull h, BlockPos pos, int face) {
        int axis = h.alongX ? 2 : 0;
        if (Double.isNaN(h.middle) || Corners.AXIS[face] != axis) return false;
        double off = (h.alongX ? pos.getZ() : pos.getX()) + 0.5 - h.middle;
        return off * Corners.SIGN[face] < 0;
    }

    /** Las caras abiertas de ese bloque de casco que dan al interior, en un bit cada una; c, las que dan a la calle (ver Plates.face). */
    static int inner(Hull hull, Plates plates, BlockPos pos, BlockState state, float[][] c) {
        float x = 0, y = 0, z = 0;
        for (int f = 0; f < 6; f++) if (c[f] != null && f != 1) for (int k = 0; k < 4; k++) {
            x += c[f][6 * k + 3];
            y += c[f][6 * k + 4];
            z += c[f][6 * k + 5];
        }
        // Hacia donde cae el mar.
        Direction out = state.getBlock() instanceof ShapedPlate ? state.getValue(ShapedPlate.FACING) : x * x + y * y + z * z > 1 ? Direction.getNearest(x, y, z) : null;
        int inner = 0;
        for (int f = 0; f < 6; f++) {
            if (c[f] == null) continue;
            Direction d = Direction.from3DDataValue(f);
            // Una cara es de dentro si mira al reves, o si por ese lado el casco sigue mas afuera y la deja encerrada.
            if (out == null ? inward(hull, pos, f) : d == out.getOpposite() || d != out && plates.hull(pos.getX() + d.getStepX() + out.getStepX(), pos.getY() + d.getStepY() + out.getStepY(), pos.getZ() + d.getStepZ() + out.getStepZ())) inner |= 1 << f;
        }
        return inner;
    }

    private static final class Raised {
        long pos = Long.MIN_VALUE, born;
        float[] l;
    }

    private static final ThreadLocal<Raised> RAISED = ThreadLocal.withInitial(Raised::new);

    /** Si esa pieza ya sale de su modelo puesta en la curva. */
    private static boolean placed(BlockState s) {
        return s.getBlock() instanceof HullBlock h && h.style.plated && !(h instanceof com.leorivdia.hundimiento.plate.FunnelBlock) || s.getBlock() instanceof TrimBlock t && t.curved();
    }

    /** Todo lo que va a bordo, sea de quien sea el bloque, sube con el arrufo lo mismo que la cubierta en la que esta: si no, las puertas y los muebles de las puntas quedarian a medio suelo. */
    public static BakedQuad raise(BlockState s, BlockPos pos, BakedQuad q) {
        Raised r = RAISED.get();
        long key = pos.asLong(), now = System.nanoTime();
        if (r.pos != key || now - r.born > 200_000_000L) {
            r.pos = key;
            r.born = now;
            r.l = placed(s) ? null : HullModel.lift(pos);
        }
        return r.l == null ? q : HullModel.lifted(java.util.List.of(q), r.l).getFirst();
    }
}
