package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.AnchorBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** El ancla, pegada a la chapa por donde pasa de verdad: el costado es curvo, y en su casilla se quedaba en el aire o metida en el casco. */
final class AnchorModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<float[]> MOVED = new ModelProperty<>();

    AnchorModel(BakedModel plain) {
        super(plain);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        Direction d = state.getValue(AnchorBlock.FACING);
        BlockPos back = pos.relative(d.getOpposite());
        float[] c = Loft.plates(level, back).face(back.getX(), back.getY(), back.getZ(), d.get3DDataValue());
        float up = Loft.lift(Loft.hull(pos), pos, 0.5, 0.5, 0.5);
        float[] m = {0, up, 0};
        if (c != null) {
            int a = d.getAxis() == Direction.Axis.X ? 0 : 2;
            float mean = (c[a] + c[6 + a] + c[12 + a] + c[18 + a]) / 4;
            m[a] = mean - (d.getAxisDirection().getStep() > 0 ? 1 : 0) + d.getAxisDirection().getStep() * com.leorivdia.hundimiento.core.Plates.LAP;
        }
        return data.derive().with(MOVED, m).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        List<BakedQuad> plain = super.getQuads(state, side, random, data, type);
        float[] m = data.get(MOVED);
        if (m == null || plain.isEmpty()) return plain;
        List<BakedQuad> out = new ArrayList<>(plain.size());
        for (BakedQuad q : plain) {
            int[] v = q.getVertices().clone();
            for (int k = 0, stride = v.length / 4; k < 4; k++) for (int a = 0; a < 3; a++) v[k * stride + a] = Float.floatToRawIntBits(Float.intBitsToFloat(v[k * stride + a]) + m[a]);
            out.add(new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion()));
        }
        return out;
    }
}
