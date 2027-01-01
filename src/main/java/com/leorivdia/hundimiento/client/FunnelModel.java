package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.FunnelBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * La chimenea entera como un solo tubo de chapa. De los bloques de cada capa se saca el ovalo del que salieron, y de unas cuantas capas por encima y por debajo, la inclinacion: el tubo pasa
 * por ahi, liso y sin escalones, y cada bloque dibuja el trozo de pared que tiene mas cerca.
 */
final class FunnelModel extends BakedModelWrapper<BakedModel> {
    private static final int ARCS = 48, WINDOW = 6, MOST = 900;
    private static final float WALL = 0.14f;
    private static final long FRESH = 1_500_000_000L;

    /** El ovalo de una capa: centro y radios. */
    private static final class Layer {
        final List<BlockPos> cells = new ArrayList<>();
        double cx, cz, rx, rz;
        final long made = System.nanoTime();
        /** De que bloque es cada trozo de pared. */
        int[] owner;
    }

    private record Piece(boolean[] arcs, double[] low, double[] high, double y, boolean open, boolean foot, double[] at) {
    }

    private static final ModelProperty<Piece> PIECE = new ModelProperty<>();
    private static final Map<BlockPos, Layer> LAYERS = new ConcurrentHashMap<>();

    private final TextureAtlasSprite blank;
    private final int paint, tint;
    private final TextureAtlasSprite plate;

    FunnelModel(BakedModel plain, FunnelBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        blank = sprites.apply(ShapedModel.BLANK);
        paint = block.paint;
        tint = block.tint();
        plate = sprites.apply(new Material(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco_c", 1, 1, 4)));
    }

    private static boolean is(BlockAndTintGetter level, BlockPos p) {
        return SkinLook.at(level, p).getBlock() instanceof FunnelBlock;
    }

    private static @Nullable Layer layer(BlockAndTintGetter level, BlockPos from) {
        Layer known = LAYERS.get(from);
        if (known != null && System.nanoTime() - known.made < FRESH) return known;
        if (!is(level, from)) return null;
        Layer l = new Layer();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, Boolean> seen = new HashMap<>();
        queue.add(from);
        seen.put(from, true);
        while (!queue.isEmpty() && l.cells.size() < MOST) {
            BlockPos p = queue.poll();
            l.cells.add(p);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos q = p.offset(dx, 0, dz);
                if (seen.putIfAbsent(q, true) == null && is(level, q)) queue.add(q);
            }
        }
        // Siempre en el mismo orden, para que todos los bloques se repartan la pared igual.
        l.cells.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        // Se cuenta como si estuviera lleno: por filas, de un borde al otro.
        Map<Integer, int[]> rows = new HashMap<>();
        for (BlockPos p : l.cells) {
            int[] r = rows.computeIfAbsent(p.getZ(), k -> new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE});
            r[0] = Math.min(r[0], p.getX());
            r[1] = Math.max(r[1], p.getX());
        }
        double n = 0, sx = 0, sz = 0, xx = 0, zz = 0;
        for (var e : rows.entrySet()) for (int x = e.getValue()[0]; x <= e.getValue()[1]; x++) {
            double px = x + 0.5 - from.getX(), pz = e.getKey() + 0.5 - from.getZ();
            n++;
            sx += px;
            sz += pz;
            xx += px * px;
            zz += pz * pz;
        }
        l.cx = from.getX() + sx / n;
        l.cz = from.getZ() + sz / n;
        // El radio de un ovalo lleno es el doble de su dispersion.
        l.rx = 2 * Math.sqrt(Math.max(0, xx / n - sx * sx / n / n) + 1 / 12.0);
        l.rz = 2 * Math.sqrt(Math.max(0, zz / n - sz * sz / n / n) + 1 / 12.0);
        l.owner = new int[ARCS];
        for (int a = 0; a < ARCS; a++) {
            double t = 2 * Math.PI * (a + 0.5) / ARCS, x = l.cx + l.rx * Math.cos(t), z = l.cz + l.rz * Math.sin(t), best = 1e9;
            for (int i = 0; i < l.cells.size(); i++) {
                BlockPos p = l.cells.get(i);
                double dx = p.getX() + 0.5 - x, dz = p.getZ() + 0.5 - z, d = dx * dx + dz * dz;
                if (d < best - 1e-6) {
                    best = d;
                    l.owner[a] = i;
                }
            }
        }
        if (LAYERS.size() > 4000) LAYERS.clear();
        for (BlockPos p : l.cells) LAYERS.put(p, l);
        return l;
    }

    /** La capa que va encima o debajo. */
    private static @Nullable Layer next(BlockAndTintGetter level, Layer l, int up) {
        for (BlockPos p : l.cells) if (is(level, p.above(up))) return layer(level, p.above(up));
        for (BlockPos p : l.cells) for (Direction d : Direction.Plane.HORIZONTAL) if (is(level, p.above(up).relative(d))) return layer(level, p.above(up).relative(d));
        return null;
    }

    /** El ovalo en la junta entre dos capas: el centro por una recta y los radios de media, con las capas que hay a los dos lados. all va de abajo arriba y here es el sitio de la junta. */
    private static double[] joint(List<Layer> all, int here) {
        double n = 0, t = 0, tt = 0, x = 0, z = 0, tx = 0, tz = 0, rx = 0, rz = 0;
        for (int k = Math.max(0, here - WINDOW); k < Math.min(all.size(), here + WINDOW); k++) {
            Layer l = all.get(k);
            double d = k + 0.5 - here;
            n++;
            t += d;
            tt += d * d;
            x += l.cx;
            z += l.cz;
            tx += d * l.cx;
            tz += d * l.cz;
            rx += l.rx;
            rz += l.rz;
        }
        double det = n * tt - t * t;
        if (det < 1e-6) return new double[]{x / n, z / n, rx / n, rz / n};
        return new double[]{(x * tt - t * tx) / det, (z * tt - t * tz) / det, rx / n, rz / n};
    }

    private static final ModelProperty<Integer> BARE = new ModelProperty<>();

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (!com.leorivdia.hundimiento.Config.CASCO_CURVO.get()) {
            int bare = 0;
            for (Direction d : Direction.values()) if (!is(level, pos.relative(d))) bare |= 1 << d.get3DDataValue();
            return data.derive().with(BARE, bare).build();
        }
        Layer mine = layer(level, pos);
        if (mine == null) return data;
        boolean[] arcs = new boolean[ARCS];
        boolean any = false;
        for (int a = 0; a < ARCS; a++) any |= arcs[a] = mine.cells.get(mine.owner[a]).equals(pos);
        if (!any) return data.derive().with(PIECE, new Piece(arcs, null, null, 0, false, false, null)).build();
        List<Layer> all = new ArrayList<>();
        all.add(mine);
        for (Layer l = mine; all.size() <= WINDOW && (l = next(level, l, -1)) != null; ) all.addFirst(l);
        int here = all.size() - 1;
        Layer above = next(level, mine, 1);
        boolean open = above == null, foot = here == 0;
        for (Layer l = above; l != null && all.size() < here + 2 + WINDOW; l = next(level, l, 1)) all.add(l);
        return data.derive().with(PIECE, new Piece(arcs, joint(all, here), joint(all, here + 1), pos.getY(), open, foot, new double[]{pos.getX(), pos.getZ()})).build();
    }

    @Override
    public List<BakedModel> getRenderPasses(net.minecraft.world.item.ItemStack stack, boolean fabulous) {
        return List.of(this);
    }

    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose, boolean left) {
        super.applyTransform(context, pose, left);
        return this;
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side != null) return List.of();
        Integer bare = data.get(BARE);
        if (bare != null || state == null) {
            // Con los bloques a la vista: chapa con sus remaches, y nada mas.
            List<BakedQuad> out = new ArrayList<>();
            for (Direction d : Direction.values()) {
                if (bare != null && (bare >> d.get3DDataValue() & 1) == 0) continue;
                Vector3f[] q = {ShapedModel.at(d, 0, 0, 1), ShapedModel.at(d, 1, 0, 1), ShapedModel.at(d, 1, 1, 1), ShapedModel.at(d, 0, 1, 1)};
                Vector3f n = new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ());
                out.add(ShapedModel.quad(q, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, d, plate, 0, tint, -1, n, ShapedModel.light(n, d)));
            }
            return out;
        }
        Piece p = data.get(PIECE);
        Shape3 s = new Shape3(blank, Direction.NORTH);
        if (p == null) {
            // En la mano: un trozo de tubo.
            s.tube(new Vector3f[]{Shape3.at(0.5, 0, 0.5), Shape3.at(0.5, 1, 0.5)}, new float[]{0.5f, 0.5f}, 20, paint, false);
            s.tube(new Vector3f[]{Shape3.at(0.5, 0, 0.5), Shape3.at(0.5, 1, 0.5)}, new float[]{0.42f, 0.42f}, 20, 0x3A3632, true);
            s.tube(new Vector3f[]{Shape3.at(0.5, 0.96, 0.5), Shape3.at(0.5, 1, 0.5), Shape3.at(0.5, 1.001, 0.5)}, new float[]{0.5f, 0.5f, 0.42f}, 20, paint, false);
            return s.out;
        }
        if (p.low == null) return List.of();
        int row = Math.floorMod((int) p.y, 2), dark = shade(paint, 0.90), seam = shade(paint, 0.94);
        for (int a = 0; a < ARCS; a++) {
            if (!p.arcs[a]) continue;
            double t0 = 2 * Math.PI * a / ARCS, t1 = 2 * Math.PI * (a + 1) / ARCS, tm = (t0 + t1) / 2, rx = p.low[2], rz = p.low[3];
            Vector3f n = Shape3.at(Math.cos(tm) * rz, 0, Math.sin(tm) * rx).normalize(), in = new Vector3f(n).negate();
            Vector3f a0 = on(p, p.low, t0, 0, 0), b0 = on(p, p.low, t1, 0, 0), a1 = on(p, p.high, t0, 1, 0), b1 = on(p, p.high, t1, 1, 0);
            s.face(a0, b0, b1, a1, n, paint);
            s.face(on(p, p.low, t0, 0, -WALL), on(p, p.low, t1, 0, -WALL), on(p, p.high, t1, 1, -WALL), on(p, p.high, t0, 1, -WALL), in, 0x35312E);
            // El solape de cada hilada de chapa, cada dos metros, y un tope de vez en cuando: apenas una sombra.
            if (row == 0) s.face(out(a0, n), out(b0, n), out(lerp(b0, b1, 0.05f), n), out(lerp(a0, a1, 0.05f), n), n, dark);
            if (Math.floorMod(a + (Math.floorMod((int) p.y, 4) < 2 ? 0 : 6), 12) == 0) s.face(out(a0, n), out(lerp(a0, b0, 0.06f), n), out(lerp(a1, b1, 0.06f), n), out(a1, n), n, seam);
            if (p.open) {
                s.face(on(p, p.high, t0, 1, 0), on(p, p.high, t1, 1, 0), on(p, p.high, t1, 1, -WALL), on(p, p.high, t0, 1, -WALL), Shape3.at(0, 1, 0), paint);
                // El refuerzo de la boca: un cordon por fuera.
                s.face(on(p, p.high, t0, 0.86, 0.05), on(p, p.high, t1, 0.86, 0.05), on(p, p.high, t1, 1, 0.05), on(p, p.high, t0, 1, 0.05), n, paint);
                s.face(on(p, p.high, t0, 1, 0), on(p, p.high, t1, 1, 0), on(p, p.high, t1, 1, 0.05), on(p, p.high, t0, 1, 0.05), Shape3.at(0, 1, 0), paint);
                s.face(on(p, p.high, t0, 0.86, 0), on(p, p.high, t1, 0.86, 0), on(p, p.high, t1, 0.86, 0.05), on(p, p.high, t0, 0.86, 0.05), Shape3.at(0, -1, 0), dark);
            }
            if (p.foot) s.face(on(p, p.low, t0, 0, 0.10), on(p, p.low, t1, 0, 0.10), on(p, p.low, t1, 0.14, 0.03), on(p, p.low, t0, 0.14, 0.03), new Vector3f(n).add(0, 0.5f, 0), dark);
        }
        return s.out;
    }

    /** Un punto de la pared: el ovalo, el angulo, la altura en el bloque y lo que se sale. */
    private static Vector3f on(Piece p, double[] o, double t, double y, double out) {
        return Shape3.at(o[0] - p.at[0] + (o[2] + out) * Math.cos(t), y, o[1] - p.at[1] + (o[3] + out) * Math.sin(t));
    }

    private static Vector3f out(Vector3f p, Vector3f n) {
        return new Vector3f(p).add(n.x * 0.006f, 0, n.z * 0.006f);
    }

    private static Vector3f lerp(Vector3f a, Vector3f b, float t) {
        return new Vector3f(a).lerp(b, t);
    }

    private static int shade(int c, double k) {
        return (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
