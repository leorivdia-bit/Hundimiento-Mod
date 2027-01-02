package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.PortBlock;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.List;

/** Un ojo de buey con su hueco de verdad, redondo como lo es lo redondo en este juego: a pixeles de dieciseisavo. La chapa agujereada, el aro de bronce, el tubo que la atraviesa y el cristal. */
final class PortLook {
    private static final float LIFT = 0.0625f, DEEP = 0.07f;
    private static final int BRASS = 0xFFC49A4E, DIM = 0xFF8A6A38,
            /** Por fuera el bronce lleva meses de mar: pardo y sin brillo. */
            OLD = 0xFFA58A58, OLD_DIM = 0xFF6E5A3A, GLASS = 0x70A9CBD6, SHARD = 0x96C4DEE6, TUBE = 0xFF8F8A7E;
    /**
     * Un hueco en la chapa, en rectangulos de pixeles, x0 y0 x1 y1: la chapa de alrededor, el marco, el hueco, lo que queda de cristal al romperse, las grietas y los brillos. outer y tunnel son
     * los cantos del marco y del hueco: x0 y0 x1 y1, y hacia donde mira cada uno, en x y en y.
     */
    private record Cut(int[][] plate, int[][] ring, int[][] hole, int[][] teeth, int[][] cracks, int[][] shine, int[][] outer, int[][] tunnel, int hinge, int out, int outDim, int in, int inDim, int pane) {
        Cut(int[][] plate, int[][] ring, int[][] hole, int[][] teeth, int[][] cracks, int[][] shine, int hinge, int out, int outDim, int in, int inDim, int pane) {
            this(plate, ring, hole, teeth, cracks, shine, edges(ring, hole), edges(hole, new int[0][]), hinge, out, outDim, in, inDim, pane);
        }
    }

    private static final Cut PORT = new Cut(new int[][]{{0, 0, 5, 16}, {11, 0, 16, 16}, {5, 0, 11, 5}, {5, 11, 11, 16}, {5, 5, 6, 6}, {10, 5, 11, 6}, {5, 10, 6, 11}, {10, 10, 11, 11}},
            new int[][]{{4, 6, 5, 10}, {11, 6, 12, 10}, {6, 4, 10, 5}, {6, 11, 10, 12}, {5, 5, 6, 6}, {10, 5, 11, 6}, {5, 10, 6, 11}, {10, 10, 11, 11}}, new int[][]{{5, 6, 11, 10}, {6, 5, 10, 6}, {6, 10, 10, 11}},
            new int[][]{{5, 9, 6, 10}, {6, 10, 8, 11}, {6, 9, 7, 10}, {10, 6, 11, 8}, {9, 5, 10, 6}, {5, 6, 6, 7}, {9, 10, 10, 11}},
            new int[][]{{7, 8, 9, 9}, {6, 9, 7, 10}, {9, 7, 10, 8}, {10, 6, 11, 7}, {7, 6, 8, 8}, {6, 5, 7, 6}, {8, 9, 9, 10}, {9, 10, 10, 11}, {5, 7, 6, 8}}, new int[0][], 4, OLD, OLD_DIM, BRASS, DIM, GLASS);
    /** La ventana de un salon: cuadrada, con su marco pintado y el cristal oscuro, que de dia refleja el cielo. */
    private static final Cut WINDOW = new Cut(new int[][]{{0, 0, 3, 16}, {13, 0, 16, 16}, {3, 0, 13, 3}, {3, 14, 13, 16}},
            new int[][]{{2, 2, 3, 15}, {13, 2, 14, 15}, {3, 2, 13, 3}, {3, 14, 13, 15}}, new int[][]{{3, 3, 13, 14}},
            new int[][]{{3, 3, 6, 4}, {3, 4, 4, 7}, {9, 3, 13, 4}, {12, 4, 13, 6}, {3, 12, 5, 14}, {5, 13, 7, 14}, {11, 13, 13, 14}, {12, 10, 13, 13}},
            new int[][]{{7, 8, 9, 9}, {6, 9, 7, 11}, {5, 11, 6, 13}, {4, 13, 5, 14}, {9, 9, 10, 11}, {10, 11, 12, 12}, {12, 12, 13, 13}, {9, 6, 10, 8}, {10, 4, 11, 6}, {6, 6, 7, 8}, {4, 5, 6, 6}, {3, 4, 4, 5}},
            new int[][]{{5, 9, 6, 10}, {6, 10, 7, 11}, {7, 11, 8, 12}, {8, 12, 9, 13}, {4, 8, 5, 9}, {8, 6, 9, 7}, {9, 7, 10, 8}, {10, 8, 11, 9}, {11, 9, 12, 10}}, 2, 0xFFFFF6E2, 0xFFB9AE98, 0xFF8A5E38, 0xFF5E3E24, 0xC8324A5C);

    private static Cut cut(boolean square) {
        return square ? WINDOW : PORT;
    }

    /** El contorno de una figura hecha de rectangulos, menos lo que linda con skip. */
    private static int[][] edges(int[][] shape, int[][] skip) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        int[][] way = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int[] r : shape) for (int[] w : way) {
            int from = -1, n = w[0] != 0 ? r[3] - r[1] : r[2] - r[0];
            for (int k = 0; k <= n; k++) {
                int x = w[0] != 0 ? w[0] < 0 ? r[0] - 1 : r[2] : r[0] + k, y = w[1] != 0 ? w[1] < 0 ? r[1] - 1 : r[3] : r[1] + k;
                boolean bare = k < n && !in(shape, x, y) && !in(skip, x, y);
                if (bare && from < 0) from = k;
                if (bare || from < 0) continue;
                int e = w[0] != 0 ? w[0] < 0 ? r[0] : r[2] : w[1] < 0 ? r[1] : r[3];
                out.add(w[0] != 0 ? new int[]{e, r[1] + from, e, r[1] + k, w[0], 0} : new int[]{r[0] + from, e, r[0] + k, e, 0, w[1]});
                from = -1;
            }
        }
        return out.toArray(new int[0][]);
    }

    private static boolean in(int[][] shape, int x, int y) {
        for (int[] r : shape) if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) return true;
        return false;
    }

    private PortLook() {
    }

    /** Una cara del bloque con sus cuatro esquinas en su sitio. u y v van de 0 a 1 por la cara, y w es lo que sale de ella. */
    record Sheet(Vector3f[] c, Vector3f out) {
        static Sheet flat(Direction face, float deep) {
            return new Sheet(new Vector3f[]{ShapedModel.at(face, 0, 0, deep), ShapedModel.at(face, 1, 0, deep), ShapedModel.at(face, 1, 1, deep), ShapedModel.at(face, 0, 1, deep)},
                    new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ()));
        }

        Vector3f at(float u, float v, float w) {
            Vector3f p = new Vector3f(out).mul(w);
            return p.add(new Vector3f(c[0]).mul((1 - u) * (1 - v))).add(new Vector3f(c[1]).mul(u * (1 - v))).add(new Vector3f(c[2]).mul(u * v)).add(new Vector3f(c[3]).mul((1 - u) * v));
        }
    }

    private static Vector3f[] patch(Sheet o, int[] r, float w) {
        float a = r[0] / 16f, b = r[1] / 16f, c = r[2] / 16f, d = r[3] / 16f;
        return new Vector3f[]{o.at(a, b, w), o.at(c, b, w), o.at(c, d, w), o.at(a, d, w)};
    }

    private static float[][] grain(int[] r) {
        float a = r[0] / 16f, b = r[1] / 16f, c = r[2] / 16f, d = r[3] / 16f;
        return new float[][]{{a, b}, {c, b}, {c, d}, {a, d}};
    }

    /** La chapa de esa cara, con el agujero en medio. */
    static void plate(List<BakedQuad> out, boolean square, Direction face, Sheet o, Vector3f normal, float light, TextureAtlasSprite paint, int color, int tint) {
        for (int[] r : cut(square).plate) out.add(ShapedModel.quad(patch(o, r, 0), grain(r), face, paint, 0, color, tint, normal, light));
    }

    /** Los cantos de una figura, entre una cara y otra. turn, 1 si miran hacia fuera de ella y -1 si miran hacia dentro. */
    private static void sides(List<BakedQuad> out, Direction face, int[][] edges, Sheet a, float w0, Sheet b, float w1, int turn, int color, TextureAtlasSprite blank) {
        Vector3f across = a.at(1, 0.5f, 0).sub(a.at(0, 0.5f, 0)).normalize(), up = a.at(0.5f, 1, 0).sub(a.at(0.5f, 0, 0)).normalize();
        for (int[] e : edges) {
            float x0 = e[0] / 16f, y0 = e[1] / 16f, x1 = e[2] / 16f, y1 = e[3] / 16f;
            Vector3f n = new Vector3f(across).mul(e[4] * turn).add(new Vector3f(up).mul(e[5] * turn));
            Direction look = Direction.getNearest(n.x, n.y, n.z);
            out.add(ShapedModel.quad(new Vector3f[]{a.at(x0, y0, w0), a.at(x1, y1, w0), b.at(x1, y1, w1), b.at(x0, y0, w1)}, new float[][]{{0, 0}, {(x1 - x0) + (y1 - y0), 0}, {(x1 - x0) + (y1 - y0), 0.0625f}, {0, 0.0625f}}, look, blank, 0, color, -1, n,
                    ShapedModel.light(n, look)));
        }
    }

    private static void ring(List<BakedQuad> out, Cut cut, Direction face, Sheet o, int color, int edge, TextureAtlasSprite blank) {
        float light = ShapedModel.light(o.out, face);
        for (int[] r : cut.ring) out.add(ShapedModel.quad(patch(o, r, LIFT), grain(r), face, blank, 0, color, -1, o.out, light));
        sides(out, face, cut.outer, o, -0.01f, o, LIFT, 1, edge, blank);
    }

    /** El ojo de buey entero: el aro de fuera, el tubo que atraviesa la chapa y el marco de dentro. */
    static void frame(List<BakedQuad> out, boolean square, Direction face, Sheet sea, Sheet cabin, TextureAtlasSprite blank) {
        Cut cut = cut(square);
        ring(out, cut, face, sea, cut.out, cut.outDim, blank);
        ring(out, cut, face.getOpposite(), cabin, cut.in, cut.inDim, blank);
        // El tubo va de aro a aro. La cara de dentro se cuenta al reves: lo que aqui es izquierda, alli es derecha o no, segun la cara; la figura es igual por los dos lados.
        sides(out, face, cut.tunnel, sea, LIFT, sea, -DEEP, -1, cut.outDim, blank);
        sides(out, face, cut.tunnel, sea, -DEEP, cabin, LIFT, -1, TUBE, blank);
    }

    /** El cristal, segun como este. */
    static void glass(List<BakedQuad> out, boolean square, Direction face, Sheet sea, Sheet cabin, PortBlock.Pane pane, TextureAtlasSprite blank) {
        Cut cut = cut(square);
        switch (pane) {
            case CERRADO -> {
                for (int[] r : cut.hole) both(out, patch(sea, r, -DEEP), grain(r), face, sea.out, cut.pane, blank);
                // El cielo en el cristal: unos pixeles en diagonal.
                for (int[] r : cut.shine) out.add(ShapedModel.quad(patch(sea, r, 0.004f - DEEP), grain(r), face, blank, 0, 0x90A9CDE2, -1, sea.out, 1));
            }
            case RAJADO -> {
                for (int[] r : cut.hole) both(out, patch(sea, r, -DEEP), grain(r), face, sea.out, cut.pane, blank);
                // Las grietas, pixel a pixel, un pelo por delante de cada cara del cristal.
                for (int[] r : cut.cracks) {
                    Vector3f[] p = patch(sea, r, 0.004f - DEEP), b = patch(sea, r, -0.004f - DEEP);
                    out.add(ShapedModel.quad(p, grain(r), face, blank, 0, 0xE8F4FAFC, -1, sea.out, 1));
                    out.add(ShapedModel.quad(b, grain(r), face.getOpposite(), blank, 0, 0xE8F4FAFC, -1, new Vector3f(sea.out).negate(), 1));
                }
            }
            case ROTO -> {
                for (int[] r : cut.teeth) both(out, patch(sea, r, -DEEP), grain(r), face, sea.out, SHARD, blank);
            }
            case ABIERTO -> {
                // Abierto hacia dentro, sobre la bisagra de un lado: el cristal y su marco quedan de canto.
                Vector3f side = cabin.at(1, 0.5f, 0).sub(cabin.at(0, 0.5f, 0)).normalize();
                for (int[] r : cut.ring) both(out, leaf(cabin, r, cut.hinge), grain(r), face, side, cut.in, blank);
                for (int[] r : cut.hole) both(out, leaf(cabin, r, cut.hinge), grain(r), face, side, cut.pane, blank);
            }
        }
    }

    private static Vector3f[] leaf(Sheet cabin, int[] r, int at) {
        float a = LIFT + (r[0] - at) / 16f, c = LIFT + (r[2] - at) / 16f, b = r[1] / 16f, d = r[3] / 16f, hinge = at / 16f;
        return new Vector3f[]{cabin.at(hinge, b, a), cabin.at(hinge, b, c), cabin.at(hinge, d, c), cabin.at(hinge, d, a)};
    }

    /** Por las dos caras: se mira desde fuera y desde dentro. */
    private static void both(List<BakedQuad> out, Vector3f[] p, float[][] uv, Direction face, Vector3f normal, int color, TextureAtlasSprite blank) {
        out.add(ShapedModel.quad(p, uv, face, blank, 0, color, -1, normal, 1));
        out.add(ShapedModel.quad(new Vector3f[]{new Vector3f(p[0]), new Vector3f(p[1]), new Vector3f(p[2]), new Vector3f(p[3])}, uv, face.getOpposite(), blank, 0, color, -1, new Vector3f(normal).negate(), 1));
    }
}
