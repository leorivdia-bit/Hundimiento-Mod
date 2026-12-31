package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.Hulls;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * El dibujo de un bloque de casco. Una plancha mide nueve bloques por dos, asi que cada bloque ensena el trozo que le toca segun donde esta: el solape, los remaches y las
 * juntas siguen de uno a otro sin que haya que colocarlos de ninguna manera especial.
 */
final class HullModel extends BakedModelWrapper<BakedModel> {
    static final int LONG = 9, TALL = 2;
    private static final ModelProperty<BlockPos> WHERE = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();
    /** Por dibujo: seis lados por cada trozo. Los bloques del mismo dibujo comparten caras y solo cambia el tinte. */
    private static final Map<String, List<BakedQuad>[][]> READY = new HashMap<>();

    private final List<BakedQuad>[][] faces;
    private final boolean staggered;

    private HullModel(BakedModel plain, List<BakedQuad>[][] faces, boolean staggered) {
        super(plain);
        this.faces = faces;
        this.staggered = staggered;
    }

    static void begin() {
        READY.clear();
    }

    static HullModel of(BakedModel plain, HullBlock block, Function<Material, TextureAtlasSprite> sprites) {
        return new HullModel(plain, READY.computeIfAbsent(block.style.art, art -> bake(art, sprites)), block.style.staggered);
    }

    @SuppressWarnings("unchecked")
    private static List<BakedQuad>[][] bake(String art, Function<Material, TextureAtlasSprite> sprites) {
        List<BakedQuad>[][] out = new List[6][LONG * TALL];
        for (int row = 0; row < TALL; row++) for (int col = 0; col < LONG; col++) {
            TextureAtlasSprite sprite = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, Hundimiento.id("block/chapa/" + art + row + "_" + col)));
            for (Direction side : Direction.values()) {
                // En dos de los costados el juego pinta la x al reves: se le da la vuelta para que la plancha siga.
                boolean flip = side == Direction.NORTH || side == Direction.EAST;
                float[] uv = flip ? new float[]{16, 0, 0, 16} : new float[]{0, 0, 16, 16};
                out[side.get3DDataValue()][col + LONG * row] = List.of(BAKERY.bakeQuad(new Vector3f(0, 0, 0), new Vector3f(16, 16, 16), new BlockElementFace(side, 0, "", new BlockFaceUV(uv, 0)), sprite, side, BlockModelRotation.X0_Y0, null, true));
            }
        }
        return out;
    }

    /** El trozo de plancha que le toca a esa cara. Las parcelas de los barcos miden 2048 y siempre empiezan en un multiplo: contando dentro de una, no cambia nunca. */
    static int piece(BlockPos pos, Direction side, boolean staggered) {
        int x = pos.getX() & 2047, y = pos.getY() + 2048, z = pos.getZ() & 2047;
        int along = side.getAxis() == Direction.Axis.X ? z : x, high = side.getAxis() == Direction.Axis.Y ? z : y;
        int strake = high >> 1, row = side.getAxis() == Direction.Axis.Y ? high & 1 : 1 - (high & 1);
        return Math.floorMod(along + (staggered ? 4 * strake : 0), LONG) + LONG * row;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return data.derive().with(WHERE, pos.immutable()).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side == null) return List.of();
        BlockPos pos = data.get(WHERE);
        return faces[side.get3DDataValue()][pos == null ? 4 : piece(pos, side, staggered)];
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
