package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.core.Strain;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/** Las ocho esquinas de un bloque de un casco deformado. Cada punto de su dibujo se mueve segun las que tenga mas cerca. Uno por hilo. */
public final class Warp {
    private static final ThreadLocal<Warp> HERE = ThreadLocal.withInitial(Warp::new);

    /** Lo que se mueve cada esquina: x, y, z de cada una de las ocho; el bit 0 es x, el 1 y, el 2 z. */
    private final float[] corner = new float[24];
    private final Strain.Probe probe = new Strain.Probe();
    private final float[] point = new float[3];
    private final BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
    private final Patina.Look look = new Patina.Look();
    private boolean bent, loose, aged;

    public static Warp get() {
        return HERE.get();
    }

    /** Prepara un bloque. Devuelve false si se dibuja donde siempre. */
    public boolean start(BlockGetter level, BlockState state, BlockPos pos) {
        bent = loose = false;
        aged = look.start(state, pos);
        return shape(level, pos) || aged;
    }

    private boolean shape(BlockGetter level, BlockPos pos) {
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

    /** Si es de un pecio que ya ha empezado a cambiar de color. */
    public boolean aged() {
        return aged;
    }

    /** Si se ha separado de algun vecino: entonces hay que dibujar tambien las caras que se tocaban. */
    public boolean loose() {
        return loose;
    }

    /** Lo que se mueve un punto del bloque, de 0 a 1 en cada eje. */
    public float[] at(float x, float y, float z) {
        if (!bent) {
            point[0] = point[1] = point[2] = 0;
            return point;
        }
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
    private static float light(float[] before, float[] after) {
        float[] a = normal(before), b = normal(after);
        return a == null || b == null ? 1 : Strain.light(a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    /** Hacia donde mira una cara con esas cuatro esquinas, o null si no tiene superficie. */
    private static float[] normal(float[] p) {
        float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2], bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, n = (float) Math.sqrt(x * x + y * y + z * z);
        return n < 1e-6f ? null : new float[]{x / n, y / n, z / n};
    }

    // ---------------------------------------------------------------- las caras

    private boolean active;
    private Supplier<VertexConsumer> stains;

    /** Desde ahora y hasta stop, las caras que se dibujen en este hilo son las de este bloque. stains da donde se dibujan las manchas, o null. */
    public void begin(Supplier<VertexConsumer> stains) {
        active = true;
        this.stains = stains;
    }

    public void stop() {
        active = false;
        stains = null;
    }

    public boolean active() {
        return active;
    }

    private final float[] before = new float[12], after = new float[12];
    /** Lo que se aclara la ultima cara que ha pasado por bend, y si le toca llevar manchas. */
    public float glow = 1;

    /** Una cara con la forma de la chapa. La direccion de verdad va en cada esquina: con ella calcula Sable la luz. */
    public BakedQuad bend(BakedQuad quad) {
        int[] data = quad.getVertices().clone();
        int stride = data.length / 4;
        for (int i = 0; i < 4; i++) for (int k = 0; k < 3; k++) before[3 * i + k] = Float.intBitsToFloat(data[i * stride + k]);
        for (int i = 0; i < 4; i++) {
            float[] move = at(before[3 * i], before[3 * i + 1], before[3 * i + 2]);
            for (int k = 0; k < 3; k++) data[i * stride + k] = Float.floatToRawIntBits(after[3 * i + k] = before[3 * i + k] + move[k]);
        }
        glow = 1;
        if (bent) {
            float light = light(before, after);
            glow = 1 + 0.7f * (light - 1);
            float[] n = normal(after);
            if (n != null && stride >= 8) for (int i = 0; i < 4; i++) data[i * stride + 7] = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
        }
        if (aged) for (int i = 0; i < 4; i++) data[i * stride + 3] = fade(data[i * stride + 3]);
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** La pintura se apaga: el color va en rojo, verde, azul y opacidad, de menos a mas. */
    private int fade(int color) {
        int f = look.fade(), r = f >> 16 & 255, g = f >> 8 & 255, b = f & 255;
        return color & 0xFF000000 | (color & 255) * r / 255 | (color >> 8 & 255) * g / 255 << 8 | (color >> 16 & 255) * b / 255 << 16;
    }

    /** Donde se dibujan las manchas de esa cara, o null si no lleva. */
    public VertexConsumer stainsFor(BakedQuad quad) {
        return !aged || stains == null || look.sprite(quad.getDirection()) == null ? null : stains.get();
    }

    /** Una segunda piel, un pelo por delante de la cara que acaba de pasar por bend, con su mancha de oxido, limo o lodo. */
    public BakedQuad stain(BakedQuad quad) {
        TextureAtlasSprite to = look.sprite(quad.getDirection()), from = quad.getSprite();
        float[] n = normal(after);
        int[] data = quad.getVertices().clone();
        int stride = data.length / 4, c = look.tint(quad.getDirection()), color = 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255;
        for (int i = 0; i < 4; i++) {
            int at = i * stride;
            for (int k = 0; k < 3 && n != null; k++) data[at + k] = Float.floatToRawIntBits(after[3 * i + k] + 0.003f * n[k]);
            data[at + 3] = color;
            data[at + 4] = Float.floatToRawIntBits(remap(Float.intBitsToFloat(data[at + 4]), from.getU0(), from.getU1(), to.getU0(), to.getU1()));
            data[at + 5] = Float.floatToRawIntBits(remap(Float.intBitsToFloat(data[at + 5]), from.getV0(), from.getV1(), to.getV0(), to.getV1()));
        }
        return new BakedQuad(data, -1, quad.getDirection(), to, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** De la textura de un bloque a la de la mancha, en el mismo punto. */
    private static float remap(float t, float a0, float a1, float b0, float b1) {
        float k = a1 == a0 ? 0 : Math.max(0, Math.min(1, (t - a0) / (a1 - a0)));
        return b0 + (b1 - b0) * k;
    }
}
