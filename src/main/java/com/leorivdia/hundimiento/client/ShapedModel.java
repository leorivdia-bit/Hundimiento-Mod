package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.ShapedPlate;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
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
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** El dibujo de una plancha conformada. Lleva el mismo remachado que las planas, y sigue el de sus vecinas: solo cambia donde cae cada esquina. */
final class ShapedModel extends BakedModelWrapper<BakedModel> {
    private record Place(BlockPos pos, int bare) {
    }

    private static final ModelProperty<Place> WHERE = new ModelProperty<>();
    private final TextureAtlasSprite[] art = new TextureAtlasSprite[8 * HullModel.PIECES];
    /** Un dibujo liso y blanco, para pintar encima lo que haga falta. */
    static final Material BLANK = new Material(TextureAtlas.LOCATION_BLOCKS, net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/white_concrete"));
    private final com.leorivdia.hundimiento.plate.HullBlock.Mark mark;
    private final TextureAtlasSprite blank;
    private final Map<Long, List<BakedQuad>> ready = new ConcurrentHashMap<>();

    ShapedModel(BakedModel plain, ShapedPlate block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        mark = block.mark;
        blank = sprites.apply(BLANK);
        for (int k = 0; k < art.length; k++) {
            int piece = k % HullModel.PIECES;
            art[k] = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco" + (block.dark() ? "_o" : "_c"), k / HullModel.PIECES, piece / HullModel.LONG, piece % HullModel.LONG)));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        // De los cuatro cantos, los que dan al aire: los demas no se ven nunca.
        Direction face = state.getValue(ShapedPlate.FACING);
        int bare = 0;
        for (int k = 0; k < 4; k++) {
            BlockPos beside = pos.relative(edge(face, k));
            BlockState s = level.getBlockState(beside);
            if (!s.isSolidRender(level, beside) && !(s.getBlock() instanceof ShapedPlate && s.getValue(ShapedPlate.FACING) == face)) bare |= 1 << k;
        }
        return data.derive().with(WHERE, new Place(pos.immutable(), bare)).build();
    }

    /** Hacia donde da cada canto: menos u, mas u, menos v, mas v. */
    private static Direction edge(Direction face, int k) {
        return Direction.fromAxisAndDirection(k < 2 ? ShapedPlate.u(face) : ShapedPlate.v(face), (k & 1) == 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side != null || state == null) return List.of();
        Place place = data.get(WHERE);
        Direction face = state.getValue(ShapedPlate.FACING);
        int piece = place == null ? 4 : HullModel.piece(place.pos, face, true, true), bare = place == null ? 15 : place.bare;
        int form = state.getValue(ShapedPlate.A) + 5 * state.getValue(ShapedPlate.B) + 25 * state.getValue(ShapedPlate.C) + 125 * state.getValue(ShapedPlate.D);
        return ready.computeIfAbsent((long) form | (long) face.ordinal() << 12 | (long) bare << 16 | (long) piece << 24, k -> bake(state, face, art[piece], bare, mark, blank));
    }

    private static Vector3f at(Direction face, float u, float v, float out) {
        float w = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : 1 - out;
        return switch (face.getAxis()) {
            case X -> new Vector3f(w, v, u);
            case Y -> new Vector3f(u, w, v);
            case Z -> new Vector3f(u, v, w);
        };
    }

    private static List<BakedQuad> bake(BlockState s, Direction face, TextureAtlasSprite sprite, int bare, com.leorivdia.hundimiento.plate.HullBlock.Mark mark, TextureAtlasSprite blank) {
        List<BakedQuad> quads = new ArrayList<>();
        float[] o = {ShapedPlate.out(s, 0, 0), ShapedPlate.out(s, 1, 0), ShapedPlate.out(s, 1, 1), ShapedPlate.out(s, 0, 1)};
        float[][] c = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        if (o[0] + o[1] + o[2] + o[3] > 0) {
            Vector3f[] p = new Vector3f[4];
            for (int k = 0; k < 4; k++) p[k] = at(face, c[k][0], c[k][1], o[k]);
            // Se parte por la diagonal que menos dobla: la otra dejaria una arista hacia dentro.
            quads.add(quad(p, c, face, sprite, Math.abs(o[0] - o[2]) > Math.abs(o[1] - o[3]) ? 1 : 0));
        }
        if (face.getAxis() != Direction.Axis.Y && mark != com.leorivdia.hundimiento.plate.HullBlock.Mark.NONE && o[0] + o[1] + o[2] + o[3] > 1.2f) quads.addAll(over(mark, face, o, blank));
        int[][] ends = {{0, 3}, {1, 2}, {0, 1}, {3, 2}};
        for (int k = 0; k < 4; k++) {
            int a = ends[k][0], b = ends[k][1];
            if ((bare >> k & 1) == 0 || o[a] + o[b] == 0) continue;
            Vector3f[] p = {at(face, c[a][0], c[a][1], 0), at(face, c[b][0], c[b][1], 0), at(face, c[b][0], c[b][1], o[b]), at(face, c[a][0], c[a][1], o[a])};
            quads.add(quad(p, new float[][]{{0, 0}, {1, 0}, {1, o[b]}, {0, o[a]}}, edge(face, k), sprite, 0));
        }
        return List.copyOf(quads);
    }

    /** Lo pintado encima de una cara que sale o[] en cada esquina: rectangulos lisos, de abajo arriba, cada uno un pelo por fuera del anterior. */
    static List<BakedQuad> over(com.leorivdia.hundimiento.plate.HullBlock.Mark mark, Direction face, float[] o, TextureAtlasSprite blank) {
        List<BakedQuad> out = new ArrayList<>();
        if (mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.STRIPE) {
            out.add(patch(face, o, 0, 11.6f, 16, 13.2f, 0.004f, 0xFFD2A03C, blank));
            return out;
        }
        // El aro de bronce y el cristal: dos cruces de rectangulos hacen un circulo de pixeles.
        int brass = 0xFF8A7440, glass = 0xFF20303A, shine = 0xFF6E8C98;
        out.add(patch(face, o, 5, 6, 11, 12, 0.006f, brass, blank));
        out.add(patch(face, o, 6, 5, 10, 13, 0.0062f, brass, blank));
        out.add(patch(face, o, 6, 7, 10, 11, 0.010f, glass, blank));
        out.add(patch(face, o, 7, 6, 9, 12, 0.0102f, glass, blank));
        out.add(patch(face, o, 7, 9, 8, 11, 0.013f, shine, blank));
        return out;
    }

    /** Un rectangulo pegado a la cara, en dieciseisavos, siguiendo su forma. */
    private static BakedQuad patch(Direction face, float[] o, float u0, float v0, float u1, float v1, float lift, int color, TextureAtlasSprite blank) {
        float[][] c = {{u0 / 16, v0 / 16}, {u1 / 16, v0 / 16}, {u1 / 16, v1 / 16}, {u0 / 16, v1 / 16}};
        Vector3f[] p = new Vector3f[4];
        for (int k = 0; k < 4; k++) {
            float u = c[k][0], v = c[k][1];
            p[k] = at(face, u, v, o[0] * (1 - u) * (1 - v) + o[1] * u * (1 - v) + o[2] * u * v + o[3] * (1 - u) * v + lift);
        }
        return quad(p, c, face, blank, 0, color, -1);
    }

    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first) {
        return quad(p, uv, look, sprite, first, -1, 0);
    }

    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first, int color, int tint) {
        Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
        boolean back = n.dot(look.getStepX(), look.getStepY(), look.getStepZ()) < 0;
        n.normalize(back ? -1 : 1);
        QuadBakingVertexConsumer out = new QuadBakingVertexConsumer();
        out.setSprite(sprite);
        out.setDirection(look);
        out.setShade(true);
        out.setTintIndex(tint);
        out.setHasAmbientOcclusion(true);
        for (int k = 0; k < 4; k++) {
            int i = (first + (back ? 4 - k : k)) & 3;
            out.addVertex(p[i].x, p[i].y, p[i].z).setColor(color).setUv(sprite.getU(uv[i][0]), sprite.getV(1 - uv[i][1])).setUv1(0, 10).setUv2(0, 0).setNormal(n.x, n.y, n.z);
        }
        return out.bakeQuad();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return state == null ? super.getQuads(null, side, random) : getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
