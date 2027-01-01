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
                case CRANE -> crane(s, block.paint);
                case BOAT -> boat(s, block.paint);
                case DAVIT -> davit(s, block.paint);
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

    /**
     * Una grua electrica como las de los pozos del Titanic: la columna, la caseta que gira con el motor dentro, la pluma de dos vigas con sus travesanos, algo curvada en la punta, y los cables
     * que la sujetan desde lo alto de la caseta.
     */
    private static void crane(Shape3 s, int paint) {
        int dark = 0x3A3B3E, wood = 0x8A6A48;
        s.tube(new Vector3f[]{at(0.5, 0, 0.5), at(0.5, 0.12, 0.5), at(0.5, 0.121, 0.5)}, new float[]{0.72f, 0.72f, 0.5f}, 16, paint, false);
        s.tube(new Vector3f[]{at(0.5, 0.12, 0.5), at(0.5, 1.7, 0.5)}, new float[]{0.46f, 0.40f}, 16, paint, false);
        s.tube(new Vector3f[]{at(0.5, 1.62, 0.5), at(0.5, 1.7, 0.5), at(0.5, 1.78, 0.5), at(0.5, 1.781, 0.5)}, new float[]{0.40f, 0.85f, 0.85f, 0.4f}, 20, dark, false);
        // La caseta, con su ventana delante y el tejadillo.
        box(s, -0.15, 1.78, 0.25, 1.15, 3.2, 1.45, paint);
        box(s, -0.22, 3.2, 0.16, 1.22, 3.28, 1.52, wood);
        box(s, 0.62, 2.35, 0.235, 1.05, 2.95, 0.25, 0x2C3B46);
        box(s, 1.15, 2.2, 0.55, 1.165, 2.9, 1.15, 0x2C3B46);
        // La pluma.
        int n = 9;
        Vector3f[] l = new Vector3f[n], r = new Vector3f[n];
        float[] thick = new float[n];
        for (int k = 0; k < n; k++) {
            double t = k / (n - 1.0), z = 0.2 - 7.2 * t, y = 2.0 + 3.1 * t - 0.9 * t * t * t, half = 0.42 * (1 - t) + 0.09 * t;
            l[k] = at(0.5 - half, y, z);
            r[k] = at(0.5 + half, y, z);
            thick[k] = (float) (0.085 - 0.03 * t);
        }
        s.tube(l, thick, 6, paint, false);
        s.tube(r, thick, 6, paint, false);
        for (int k = 1; k < n - 1; k++) {
            s.tube(new Vector3f[]{new Vector3f(l[k]), new Vector3f(r[k])}, new float[]{0.035f, 0.035f}, 5, paint, false);
            s.tube(new Vector3f[]{new Vector3f(k % 2 == 0 ? l[k] : r[k]), new Vector3f(k % 2 == 0 ? r[k + 1] : l[k + 1])}, new float[]{0.028f, 0.028f}, 5, paint, false);
        }
        // La polea de la punta, los cables y el gancho trincado al pie.
        Vector3f tip = new Vector3f(l[n - 1]).add(r[n - 1]).mul(0.5f), top = at(0.5, 3.75, 0.95);
        s.tube(new Vector3f[]{at(0.36, tip.y, tip.z), at(0.64, tip.y, tip.z)}, new float[]{0.2f, 0.2f}, 12, dark, false);
        s.disc(at(0.36, tip.y, tip.z), at(-1, 0, 0), 0.2f, 12, dark);
        s.disc(at(0.64, tip.y, tip.z), at(1, 0, 0), 0.2f, 12, dark);
        s.tube(new Vector3f[]{at(0.5, 3.28, 0.95), at(0.5, 3.8, 0.95)}, new float[]{0.06f, 0.06f}, 6, dark, false);
        for (double x : new double[]{0.42, 0.58}) s.tube(new Vector3f[]{at(x, top.y, top.z), at(x, tip.y + 0.15, tip.z)}, new float[]{0.018f, 0.018f}, 4, dark, false);
        s.tube(new Vector3f[]{at(0.5, tip.y - 0.1, tip.z), at(0.5, tip.y - 1.5, tip.z)}, new float[]{0.016f, 0.016f}, 4, dark, false);
        s.tube(new Vector3f[]{at(0.5, tip.y - 1.45, tip.z), at(0.5, tip.y - 1.75, tip.z)}, new float[]{0.09f, 0.06f}, 8, dark, false);
    }

    /** El casco del bote: doble proa, con las tracas montadas una sobre otra; por encima, la lona tensa sobre el cintillo. */
    private static void boat(Shape3 s, int paint) {
        int rows = 12, planks = 6, rope = 0x9C7B52, cloth = 0xB9B4A4;
        double half = 4.55;
        Vector3f[][] p = new Vector3f[rows + 1][planks + 1];
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k <= rows; k++) for (int j = 0; j <= planks; j++) p[k][j] = hull(side, 2.0 * k / rows - 1, (double) j / planks, half);
            for (int k = 0; k < rows; k++) for (int j = 0; j < planks; j++) {
                // Cada tabla asoma por abajo sobre la anterior: un canto de sombra por traca.
                Vector3f a = p[k][j], b = p[k + 1][j], c = p[k + 1][j + 1], d = p[k][j + 1], n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
                if (n.x * side < 0) n.negate();
                if (n.length() < 1e-5f) continue;
                n.normalize();
                Vector3f o = new Vector3f(n).mul(0.035f), a1 = new Vector3f(a).add(o), b1 = new Vector3f(b).add(o);
                s.face(a1, b1, new Vector3f(c), new Vector3f(d), n, paint);
                s.face(new Vector3f(a), new Vector3f(b), new Vector3f(b1), new Vector3f(a1), at(0, -1, 0), 0xB9B7B0);
            }
            // El cintillo de la borda.
            Vector3f[] rail = new Vector3f[rows + 1];
            float[] r = new float[rows + 1];
            for (int k = 0; k <= rows; k++) {
                rail[k] = new Vector3f(p[k][planks]);
                r[k] = 0.05f;
            }
            s.tube(rail, r, 6, rope, false);
            // La lona, a dos aguas.
            for (int k = 0; k < rows; k++) {
                double t0 = 2.0 * k / rows - 1, t1 = 2.0 * (k + 1) / rows - 1;
                Vector3f a = new Vector3f(p[k][planks]), b = new Vector3f(p[k + 1][planks]), c = at(0.5, a.y * 0 + 1.62 + 0.10 * t1 * t1, 0.5 + half * 0.97 * t1), d = at(0.5, 1.62 + 0.10 * t0 * t0, 0.5 + half * 0.97 * t0);
                Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
                if (n.y < 0) n.negate();
                if (n.length() > 1e-5f) s.face(a, b, c, d, n, k % 2 == 0 ? cloth : 0xB1AC9C);
            }
        }
        // La quilla y los dos calzos en los que descansa.
        box(s, 0.45, 0.16, 0.5 - half * 0.8, 0.55, 0.30, 0.5 + half * 0.8, paint);
        for (double z : new double[]{-1.9, 2.9}) {
            box(s, -0.15, 0, z - 0.1, 1.15, 0.22, z + 0.1, rope);
            box(s, -0.25, 0.22, z - 0.1, 0.05, 0.50, z + 0.1, rope);
            box(s, 0.95, 0.22, z - 0.1, 1.25, 0.50, z + 0.1, rope);
        }
    }

    private static Vector3f hull(int side, double t, double v, double half) {
        double end = Math.pow(Math.abs(t), 2.6), wide = 1.36 * (1 - end) * Math.pow(Math.sin(Math.PI / 2 * Math.min(1, 0.10 + 0.9 * v)), 0.62), y = 0.24 + 1.10 * v + 0.38 * t * t * v + 0.10 * end * (1 - v);
        return at(0.5 + side * (0.03 + wide), y, 0.5 + half * t * (0.90 + 0.10 * v));
    }

    /** Un pescante: sube derecho desde la cubierta y se curva por encima del bote, con su motonera y el cabo. Mira hacia donde se curva. */
    private static void davit(Shape3 s, int paint) {
        int n = 14;
        Vector3f[] path = new Vector3f[n];
        float[] r = new float[n];
        for (int k = 0; k < n; k++) {
            double a = Math.max(0, k - 3) / (n - 4.0) * Math.PI * 0.52;
            path[k] = k < 4 ? at(0.5, 0.75 * k, 0.5) : at(0.5, 2.25 + 1.55 * Math.sin(a), 0.5 - 1.75 * (1 - Math.cos(a)));
            r[k] = (float) (0.105 - 0.045 * k / (n - 1));
        }
        s.tube(path, r, 8, paint, false);
        s.tube(new Vector3f[]{at(0.5, 0, 0.5), at(0.5, 0.16, 0.5), at(0.5, 0.17, 0.5)}, new float[]{0.24f, 0.24f, 0.1f}, 10, paint, false);
        Vector3f tip = path[n - 1];
        box(s, 0.42, tip.y - 0.34, tip.z - 0.05, 0.58, tip.y - 0.06, tip.z + 0.05, 0x8A6A48);
        for (double x : new double[]{0.45, 0.55}) s.tube(new Vector3f[]{at(x, tip.y - 0.3, tip.z), at(x, 1.72, tip.z)}, new float[]{0.014f, 0.014f}, 4, 0xB59C74, false);
        box(s, 0.43, 1.52, tip.z - 0.05, 0.57, 1.74, tip.z + 0.05, 0x8A6A48);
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
