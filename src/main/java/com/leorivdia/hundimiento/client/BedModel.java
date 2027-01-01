package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Bedding;
import com.leorivdia.hundimiento.wreck.Sediment;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** El fondo del mar sin escalones: la arena, la grava, la arcilla y el barro que tienen agua encima se dibujan como una superficie seguida. Los bloques son los de siempre. */
public final class BedModel extends BakedModelWrapper<BakedModel> {
    public static final Set<Block> SOILS = Set.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.CLAY, Blocks.MUD, Blocks.DIRT, Blocks.COARSE_DIRT);
    /** Metros de agua que tiene que haber encima: en la orilla y en los charcos todo sigue siendo de cubos. */
    private static final int DEEP = 4;

    /** Alturas de las cuatro esquinas contadas desde el pie del bloque (x0z0, x1z0, x1z1, x0z1); los lados que no se dibujan, y si este es el bloque de arriba. */
    private record Shape(float @Nullable [] h, int hidden) {
    }

    private static final ModelProperty<Shape> SHAPE = new ModelProperty<>();
    private static final AtomicInteger CHANGES = new AtomicInteger();

    /** Alturas ya miradas, para los bloques de al lado. Cada hilo lleva las suyas, y en cuanto cambia un bloque del fondo se olvidan. */
    private static final class Memo extends Long2FloatOpenHashMap {
        int changes = -1;
        long born;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    }

    private static final ThreadLocal<Memo> MEMO = ThreadLocal.withInitial(Memo::new);

    BedModel(BakedModel plain) {
        super(plain);
    }

    public static boolean soil(BlockState s) {
        return s.getBlock() instanceof Sediment || SOILS.contains(s.getBlock());
    }

    /** Un bloque del fondo ha cambiado: lo que se habia mirado ya no vale. */
    public static void changed() {
        CHANGES.incrementAndGet();
    }

    private static boolean wet(BlockState s) {
        // Una plancha suelta, un coral o un alga no son el fondo: la arena sigue por debajo.
        return s.getFluidState().is(FluidTags.WATER) && !s.canOcclude();
    }

    private static float top(BlockAndTintGetter near, Memo memo, int x, int z, int y) {
        long key = BlockPos.asLong(x, y, z);
        float known = memo.get(key);
        if (known != 0) return known;
        float top = Float.NaN;
        BlockState above = SkinLook.at(near, memo.at.set(x, y + 10, z));
        for (int k = y + 9; k >= y - 9; k--) {
            BlockState s = SkinLook.at(near, memo.at.set(x, k, z));
            if (wet(s) && !(s.getBlock() instanceof Sediment)) {
                above = s;
                continue;
            }
            if (!soil(s) || !wet(above) || above.getBlock() instanceof Sediment || !SkinLook.at(near, memo.at.set(x, k + DEEP, z)).getFluidState().is(FluidTags.WATER)) break;
            top = k + (s.getBlock() instanceof Sediment ? s.getValue(Sediment.LAYERS) / 8f : 1);
            // Cero quiere decir que no se ha mirado.
            if (top == 0) top = 1e-4f;
            break;
        }
        memo.put(key, top);
        return top;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        ModelData plain = super.getModelData(level, pos, state, data);
        if (!com.leorivdia.hundimiento.Config.FONDO_LISO.get()) return plain;
        boolean thin = state.getBlock() instanceof Sediment;
        BlockState above = level.getBlockState(pos.above());
        boolean first = above.getFluidState().is(FluidTags.WATER) && !(above.getBlock() instanceof Sediment);
        if (!first && !soil(above) && above.canOcclude()) return plain;
        if (thin && !state.getFluidState().is(FluidTags.WATER)) return plain;
        Memo memo = MEMO.get();
        long now = System.nanoTime();
        int changes = CHANGES.get();
        if (memo.changes != changes || now - memo.born > 100_000_000L || memo.size() > 60_000) {
            memo.clear();
            memo.changes = changes;
            memo.born = now;
        }
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        float own = top(level, memo, x, z, y);
        // Enterrado: nada que hacer, salvo los que estan justo debajo, a los que se les veria el costado.
        if (Float.isNaN(own) || own > y + 1 + Bedding.STEEP) return plain;
        Bedding.Tops tops = (cx, cz, cy) -> top(level, memo, cx, cz, cy);
        float[] h = {Bedding.corner(tops, x, z, y), Bedding.corner(tops, x + 1, z, y), Bedding.corner(tops, x + 1, z + 1, y), Bedding.corner(tops, x, z + 1, y)};
        int hidden = 0;
        // norte 0-1, este 1-2, sur 2-3, oeste 3-0
        for (int k = 0; k < 4; k++) if (!Float.isNaN(h[k]) && !Float.isNaN(h[k + 1 & 3])) hidden |= 1 << SIDES[k].ordinal();
        if (!first) return hidden == 0 ? plain : plain.derive().with(SHAPE, new Shape(null, hidden)).build();
        for (int k = 0; k < 4; k++) h[k] = (Float.isNaN(h[k]) ? own : h[k]) - y;
        return plain.derive().with(SHAPE, new Shape(h, hidden)).build();
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        Shape shape = data.get(SHAPE);
        if (shape == null || side == Direction.DOWN) return super.getQuads(state, side, random, data, type);
        if (side != null && side != Direction.UP && (shape.hidden >> side.ordinal() & 1) != 0) return List.of();
        List<BakedQuad> plain = super.getQuads(state, side, random, data, type);
        if (shape.h == null) return plain;
        // La cara de arriba de un sedimento no llega al borde del bloque y el juego la da sin lado: tiene que salir con las de arriba, para que coja la luz del agua y no la de dentro de la arena.
        if (side == Direction.UP && plain.isEmpty()) plain = super.getQuads(state, null, random, data, type).stream().filter(q -> q.getDirection() == Direction.UP).toList();
        List<BakedQuad> out = new ArrayList<>(plain.size());
        for (BakedQuad q : plain) {
            Direction d = q.getDirection();
            if (side == null && (d == Direction.UP || d != Direction.DOWN && (shape.hidden >> d.ordinal() & 1) != 0)) continue;
            out.add(d == Direction.DOWN ? q : bend(q, shape.h, d == Direction.UP));
        }
        return out;
    }

    private static BakedQuad bend(BakedQuad q, float[] h, boolean up) {
        int[] v = q.getVertices().clone();
        int stride = v.length / 4;
        float[] px = new float[4], py = new float[4], pz = new float[4];
        for (int k = 0; k < 4; k++) {
            int at = k * stride;
            float x = Float.intBitsToFloat(v[at]), y = Float.intBitsToFloat(v[at + 1]), z = Float.intBitsToFloat(v[at + 2]);
            if (up || y > 0.01f) v[at + 1] = Float.floatToRawIntBits(y = z < 0.5f ? x < 0.5f ? h[0] : h[1] : x < 0.5f ? h[3] : h[2]);
            px[k] = x;
            py[k] = y;
            pz[k] = z;
        }
        if (!up) return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), false);
        Vector3f n = new Vector3f((h[0] + h[3] - h[1] - h[2]) / 2, 1, (h[0] + h[1] - h[2] - h[3]) / 2).normalize();
        float light = Shaders.on() ? 1 : Math.min(1, 0.45f + 0.55f * n.y + 0.22f * (n.x * 0.6f + n.z * 0.8f));
        int packed = (byte) Math.round(n.x * 127) & 255 | ((byte) Math.round(n.y * 127) & 255) << 8 | ((byte) Math.round(n.z * 127) & 255) << 16;
        for (int k = 0; k < 4; k++) {
            int at = k * stride, c = v[at + 3];
            if (light < 0.999f) v[at + 3] = c & 0xFF000000 | Math.round((c >> 16 & 255) * light) << 16 | Math.round((c >> 8 & 255) * light) << 8 | Math.round((c & 255) * light);
            v[at + 7] = packed;
        }
        return new BakedQuad(v, q.getTintIndex(), Direction.UP, q.getSprite(), q.isShade(), false);
    }
}
