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
 * La chimenea entera: un tubo ovalado hecho de planchas remachadas. De los bloques de cada capa se saca el ovalo del que salieron, y de unas cuantas capas por encima y por debajo, la inclinacion.
 * Las planchas van en hiladas remachadas, una por fuera y otra por dentro, con sus aros, el tubo de vapor por delante y por detras y la escala de mano, como las del Olympic.
 */
final class FunnelModel extends BakedModelWrapper<BakedModel> {
    private static final int ARCS = 54, /* Tramos por cada bloque de plancha. */ EACH = 3, WINDOW = 6, MOST = 900;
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

    private record Piece(boolean[] arcs, double[] low, double[] high, double y, boolean open, boolean foot, double[] at, int soot) {
    }

    private static final ModelProperty<Piece> PIECE = new ModelProperty<>();
    private static final Map<BlockPos, Layer> LAYERS = new ConcurrentHashMap<>();

    private final TextureAtlasSprite blank;
    private final int paint, tint;
    private final TextureAtlasSprite plate;
    private final TextureAtlasSprite[] plates = new TextureAtlasSprite[8 * HullModel.PIECES];

    FunnelModel(BakedModel plain, FunnelBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        blank = sprites.apply(ShapedModel.BLANK);
        paint = block.paint;
        tint = block.tint();
        for (int k = 0; k < plates.length; k++) plates[k] = sprites.apply(new Material(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, HullModel.sprite(block.dark() ? "casco_o" : "casco_c", k / HullModel.PIECES, k % HullModel.PIECES / HullModel.LONG, k % HullModel.LONG)));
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

    /** Lo cerca que le queda por arriba la parte negra: de 3, pegada, a 0. El humo la ensucia. */
    private static int soot(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        for (int k = 1; k <= 3; k++) {
            // La chimenea va inclinada: encima justo puede no haber nada.
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                BlockState s = SkinLook.at(level, pos.offset(dx, k, dz));
                if (s.getBlock() instanceof FunnelBlock && s.getBlock() != state.getBlock()) return 4 - k;
            }
        }
        return 0;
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
        if (!any) return data.derive().with(PIECE, new Piece(arcs, null, null, 0, false, false, null, 0)).build();
        List<Layer> all = new ArrayList<>();
        all.add(mine);
        for (Layer l = mine; all.size() <= WINDOW && (l = next(level, l, -1)) != null; ) all.addFirst(l);
        int here = all.size() - 1;
        Layer above = next(level, mine, 1);
        boolean open = above == null, foot = here == 0;
        for (Layer l = above; l != null && all.size() < here + 2 + WINDOW; l = next(level, l, 1)) all.add(l);
        return data.derive().with(PIECE, new Piece(arcs, joint(all, here), joint(all, here + 1), pos.getY(), open, foot, new double[]{pos.getX(), pos.getZ()}, soot(level, pos, state))).build();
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
        int y = (int) p.y, strake = Math.floorDiv(y, 2), row = 1 - Math.floorMod(y, 2);
        boolean outer = (strake & 1) == 0, band = Math.floorMod(y, 6) == 0;
        double lap = outer ? 0.06 : 0;
        int color = 0xFF000000 | shade(tint & 0xFFFFFF, p.soot == 0 ? 1 : 1 - 0.09 * p.soot), plain = shade(paint, p.soot == 0 ? 1 : 1 - 0.09 * p.soot), dark = shade(plain, 0.82);
        for (int a = 0; a < ARCS; a++) {
            if (!p.arcs[a]) continue;
            Vector3f n = flat(p, a), in = new Vector3f(n).negate();
            Direction look = Direction.getNearest(n.x, n.y, n.z);
            int panel = a / EACH, u = panel + 4 * strake, piece = Math.floorMod(u, HullModel.LONG) + HullModel.LONG * row + HullModel.PIECES * HullModel.set(strake, Math.floorDiv(u, HullModel.LONG));
            float u0 = a % EACH / (float) EACH, u1 = u0 + 1f / EACH;
            s.out.add(ShapedModel.quad(new Vector3f[]{on(p, p.low, a, 0, lap), on(p, p.low, a + 1, 0, lap), on(p, p.high, a + 1, 1, lap), on(p, p.high, a, 1, lap)}, new float[][]{{u0, 0}, {u1, 0}, {u1, 1}, {u0, 1}}, look, plates[piece], 0, color, -1, n,
                    ShapedModel.light(n, look)));
            s.face(on(p, p.low, a, 0, -WALL), on(p, p.low, a + 1, 0, -WALL), on(p, p.high, a + 1, 1, -WALL), on(p, p.high, a, 1, -WALL), in, 0x2A2725);
            // El canto de la hilada de fuera.
            if (outer && row == 1) s.face(on(p, p.low, a, 0, 0), on(p, p.low, a + 1, 0, 0), on(p, p.low, a + 1, 0, lap), on(p, p.low, a, 0, lap), Shape3.at(0, -1, 0), dark);
            if (outer && row == 0) s.face(on(p, p.high, a, 1, 0), on(p, p.high, a + 1, 1, 0), on(p, p.high, a + 1, 1, lap), on(p, p.high, a, 1, lap), Shape3.at(0, 1, 0), plain);
            if (band) ring(s, p, a, n, 0.0, 0.1875, lap + 0.0625, plain);
            if (p.open) {
                ring(s, p, a, n, 0.625, 1, lap + 0.125, plain);
                s.face(on(p, p.high, a, 1, lap + 0.125), on(p, p.high, a + 1, 1, lap + 0.125), on(p, p.high, a + 1, 1, -WALL), on(p, p.high, a, 1, -WALL), Shape3.at(0, 1, 0), dark);
            }
            if (p.foot) ring(s, p, a, n, 0, 0.25, lap + 0.125, dark);
            fixtures(s, p, a, n, lap, plain);
        }
        return s.out;
    }

    /** Un aro de seccion cuadrada alrededor de la chapa, de y0 a y1 y hasta out por fuera. */
    private static void ring(Shape3 s, Piece p, int a, Vector3f n, double y0, double y1, double out, int c) {
        s.face(mid(p, a, y0, out), mid(p, a + 1, y0, out), mid(p, a + 1, y1, out), mid(p, a, y1, out), n, c);
        s.face(mid(p, a, y1, 0), mid(p, a + 1, y1, 0), mid(p, a + 1, y1, out), mid(p, a, y1, out), Shape3.at(0, 1, 0), c);
        s.face(mid(p, a, y0, 0), mid(p, a + 1, y0, 0), mid(p, a + 1, y0, out), mid(p, a, y0, out), Shape3.at(0, -1, 0), shade(c, 0.8));
    }

    /** El tubo de vapor por proa y por popa, y la escala de mano por una banda. */
    private static void fixtures(Shape3 s, Piece p, int a, Vector3f n, double lap, int c) {
        boolean along = p.low[3] >= p.low[2];
        // Donde cae cada uno: el eje largo del ovalo es el del barco.
        int bow = along ? ARCS / 4 : 0, stern = (bow + ARCS / 2) % ARCS, flank = (bow + ARCS / 4) % ARCS;
        if (a == bow || a == stern) {
            post(s, p, a, 0.0, 1.0, 0.12, 0.12 + 0.25, c);
            // Una abrazadera en cada aro.
            if (Math.floorMod((int) p.y, 3) == 0) post(s, p, a, -0.2, 1.2, 0.05, 0.42, shade(c, 0.85), 0.40, 0.55);
        }
        if (a == flank) {
            post(s, p, a, -0.10, 0.10, 0.06, 0.20, shade(c, 0.72));
            post(s, p, a, 0.90, 1.10, 0.06, 0.20, shade(c, 0.72));
            for (int k = 0; k < 3; k++) post(s, p, a, 0.10, 0.90, 0.10, 0.17, shade(c, 0.72), 0.08 + k / 3.0, 0.15 + k / 3.0);
        }
    }

    private static void post(Shape3 s, Piece p, int a, double t0, double t1, double w0, double w1, int c) {
        post(s, p, a, t0, t1, w0, w1, c, 0, 1);
    }

    /** Una barra pegada a la chapa: de t0 a t1 a lo ancho del tramo a, de w0 a w1 hacia fuera, y de y0 a y1 de alto. */
    private static void post(Shape3 s, Piece p, int a, double t0, double t1, double w0, double w1, int c, double y0, double y1) {
        Vector3f[] v = new Vector3f[8];
        for (int k = 0; k < 8; k++) {
            double t = (k & 1) == 0 ? t0 : t1, w = (k & 2) == 0 ? w0 : w1, y = (k & 4) == 0 ? y0 : y1;
            v[k] = new Vector3f(mid(p, a, y, w)).lerp(mid(p, a + 1, y, w), (float) t);
        }
        Vector3f n = flat(p, a), side = new Vector3f(v[1]).sub(v[0]).normalize();
        s.face(v[2], v[3], v[7], v[6], n, c);
        s.face(new Vector3f(v[0]), new Vector3f(v[2]), new Vector3f(v[6]), new Vector3f(v[4]), new Vector3f(side).negate(), c);
        s.face(new Vector3f(v[1]), new Vector3f(v[3]), new Vector3f(v[7]), new Vector3f(v[5]), side, c);
        if (y1 < 1 || p.open) s.face(new Vector3f(v[4]), new Vector3f(v[5]), new Vector3f(v[7]), new Vector3f(v[6]), Shape3.at(0, 1, 0), c);
        if (y0 > 0) s.face(new Vector3f(v[0]), new Vector3f(v[1]), new Vector3f(v[3]), new Vector3f(v[2]), Shape3.at(0, -1, 0), c);
    }

    /** Hacia donde mira ese tramo. */
    private static Vector3f flat(Piece p, int a) {
        double t = 2 * Math.PI * (a + 0.5) / ARCS;
        return Shape3.at(Math.cos(t) * p.low[3], 0, Math.sin(t) * p.low[2]).normalize();
    }

    private static Vector3f mid(Piece p, int a, double y, double out) {
        return new Vector3f(on(p, p.low, a, 0, out)).lerp(on(p, p.high, a, 1, out), (float) y);
    }

    /** Un punto de la pared: el ovalo, el tramo, la altura en el bloque y lo que se sale. */
    private static Vector3f on(Piece p, double[] o, int a, double y, double out) {
        double t = 2 * Math.PI * a / ARCS, x = (o[2] + out) * Math.cos(t), z = (o[3] + out) * Math.sin(t);
        return Shape3.at(o[0] - p.at[0] + x, y, o[1] - p.at[1] + z);
    }

    private static int shade(int c, double k) {
        return (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
