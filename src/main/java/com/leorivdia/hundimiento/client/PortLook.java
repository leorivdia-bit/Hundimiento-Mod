package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.PortBlock;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.List;

/** Un ojo de buey con su hueco de verdad: la chapa agujereada, el aro de bronce, el tubo que la atraviesa y el cristal metido hacia dentro. */
final class PortLook {
    /** El redondo, en octogono, que es lo redondo que llega a ser algo en este juego. Las esquinas del bloque caen justo en uno de los radios. */
    private static final int N = 8;
    private static final float[] COS = new float[N + 1], SIN = new float[N + 1];
    static final float HOLE = 0.215f;
    private static final float RING = 0.045f, LIFT = 0.022f, DEEP = 0.1f;
    private static final int BRASS = 0xFFB08E50, DIM = 0xFF7C6338,
            /** Por fuera el bronce lleva meses de mar: pardo y sin brillo. */
            OLD = 0xFF8B7C5E, OLD_DIM = 0xFF5E5442, GLASS = 0x58A9CBD6, SHARD = 0x8CC4DEE6, TUBE = 0xFFD8D6CE;

    static {
        for (int k = 0; k <= N; k++) {
            double a = Math.toRadians(360.0 * k / N);
            COS[k] = (float) Math.cos(a);
            SIN[k] = (float) Math.sin(a);
        }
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

    /** La chapa de esa cara, con el agujero en medio. */
    static void plate(List<BakedQuad> out, Direction face, Sheet o, Vector3f normal, float light, TextureAtlasSprite paint, int color, int tint) {
        for (int k = 0; k < N; k++) {
            float[][] c = new float[4][];
            for (int i = 0; i < 2; i++) {
                float x = COS[k + i], y = SIN[k + i], far = 0.5f / Math.max(Math.abs(x), Math.abs(y));
                c[i] = new float[]{0.5f + far * x, 0.5f + far * y};
                c[3 - i] = new float[]{0.5f + HOLE * x, 0.5f + HOLE * y};
            }
            Vector3f[] p = new Vector3f[4];
            for (int i = 0; i < 4; i++) p[i] = o.at(c[i][0], c[i][1], 0);
            out.add(ShapedModel.quad(p, c, face, paint, 0, color, tint, normal, light));
        }
    }

    private static Vector3f round(Sheet o, int k, float r, float w) {
        return o.at(0.5f + r * COS[k], 0.5f + r * SIN[k], w);
    }

    /** Un anillo entre dos circulos, cada uno en su cara, con su radio y lo que sale de ella. */
    private static void band(List<BakedQuad> out, Direction face, Sheet a, float r0, float w0, Sheet b, float r1, float w1, int color, boolean outward, TextureAtlasSprite blank) {
        for (int k = 0; k < N; k++) {
            Vector3f[] p = {round(a, k, r0, w0), round(a, k + 1, r0, w0), round(b, k + 1, r1, w1), round(b, k, r1, w1)};
            // Hacia donde mira: hacia fuera del circulo, hacia su centro o, si es plano, hacia la calle.
            Vector3f side;
            if (r0 != r1) side = new Vector3f(a.out);
            else {
                side = round(a, k, r0, w0).add(round(a, k + 1, r0, w0)).mul(0.5f).sub(a.at(0.5f, 0.5f, w0)).normalize();
                if (!outward) side.negate();
            }
            float light = side.x * side.x * 0.6f + side.z * side.z * 0.8f + side.y * side.y * (side.y < 0 ? 0.55f : 1);
            out.add(ShapedModel.quad(p, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, face, blank, 0, color, -1, side, light));
        }
    }

    /** El ojo de buey entero: el aro de fuera, el tubo que atraviesa la chapa y el marco de dentro. Cada pieza con su radio: dos caras en el mismo sitio se pelean y parpadean. */
    static void frame(List<BakedQuad> out, Direction face, Sheet sea, Sheet cabin, TextureAtlasSprite blank) {
        float in = HOLE - 0.012f;
        band(out, face, sea, in, LIFT, sea, HOLE + RING, LIFT, OLD, true, blank);
        band(out, face, sea, HOLE + RING, -0.02f, sea, HOLE + RING, LIFT, OLD_DIM, true, blank);
        band(out, face, sea, in, LIFT, sea, in, -0.06f, OLD_DIM, false, blank);
        band(out, face, sea, in, -0.06f, sea, HOLE, -0.06f, OLD_DIM, false, blank);
        band(out, face, sea, HOLE, -0.06f, cabin, HOLE, -0.02f, TUBE, false, blank);
        Direction back = face.getOpposite();
        band(out, back, cabin, in, 0.03f, cabin, HOLE + 0.06f, 0.03f, BRASS, true, blank);
        band(out, back, cabin, HOLE + 0.06f, -0.02f, cabin, HOLE + 0.06f, 0.03f, DIM, true, blank);
        band(out, back, cabin, in, 0.03f, cabin, in, -0.02f, DIM, false, blank);
        band(out, back, cabin, in, -0.02f, cabin, HOLE, -0.02f, DIM, false, blank);
    }

    /** El cristal, segun como este. */
    static void glass(List<BakedQuad> out, Direction face, Sheet sea, Sheet cabin, PortBlock.Pane pane, TextureAtlasSprite blank) {
        float w = -DEEP;
        switch (pane) {
            case CERRADO -> disc(out, face, sea, w, blank);
            case ROTO -> {
                // Quedan picos de cristal en el marco.
                for (int k = 0; k < N; k++) {
                    if (k % 4 == 3) continue;
                    float in = HOLE * (k % 3 == 0 ? 0.35f : k % 3 == 1 ? 0.62f : 0.78f), m = (COS[k] + COS[k + 1]) / 2, n = (SIN[k] + SIN[k + 1]) / 2;
                    both(out, new Vector3f[]{round(sea, k, HOLE, w), round(sea, k + 1, HOLE, w), sea.at(0.5f + in * m, 0.5f + in * n, w), sea.at(0.5f + in * m, 0.5f + in * n, w)}, face, sea.out, SHARD, blank);
                }
            }
            case ABIERTO -> {
                // Abierto hacia dentro, sobre la bisagra de un lado: el cristal y su marco quedan de canto.
                Vector3f side = cabin.at(1, 0.5f, 0).sub(cabin.at(0, 0.5f, 0)).normalize();
                for (int k = 0; k < N; k++) both(out, new Vector3f[]{leaf(cabin, k, HOLE), leaf(cabin, k + 1, HOLE), leaf(cabin, k + 1, HOLE + 0.05f), leaf(cabin, k, HOLE + 0.05f)}, face, side, BRASS, blank);
                for (int k = 1; k + 1 < N; k += 2)
                    both(out, new Vector3f[]{leaf(cabin, 0, HOLE), leaf(cabin, k, HOLE), leaf(cabin, k + 1, HOLE), leaf(cabin, Math.min(k + 2, N), HOLE)}, face, side, GLASS, blank);
            }
        }
    }

    private static Vector3f leaf(Sheet cabin, int k, float r) {
        return cabin.at(0.5f - HOLE - 0.02f, 0.5f + r * SIN[k], 0.05f + HOLE + r * COS[k]);
    }

    private static void disc(List<BakedQuad> out, Direction face, Sheet o, float w, TextureAtlasSprite blank) {
        for (int k = 1; k + 1 < N; k += 2)
            both(out, new Vector3f[]{round(o, 0, HOLE, w), round(o, k, HOLE, w), round(o, k + 1, HOLE, w), round(o, Math.min(k + 2, N), HOLE, w)}, face, o.out, GLASS, blank);
    }

    /** Por las dos caras: se mira desde fuera y desde dentro. */
    private static void both(List<BakedQuad> out, Vector3f[] p, Direction face, Vector3f normal, int color, TextureAtlasSprite blank) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        out.add(ShapedModel.quad(p, uv, face, blank, 0, color, -1, normal, 1));
        out.add(ShapedModel.quad(new Vector3f[]{new Vector3f(p[0]), new Vector3f(p[1]), new Vector3f(p[2]), new Vector3f(p[3])}, uv, face.getOpposite(), blank, 0, color, -1, new Vector3f(normal).negate(), 1));
    }
}
