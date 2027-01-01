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
    /** Donde esta, por donde pasa la superficie en sus cuatro esquinas (en cuartos, contados desde el fondo de la celda: puede caer fuera de ella) y que cantos dan al aire. */
    private record Place(BlockPos pos, int a, int b, int c, int d, int bare, int ramp) {
    }

    private static final ModelProperty<Place> WHERE = new ModelProperty<>();
    private final TextureAtlasSprite[] art = new TextureAtlasSprite[8 * HullModel.PIECES];
    /** Un dibujo liso y blanco, para pintar encima lo que haga falta. */
    static final Material BLANK = new Material(TextureAtlas.LOCATION_BLOCKS, net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/white_concrete"));
    private final com.leorivdia.hundimiento.plate.HullBlock.Mark mark;
    private final TextureAtlasSprite blank;
    private record Look(long shape, int ramp) {
    }

    private final Map<Look, List<BakedQuad>> ready = new ConcurrentHashMap<>();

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
        BlockPos behind = pos.relative(face.getOpposite());
        BlockState back = level.getBlockState(behind);
        if (!back.isSolidRender(level, behind) && !(back.getBlock() instanceof ShapedPlate)) bare |= 16;
        return data.derive().with(WHERE, new Place(pos.immutable(), reach(level, pos, state, face, 0), reach(level, pos, state, face, 1), reach(level, pos, state, face, 2), reach(level, pos, state, face, 3), bare, mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.STRIPE ? ramp(level, pos, face) : LEVEL)).build();
    }

    /**
     * Por donde pasa la superficie en esa esquina. Cada plancha solo guarda el trozo que le cabe; si ahi esta vacia o llena, la superficie sigue en la de dentro o en la de fuera, y
     * hay que ir a mirarlo: asi todas dibujan trozos de la misma chapa, y no cada una la suya.
     */
    private static int reach(BlockAndTintGetter level, BlockPos pos, BlockState state, Direction face, int corner) {
        int v = value(state, corner), off = 0;
        if (v > 0 && v < ShapedPlate.FULL) return v;
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int k = 0; k < 14; k++) {
            at.move(v == 0 ? face.getOpposite() : face);
            BlockState s = level.getBlockState(at);
            if (!(s.getBlock() instanceof ShapedPlate) || s.getValue(ShapedPlate.FACING) != face) return v == 0 ? off : off + ShapedPlate.FULL;
            off += v == 0 ? -ShapedPlate.FULL : ShapedPlate.FULL;
            int w = value(s, corner);
            if (v == 0 ? w > 0 : w < ShapedPlate.FULL) return off + w;
        }
        return v == 0 ? off : off + ShapedPlate.FULL;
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
        int piece = place == null ? 4 : HullModel.piece(place.pos, face, true, true), flat = place == null ? 4 : HullModel.piece(place.pos, Direction.DOWN, true, true),
                end = place == null ? 4 : HullModel.piece(place.pos, ahead(face), true, true), bare = place == null ? 31 : place.bare;
        int[] q = place == null ? new int[]{value(state, 0), value(state, 1), value(state, 2), value(state, 3)} : new int[]{place.a, place.b, place.c, place.d};
        int ramp = place == null ? LEVEL : place.ramp;
        // Siete bits por esquina, para cada una de las cuatro; luego la cara, los cantos y los dos trozos de dibujo.
        long key = 0;
        for (int v : q) key = key << 7 | v + 60;
        key = ((key << 3 | face.ordinal()) << 5 | bare) << 24 | (long) end << 16 | (long) piece << 8 | flat;
        return ready.computeIfAbsent(new Look(key, ramp), k -> bake(q, face, new TextureAtlasSprite[]{art[piece], art[flat], art[end]}, bare, ramp, mark, new TextureAtlasSprite[]{blank, blank, blank}));
    }

    private static Vector3f at(Direction face, float u, float v, float out) {
        float w = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : 1 - out;
        return switch (face.getAxis()) {
            case X -> new Vector3f(w, v, u);
            case Y -> new Vector3f(u, w, v);
            case Z -> new Vector3f(u, v, w);
        };
    }

    private static List<BakedQuad> bake(int[] q, Direction face, TextureAtlasSprite[] paint, int bare, int ramp, com.leorivdia.hundimiento.plate.HullBlock.Mark mark, TextureAtlasSprite[] blank) {
        List<BakedQuad> quads = new ArrayList<>();
        float[] o = {q[0] / 4f, q[1] / 4f, q[2] / 4f, q[3] / 4f};
        sheet(quads, face, o, 0, 0, 1, 1, 0, paint, -1, 0);
        float middle = (o[0] + o[1] + o[2] + o[3]) / 4, steep = Math.abs(o[0] + o[1] - o[2] - o[3]) / 2;
        if (face.getAxis() != Direction.Axis.Y && steep < 1.5f) {
            if (mark != com.leorivdia.hundimiento.plate.HullBlock.Mark.NONE && middle >= 0 && middle <= 1) quads.addAll(over(mark, face, o, ramp, blank[0]));
        }
        float[][] c = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        float[] in = new float[4];
        for (int k = 0; k < 4; k++) in[k] = Math.max(0, Math.min(1, o[k]));
        int[][] ends = {{0, 3}, {1, 2}, {0, 1}, {3, 2}};
        for (int k = 0; k < 4; k++) {
            int a = ends[k][0], b = ends[k][1];
            if ((bare >> k & 1) == 0 || in[a] + in[b] == 0) continue;
            Vector3f[] p = {at(face, c[a][0], c[a][1], 0), at(face, c[b][0], c[b][1], 0), at(face, c[b][0], c[b][1], in[b]), at(face, c[a][0], c[a][1], in[a])};
            quads.add(quad(p, new float[][]{{0, 0}, {1, 0}, {1, in[b]}, {0, in[a]}}, edge(face, k), paint[0], 0));
        }
        if ((bare & 16) != 0) quads.add(quad(new Vector3f[]{at(face, 0, 0, 0), at(face, 1, 0, 0), at(face, 1, 1, 0), at(face, 0, 1, 0)}, c, face.getOpposite(), paint[0], 0));
        return List.copyOf(quads);
    }

    private static final int GOLD = 0xFFE8B848, ABOVE = 0xFFF2F1EC, BELOW = 0xFF26272B;
    /** Altura del centro del filete en su bloque, y lo que tiene de ancho. */
    private static final float LINE = 0.77f, WIDE = 0.15f;

    /** Lo que tarda el filete en subir o bajar un bloque por cada lado del escalon. Dos veces esto es lo mas lejos que se puede mirar: un trozo de mundo entero. */
    private static final int EASE = 8;
    /** Recto: ver ramp. */
    static final int LEVEL = 8 * 18;

    /**
     * La altura del filete por los dos lados del bloque, en dieciseisavos contados desde la suya: la del principio de la cara mas 17 veces la del final, cada una de 0 a 16. En un
     * barco la linea de la cubierta sube hacia las puntas en una curva suave, y los bloques la suben a saltos: el salto se reparte entre los bloques que hay hasta el siguiente.
     */
    static int ramp(BlockAndTintGetter level, BlockPos pos, Direction face) {
        int[] far = new int[2], step = new int[2];
        for (int side = 0; side < 2; side++) {
            BlockPos at = pos;
            Direction way = Direction.fromAxisAndDirection(ShapedPlate.u(face), side == 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            far[side] = 2 * EASE;
            for (int k = 1; k <= 2 * EASE; k++) {
                BlockPos beside = at.relative(way), next = striped(level, beside, face);
                if (next == null) {
                    step[side] = striped(level, beside.above(), face) != null ? 1 : striped(level, beside.below(), face) != null ? -1 : 0;
                    far[side] = k - 1;
                    break;
                }
                at = next;
            }
        }
        // Los bloques que hay de un salto al otro, con este; si en uno de los lados no hay salto, como si estuviera lejos.
        int run = far[0] + far[1] + 1;
        double ease = step[0] != 0 && step[1] != 0 ? Math.min(EASE, run / 2.0) : Math.min(EASE, run);
        return height(far, step, ease, 0) + 17 * height(far, step, ease, 1);
    }

    private static int height(int[] far, int[] step, double ease, int end) {
        double low = far[0] + end, high = far[1] + 1 - end;
        return 8 + (int) Math.round(8 * (step[0] * Math.max(0, 1 - low / ease) + step[1] * Math.max(0, 1 - high / ease)));
    }

    /** El filete que hay ahi, o null. Mira tambien un bloque hacia dentro y otro hacia fuera: en la curva, el vecino no cae en la misma fila. */
    private static @Nullable BlockPos striped(BlockAndTintGetter level, BlockPos pos, Direction face) {
        for (int k = 0; k < 3; k++) {
            BlockPos at = k == 0 ? pos : pos.relative(face, k == 1 ? 1 : -1);
            if (level.getBlockState(at).getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h && h.mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.STRIPE) return at;
        }
        return null;
    }

    /** El trozo de la superficie que pasa por dentro de la celda, entre esos dos puntos de la cara. Lo que se sale por dentro o por fuera lo dibuja la plancha de al lado. */
    private static void sheet(List<BakedQuad> quads, Direction face, float[] o, float u0, float v0, float u1, float v1, float lift, TextureAtlasSprite[] paint, int color, int tint) {
        float[][] c = {{u0, v0, 0}, {u1, v0, 0}, {u1, v1, 0}, {u0, v1, 0}};
        for (float[] p : c) p[2] = o[0] * (1 - p[0]) * (1 - p[1]) + o[1] * p[0] * (1 - p[1]) + o[2] * p[0] * p[1] + o[3] * (1 - p[0]) * p[1];
        boolean inside = true;
        for (float[] p : c) inside &= p[2] >= 0 && p[2] <= 1;
        // Plana y entera en la celda: un solo cuadro. Si no, dos triangulos, por la diagonal que menos dobla, recortados.
        if (inside && Math.abs(c[0][2] + c[2][2] - c[1][2] - c[3][2]) < 1e-4f) {
            face(quads, face, List.of(c), lift, paint, color, tint);
            return;
        }
        boolean other = Math.abs(c[0][2] - c[2][2]) > Math.abs(c[1][2] - c[3][2]);
        int[][] tri = other ? new int[][]{{0, 1, 3}, {1, 2, 3}} : new int[][]{{0, 1, 2}, {0, 2, 3}};
        for (int[] t : tri) {
            List<float[]> poly = clip(clip(List.of(c[t[0]], c[t[1]], c[t[2]]), 0, 1), 1, -1);
            if (poly.size() >= 3) face(quads, face, poly, lift, paint, color, tint);
        }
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

    private static void face(List<BakedQuad> quads, Direction face, List<float[]> poly, float lift, TextureAtlasSprite[] paint, int color, int tint) {
        int n = poly.size();
        Vector3f normal = new Vector3f();
        for (int k = 0; k < n; k++) {
            Vector3f p = at(face, poly.get(k)[0], poly.get(k)[1], poly.get(k)[2]), r = at(face, poly.get((k + 1) % n)[0], poly.get((k + 1) % n)[1], poly.get((k + 1) % n)[2]);
            normal.add((p.y - r.y) * (p.z + r.z), (p.z - r.z) * (p.x + r.x), (p.x - r.x) * (p.y + r.y));
        }
        if (normal.lengthSquared() < 1e-10f) return;
        normal.normalize();
        if (normal.dot(face.getStepX(), face.getStepY(), face.getStepZ()) < 0) normal.negate();
        boolean lying = face.getAxis() != Direction.Axis.Y && Math.abs(normal.y) > 0.75f;
        // Y donde se cierra de golpe, como en la punta de una chimenea ovalada, mira hacia delante o hacia atras.
        Direction front = ahead(face);
        float facing = normal.dot(front.getStepX(), front.getStepY(), front.getStepZ());
        boolean across = !lying && face.getAxis() != Direction.Axis.Y && Math.abs(facing) > 0.75f;
        Direction look = lying ? normal.y < 0 ? Direction.DOWN : Direction.UP : across ? facing < 0 ? front.getOpposite() : front : face;
        // La luz de Minecraft cambia de golpe de una cara a otra; aqui va con lo que mira la chapa.
        float light = normal.x * normal.x * 0.6f + normal.z * normal.z * 0.8f + normal.y * normal.y * (normal.y < 0 ? 0.5f : 1);
        // Las cuestas suaves van con el tono de la cara: entre una plancha y otra cambia un poco la inclinacion, y en blanco se veria a rayas.
        float side = Math.abs(normal.dot(face.getStepX(), face.getStepY(), face.getStepZ())), plain = face.getAxis() == Direction.Axis.X ? 0.6f : face.getAxis() == Direction.Axis.Z ? 0.8f : 0.5f;
        float mix = clamp((side - 0.72f) / 0.18f);
        light += (plain - light) * mix * mix * (3 - 2 * mix);
        for (int k = 1; k + 1 < n; k += 2) {
            float[][] c = {poly.get(0), poly.get(k), poly.get(k + 1), poly.get(Math.min(k + 2, n - 1))};
            Vector3f[] p = new Vector3f[4];
            float[][] uv = new float[4][];
            for (int i = 0; i < 4; i++) {
                p[i] = at(face, c[i][0], c[i][1], c[i][2]).add(normal.x * lift, normal.y * lift, normal.z * lift);
                uv[i] = lying ? new float[]{clamp(p[i].x), clamp(1 - p[i].z)} : across ? new float[]{clamp(face.getAxis() == Direction.Axis.X ? p[i].x : p[i].z), c[i][1]} : new float[]{c[i][0], c[i][1]};
            }
            quads.add(quad(p, uv, look, paint[lying ? 1 : across ? 2 : 0], 0, color, tint, normal, light));
        }
    }

    private static Direction ahead(Direction face) {
        return face.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Lo pintado encima de una cara que sale o[] en cada esquina: rectangulos lisos, de abajo arriba, cada uno un pelo por fuera del anterior. */
    static List<BakedQuad> over(com.leorivdia.hundimiento.plate.HullBlock.Mark mark, Direction face, float[] o, int ramp, TextureAtlasSprite blank) {
        List<BakedQuad> out = new ArrayList<>();
        if (mark == com.leorivdia.hundimiento.plate.HullBlock.Mark.STRIPE) {
            float l = LINE + (ramp % 17 - 8) / 16f, r = LINE + (ramp / 17 - 8) / 16f, t = WIDE / 2;
            strip(out, face, o, l - t, r - t, l + t, r + t, 0.008f, GOLD, blank);
            // Por encima va el blanco y por debajo el negro, aunque el escalon del bloque diga otra cosa.
            strip(out, face, o, l + t, r + t, Math.max(1, l + t), Math.max(1, r + t), 0.004f, ABOVE, blank);
            if (l - t > 1 || r - t > 1) strip(out, face, o, 1, 1, Math.max(1, l - t), Math.max(1, r - t), 0.005f, BELOW, blank);
            return out;
        }
        // El aro de bronce y el cristal: dos cruces de rectangulos hacen un circulo de pixeles.
        int brass = 0xFFB99A55, glass = 0xFF2C4250, shine = 0xFFA9C6D2;
        patch(out, face, o, 4, 6, 12, 12, 0.006f, brass, blank);
        patch(out, face, o, 5, 5, 11, 13, 0.0062f, brass, blank);
        patch(out, face, o, 5, 7, 11, 11, 0.010f, glass, blank);
        patch(out, face, o, 6, 6, 10, 12, 0.0102f, glass, blank);
        patch(out, face, o, 6, 9, 8, 11, 0.013f, shine, blank);
        return out;
    }

    /** Una banda de lado a lado, de l0 a l1 por el principio de la cara y de r0 a r1 por el final. */
    private static void strip(List<BakedQuad> out, Direction face, float[] o, float l0, float r0, float l1, float r1, float lift, int color, TextureAtlasSprite blank) {
        lay(out, face, o, new float[][]{{0, l0}, {1, r0}, {1, r1}, {0, l1}}, lift, color, blank);
    }

    /** Un rectangulo pegado a la cara, en dieciseisavos. */
    private static void patch(List<BakedQuad> out, Direction face, float[] o, float u0, float v0, float u1, float v1, float lift, int color, TextureAtlasSprite blank) {
        lay(out, face, o, new float[][]{{u0 / 16, v0 / 16}, {u1 / 16, v0 / 16}, {u1 / 16, v1 / 16}, {u0 / 16, v1 / 16}}, lift, color, blank);
    }

    /** Pega un poligono a la chapa: a cada lado de la diagonal sigue el triangulo que le toca, que es como esta dibujada. */
    private static void lay(List<BakedQuad> out, Direction face, float[] o, float[][] shape, float lift, int color, TextureAtlasSprite blank) {
        boolean flat = Math.abs(o[0] + o[2] - o[1] - o[3]) < 1e-4f, other = Math.abs(o[0] - o[2]) > Math.abs(o[1] - o[3]);
        for (int half = flat ? 1 : 0; half < 2; half++) {
            // Lo que queda a este lado: la diagonal es u = v, o u + v = 1.
            int sign = half == 0 ? -1 : 1;
            List<float[]> poly = new ArrayList<>();
            for (float[] p : shape) poly.add(new float[]{p[0], p[1], other ? p[0] + p[1] - 1 : p[0] - p[1]});
            if (!flat) poly = clip(poly, 0, sign);
            if (poly.size() < 3) continue;
            // El plano de ese triangulo, por su esquina y sus dos pendientes.
            float base, du, dv;
            if (other && half == 1) {
                du = o[2] - o[3];
                dv = o[2] - o[1];
                base = o[2] - du - dv;
            } else if (other) {
                du = o[1] - o[0];
                dv = o[3] - o[0];
                base = o[0];
            } else if (half == 1) {
                du = o[1] - o[0];
                dv = o[2] - o[1];
                base = o[0];
            } else {
                dv = o[3] - o[0];
                du = o[2] - o[3];
                base = o[0];
            }
            int n = poly.size();
            for (int k = 1; k + 1 < n; k += 2) {
                float[][] c = {poly.get(0), poly.get(k), poly.get(k + 1), poly.get(Math.min(k + 2, n - 1))};
                Vector3f[] p = new Vector3f[4];
                for (int i = 0; i < 4; i++) p[i] = at(face, c[i][0], c[i][1], base + du * c[i][0] + dv * c[i][1] + lift);
                out.add(quad(p, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, face, blank, 0, color, -1));
            }
        }
    }

    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first) {
        return quad(p, uv, look, sprite, first, -1, 0);
    }

    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first, int color, int tint) {
        return quad(p, uv, look, sprite, first, color, tint, null, 1);
    }

    /** normal, hacia donde mira de verdad, o null para sacarla de las esquinas y dejar la luz de siempre. */
    private static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first, int color, int tint, @Nullable Vector3f normal, float light) {
        Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
        boolean back = normal != null ? n.dot(normal) < 0 : n.dot(look.getStepX(), look.getStepY(), look.getStepZ()) < 0;
        if (normal != null) n.set(normal);
        else n.normalize(back ? -1 : 1);
        if (normal != null) {
            int r = Math.round((color >> 16 & 255) * light), g = Math.round((color >> 8 & 255) * light), b = Math.round((color & 255) * light);
            color = 0xFF000000 | r << 16 | g << 8 | b;
        }
        QuadBakingVertexConsumer out = new QuadBakingVertexConsumer();
        out.setSprite(sprite);
        out.setDirection(look);
        out.setShade(normal == null);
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
