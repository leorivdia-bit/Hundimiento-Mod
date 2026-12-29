package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Tint;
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
        aged = look.start(level, state, pos);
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
        veiled = null;
        drained = null;
        if (aged) {
            look.face(quad.getDirection(), quad.getSprite());
            for (int i = 0; i < 4; i++) {
                tints[i] = look.tint(before[3 * i], before[3 * i + 1], before[3 * i + 2]);
                if (look.washed()) data[i * stride + 3] = times(data[i * stride + 3], look.wash(tints[i]));
            }
            if (look.veil != null) {
                BakedQuad over = cover(quad, data, look.veil, look.full ? 0 : 0.003f, false);
                if (look.run != null) drained = cover(quad, data, look.run, 0.005f, true);
                // Con la patina completa el dibujo de debajo ya no se ve: una cara menos.
                if (look.full) return over;
                veiled = over;
            }
        }
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** Los colores van en rojo, verde, azul y opacidad, de menos a mas; by, en cambio, con el rojo arriba. */
    private static int times(int color, int by) {
        return color & 0xFF000000 | (color & 255) * (by >> 16 & 255) / 255 | (color >> 8 & 255) * (by >> 8 & 255) / 255 << 8 | (color >> 16 & 255) * (by & 255) / 255 << 16;
    }

    private static int flip(int rgb) {
        return 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >> 16 & 255;
    }

    private final int[] tints = new int[4];
    /** Lo que va encima de la ultima cara que ha pasado por bend: la patina que todavia no la tapa entera y el chorreton. */
    private BakedQuad veiled, drained;

    public BakedQuad veiled() {
        return veiled;
    }

    public BakedQuad drained() {
        return drained;
    }

    /** Donde se dibuja lo que va encima. */
    public VertexConsumer over() {
        return stains == null ? null : stains.get();
    }

    /** La misma cara con otro dibujo y su tinte en cada esquina, un pelo por delante. */
    private BakedQuad cover(BakedQuad quad, int[] shape, TextureAtlasSprite to, float lift, boolean rust) {
        int[] data = shape.clone();
        int stride = data.length / 4;
        float[] n = normal(after);
        for (int i = 0; i < 4; i++) {
            int at = i * stride;
            float x = before[3 * i], y = before[3 * i + 1], z = before[3 * i + 2];
            for (int k = 0; k < 3 && n != null && lift > 0; k++) data[at + k] = Float.floatToRawIntBits(after[3 * i + k] + lift * n[k]);
            data[at + 3] = flip(rust ? Tint.rust(tints[i], 0.62) : tints[i]);
            data[at + 4] = Float.floatToRawIntBits(to.getU((float) look.veilU(x, y, z)));
            data[at + 5] = Float.floatToRawIntBits(to.getV((float) look.veilV(x, y, z)));
        }
        return new BakedQuad(data, -1, quad.getDirection(), to, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** Los carambanos de oxido que cuelgan del bloque, cuando pasa su cara de abajo; null si no le tocan. Dos planos cruzados, vistos por los dos lados. */
    public BakedQuad[] drips(BakedQuad quad) {
        if (!aged || quad.getDirection() != look.up().getOpposite()) return null;
        TextureAtlasSprite sprite = look.drip();
        if (sprite == null) return null;
        Direction down = quad.getDirection();
        float length = look.dripLength();
        int color = flip(look.dripTint());
        BakedQuad[] out = new BakedQuad[4];
        for (int plane = 0; plane < 2; plane++) {
            // Las dos puntas de arriba, sobre la cara de abajo del bloque.
            Direction.Axis wide = plane == 0 ? down.getAxis() == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X : down.getAxis() == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
            float[][] p = new float[4][];
            for (int e = 0; e < 2; e++) {
                float x = place(Direction.Axis.X, wide, down, e), y = place(Direction.Axis.Y, wide, down, e), z = place(Direction.Axis.Z, wide, down, e);
                float[] m = at(x, y, z);
                p[e] = new float[]{x + m[0], y + m[1], z + m[2]};
                p[3 - e] = new float[]{p[e][0] + length * down.getStepX(), p[e][1] + length * down.getStepY(), p[e][2] + length * down.getStepZ()};
            }
            for (int face = 0; face < 2; face++) {
                int[] data = new int[32];
                float[] flat = new float[12];
                for (int i = 0; i < 4; i++) {
                    int from = face == 0 ? i : 3 - i;
                    System.arraycopy(p[from], 0, flat, 3 * i, 3);
                    for (int k = 0; k < 3; k++) data[8 * i + k] = Float.floatToRawIntBits(p[from][k]);
                    data[8 * i + 3] = color;
                    data[8 * i + 4] = Float.floatToRawIntBits(sprite.getU(from == 0 || from == 3 ? 0 : 1));
                    data[8 * i + 5] = Float.floatToRawIntBits(sprite.getV(from < 2 ? 0 : 1));
                }
                float[] n = normal(flat);
                for (int i = 0; i < 4 && n != null; i++) data[8 * i + 7] = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
                out[2 * plane + face] = new BakedQuad(data, -1, down, sprite, false, false);
            }
        }
        return out;
    }

    private static float place(Direction.Axis axis, Direction.Axis wide, Direction down, int end) {
        if (axis == down.getAxis()) return down.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        return axis == wide ? end : 0.5f;
    }
}
