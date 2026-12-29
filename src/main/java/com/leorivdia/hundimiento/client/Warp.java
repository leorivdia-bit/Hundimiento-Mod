package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.core.Strain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Las ocho esquinas de un bloque de un casco deformado. Cada punto de su dibujo se mueve segun las que tenga mas cerca. Uno por hilo. */
public final class Warp {
    private static final ThreadLocal<Warp> HERE = ThreadLocal.withInitial(Warp::new);

    /** Lo que se mueve cada esquina: x, y, z de cada una de las ocho; el bit 0 es x, el 1 y, el 2 z. */
    private final float[] corner = new float[24];
    private final Strain.Probe probe = new Strain.Probe();
    private final float[] point = new float[3];
    private final BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
    private boolean bent, loose;

    public static Warp get() {
        return HERE.get();
    }

    /** Prepara un bloque. Devuelve false si se dibuja donde siempre. */
    public boolean start(BlockGetter level, BlockPos pos) {
        bent = loose = false;
        Strain.Entry[] entries = Strains.near(pos);
        Curve curve = Bends.at(pos.getX(), pos.getZ());
        if (entries == null && curve == null) return false;
        float low = 0, high = 0;
        if (curve != null) {
            int slice = curve.alongX ? pos.getX() : pos.getZ();
            low = curve.shift(slice, 0);
            high = curve.shift(slice, 1);
        }
        float most = 0;
        for (int c = 0; c < 8; c++) {
            float x = 0, y = curve == null ? 0 : ((curve.alongX ? c & 1 : c >> 2) == 0 ? low : high), z = 0;
            if (entries != null) {
                Strain.apply(entries, probe.at(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + (c & 1), pos.getY() + (c >> 1 & 1), pos.getZ() + (c >> 2)));
                x = (float) probe.dx;
                y += (float) probe.dy;
                z = (float) probe.dz;
            }
            corner[3 * c] = x;
            corner[3 * c + 1] = y;
            corner[3 * c + 2] = z;
            most = Math.max(most, Math.abs(x) + Math.abs(y) + Math.abs(z));
        }
        if (most < 0.004f) return false;
        bent = true;
        if (entries != null) for (int side = 0; side < 6 && !loose; side++) {
            BlockState there = level.getBlockState(next.setWithOffset(pos, Direction.from3DDataValue(side)));
            if (!there.isAir()) loose = !Strain.joined(entries, probe, pos.getX(), pos.getY(), pos.getZ(), side);
        }
        return true;
    }

    public boolean bent() {
        return bent;
    }

    /** Si se ha separado de algun vecino: entonces hay que dibujar tambien las caras que se tocaban. */
    public boolean loose() {
        return loose;
    }

    /** Lo que se mueve un punto del bloque, de 0 a 1 en cada eje. */
    public float[] at(float x, float y, float z) {
        x = Math.max(0, Math.min(1, x));
        y = Math.max(0, Math.min(1, y));
        z = Math.max(0, Math.min(1, z));
        point[0] = point[1] = point[2] = 0;
        for (int c = 0; c < 8; c++) {
            float w = ((c & 1) == 0 ? 1 - x : x) * ((c & 2) == 0 ? 1 - y : y) * ((c & 4) == 0 ? 1 - z : z);
            if (w == 0) continue;
            point[0] += w * corner[3 * c];
            point[1] += w * corner[3 * c + 1];
            point[2] += w * corner[3 * c + 2];
        }
        return point;
    }

    /** Cuanto se aclara u oscurece una cara que se ha inclinado. before y after son sus cuatro esquinas, x y z seguidas. */
    public static float light(float[] before, float[] after) {
        float[] a = normal(before), b = normal(after);
        return a == null || b == null ? 1 : Strain.light(a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    private static float[] normal(float[] p) {
        float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2], bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, n = (float) Math.sqrt(x * x + y * y + z * z);
        return n < 1e-6f ? null : new float[]{x / n, y / n, z / n};
    }

    /** El dibujo normal del juego, sin Sodium: mueve las esquinas de cada cara antes de pasarla. */
    public VertexConsumer wrap(VertexConsumer out) {
        return new Bent(out, this);
    }

    private record Bent(VertexConsumer out, Warp warp) implements VertexConsumer {
        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha, int[] light, int overlay, boolean read) {
            int[] data = quad.getVertices().clone();
            int stride = data.length / 4;
            float[] before = new float[12], after = new float[12];
            for (int i = 0; i < 4; i++) {
                float x = Float.intBitsToFloat(data[i * stride]), y = Float.intBitsToFloat(data[i * stride + 1]), z = Float.intBitsToFloat(data[i * stride + 2]);
                float[] move = warp.at(x, y, z);
                before[3 * i] = x;
                before[3 * i + 1] = y;
                before[3 * i + 2] = z;
                data[i * stride] = Float.floatToRawIntBits(after[3 * i] = x + move[0]);
                data[i * stride + 1] = Float.floatToRawIntBits(after[3 * i + 1] = y + move[1]);
                data[i * stride + 2] = Float.floatToRawIntBits(after[3 * i + 2] = z + move[2]);
            }
            float k = light(before, after);
            float[] shade = new float[4];
            for (int i = 0; i < 4; i++) shade[i] = Math.min(1, brightness[i] * k);
            out.putBulkData(pose, new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade()), shade, red, green, blue, alpha, light, overlay, read);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return out.addVertex(x, y, z);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return out.setColor(r, g, b, a);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return out.setUv(u, v);
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return out.setUv1(u, v);
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return out.setUv2(u, v);
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return out.setNormal(x, y, z);
        }
    }
}
