package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.TrimBlock;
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
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Regalas, barandillas y palos. Cada bloque busca a los que tiene delante y detras, hasta veinte, y se dibuja sobre la curva que los une: en planta sigue el costado y de perfil el arrufo,
 * sin escalones. Las esquinas de verdad, como las de una caseta, se respetan.
 */
final class TrimModel extends BakedModelWrapper<BakedModel> {
    /** Los tramos que salen de este bloque, cada uno con sus puntos del centro al borde, contados desde la esquina del bloque; si debajo lleva regala, si le toca poste, y hacia donde cae el mar. */
    private record Run(float[][][] arms, boolean capped, boolean post, float ox, float oz) {
    }

    private static final ModelProperty<Run> RUN = new ModelProperty<>();
    private static final int REACH = 20;
    private final TrimBlock block;
    private final TextureAtlasSprite blank;
    private final int paint;

    TrimModel(BakedModel plain, TrimBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        this.block = block;
        blank = sprites.apply(ShapedModel.BLANK);
        paint = 0xFF000000 | block.paint;
    }

    // ---------------------------------------------------------------- por donde va

    private boolean upright() {
        return block.kind == TrimBlock.Kind.MAST || block.kind == TrimBlock.Kind.TOPMAST || block.kind == TrimBlock.Kind.STANCHION;
    }

    private boolean follows(BlockAndTintGetter level, BlockPos p) {
        return block.follows(SkinLook.at(level, p));
    }

    /** Los que van unidos a este: primero los de al lado, y si no llegan a dos, los de las esquinas. */
    private List<BlockPos> beside(BlockAndTintGetter level, BlockPos p) {
        List<BlockPos> out = new ArrayList<>(4);
        for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = 0; dy < 3; dy++) {
            BlockPos q = p.relative(d).above(dy == 2 ? -1 : dy);
            if (follows(level, q)) {
                out.add(q);
                break;
            }
        }
        if (out.size() >= 2) return out;
        for (int k = 0; k < 4 && out.size() < 2; k++) for (int dy = 0; dy < 3; dy++) {
            BlockPos q = p.offset(k < 2 ? 1 : -1, dy == 2 ? -1 : dy, (k & 1) == 0 ? 1 : -1);
            if (!follows(level, q)) continue;
            boolean known = false;
            for (BlockPos o : out) known |= Math.abs(o.getX() - q.getX()) + Math.abs(o.getZ() - q.getZ()) <= 1;
            if (!known) out.add(q);
            break;
        }
        return out;
    }

    /** Si ahi la fila dobla en esquina, y no en curva: viene derecha de un lado y sigue derecha por el otro. */
    private boolean corner(BlockAndTintGetter level, BlockPos before, BlockPos p, BlockPos after) {
        int ax = p.getX() - before.getX(), az = p.getZ() - before.getZ(), bx = after.getX() - p.getX(), bz = after.getZ() - p.getZ();
        if (ax * az != 0 || bx * bz != 0 || ax * bx + az * bz != 0) return false;
        return flat(level, before.offset(-ax, 0, -az)) && flat(level, after.offset(bx, 0, bz));
    }

    private boolean flat(BlockAndTintGetter level, BlockPos p) {
        return follows(level, p) || follows(level, p.above()) || follows(level, p.below());
    }

    /** La fila que sale de start hacia first, sin contar start. Se para en las esquinas y en los cruces. */
    private List<BlockPos> walk(BlockAndTintGetter level, BlockPos start, BlockPos first, boolean[] hard) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos before = start, at = first;
        while (out.size() < REACH) {
            out.add(at);
            List<BlockPos> next = beside(level, at);
            BlockPos last = before;
            next.removeIf(q -> q.equals(last));
            if (next.size() != 1) {
                hard[0] = next.size() > 1;
                break;
            }
            if (corner(level, before, at, next.getFirst())) {
                hard[0] = true;
                break;
            }
            before = at;
            at = next.getFirst();
        }
        return out;
    }

    /** El punto de la curva que mejor sigue a los bloques p alrededor de t: de segundo grado, y contando mas los de cerca. */
    private static float smooth(float[] p, int from, double t, double wide, int reach, boolean lowHard, boolean highHard) {
        double[] s = new double[5], r = new double[3];
        int n = p.length;
        for (int k = (int) Math.ceil(t - reach); k <= Math.floor(t + reach); k++) {
            int i = k + from;
            if (i < 0 || i >= n) continue;
            double x = k - t, w = Math.exp(-x * x / (2 * wide * wide)) * (i == 0 && lowHard || i == n - 1 && highHard ? 400 : 1), q = w;
            for (int e = 0; e < 5; e++, q *= x) {
                s[e] += q;
                if (e < 3) r[e] += q * p[i];
            }
        }
        s[2] += 1e-4;
        s[4] += 1e-2;
        double a = s[2] * s[4] - s[3] * s[3], b = s[1] * s[4] - s[3] * s[2], c = s[1] * s[3] - s[2] * s[2], det = s[0] * a - s[1] * b + s[2] * c;
        if (Math.abs(det) < 1e-9) return (float) (r[0] / Math.max(1e-9, s[0]));
        return (float) ((r[0] * a - s[1] * (r[1] * s[4] - s[3] * r[2]) + s[2] * (r[1] * s[3] - s[2] * r[2])) / det);
    }

    /**
     * Donde cae de verdad el borde del casco a la altura de este bloque, si lo hay debajo: lo que hay que mover el centro del bloque en x y en z para llegar a la chapa de fuera, y hacia
     * donde mira ese costado.
     */
    private static float[] hull(BlockAndTintGetter level, BlockPos p) {
        for (int down = 1; down <= 2; down++) {
            BlockPos q = p.below(down);
            if (!(SkinLook.at(level, q).getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h) || !h.style.plated) continue;
            com.leorivdia.hundimiento.core.Plates plates = Loft.plates(level, q);
            Loft.Hull ship = Loft.hull(q);
            float[] best = null;
            float nearest = 9;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                // Solo la cara que da al mar: las de dentro y los frentes de los escalones caen en otro sitio.
                if (SkinLook.at(level, q).getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate ? SkinLook.at(level, q).getValue(com.leorivdia.hundimiento.plate.ShapedPlate.FACING) != d : Loft.inward(ship, q, d.get3DDataValue())) continue;
                float[] c = plates.face(q.getX(), q.getY(), q.getZ(), d.get3DDataValue());
                if (c == null) continue;
                // El borde de arriba de esa cara: sus dos esquinas altas, y hacia donde mira el casco entre ellas.
                float x = (c[12] + c[18]) / 2 - 0.5f, z = (c[14] + c[20]) / 2 - 0.5f, nx = c[15] + c[21], nz = c[17] + c[23], l = (float) Math.sqrt(nx * nx + nz * nz);
                if (l < 0.3f) {
                    nx = d.getStepX();
                    nz = d.getStepZ();
                    l = 1;
                }
                nx /= l;
                nz /= l;
                // Desde el centro, lo justo para llegar a la chapa por donde mira.
                float deep = x * nx + z * nz;
                if (deep < nearest) {
                    nearest = deep;
                    best = new float[]{nx * deep, nz * deep, nx, nz};
                }
            }
            if (best != null) return best;
        }
        return new float[4];
    }

    /** El sitio de un bloque en la curva, y hacia donde cae el mar: siempre el mismo, lo pregunte quien lo pregunte. En bloques desde su esquina. */
    private record Spot(float x, float y, float z, float ox, float oz) {
    }

    private static final Map<Long, Spot> SPOTS = new ConcurrentHashMap<>();
    private static volatile int known = -1;
    private static volatile long born;

    private Spot spot(BlockAndTintGetter level, BlockPos pos, boolean follow) {
        int now = Loft.version();
        if (known != now || System.nanoTime() - born > 2_000_000_000L || SPOTS.size() > 20000) {
            SPOTS.clear();
            known = now;
            born = System.nanoTime();
        }
        long key = pos.asLong() * 31 + block.kind.ordinal() * 2L + (follow ? 1 : 0);
        Spot s = SPOTS.get(key);
        if (s != null) return s;
        List<BlockPos> near = beside(level, pos);
        boolean smooth = near.size() == 2 && !corner(level, near.get(0), pos, near.get(1));
        boolean[] h0 = {true}, h1 = {true};
        List<BlockPos> a = List.of(), b = List.of();
        if (smooth) {
            h0[0] = h1[0] = false;
            a = walk(level, pos, near.get(0), h0);
            b = walk(level, pos, near.get(1), h1);
        }
        int n = a.size() + 1 + b.size(), zero = a.size();
        float[] x = new float[n], y = new float[n], z = new float[n];
        float ox = 0, oz = 0;
        Loft.Hull ship = Loft.hull(pos);
        for (int k = Math.max(0, zero - REACH); k < n; k++) {
            BlockPos p = k < zero ? a.get(zero - 1 - k) : k == zero ? pos : b.get(k - zero - 1);
            boolean close = Math.abs(k - zero) <= 7;
            float[] off = follow && close ? hull(level, p) : new float[4];
            if (Math.abs(k - zero) <= 4) {
                ox += off[2];
                oz += off[3];
            }
            x[k] = p.getX() - pos.getX() + 0.5f + off[0];
            y[k] = p.getY() - pos.getY() + Loft.lift(ship, p, 0.5, 0, 0.5);
            z[k] = p.getZ() - pos.getZ() + 0.5f + off[1];
        }
        boolean risen = ship.rise() != null;
        s = new Spot(smooth(x, zero, 0, 2.0, 7, h0[0], h1[0]), smooth ? smooth(y, zero, 0, risen ? 2.5 : 7, risen ? 7 : REACH - 1, false, false) : y[zero], smooth(z, zero, 0, 2.0, 7, h0[0], h1[0]), ox, oz);
        SPOTS.put(key, s);
        return s;
    }

    /** Si va por el canto del casco: entonces lo sigue por donde pasa la chapa de verdad, y no por donde caen los bloques. */
    private boolean follow(BlockAndTintGetter level, BlockPos pos) {
        if (block.kind == TrimBlock.Kind.BOOM) return false;
        net.minecraft.world.level.block.Block below = SkinLook.at(level, pos.below()).getBlock();
        return below instanceof com.leorivdia.hundimiento.plate.HullBlock h && h.style.plated || below instanceof TrimBlock t && t.kind == TrimBlock.Kind.RAIL_CAP;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (upright()) return data;
        List<BlockPos> near = beside(level, pos);
        boolean boom = block.kind == TrimBlock.Kind.BOOM, capped = block.kind != TrimBlock.Kind.RAIL_CAP && SkinLook.at(level, pos.below()).getBlock() instanceof TrimBlock t && (boom ? t.kind != TrimBlock.Kind.BOOM : t.kind == TrimBlock.Kind.RAIL_CAP);
        Spot here = spot(level, pos, follow(level, pos));
        List<float[][]> arms = new ArrayList<>();
        float[] c = {here.x, here.y, here.z};
        for (BlockPos q : near) {
            Spot there = spot(level, q, follow(level, q));
            // Hasta la mitad del camino: la otra mitad la pone el de al lado, desde el mismo punto.
            float[] m = {(c[0] + there.x + q.getX() - pos.getX()) / 2, (c[1] + there.y + q.getY() - pos.getY()) / 2, (c[2] + there.z + q.getZ() - pos.getZ()) / 2};
            arms.add(new float[][]{c, {(c[0] + m[0]) / 2, (c[1] + m[1]) / 2, (c[2] + m[2]) / 2}, m});
        }
        if (arms.isEmpty()) {
            arms.add(new float[][]{c, {c[0] + 0.2f, c[1], c[2]}, {c[0] + 0.4f, c[1], c[2]}});
            arms.add(new float[][]{c, {c[0] - 0.2f, c[1], c[2]}, {c[0] - 0.4f, c[1], c[2]}});
        }
        return data.derive().with(RUN, new Run(arms.toArray(new float[0][][]), capped, near.size() != 2 || (pos.getX() + pos.getZ() & 1) == 0, here.ox, here.oz)).build();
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

    // ---------------------------------------------------------------- dibujo

    @Override
    public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side != null) return List.of();
        List<BakedQuad> out = new ArrayList<>();
        switch (block.kind) {
            case MAST -> column(out, 0.375f);
            case TOPMAST -> column(out, 0.1875f);
            case STANCHION -> column(out, 0.09375f);
            default -> {
                Run run = data.get(RUN);
                if (run == null) run = new Run(new float[][][]{{{0.5f, 0, 0.5f}, {0.25f, 0, 0.5f}, {0, 0, 0.5f}}, {{0.5f, 0, 0.5f}, {0.75f, 0, 0.5f}, {1, 0, 0.5f}}}, false, true, 0, 0);
                if (block.kind == TrimBlock.Kind.BOOM) {
                    for (float[][] arm : run.arms) for (int k = 0; k < 2; k++) bar(out, raised(arm[k], 0.5f), raised(arm[k + 1], 0.5f), 0.085f, paint);
                    // Encima de un puntal, sale de el sin dejar hueco.
                    if (run.capped) bar(out, new Vector3f(0.5f, 0, 0.5f), raised(run.arms[0][0], 0.5f), 0.085f, paint);
                }
                else if (block.kind == TrimBlock.Kind.RAIL_CAP) cap(out, run, CAP);
                else if (block.kind == TrimBlock.Kind.BULWARK) {
                    cap(out, run, WALL);
                    brace(out, run);
                }
                else railing(out, run);
            }
        }
        return out;
    }

    /** Un palo de caras rectas, de r de medio grueso, como los troncos y las vallas del juego. */
    private void column(List<BakedQuad> out, float r) {
        Shape3 s = new Shape3(blank, Direction.NORTH);
        float a = 0.5f - r, b = 0.5f + r;
        int c = paint & 0xFFFFFF;
        float[][] p = {{a, a}, {b, a}, {b, b}, {a, b}};
        for (int k = 0; k < 4; k++) {
            float[] u = p[k], v = p[(k + 1) & 3];
            s.face(Shape3.at(u[0], 0, u[1]), Shape3.at(v[0], 0, v[1]), Shape3.at(v[0], 1, v[1]), Shape3.at(u[0], 1, u[1]), Shape3.at(k == 1 ? 1 : k == 3 ? -1 : 0, 0, k == 0 ? -1 : k == 2 ? 1 : 0), c);
        }
        for (int up = 0; up < 2; up++) s.face(Shape3.at(a, up, a), Shape3.at(b, up, a), Shape3.at(b, up, b), Shape3.at(a, up, b), Shape3.at(0, up == 0 ? -1 : 1, 0), c);
        out.addAll(s.out);
    }

    private void face(List<BakedQuad> out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f normal, int color) {
        Direction look = Direction.getNearest(normal.x, normal.y, normal.z);
        out.add(ShapedModel.quad(new Vector3f[]{a, b, c, d}, Shape3.grain(a, b, d), look, blank, 0, color, -1, normal, ShapedModel.light(normal, look)));
    }

    /** Una barra de seccion cuadrada entre dos puntos, de r de medio grueso. */
    private void bar(List<BakedQuad> out, Vector3f a, Vector3f b, float r, int color) {
        Vector3f way = new Vector3f(b).sub(a);
        float l = way.length();
        if (l < 1e-4f) return;
        way.div(l);
        Vector3f side = Math.abs(way.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(way.z, 0, -way.x).normalize(), up = new Vector3f(side).cross(way).normalize();
        // Un pelo mas larga por cada punta, para que no se vea la junta.
        Vector3f p = new Vector3f(way).mul(-0.5f * r).add(a), q = new Vector3f(way).mul(0.001f).add(b);
        for (int k = 0; k < 4; k++) {
            Vector3f n = k == 0 ? side : k == 1 ? up : k == 2 ? new Vector3f(side).negate() : new Vector3f(up).negate(), t = k % 2 == 0 ? up : side;
            Vector3f c = new Vector3f(n).mul(r), e = new Vector3f(t).mul(r);
            face(out, new Vector3f(p).add(c).sub(e), new Vector3f(q).add(c).sub(e), new Vector3f(q).add(c).add(e), new Vector3f(p).add(c).add(e), new Vector3f(n), color);
        }
    }

    private static Vector3f raised(float[] p, float h) {
        return new Vector3f(p[0], p[1] + h, p[2]);
    }

    /** Lo que sube la regala por encima del pie de su bloque, de media. */
    private static final float CAP = 0.62f;

    private void railing(List<BakedQuad> out, Run run) {
        float base = run.capped ? CAP - 1 : 0;
        for (float[][] arm : run.arms) for (int s = 0; s < 2; s++) {
            // Sobre una cubierta plana a escalones la barandilla va con los bloques; sobre la regala, con la curva.
            bar(out, raised(arm[s], base + 1.05f), raised(arm[s + 1], base + 1.05f), 0.032f, paint);
            bar(out, raised(arm[s], base + 0.72f), raised(arm[s + 1], base + 0.72f), 0.018f, paint);
            bar(out, raised(arm[s], base + 0.40f), raised(arm[s + 1], base + 0.40f), 0.018f, paint);
        }
        if (run.post) {
            float[] c = run.arms[0][0];
            bar(out, new Vector3f(c[0], run.capped ? c[1] + base : Math.min(0, c[1]), c[2]), raised(c, base + 1.07f), 0.028f, paint);
        }
    }

    private static final int TEAK = 0xFF9C7650;
    /** Lo que levanta la amurada. */
    private static final float WALL = 1.0f;

    /** El puntal que sujeta la amurada por dentro: una escuadra de la regala a la cubierta. */
    private void brace(List<BakedQuad> out, Run run) {
        if (!run.post || run.ox * run.ox + run.oz * run.oz < 1e-4f) return;
        float[] c = run.arms[0][0];
        float l = (float) Math.sqrt(run.ox * run.ox + run.oz * run.oz), ix = -run.ox / l, iz = -run.oz / l;
        bar(out, new Vector3f(c[0] + ix * 0.75f, c[1], c[2] + iz * 0.75f), new Vector3f(c[0] + ix * 0.16f, c[1] + WALL - 0.08f, c[2] + iz * 0.16f), 0.04f, paint);
    }

    private void cap(List<BakedQuad> out, Run run, float CAP) {
        for (float[][] arm : run.arms) for (int s = 0; s < 2; s++) {
            Vector3f a = raised(arm[s], 0), b = raised(arm[s + 1], 0);
            Vector3f way = new Vector3f(b.x - a.x, 0, b.z - a.z);
            if (way.lengthSquared() < 1e-8f) continue;
            way.normalize();
            Vector3f side = new Vector3f(way.z, 0, -way.x);
            // side mira hacia fuera: hacia donde abajo no hay nada.
            float sea = side.x * run.ox + side.z * run.oz;
            if (Math.abs(sea) < 1e-3f) sea = side.x + 0.7f * side.z;
            if (sea < 0) side.negate();
            float outer = block.kind == TrimBlock.Kind.BULWARK ? 0.0f : 0.03f, inner = block.kind == TrimBlock.Kind.BULWARK ? -0.10f : -0.17f;
            Vector3f ao = new Vector3f(side).mul(outer).add(a), bo = new Vector3f(side).mul(outer).add(b), ai = new Vector3f(side).mul(inner).add(a), bi = new Vector3f(side).mul(inner).add(b);
            float low = -0.03f;
            Vector3f in = new Vector3f(side).negate();
            face(out, new Vector3f(ao.x, low, ao.z), new Vector3f(bo.x, low, bo.z), raised2(bo, CAP), raised2(ao, CAP), new Vector3f(side), paint);
            face(out, new Vector3f(ai.x, low, ai.z), new Vector3f(bi.x, low, bi.z), raised2(bi, CAP), raised2(ai, CAP), in, paint);
            // El pasamanos de teca, que asoma un poco por cada lado.
            Vector3f to = new Vector3f(side).mul(0.05f), ti = new Vector3f(side).mul(-0.05f);
            Vector3f a0 = raised2(ao, CAP).add(to), b0 = raised2(bo, CAP).add(to), a1 = raised2(ai, CAP).add(ti), b1 = raised2(bi, CAP).add(ti), h = new Vector3f(0, 0.05f, 0);
            face(out, new Vector3f(a0).add(h), new Vector3f(b0).add(h), new Vector3f(b1).add(h), new Vector3f(a1).add(h), new Vector3f(0, 1, 0), TEAK);
            face(out, new Vector3f(a0), new Vector3f(b0), new Vector3f(b1), new Vector3f(a1), new Vector3f(0, -1, 0), TEAK);
            face(out, new Vector3f(a0), new Vector3f(b0), new Vector3f(b0).add(h), new Vector3f(a0).add(h), new Vector3f(side), TEAK);
            face(out, new Vector3f(a1), new Vector3f(b1), new Vector3f(b1).add(h), new Vector3f(a1).add(h), in, TEAK);
        }
    }

    private static Vector3f raised2(Vector3f p, float h) {
        return new Vector3f(p.x, p.y + h, p.z);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
