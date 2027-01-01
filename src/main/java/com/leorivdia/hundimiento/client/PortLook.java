package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.PortBlock;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.List;

/** Un ojo de buey con su hueco de verdad: la chapa agujereada, el aro de bronce, el tubo que la atraviesa y el cristal metido hacia dentro. */
final class PortLook {
    /** El redondo, a trozos. Las esquinas del bloque caen justo en uno de los radios. */
    private static final int N = 16;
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

    /** La chapa de esa cara, o[] en cada esquina, con el agujero en medio. */
    static void plate(List<BakedQuad> out, Direction face, float[] o, Vector3f normal, float light, TextureAtlasSprite paint) {
        for (int k = 0; k < N; k++) {
            float[][] c = new float[4][];
            for (int i = 0; i < 2; i++) {
                float x = COS[k + i], y = SIN[k + i], far = 0.5f / Math.max(Math.abs(x), Math.abs(y));
                c[i] = new float[]{0.5f + far * x, 0.5f + far * y};
                c[3 - i] = new float[]{0.5f + HOLE * x, 0.5f + HOLE * y};
            }
            Vector3f[] p = new Vector3f[4];
            for (int i = 0; i < 4; i++) p[i] = ShapedModel.at(face, c[i][0], c[i][1], high(o, c[i][0], c[i][1]));
            out.add(ShapedModel.quad(p, c, face, paint, 0, -1, 0, normal, light));
        }
    }

    private static float high(float[] o, float u, float v) {
        return ShapedModel.surface(o, u, v);
    }

    /** Un anillo entre dos circulos: cada uno con su radio y lo que sale de la chapa; base es la chapa, o si es null, el fondo de la celda. */
    private static void band(List<BakedQuad> out, Direction face, float[] base0, float r0, float w0, float[] base1, float r1, float w1, int color, boolean outward, TextureAtlasSprite blank) {
        for (int k = 0; k < N; k++) {
            Vector3f[] p = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                int a = k + (i == 0 || i == 3 ? 0 : 1);
                float r = i < 2 ? r0 : r1, u = 0.5f + r * COS[a], v = 0.5f + r * SIN[a];
                float[] base = i < 2 ? base0 : base1;
                p[i] = ShapedModel.at(face, u, v, (base == null ? 0 : high(base, 0.5f + HOLE * COS[a], 0.5f + HOLE * SIN[a])) + (i < 2 ? w0 : w1));
            }
            // Hacia donde mira: hacia fuera del circulo, hacia su centro o, si es plano, hacia la calle.
            float m = (COS[k] + COS[k + 1]) / 2, n = (SIN[k] + SIN[k + 1]) / 2;
            Vector3f middle = ShapedModel.at(face, 0.5f, 0.5f, 0), side = ShapedModel.at(face, 0.5f + (outward ? m : -m), 0.5f + (outward ? n : -n), 0).sub(middle).normalize();
            if (r0 != r1) side.set(face.getStepX(), face.getStepY(), face.getStepZ());
            float light = side.x * side.x * 0.6f + side.z * side.z * 0.8f + side.y * side.y * (side.y < 0 ? 0.55f : 1);
            out.add(ShapedModel.quad(p, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, face, blank, 0, color, -1, side, light));
        }
    }

    /** El aro y el tubo. El tubo llega hasta back, contado desde el fondo de la celda. */
    static void ring(List<BakedQuad> out, Direction face, float[] o, float back, TextureAtlasSprite blank) {
        band(out, face, o, HOLE, LIFT, o, HOLE + RING, LIFT, OLD, true, blank);
        band(out, face, o, HOLE + RING, -0.02f, o, HOLE + RING, LIFT, OLD_DIM, true, blank);
        band(out, face, o, HOLE, LIFT, o, HOLE, -0.05f, OLD_DIM, false, blank);
        band(out, face, o, HOLE, -0.05f, null, HOLE, back, TUBE, false, blank);
    }

    /** Solo el tubo, de lado a lado del bloque: lo demas lo pone la plancha de delante. */
    static void tube(List<BakedQuad> out, Direction face, TextureAtlasSprite blank) {
        band(out, face, null, HOLE, 1, null, HOLE, 0, TUBE, false, blank);
    }

    /** El marco por dentro, en la pared del camarote. */
    static void trim(List<BakedQuad> out, Direction face, float[] o, TextureAtlasSprite blank) {
        band(out, face, o, HOLE, 0.03f, o, HOLE + 0.06f, 0.03f, BRASS, true, blank);
        band(out, face, o, HOLE + 0.06f, -0.02f, o, HOLE + 0.06f, 0.03f, DIM, true, blank);
        band(out, face, o, HOLE, 0.03f, o, HOLE, -0.02f, DIM, false, blank);
    }

    /** El cristal, segun como este. inner es por donde se abre: el fondo del bloque que da al camarote. */
    static void glass(List<BakedQuad> out, Direction face, float[] o, PortBlock.Pane pane, float inner, TextureAtlasSprite blank) {
        float w = high(o, 0.5f, 0.5f) - DEEP;
        Vector3f normal = new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ());
        switch (pane) {
            case CERRADO -> disc(out, face, w, normal, blank);
            case ROTO -> {
                // Quedan picos de cristal en el marco.
                for (int k = 0; k < N; k++) {
                    if (k % 4 == 3) continue;
                    float in = HOLE * (k % 3 == 0 ? 0.35f : k % 3 == 1 ? 0.62f : 0.78f), m = (COS[k] + COS[k + 1]) / 2, n = (SIN[k] + SIN[k + 1]) / 2;
                    Vector3f a = ShapedModel.at(face, 0.5f + HOLE * COS[k], 0.5f + HOLE * SIN[k], w), b = ShapedModel.at(face, 0.5f + HOLE * COS[k + 1], 0.5f + HOLE * SIN[k + 1], w),
                            c = ShapedModel.at(face, 0.5f + in * m, 0.5f + in * n, w);
                    both(out, new Vector3f[]{a, b, c, c}, face, normal, SHARD, blank);
                }
            }
            case ABIERTO -> {
                // Abierto hacia dentro, sobre la bisagra de un lado: el cristal y su marco quedan de canto.
                Vector3f side = ShapedModel.at(face, 1, 0.5f, 0).sub(ShapedModel.at(face, 0, 0.5f, 0));
                for (int k = 0; k < N; k += 1) {
                    Vector3f a = leaf(face, inner, COS[k], SIN[k], HOLE), b = leaf(face, inner, COS[k + 1], SIN[k + 1], HOLE), c = leaf(face, inner, COS[k + 1], SIN[k + 1], HOLE + 0.05f), d = leaf(face, inner, COS[k], SIN[k], HOLE + 0.05f);
                    both(out, new Vector3f[]{a, b, c, d}, face, side, BRASS, blank);
                }
                for (int k = 1; k + 1 < N; k += 2)
                    both(out, new Vector3f[]{leaf(face, inner, COS[0], SIN[0], HOLE), leaf(face, inner, COS[k], SIN[k], HOLE), leaf(face, inner, COS[k + 1], SIN[k + 1], HOLE), leaf(face, inner, COS[Math.min(k + 2, N)], SIN[Math.min(k + 2, N)], HOLE)},
                            face, side, GLASS, blank);
            }
        }
    }

    private static Vector3f leaf(Direction face, float inner, float cos, float sin, float r) {
        return ShapedModel.at(face, 0.5f - HOLE - 0.02f, 0.5f + r * sin, inner - HOLE - 0.05f + r * cos);
    }

    private static void disc(List<BakedQuad> out, Direction face, float w, Vector3f normal, TextureAtlasSprite blank) {
        for (int k = 1; k + 1 < N; k += 2) {
            Vector3f[] p = new Vector3f[4];
            int[] at = {0, k, k + 1, Math.min(k + 2, N)};
            for (int i = 0; i < 4; i++) p[i] = ShapedModel.at(face, 0.5f + HOLE * COS[at[i]], 0.5f + HOLE * SIN[at[i]], w);
            both(out, p, face, normal, GLASS, blank);
        }
    }

    /** Por las dos caras: se mira desde fuera y desde dentro. */
    private static void both(List<BakedQuad> out, Vector3f[] p, Direction face, Vector3f normal, int color, TextureAtlasSprite blank) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        out.add(ShapedModel.quad(p, uv, face, blank, 0, color, -1, normal, 1));
        out.add(ShapedModel.quad(new Vector3f[]{new Vector3f(p[0]), new Vector3f(p[1]), new Vector3f(p[2]), new Vector3f(p[3])}, uv, face.getOpposite(), blank, 0, color, -1, new Vector3f(normal).negate(), 1));
    }
}
