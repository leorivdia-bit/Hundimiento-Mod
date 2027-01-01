package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Skin;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lo que una plancha necesita saber de las de alrededor para dibujarse: por donde pasa la chapa de verdad y por donde va la linea de la cubierta. Mira mucho mas lejos que un bloque,
 * y Sodium solo ensena dos a cada lado del trozo que esta montando: se pregunta al mundo directamente.
 */
final class SkinLook {
    private static final Map<BlockState, Integer> CODES = new ConcurrentHashMap<>();

    private SkinLook() {
    }

    /** El bloque que hay ahi, desde cualquier hilo. */
    static BlockState at(BlockAndTintGetter near, BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return near.getBlockState(pos);
        try {
            return level.getBlockState(pos);
        } catch (RuntimeException e) {
            // Se estaba cambiando en ese mismo instante: al acabar se volvera a montar este trozo.
            return Blocks.AIR.defaultBlockState();
        }
    }

    private static int code(BlockState s) {
        if (s.isAir()) return Skin.EMPTY;
        return CODES.computeIfAbsent(s, k -> {
            if (k.getBlock() instanceof ShapedPlate)
                return Skin.plate(k.getValue(ShapedPlate.FACING).ordinal(), k.getValue(ShapedPlate.A), k.getValue(ShapedPlate.B), k.getValue(ShapedPlate.C), k.getValue(ShapedPlate.D));
            return k.getBlock() instanceof HullBlock || k.canOcclude() && net.minecraft.world.level.block.Block.isShapeFullBlock(k.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) ? Skin.CUBE : Skin.EMPTY;
        });
    }

    /** Ver Skin.of: las cuatro esquinas de la chapa y sus pendientes, o null. */
    static double @Nullable [] skin(BlockAndTintGetter near, BlockPos pos, Direction face) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        return Skin.of((x, y, z) -> code(at(near, p.set(x, y, z))), pos.getX(), pos.getY(), pos.getZ(), face.ordinal());
    }

    /** Altura del centro del filete en su bloque. */
    private static final double LINE = 0.77, WIDE = 4.5;
    private static final int LONG = 11;

    /**
     * La linea de la cubierta: la altura, contada desde el pie de este bloque, a la que pasa el filete por el principio y por el final de la cara. En un barco sube hacia las puntas en una
     * curva suave, y los bloques la suben a saltos: se busca la curva de la que salieron. null si no pasa por aqui cerca.
     */
    static float @Nullable [] line(BlockAndTintGetter near, BlockPos pos, Direction face) {
        BlockPos from = null;
        for (int dy = 0; dy < 3 && from == null; dy++) from = striped(near, pos.above(dy == 0 ? 0 : dy == 1 ? 1 : -1), face);
        if (from == null) return null;
        Direction way = Direction.fromAxisAndDirection(ShapedPlate.u(face), Direction.AxisDirection.POSITIVE);
        int[] high = new int[2 * LONG + 1];
        int lo = 0, hi = 0;
        high[LONG] = from.getY() - pos.getY();
        for (int side = -1; side <= 1; side += 2) {
            BlockPos at = from;
            for (int k = 1; k <= LONG; k++) {
                BlockPos beside = at.relative(way, side), next = null;
                for (int dy = 0; dy < 3 && next == null; dy++) next = striped(near, beside.above(dy == 0 ? 0 : dy == 1 ? 1 : -1), face);
                if (next == null) break;
                at = next;
                high[LONG + side * k] = at.getY() - pos.getY();
                if (side < 0) lo = -k;
                else hi = k;
            }
        }
        return new float[]{(float) curve(high, lo, hi, 0), (float) curve(high, lo, hi, 1)};
    }

    /** La curva de segundo grado que mejor sigue a los saltos alrededor de ese borde del bloque. */
    private static double curve(int[] high, int lo, int hi, int edge) {
        double[] s = new double[5], t = new double[3];
        boolean bent = false;
        // Por los dos lados del borde, lo mismo: si no, el bloque de al lado sacaria otra altura.
        for (int k = Math.max(lo, edge - LONG); k <= Math.min(hi, edge + LONG - 1); k++) {
            double x = k + 0.5 - edge, w = Math.exp(-x * x / (2 * WIDE * WIDE)), y = high[LONG + k] - high[LONG];
            if (y != 0) bent = true;
            double p = w;
            for (int n = 0; n < 5; n++, p *= x) {
                s[n] += p;
                if (n < 3) t[n] += p * y;
            }
        }
        double base = high[LONG] + LINE;
        if (!bent) return base;
        s[4] += 1e-3;
        s[2] += 1e-3;
        double a = s[2] * s[4] - s[3] * s[3], b = s[1] * s[4] - s[3] * s[2], c = s[1] * s[3] - s[2] * s[2], det = s[0] * a - s[1] * b + s[2] * c;
        if (Math.abs(det) < 1e-9) return base;
        return base + (t[0] * a - s[1] * (t[1] * s[4] - s[3] * t[2]) + s[2] * (t[1] * s[3] - s[2] * t[2])) / det;
    }

    /** El filete que hay en esa fila, hasta dos bloques hacia dentro o hacia fuera: en la curva, el de al lado no cae en el mismo sitio. */
    private static @Nullable BlockPos striped(BlockAndTintGetter near, BlockPos pos, Direction face) {
        for (int k = 0; k < 5; k++) {
            BlockPos at = k == 0 ? pos : pos.relative(face, (k & 1) == 1 ? (k + 1) / 2 : -k / 2);
            if (at(near, at).getBlock() instanceof HullBlock h && h.mark == HullBlock.Mark.STRIPE) return at;
        }
        return null;
    }
}
