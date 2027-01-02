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

    private static final int BRASS = 0xB08A4A, MOUTH = 0x8E3B2C;

    /** Un bulto de caras rectas, medido en pixeles de bloque, como los modelos del juego. */
    private static void px(Shape3 s, double x0, double y0, double z0, double x1, double y1, double z1, int c) {
        box(s, x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16, c);
    }

    private static int dim(int c, double k) {
        return (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
    }

    /** El tubo sube y acaba en una boca cuadrada, roja por dentro. */
    private static void cowl(Shape3 s, int paint) {
        px(s, 4, 0, 4, 12, 2, 12, dim(paint, 0.8));
        px(s, 5, 2, 5, 11, 9, 11, paint);
        px(s, 3, 8, 2, 13, 16, 12, paint);
        px(s, 2, 7, 0, 14, 9, 2, dim(paint, 0.88));
        px(s, 2, 15, 0, 14, 17, 2, dim(paint, 0.88));
        px(s, 2, 9, 0, 4, 15, 2, dim(paint, 0.88));
        px(s, 12, 9, 0, 14, 15, 2, dim(paint, 0.88));
        px(s, 4, 9, 1, 12, 15, 1.9, MOUTH);
    }

    private static void bollard(Shape3 s, int paint) {
        px(s, 0, 0, 5, 16, 2, 11, paint);
        for (int x = 2; x <= 10; x += 8) {
            px(s, x, 2, 6, x + 4, 11, 10, dim(paint, 1.25));
            px(s, x - 1, 11, 5, x + 5, 13, 11, paint);
        }
    }

    /** Un tambor de cintura estrecha con sus costillas y la tapa de bronce. */
    private static void capstan(Shape3 s, int paint) {
        px(s, 1, 0, 1, 15, 3, 15, paint);
        px(s, 4, 3, 4, 12, 12, 12, dim(paint, 1.15));
        px(s, 3, 3, 6, 13, 11, 10, paint);
        px(s, 6, 3, 3, 10, 11, 13, paint);
        px(s, 2, 12, 2, 14, 15, 14, dim(paint, 1.25));
        px(s, 5, 15, 5, 11, 16, 11, BRASS);
    }

    /** Eslabones: uno tumbado y otro de canto. */
    private static void cable(Shape3 s, int paint) {
        for (int k = 0; k < 2; k++) {
            int z = 8 * k;
            px(s, 5, 0, z, 7, 2, z + 6, paint);
            px(s, 9, 0, z, 11, 2, z + 6, paint);
            px(s, 7, 0, z, 9, 2, z + 1.5, paint);
            px(s, 7, 0, z + 4.5, 9, 2, z + 6, paint);
            px(s, 7, 0.5, z + 3.5, 9, 4.5, z + 10.5, dim(paint, 1.3));
        }
    }

    /** El barboten: ancho y bajo, con la garganta en la que encajan los eslabones. */
    private static void windlass(Shape3 s, int paint) {
        px(s, -3, 0, -3, 19, 2, 19, paint);
        px(s, -1, 2, -1, 17, 5, 17, dim(paint, 1.2));
        px(s, 2, 5, 2, 14, 8, 14, paint);
        px(s, -1, 8, -1, 17, 11, 17, dim(paint, 1.2));
        px(s, 3, 11, 3, 13, 13, 13, paint);
        px(s, 6, 13, 6, 10, 14, 10, BRASS);
    }

    private static void box(Shape3 s, double x0, double y0, double z0, double x1, double y1, double z1, int c) {
        s.face(at(x0, y0, z0), at(x1, y0, z0), at(x1, y1, z0), at(x0, y1, z0), at(0, 0, -1), c);
        s.face(at(x0, y0, z1), at(x1, y0, z1), at(x1, y1, z1), at(x0, y1, z1), at(0, 0, 1), c);
        s.face(at(x0, y0, z0), at(x0, y0, z1), at(x0, y1, z1), at(x0, y1, z0), at(-1, 0, 0), c);
        s.face(at(x1, y0, z0), at(x1, y0, z1), at(x1, y1, z1), at(x1, y1, z0), at(1, 0, 0), c);
        s.face(at(x0, y1, z0), at(x1, y1, z0), at(x1, y1, z1), at(x0, y1, z1), at(0, 1, 0), c);
        s.face(at(x0, y0, z0), at(x1, y0, z0), at(x1, y0, z1), at(x0, y0, z1), at(0, -1, 0), c);
    }

    /** La cofa: un cajon abierto por arriba, pegado a la cara del palo. */
    private static void nest(Shape3 s, int paint) {
        px(s, -1, 0, 1, 17, 2, 19, 0x8A6A48);
        px(s, -1, 2, 1, 17, 15, 3, paint);
        px(s, -1, 2, 3, 1, 15, 19, paint);
        px(s, 15, 2, 3, 17, 15, 19, paint);
        px(s, -2, 15, 0, 18, 16, 3, 0x8A6A48);
        px(s, -2, 15, 3, 1, 16, 19, 0x8A6A48);
        px(s, 15, 15, 3, 18, 16, 19, 0x8A6A48);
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
        return side != null ? List.of() : made.get(state == null ? Direction.NORTH : state.getValue(FittingBlock.FACING));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
