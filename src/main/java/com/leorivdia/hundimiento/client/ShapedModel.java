package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.PortBlock;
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
import java.util.function.Function;

/** El dibujo de una plancha conformada. Lleva el mismo remachado que las planas, y sigue el de sus vecinas: solo cambia donde cae cada esquina. */
final class ShapedModel extends BakedModelWrapper<BakedModel> {
    /**
     * Donde esta; por donde pasa la chapa en sus cuatro esquinas, en bloques desde el fondo de la celda (puede caer fuera de ella); hacia donde mira; que cantos dan al aire; si la
     * plancha de dentro y la de fuera dibujan lo que se sale; por donde va el filete, y como esta el cristal del ojo de buey de detras.
     */
    private record Place(BlockPos pos, float[] o, Vector3f normal, int bare, boolean within, boolean beyond, float @Nullable [] line, @Nullable PortBlock.Pane pane) {
    }

    private static final ModelProperty<Place> WHERE = new ModelProperty<>();
    private final TextureAtlasSprite[] art = new TextureAtlasSprite[8 * HullModel.PIECES];
    /** Un dibujo liso y blanco, para pintar encima lo que haga falta. */
    static final Material BLANK = new Material(TextureAtlas.LOCATION_BLOCKS, net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/white_concrete"));
    private final com.leorivdia.hundimiento.plate.HullBlock.Mark mark;
    private final TextureAtlasSprite blank;
    private final int paint;

    ShapedModel(BakedModel plain, ShapedPlate block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        mark = block.mark;
        paint = block.paint;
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
        BlockPos behind = pos.relative(face.getOpposite());
        BlockState back = level.getBlockState(behind);
        if (!back.isSolidRender(level, behind) && !(back.getBlock() instanceof ShapedPlate)) bare |= 16;
        // Detras hay una plancha que mira a otro lado, como en la esquina de una popa redonda: por ahi se ve esta por la espalda.
        boolean turned = back.getBlock() instanceof ShapedPlate && back.getValue(ShapedPlate.FACING) != face;
        double[] skin = SkinLook.skin(level, pos, face);
        float[] o = new float[4];
        Vector3f normal;
        if (skin == null) {
            for (int k = 0; k < 4; k++) o[k] = value(state, k) / (float) ShapedPlate.FULL;
            normal = normal(face, (o[1] + o[2] - o[0] - o[3]) / 2, (o[2] + o[3] - o[0] - o[1]) / 2);
        } else {
            double du = 0, dv = 0;
            for (int k = 0; k < 4; k++) {
                o[k] = (float) skin[k];
                du += skin[4 + k] / 4;
                dv += skin[8 + k] / 4;
            }
            normal = normal(face, (float) du, (float) dv);
        }
        // Y de un canto de dos dedos, por la espalda, solo se veia una raya en el aire.
        if (turned) for (int k = 0; k < 4; k++) if (Math.max(o[ENDS[k][0]], o[ENDS[k][1]]) < 0.25f) bare &= ~(1 << k);
        boolean within = back.getBlock() instanceof ShapedPlate && back.getValue(ShapedPlate.FACING) == face;
        BlockState out = level.getBlockState(pos.relative(face));
        boolean beyond = out.getBlock() instanceof ShapedPlate && out.getValue(ShapedPlate.FACING) == face;
        PortBlock.Pane pane = mark != com.leorivdia.hundimiento.plate.HullBlock.Mark.PORT ? null : back.getBlock() instanceof PortBlock ? back.getValue(PortBlock.PANE) : PortBlock.Pane.CERRADO;
        return data.derive().with(WHERE, new Place(pos.immutable(), o, normal, bare, within, beyond, face.getAxis() == Direction.Axis.Y ? null : SkinLook.line(level, pos, face), pane)).build();
    }

    /** Hacia donde mira una chapa que se inclina eso a lo largo y a lo alto. */
    static Vector3f normal(Direction face, float du, float dv) {
        Vector3f o = at(face, 0, 0, 0), n = at(face, 0, 0, 1).sub(o);
        n.sub(at(face, 1, 0, 0).sub(o).mul(du)).sub(at(face, 0, 1, 0).sub(o).mul(dv));
        return n.normalize();
    }

    private static int value(BlockState s, int corner) {
        return s.getValue(corner == 0 ? ShapedPlate.A : corner == 1 ? ShapedPlate.B : corner == 2 ? ShapedPlate.C : ShapedPlate.D);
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
        if (place == null) {
            float[] o = new float[4];
            for (int k = 0; k < 4; k++) o[k] = value(state, k) / (float) ShapedPlate.FULL;
            place = new Place(BlockPos.ZERO, o, normal(face, (o[1] + o[2] - o[0] - o[3]) / 2, (o[2] + o[3] - o[0] - o[1]) / 2), 31, false, false, null, mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.PORT ? PortBlock.Pane.CERRADO : null);
        }
        List<BakedQuad> quads = new ArrayList<>();
        boolean clear = type == RenderType.translucent();
        if (place.pane != null && (clear || type == null)) PortLook.glass(quads, face, place.o, place.pane, -1, blank);
        if (!clear) draw(quads, face, place);
        return quads;
    }

    @Override
    public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.PORT ? net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent()) : net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid());
    }

    static Vector3f at(Direction face, float u, float v, float out) {
        float w = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : 1 - out;
        return switch (face.getAxis()) {
            case X -> new Vector3f(w, v, u);
            case Y -> new Vector3f(u, w, v);
            case Z -> new Vector3f(u, v, w);
        };
    }

    /** Las dos esquinas de cada canto. */
    private static final int[][] ENDS = {{0, 3}, {1, 2}, {0, 1}, {3, 2}};

    private void draw(List<BakedQuad> quads, Direction face, Place place) {
        float[] o = place.o;
        TextureAtlasSprite[] sprites = {art[HullModel.piece(place.pos, face, true, true)], art[HullModel.piece(place.pos, Direction.DOWN, true, true)], art[HullModel.piece(place.pos, ahead(face), true, true)]};
        if (place.pane != null) {
            PortLook.plate(quads, face, o, place.normal, light(place.normal, face), sprites[0]);
            PortLook.ring(quads, face, o, 0, blank);
        } else {
            sheet(quads, face, o, place.normal, place.within ? 0 : Float.NEGATIVE_INFINITY, place.beyond ? 1 : Float.POSITIVE_INFINITY, sprites);
            if (place.line != null) line(quads, face, o, place.normal, place.line, mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.STRIPE, paint, blank);
        }
        float[][] c = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        float[] in = new float[4];
        // Un pelo mas cortos que la chapa: si llegaran justo a ras, asomarian por la junta como un hilo claro.
        for (int k = 0; k < 4; k++) in[k] = Math.max(0, (place.beyond ? Math.min(1, o[k]) : o[k]) - 0.03f);
        for (int k = 0; k < 4; k++) {
            int a = ENDS[k][0], b = ENDS[k][1];
            if ((place.bare >> k & 1) == 0 || in[a] + in[b] == 0) continue;
            Vector3f[] p = {at(face, c[a][0], c[a][1], 0), at(face, c[b][0], c[b][1], 0), at(face, c[b][0], c[b][1], in[b]), at(face, c[a][0], c[a][1], in[a])};
            quads.add(quad(p, new float[][]{{0, 0}, {1, 0}, {1, Math.min(1, in[b])}, {0, Math.min(1, in[a])}}, edge(face, k), sprites[0], 0));
        }
        if ((place.bare & 16) != 0) quads.add(quad(new Vector3f[]{at(face, 0, 0, 0), at(face, 1, 0, 0), at(face, 1, 1, 0), at(face, 0, 1, 0)}, c, face.getOpposite(), sprites[0], 0));
    }

    private static final int GOLD = 0xFFD9A63A, ABOVE = 0xFFF2F1EC, BELOW = 0xFF26272B;
    /** Lo que tiene de ancho el filete. */
    private static final float WIDE = 0.14f;

    /** La altura de la chapa en ese punto de la cara: a cada lado de la diagonal, el triangulo que le toca, que es como se dibuja. */
    static float surface(float[] o, float u, float v) {
        return u >= v ? o[0] + (o[1] - o[0]) * u + (o[2] - o[1]) * v : o[0] + (o[2] - o[3]) * u + (o[3] - o[0]) * v;
    }

    /**
     * La linea de la cubierta: por encima, blanco; por debajo, negro; y en medio el filete dorado. Cada bloque pinta solo lo que le cae dentro, siguiendo la curva y no el salto del bloque.
     * line es su altura por el principio y por el final de la cara.
     */
    static void line(List<BakedQuad> out, Direction face, float[] o, Vector3f normal, float[] line, boolean own, int paint, TextureAtlasSprite blank) {
        float l = line[0], r = line[1], t = WIDE / 2;
        boolean white = (paint >> 8 & 255) > 128;
        if (!white) strip(out, face, o, normal, l + t, r + t, 9, 9, 0.004f, ABOVE, blank);
        else strip(out, face, o, normal, -9, -9, l - t, r - t, 0.004f, BELOW, blank);
        strip(out, face, o, normal, l - t, r - t, l + t, r + t, 0.008f, GOLD, blank);
    }

    /** Una banda de lado a lado, de l0 a l1 por el principio de la cara y de r0 a r1 por el final, recortada a lo que mide el bloque. */
    private static void strip(List<BakedQuad> out, Direction face, float[] o, Vector3f normal, float l0, float r0, float l1, float r1, float lift, int color, TextureAtlasSprite blank) {
        List<float[]> poly = List.of(new float[]{0, l0, l0}, new float[]{1, r0, r0}, new float[]{1, r1, r1}, new float[]{0, l1, l1});
        // La altura va repetida en el tercer numero, que es por el que se recorta.
        poly = clip(clip(poly, 0, 1), 1, -1);
        if (poly.size() < 3) return;
        for (int half = 0; half < 2; half++) {
            List<float[]> side = new ArrayList<>();
            for (float[] p : poly) side.add(new float[]{p[0], p[1], p[0] - p[1]});
            side = clip(side, 0, half == 0 ? 1 : -1);
            int n = side.size();
            for (int k = 1; k + 1 < n; k += 2) {
                float[][] c = {side.get(0), side.get(k), side.get(k + 1), side.get(Math.min(k + 2, n - 1))};
                Vector3f[] p = new Vector3f[4];
                for (int i = 0; i < 4; i++) p[i] = at(face, brim(c[i][0]), brim(c[i][1]), surface(o, c[i][0], c[i][1]) + lift);
                out.add(quad(p, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, face, blank, 0, color, -1, normal, light(normal, face)));
            }
        }
    }

    /** El trozo de la superficie que pasa por esta celda, entre low y high hacia fuera. Lo que se sale por dentro o por fuera lo dibuja la plancha de al lado, si la hay. */
    static void sheet(List<BakedQuad> quads, Direction face, float[] o, Vector3f normal, float low, float high, TextureAtlasSprite[] paint) {
        float[][] c = {{0, 0, o[0]}, {1, 0, o[1]}, {1, 1, o[2]}, {0, 1, o[3]}};
        boolean inside = true;
        for (float[] p : c) inside &= p[2] >= low && p[2] <= high;
        if (inside) {
            face(quads, face, List.of(c), normal, paint);
            return;
        }
        for (int[] t : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
            List<float[]> poly = clip(clip(List.of(c[t[0]], c[t[1]], c[t[2]]), low - BRIM, 1), high + BRIM, -1);
            if (poly.size() >= 3 && !sliver(poly)) face(quads, face, poly, normal, paint);
        }
    }

    /** Un hilo mas fino que un pixel de la textura: no tapa nada y se ve como una raya en el aire. */
    private static boolean sliver(List<float[]> poly) {
        float area = 0, far = 0;
        for (int k = 0; k < poly.size(); k++) {
            float[] a = poly.get(k), b = poly.get((k + 1) % poly.size());
            area += a[0] * b[1] - a[1] * b[0];
            for (float[] p : poly) far = Math.max(far, Math.abs(p[0] - a[0]) + Math.abs(p[1] - a[1]));
        }
        return Math.abs(area) < 0.02f * far;
    }

    /** Se queda con lo que esta a ese lado de la altura: por encima si sign es 1. */
    private static List<float[]> clip(List<float[]> poly, float level, int sign) {
        List<float[]> out = new ArrayList<>();
        for (int k = 0; k < poly.size(); k++) {
            float[] a = poly.get(k), b = poly.get((k + 1) % poly.size());
            float da = sign * (a[2] - level), db = sign * (b[2] - level);
            if (da >= 0) out.add(a);
            if (da > 0 && db < 0 || da < 0 && db > 0) {
                float t = da / (da - db);
                out.add(new float[]{a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]), level});
            }
        }
        return out;
    }

    /** La luz de Minecraft cambia de golpe de una cara a otra; aqui va con lo que mira la chapa. Las cuestas suaves, con el tono de la cara: asi casan con los cubos de al lado. */
    static float light(Vector3f normal, Direction face) {
        float light = normal.x * normal.x * 0.6f + normal.z * normal.z * 0.8f + normal.y * normal.y * (normal.y < 0 ? 0.5f : 1);
        float side = Math.abs(normal.dot(face.getStepX(), face.getStepY(), face.getStepZ())), plain = face.getAxis() == Direction.Axis.X ? 0.6f : face.getAxis() == Direction.Axis.Z ? 0.8f : face == Direction.UP ? 1 : 0.5f;
        float mix = clamp((side - 0.72f) / 0.18f);
        return light + (plain - light) * mix * mix * (3 - 2 * mix);
    }

    private static void face(List<BakedQuad> quads, Direction face, List<float[]> poly, Vector3f normal, TextureAtlasSprite[] paint) {
        int n = poly.size();
        boolean lying = face.getAxis() != Direction.Axis.Y && Math.abs(normal.y) > 0.75f;
        // Y donde se cierra de golpe, como en la punta de una chimenea ovalada, mira hacia delante o hacia atras.
        Direction front = ahead(face);
        float facing = normal.dot(front.getStepX(), front.getStepY(), front.getStepZ());
        boolean across = !lying && face.getAxis() != Direction.Axis.Y && Math.abs(facing) > 0.75f;
        Direction look = lying ? normal.y < 0 ? Direction.DOWN : Direction.UP : across ? facing < 0 ? front.getOpposite() : front : face;
        float light = light(normal, face);
        for (int k = 1; k + 1 < n; k += 2) {
            float[][] c = {poly.get(0), poly.get(k), poly.get(k + 1), poly.get(Math.min(k + 2, n - 1))};
            Vector3f[] p = new Vector3f[4];
            float[][] uv = new float[4][];
            for (int i = 0; i < 4; i++) {
                p[i] = at(face, brim(c[i][0]), brim(c[i][1]), c[i][2]);
                uv[i] = lying ? new float[]{clamp(p[i].x), clamp(1 - p[i].z)} : across ? new float[]{clamp(face.getAxis() == Direction.Axis.X ? p[i].x : p[i].z), c[i][1]} : new float[]{c[i][0], c[i][1]};
            }
            quads.add(quad(p, uv, look, paint[lying ? 1 : across ? 2 : 0], 0, -1, 0, normal, light));
        }
    }

    /** Cada plancha monta un pelo sobre la de al lado: con los bordes a la par, por el redondeo se colaba la luz entre una y otra. */
    private static float brim(float k) {
        return k <= 0 ? k - BRIM : k >= 1 ? k + BRIM : k;
    }

    private static final float BRIM = 0.004f;

    private static Direction ahead(Direction face) {
        return face.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first) {
        return quad(p, uv, look, sprite, first, -1, 0, null, 1);
    }

    /** normal, hacia donde mira de verdad, o null para sacarla de las esquinas y dejar la luz de siempre. */
    static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first, int color, int tint, @Nullable Vector3f normal, float light) {
        Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
        boolean back = normal != null ? n.dot(normal) < 0 : n.dot(look.getStepX(), look.getStepY(), look.getStepZ()) < 0;
        if (normal != null) n.set(normal);
        else n.normalize(back ? -1 : 1);
        // Con shaders la luz la pone el paquete: si ademas la llevara puesta, estas chapas saldrian mas oscuras que los cubos de al lado.
        boolean lit = normal != null && Shaders.on();
        if (normal != null && !lit) {
            int r = Math.round((color >> 16 & 255) * light), g = Math.round((color >> 8 & 255) * light), b = Math.round((color & 255) * light);
            color = color & 0xFF000000 | r << 16 | g << 8 | b;
        }
        QuadBakingVertexConsumer out = new QuadBakingVertexConsumer();
        out.setSprite(sprite);
        out.setDirection(look);
        out.setShade(normal == null || lit);
        out.setTintIndex(tint);
        out.setHasAmbientOcclusion(normal == null);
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
