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
import net.minecraft.resources.ResourceLocation;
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
    static final int LONG = 9, TALL = 2, PIECES = LONG * TALL;
    /** Planchas distintas de cada clase: ver tools/remachado.py. */
    private static final int VARIANTS = 4;
    private static final ModelProperty<BlockPos> WHERE = new ModelProperty<>();
    /** Como sube o baja el filete en cada costado: de 0 a 8 por cara, ver ShapedModel.ramp. */
    private static final ModelProperty<int[]> RAMPS = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();
    /** Por dibujo: seis lados por cada trozo. Los bloques del mismo dibujo comparten caras y solo cambia el tinte. */
    private static final Map<String, List<BakedQuad>[][]> READY = new HashMap<>();

    private final List<BakedQuad>[][] faces;
    private final boolean staggered, plated;
    /** Lo que lleva encima cada costado: el filete o el portillo. */
    private final List<BakedQuad>[][] over;
    private final boolean striped;

    @SuppressWarnings("unchecked")
    private HullModel(BakedModel plain, List<BakedQuad>[][] faces, boolean staggered, boolean plated, HullBlock.Mark mark, TextureAtlasSprite blank) {
        super(plain);
        over = new List[6][9];
        striped = mark == HullBlock.Mark.STRIPE;
        if (mark != HullBlock.Mark.NONE) for (Direction d : Direction.Plane.HORIZONTAL) for (int r = 0; r < 9; r++) over[d.get3DDataValue()][r] = striped || r == 4 ? ShapedModel.over(mark, d, new float[]{1, 1, 1, 1}, r, blank) : over[d.get3DDataValue()][4];
        this.plated = plated;
        this.faces = faces;
        this.staggered = staggered;
    }

    static void begin() {
        READY.clear();
    }

    static HullModel of(BakedModel plain, HullBlock block, Function<Material, TextureAtlasSprite> sprites) {
        boolean plated = block.style.plated;
        // Los techos de un barco van pintados de blanco, sea de lo que sea la cubierta por arriba.
        if (block.style.role == com.leorivdia.hundimiento.plate.Hulls.Role.STEEL_DECK) {
            List<BakedQuad>[][] deck = READY.computeIfAbsent(block.style.art, art -> bake(art, false, sprites)).clone();
            deck[Direction.DOWN.get3DDataValue()] = READY.computeIfAbsent("techo", art -> bake("soldada", false, 1, sprites))[Direction.DOWN.get3DDataValue()];
            return new HullModel(plain, deck, block.style.staggered, false, block.mark, sprites.apply(ShapedModel.BLANK));
        }
        return new HullModel(plain, READY.computeIfAbsent(block.style.art + (block.dark() ? "_o" : plated ? "_c" : ""), art -> bake(art, plated, sprites)), block.style.staggered, plated, block.mark, sprites.apply(ShapedModel.BLANK));
    }

    @SuppressWarnings("unchecked")
    private static List<BakedQuad>[][] bake(String art, boolean plated, Function<Material, TextureAtlasSprite> sprites) {
        return bake(art, plated, 0, sprites);
    }

    @SuppressWarnings("unchecked")
    private static List<BakedQuad>[][] bake(String art, boolean plated, int tint, Function<Material, TextureAtlasSprite> sprites) {
        List<BakedQuad>[][] out = new List[6][plated ? 2 * VARIANTS * PIECES : PIECES];
        for (int set = 0; set < out[0].length / PIECES; set++) for (int row = 0; row < TALL; row++) for (int col = 0; col < LONG; col++) {
            TextureAtlasSprite sprite = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, sprite(art, plated ? set : -1, row, col)));
            for (Direction side : Direction.values()) {
                // En dos de los costados el juego pinta la x al reves: se le da la vuelta para que la plancha siga.
                boolean flip = side == Direction.NORTH || side == Direction.EAST;
                float[] uv = flip ? new float[]{16, 0, 0, 16} : new float[]{0, 0, 16, 16};
                out[side.get3DDataValue()][col + LONG * row + PIECES * set] = List.of(BAKERY.bakeQuad(new Vector3f(0, 0, 0), new Vector3f(16, 16, 16), new BlockElementFace(side, tint, "", new BlockFaceUV(uv, 0)), sprite, side, BlockModelRotation.X0_Y0, null, true));
            }
        }
        return out;
    }

    /** El dibujo de un trozo. Con planchas distintas, set dice cual: primero las de fuera y luego las de dentro. */
    static ResourceLocation sprite(String art, int set, int row, int col) {
        return Hundimiento.id("block/chapa/" + art + (set < 0 ? "" : set / VARIANTS + "" + set % VARIANTS + "_") + row + "_" + col);
    }

    /** Cual de las planchas toca: las tracas pares van por fuera y las impares por dentro, y a lo largo se barajan. */
    static int set(int strake, int plank) {
        int k = plank * 73856093 ^ strake * 19349663;
        return (strake & 1) * VARIANTS + ((k ^ k >> 13) & 0x7FFFFFFF) % VARIANTS;
    }

    /** El trozo de plancha que le toca a esa cara. Las parcelas de los barcos miden 2048 y siempre empiezan en un multiplo: contando dentro de una, no cambia nunca. */
    static int piece(BlockPos pos, Direction side, boolean staggered, boolean plated) {
        int x = pos.getX() & 2047, y = pos.getY() + 2048, z = pos.getZ() & 2047;
        int along = side.getAxis() == Direction.Axis.X ? z : x, high = side.getAxis() == Direction.Axis.Y ? z : y;
        int strake = high >> 1, row = side.getAxis() == Direction.Axis.Y ? high & 1 : 1 - (high & 1);
        int u = along + (staggered ? 4 * strake : 0);
        return Math.floorMod(u, LONG) + LONG * row + (plated ? PIECES * set(strake, Math.floorDiv(u, LONG)) : 0);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (!striped) return data.derive().with(WHERE, pos.immutable()).build();
        int[] ramps = new int[6];
        for (Direction d : Direction.Plane.HORIZONTAL) ramps[d.get3DDataValue()] = ShapedModel.ramp(level, pos, d);
        return data.derive().with(WHERE, pos.immutable()).with(RAMPS, ramps).build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side == null) return List.of();
        BlockPos pos = data.get(WHERE);
        List<BakedQuad> base = faces[side.get3DDataValue()][pos == null ? 4 : piece(pos, side, staggered, plated)], extra = over[side.get3DDataValue()][striped && data.get(RAMPS) != null ? data.get(RAMPS)[side.get3DDataValue()] : 4];
        if (extra == null) return base;
        List<BakedQuad> all = new java.util.ArrayList<>(base);
        all.addAll(extra);
        return all;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
