package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.AnchorBlock;
import com.leorivdia.hundimiento.plate.FittingBlock;
import com.leorivdia.hundimiento.plate.FunnelBlock;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.TrimBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** La forma de verdad de cada pieza, sacada de su propio dibujo: por donde se senala y el recuadro que se ve al hacerlo. Lo que se ve es lo que se toca. */
public final class Silhouette {
    private record Seen(BlockState state, int version, long born, float[] lines, VoxelShape shape) {
    }

    private static final Map<BlockPos, Seen> SEEN = new HashMap<>();
    /** A partir de que doblez se marca la arista entre dos caras: unos treinta grados. */
    private static final float SHARP = 0.86f;

    private Silhouette() {
    }

    static boolean mine(BlockState s) {
        return s.getBlock() instanceof HullBlock || s.getBlock() instanceof TrimBlock || s.getBlock() instanceof FittingBlock || s.getBlock() instanceof AnchorBlock;
    }

    /** Para Outline: solo desde el hilo del cliente, que es donde se senala. */
    static @Nullable VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (!(level instanceof ClientLevel) || level != mc.level || !mc.isSameThread() || !mine(state)) return null;
        return seen(state, pos).shape;
    }

    private static Seen seen(BlockState state, BlockPos pos) {
        Seen s = SEEN.get(pos);
        long now = System.nanoTime();
        if (s != null && s.state == state && s.version == Loft.version() && now - s.born < 1_000_000_000L) return s;
        if (SEEN.size() > 400) SEEN.clear();
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        ModelData data = model.getModelData(mc.level, pos, state, ModelData.EMPTY);
        List<BakedQuad> quads = new ArrayList<>();
        RandomSource random = RandomSource.create(42);
        for (int f = 0; f < 7; f++) quads.addAll(model.getQuads(state, f == 6 ? null : Direction.from3DDataValue(f), random, data, null));
        quads.replaceAll(q -> Loft.raise(state, pos, q));
        s = made(state, now, quads, state.getBlock() instanceof HullBlock && !(state.getBlock() instanceof FunnelBlock));
        SEEN.put(pos.immutable(), s);
        return s;
    }

    private static final class Edge {
        Vector3f a, b, n;
        int times;
        boolean sharp;
    }

    private static Seen made(BlockState state, long now, List<BakedQuad> quads, boolean whole) {
        Map<String, Edge> edges = new HashMap<>();
        float[] box = {9, 9, 9, -9, -9, -9};
        List<float[]> parts = new ArrayList<>();
        for (BakedQuad q : quads) {
            int[] v = q.getVertices();
            int stride = v.length / 4;
            Vector3f[] p = new Vector3f[4];
            float[] own = {9, 9, 9, -9, -9, -9};
            for (int k = 0; k < 4; k++) {
                p[k] = new Vector3f(Float.intBitsToFloat(v[k * stride]), Float.intBitsToFloat(v[k * stride + 1]), Float.intBitsToFloat(v[k * stride + 2]));
                for (int a = 0; a < 3; a++) {
                    own[a] = Math.min(own[a], p[k].get(a));
                    own[a + 3] = Math.max(own[a + 3], p[k].get(a));
                }
            }
            for (int a = 0; a < 3; a++) {
                box[a] = Math.min(box[a], own[a]);
                box[a + 3] = Math.max(box[a + 3], own[a + 3]);
            }
            parts.add(own);
            Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
            if (n.length() < 1e-6f) continue;
            n.normalize();
            for (int k = 0; k < 4; k++) {
                Vector3f a = p[k], b = p[(k + 1) & 3];
                if (a.distance(b) < 0.01f) continue;
                String i = key(a), j = key(b), id = i.compareTo(j) < 0 ? i + j : j + i;
                Edge e = edges.get(id);
                if (e == null) {
                    e = new Edge();
                    e.a = a;
                    e.b = b;
                    e.n = n;
                    edges.put(id, e);
                } else {
                    // En un tubo no hay aristas vivas: se marcan cuatro lineas a lo largo, que es como se lee redondo.
                    if (e.n.dot(n) < SHARP || e.n.dot(n) < 0.999f && (e.n.x * e.n.z > 0) != (n.x * n.z > 0)) e.sharp = true;
                    e.n = n;
                }
                e.times++;
            }
        }
        List<Edge> keep = new ArrayList<>();
        for (Edge e : edges.values()) if (e.times == 1 || e.sharp) keep.add(e);
        float[] lines = new float[6 * keep.size()];
        int i = 0;
        for (Edge e : keep) for (Vector3f p : new Vector3f[]{e.a, e.b}) for (int a = 0; a < 3; a++) lines[i++] = p.get(a);
        VoxelShape shape = Shapes.empty();
        if (whole || parts.size() > 400) shape = box[0] > box[3] ? Shapes.block() : thick(box);
        else {
            // Las piezas finas, por sus barras: se puede senalar lo que hay detras de una barandilla por entre medias.
            boolean[][][] full = new boolean[12][12][12];
            for (float[] o : parts) for (int x = cell(o[0]); x <= cell(o[3] - 1e-4f); x++) for (int y = cell(o[1]); y <= cell(o[4] - 1e-4f); y++) for (int z = cell(o[2]); z <= cell(o[5] - 1e-4f); z++) full[x][y][z] = true;
            for (int x = 0; x < 12; x++) for (int y = 0; y < 12; y++) for (int z = 0; z < 12; z++) {
                if (!full[x][y][z]) continue;
                int up = y;
                while (up + 1 < 12 && full[x][up + 1][z]) up++;
                shape = Shapes.joinUnoptimized(shape, Shapes.box(x / 6.0 - 0.5, y / 6.0 - 0.5, z / 6.0 - 0.5, (x + 1) / 6.0 - 0.5, (up + 1) / 6.0 - 0.5, (z + 1) / 6.0 - 0.5), net.minecraft.world.phys.shapes.BooleanOp.OR);
                y = up;
            }
            if (shape.isEmpty()) shape = Shapes.block();
        }
        return new Seen(state, Loft.version(), now, lines, shape);
    }

    private static int cell(float v) {
        return Math.max(0, Math.min(11, (int) Math.floor((v + 0.5f) * 6)));
    }

    private static VoxelShape thick(float[] b) {
        double[] c = new double[6];
        for (int a = 0; a < 3; a++) {
            c[a] = b[a];
            c[a + 3] = Math.max(b[a + 3], b[a] + 0.06);
        }
        return Shapes.box(c[0], c[1], c[2], c[3], c[4], c[5]);
    }

    private static String key(Vector3f p) {
        return Math.round(p.x * 200) + "," + Math.round(p.y * 200) + "," + Math.round(p.z * 200) + ";";
    }

    /** Dibuja la silueta. false si no es cosa nuestra. */
    public static boolean draw(PoseStack pose, VertexConsumer out, BlockState state, BlockPos pos, double x, double y, double z, float r, float g, float b, float a) {
        if (!mine(state)) return false;
        float[] l = seen(state, pos).lines;
        PoseStack.Pose at = pose.last();
        for (int k = 0; k + 5 < l.length; k += 6) {
            float dx = l[k + 3] - l[k], dy = l[k + 4] - l[k + 1], dz = l[k + 5] - l[k + 2], d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= d;
            dy /= d;
            dz /= d;
            out.addVertex(at, (float) (l[k] + x), (float) (l[k + 1] + y), (float) (l[k + 2] + z)).setColor(r, g, b, a).setNormal(at, dx, dy, dz);
            out.addVertex(at, (float) (l[k + 3] + x), (float) (l[k + 4] + y), (float) (l[k + 5] + z)).setColor(r, g, b, a).setNormal(at, dx, dy, dz);
        }
        return true;
    }
}
