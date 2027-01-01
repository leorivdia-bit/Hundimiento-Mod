package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.FittingBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static com.leorivdia.hundimiento.client.Shape3.at;

/** Manguerotes, bitas, la cofa y las helices: cada una con las medidas de las del Titanic. */
final class FittingModel extends BakedModelWrapper<BakedModel> {
    private final Map<Direction, List<BakedQuad>> made = new EnumMap<>(Direction.class);

    FittingModel(BakedModel plain, FittingBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Shape3 s = new Shape3(sprites.apply(ShapedModel.BLANK), d);
            switch (block.kind) {
                case COWL -> cowl(s, block.paint);
                case BOLLARD -> bollard(s, block.paint);
                case CABLE -> cable(s, block.paint);
                case CAPSTAN -> capstan(s, block.paint);
                case WINDLASS -> windlass(s, block.paint);
                case NEST -> nest(s, block.paint);
                case SCREW_3 -> screw(s, block.paint, 3, 3.58, 0.52, 4.9);
                case SCREW_4 -> screw(s, block.paint, 4, 2.55, 0.50, 4.0);
            }
            made.put(d, List.copyOf(s.out));
        }
    }

    /** El tubo sube, se dobla y se abre en campana. Por dentro iba pintado de rojo. */
    private static void cowl(Shape3 s, int paint) {
        int n = 11;
        Vector3f[] path = new Vector3f[n];
        float[] r = new float[n], in = new float[n];
        path[0] = at(0.5, 0, 0.5);
        path[1] = at(0.5, 0.95, 0.5);
        r[0] = r[1] = 0.25f;
        for (int k = 2; k < 9; k++) {
            double a = Math.PI / 2 * (k - 1) / 7;
            path[k] = at(0.5, 0.95 + 0.42 * Math.sin(a), 0.5 - 0.42 * (1 - Math.cos(a)));
            r[k] = (float) (0.25 + 0.10 * a);
        }
        path[9] = at(0.5, 1.37, -0.08);
        path[10] = at(0.5, 1.37, -0.22);
        r[9] = 0.47f;
        r[10] = 0.53f;
        for (int k = 0; k < n; k++) in[k] = r[k] - 0.03f;
        s.tube(path, r, 14, paint, false);
        s.tube(java.util.Arrays.copyOfRange(path, 5, n), java.util.Arrays.copyOfRange(in, 5, n), 14, 0x93352A, true);
        // El canto de la boca, y el collarin del pie.
        s.tube(new Vector3f[]{at(0.5, 1.37, -0.18), at(0.5, 1.37, -0.235), at(0.5, 1.37, -0.235)}, new float[]{0.545f, 0.55f, 0.50f}, 14, paint, false);
        s.tube(new Vector3f[]{at(0.5, 0, 0.5), at(0.5, 0.10, 0.5), at(0.5, 0.11, 0.5)}, new float[]{0.33f, 0.33f, 0.24f}, 14, paint, false);
    }

    private static void bollard(Shape3 s, int paint) {
        box(s, 0.02, 0, 0.27, 0.98, 0.09, 0.73, paint);
        for (double x : new double[]{0.26, 0.74}) {
            s.tube(new Vector3f[]{at(x, 0.08, 0.5), at(x, 0.60, 0.5)}, new float[]{0.145f, 0.135f}, 12, paint, false);
            s.tube(new Vector3f[]{at(x, 0.58, 0.5), at(x, 0.61, 0.5), at(x, 0.68, 0.5), at(x, 0.71, 0.5)}, new float[]{0.135f, 0.19f, 0.19f, 0.13f}, 12, paint, false);
            s.disc(at(x, 0.71, 0.5), at(0, 1, 0), 0.13f, 12, paint);
        }
    }

    private static final int BRASS = 0xB08A4A;

    /** Un tambor de cintura estrecha con sus costillas, que gira de pie, y la tapa de bronce. */
    private static void capstan(Shape3 s, int paint) {
        s.tube(new Vector3f[]{at(0.5, 0, 0.5), at(0.5, 0.14, 0.5), at(0.5, 0.16, 0.5)}, new float[]{0.48f, 0.46f, 0.36f}, 20, paint, false);
        s.disc(at(0.5, 0.15, 0.5), at(0, 1, 0), 0.47f, 20, paint);
        double[] y = {0.14, 0.24, 0.42, 0.62, 0.78, 0.84, 0.95, 1.0}, r = {0.36, 0.29, 0.25, 0.27, 0.35, 0.43, 0.43, 0.36};
        Vector3f[] path = new Vector3f[y.length];
        float[] round = new float[y.length];
        for (int k = 0; k < y.length; k++) {
            path[k] = at(0.5, y[k], 0.5);
            round[k] = (float) r[k];
        }
        s.tube(path, round, 20, paint, false);
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k, c = Math.cos(a), d = Math.sin(a);
            Vector3f[] rib = new Vector3f[5];
            float[] thin = new float[5];
            for (int i = 0; i < 5; i++) {
                rib[i] = at(0.5 + c * (r[i] + 0.015), y[i] + (i == 0 ? 0.02 : 0), 0.5 + d * (r[i] + 0.015));
                thin[i] = 0.035f;
            }
            s.tube(rib, thin, 5, paint, false);
        }
        s.disc(at(0.5, 1.0, 0.5), at(0, 1, 0), 0.36f, 20, paint);
        s.tube(new Vector3f[]{at(0.5, 1.0, 0.5), at(0.5, 1.03, 0.5)}, new float[]{0.24f, 0.22f}, 16, BRASS, false);
        s.disc(at(0.5, 1.03, 0.5), at(0, 1, 0), 0.22f, 16, BRASS);
    }

    /** Eslabones con contrete, uno tumbado y otro de canto. */
    private static void cable(Shape3 s, int paint) {
        int links = 4, n = 10;
        for (int k = 0; k < links; k++) {
            boolean flat = k % 2 == 0;
            double z = (k + 0.5) / links, y = flat ? 0.05 : 0.11;
            Vector3f[] ring = new Vector3f[n + 1];
            float[] r = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                double a = 2 * Math.PI * i / n, across = 0.105 * Math.sin(a), along = 0.165 * Math.cos(a);
                ring[i] = flat ? at(0.5 + across, y, z + along) : at(0.5, y + across, z + along);
                r[i] = 0.038f;
            }
            s.tube(ring, r, 5, paint, false);
            s.tube(new Vector3f[]{flat ? at(0.4, y, z) : at(0.5, y - 0.1, z), flat ? at(0.6, y, z) : at(0.5, y + 0.1, z)}, new float[]{0.03f, 0.03f}, 5, paint, false);
        }
    }

    /** El barboten: ancho y bajo, con la garganta en la que encajan los eslabones y el freno alrededor. */
    private static void windlass(Shape3 s, int paint) {
        s.tube(new Vector3f[]{at(0.5, 0, 0.5), at(0.5, 0.1, 0.5)}, new float[]{0.95f, 0.93f}, 24, paint, false);
        s.disc(at(0.5, 0.1, 0.5), at(0, 1, 0), 0.93f, 24, paint);
        double[] y = {0.1, 0.2, 0.22, 0.34, 0.46, 0.48, 0.60, 0.62, 0.70, 0.78}, r = {0.66, 0.66, 0.78, 0.60, 0.78, 0.84, 0.84, 0.74, 0.70, 0.46};
        Vector3f[] path = new Vector3f[y.length];
        float[] round = new float[y.length];
        for (int k = 0; k < y.length; k++) {
            path[k] = at(0.5, y[k], 0.5);
            round[k] = (float) r[k];
        }
        s.tube(path, round, 24, paint, false);
        s.disc(at(0.5, 0.78, 0.5), at(0, 1, 0), 0.46f, 24, paint);
        s.tube(new Vector3f[]{at(0.5, 0.78, 0.5), at(0.5, 0.86, 0.5)}, new float[]{0.20f, 0.17f}, 14, BRASS, false);
        s.disc(at(0.5, 0.86, 0.5), at(0, 1, 0), 0.17f, 14, BRASS);
    }

    private static void box(Shape3 s, double x0, double y0, double z0, double x1, double y1, double z1, int c) {
        s.face(at(x0, y0, z0), at(x1, y0, z0), at(x1, y1, z0), at(x0, y1, z0), at(0, 0, -1), c);
        s.face(at(x0, y0, z1), at(x1, y0, z1), at(x1, y1, z1), at(x0, y1, z1), at(0, 0, 1), c);
        s.face(at(x0, y0, z0), at(x0, y0, z1), at(x0, y1, z1), at(x0, y1, z0), at(-1, 0, 0), c);
        s.face(at(x1, y0, z0), at(x1, y0, z1), at(x1, y1, z1), at(x1, y1, z0), at(1, 0, 0), c);
        s.face(at(x0, y1, z0), at(x1, y1, z0), at(x1, y1, z1), at(x0, y1, z1), at(0, 1, 0), c);
        s.face(at(x0, y0, z0), at(x1, y0, z0), at(x1, y0, z1), at(x0, y0, z1), at(0, -1, 0), c);
    }

    /** Un cubo de chapa abierto por arriba, de metro y medio de ancho, con su pasamanos. El palo queda detras, pegado. */
    private static void nest(Shape3 s, int paint) {
        double z = 0.42;
        s.tube(new Vector3f[]{at(0.5, 0, z), at(0.5, 1.12, z)}, new float[]{0.70f, 0.76f}, 18, paint, false);
        s.tube(new Vector3f[]{at(0.5, 0.06, z), at(0.5, 1.12, z)}, new float[]{0.66f, 0.72f}, 18, paint, true);
        s.disc(at(0.5, 0.06, z), at(0, 1, 0), 0.68f, 18, 0x9C7650);
        s.disc(at(0.5, 0, z), at(0, -1, 0), 0.70f, 18, paint);
        s.tube(new Vector3f[]{at(0.5, 1.09, z), at(0.5, 1.10, z), at(0.5, 1.16, z), at(0.5, 1.165, z)}, new float[]{0.76f, 0.79f, 0.79f, 0.71f}, 18, paint, false);
        // Las escuadras que la sujetan al palo.
        s.tube(new Vector3f[]{at(0.5, -0.55, 1.05), at(0.5, 0, z + 0.1)}, new float[]{0.06f, 0.09f}, 6, paint, false);
    }

    /**
     * Una helice: el nucleo con su caperuza y las palas, que son un trozo de tornillo: cuanto mas cerca del eje, mas giradas. Las laterales del Titanic tenian tres palas y 7,16 m de diametro, y la
     * central cuatro y 5 m.
     */
    private static void screw(Shape3 s, int paint, int blades, double big, double hub, double pitch) {
        Vector3f[] axis = {at(0.5, 0.5, 1.15), at(0.5, 0.5, 0.95), at(0.5, 0.5, 0.15), at(0.5, 0.5, -0.15), at(0.5, 0.5, -0.42), at(0.5, 0.5, -0.55)};
        float h = (float) hub;
        s.tube(axis, new float[]{h * 0.72f, h * 0.98f, h, h * 0.86f, h * 0.45f, h * 0.05f}, 16, paint, false);
        s.disc(axis[0], at(0, 0, 1), h * 0.72f, 16, paint);
        int rows = 9;
        for (int b = 0; b < blades; b++) {
            double base = 2 * Math.PI * b / blades + Math.PI / 2;
            Vector3f[][] p = new Vector3f[rows][4];
            for (int i = 0; i < rows; i++) {
                double t = (double) i / (rows - 1), r = hub * 0.8 + (big - hub * 0.8) * t, turn = Math.atan(pitch / (2 * Math.PI * r));
                // Ancha por el medio y redonda en la punta.
                double wide = big * (0.30 + 0.62 * Math.pow(Math.sin(Math.PI * Math.min(1, 0.12 + 0.88 * t * 0.92)), 0.8)) * (t > 0.93 ? 0.55 : 1) * 0.5, thick = 0.11 * (1 - t) + 0.025;
                for (int e = 0; e < 2; e++) {
                    double w = (e == 0 ? -1 : 1) * wide * 0.5, along = w * Math.cos(turn), deep = w * Math.sin(turn), a = base + along / r;
                    p[i][e] = at(0.5 + r * Math.cos(a), 0.5 + r * Math.sin(a), 0.5 + deep);
                }
                // La cresta de cada cara: la pala es mas gruesa por el centro.
                p[i][2] = at(0.5 + r * Math.cos(base), 0.5 + r * Math.sin(base), 0.5 - thick);
                p[i][3] = at(0.5 + r * Math.cos(base), 0.5 + r * Math.sin(base), 0.5 + thick);
            }
            for (int i = 0; i + 1 < rows; i++) for (int f = 2; f < 4; f++) for (int e = 0; e < 2; e++) {
                Vector3f a = p[i][e], m = p[i][f], n = p[i + 1][f], c = p[i + 1][e], nrm = new Vector3f(n).sub(a).cross(new Vector3f(c).sub(m));
                if (nrm.z > 0 != (f == 3)) nrm.negate();
                s.face(new Vector3f(a), new Vector3f(m), new Vector3f(n), new Vector3f(c), nrm, paint);
            }
        }
    }

    private static final net.neoforged.neoforge.client.model.data.ModelProperty<float[]> LIFT = new net.neoforged.neoforge.client.model.data.ModelProperty<>();

    /** La pieza sube entera con la cubierta en la que esta. */
    @Override
    public ModelData getModelData(net.minecraft.world.level.BlockAndTintGetter level, net.minecraft.core.BlockPos pos, BlockState state, ModelData data) {
        Loft.Hull h = Loft.hull(pos);
        float l = Loft.lift(h, pos, 0.5, 0, 0.5);
        return Math.abs(l) < 0.002f ? data : data.derive().with(LIFT, new float[]{l, l, l, l, 0}).build();
    }

    /** Las piezas grandes, como las helices, se encogen para que quepan en la casilla. */
    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose, boolean left) {
        super.applyTransform(context, pose, left);
        float most = 0.5f;
        for (BakedQuad q : made.get(Direction.NORTH)) {
            int[] v = q.getVertices();
            for (int k = 0, stride = v.length / 4; k < 4; k++) for (int a = 0; a < 3; a++) most = Math.max(most, Math.abs(Float.intBitsToFloat(v[k * stride + a]) - 0.5f));
        }
        pose.scale(0.5f / most, 0.5f / most, 0.5f / most);
        return this;
    }

    @Override
    public List<BakedModel> getRenderPasses(net.minecraft.world.item.ItemStack stack, boolean fabulous) {
        return List.of(this);
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        return side != null ? List.of() : HullModel.lifted(made.get(state == null ? Direction.NORTH : state.getValue(FittingBlock.FACING)), data.get(LIFT));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
