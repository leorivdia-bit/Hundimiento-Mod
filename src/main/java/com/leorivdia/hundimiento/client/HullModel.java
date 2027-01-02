package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.PortBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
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
    /** Lo que se mueven las esquinas de abajo y las de arriba para llegar a la chapa (ver Plates.hem). */
    private static final ModelProperty<float[][]> HEM = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();
    /** Por dibujo: seis lados por cada trozo. Los bloques del mismo dibujo comparten caras y solo cambia el tinte. */
    private static final Map<String, List<BakedQuad>[][]> READY = new HashMap<>();

    private final List<BakedQuad>[][] faces;
    private final boolean staggered;
    /** La chapa pintada de los techos, si es una cubierta. */
    private final List<BakedQuad> @Nullable [][] ceiling;
    /** Los cantos que dan a la chapa del casco, en un bit cada uno. */
    private static final ModelProperty<Integer> EDGE = new ModelProperty<>();

    private HullModel(BakedModel plain, List<BakedQuad>[][] faces, boolean staggered, List<BakedQuad> @Nullable [][] ceiling) {
        super(plain);
        this.ceiling = ceiling;
        this.faces = faces;
        this.staggered = staggered;
    }

    static void begin() {
        READY.clear();
    }

    static HullModel of(BakedModel plain, HullBlock block, Function<Material, TextureAtlasSprite> sprites) {
        // Los techos de un barco van pintados de blanco, sea de lo que sea la cubierta por arriba.
        if (block.style.role == com.leorivdia.hundimiento.plate.Hulls.Role.STEEL_DECK) {
            List<BakedQuad>[][] deck = READY.computeIfAbsent(block.style.art, art -> bake(art, false, sprites)).clone();
            List<BakedQuad>[][] white = READY.computeIfAbsent("techo", art -> bake("soldada", false, 1, sprites));
            deck[Direction.DOWN.get3DDataValue()] = white[Direction.DOWN.get3DDataValue()];
            return new HullModel(plain, deck, block.style.staggered, white);
        }
        return new HullModel(plain, READY.computeIfAbsent(block.style.art, art -> bake(art, false, sprites)), block.style.staggered, null);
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

    /** Lo que sube el arrufo por cada lado: por el principio y por el final de la rebanada, abajo y arriba; y si el barco va a lo largo de x. null si no sube. */
    static float @Nullable [] lift(BlockPos pos) {
        Loft.Hull h = Loft.hull(pos);
        if (h.rise() == null) return null;
        float[] l = {Loft.lift(h, pos, 0, 0, 0), Loft.lift(h, pos, h.alongX() ? 1 : 0, 0, h.alongX() ? 0 : 1), Loft.lift(h, pos, 0, 1, 0), Loft.lift(h, pos, h.alongX() ? 1 : 0, 1, h.alongX() ? 0 : 1), h.alongX() ? 1 : 0};
        return Math.abs(l[0]) + Math.abs(l[1]) + Math.abs(l[2]) + Math.abs(l[3]) < 0.004f ? null : l;
    }

    /** Las mismas caras, subidas con el arrufo. */
    static List<BakedQuad> lifted(List<BakedQuad> quads, float @Nullable [] l) {
        if (l == null || quads.isEmpty()) return quads;
        List<BakedQuad> out = new java.util.ArrayList<>(quads.size());
        for (BakedQuad q : quads) {
            int[] v = q.getVertices().clone();
            for (int k = 0, stride = v.length / 4; k < 4; k++) {
                float t = Float.intBitsToFloat(v[k * stride + (l[4] > 0 ? 0 : 2)]), y = Float.intBitsToFloat(v[k * stride + 1]), a = l[0] + t * (l[1] - l[0]), b = l[2] + t * (l[3] - l[2]);
                v[k * stride + 1] = Float.floatToRawIntBits(y + a + Math.max(0, Math.min(1, y)) * (b - a));
            }
            out.add(new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion()));
        }
        return out;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        ModelData.Builder out = data.derive().with(WHERE, pos.immutable());
        com.leorivdia.hundimiento.core.Plates plates = Loft.plates(level, pos);
        float[] low = plates.hem(pos.getX(), pos.getY(), pos.getZ(), pos.getY()), high = plates.hem(pos.getX(), pos.getY() + 1, pos.getZ(), pos.getY());
        if (low != null || high != null) out.with(HEM, new float[][]{low, high});
        // El canto de una cubierta que da a la chapa no se ve, salvo por alguna rendija de la curva: que por ahi asome pintura blanca, y no madera.
        if (ceiling != null) {
            int edge = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (SkinLook.at(level, pos.relative(d)).getBlock() instanceof HullBlock h && h.style.plated && !h.dark()) edge |= 1 << d.get3DDataValue();
            if (edge != 0) out.with(EDGE, edge);
        }
        return out.build();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side == null) return List.of();
        BlockPos pos = data.get(WHERE);
        Integer edge = ceiling == null ? null : data.get(EDGE);
        List<BakedQuad> quads = (edge != null && (edge >> side.get3DDataValue() & 1) != 0 ? ceiling : faces)[side.get3DDataValue()][pos == null ? 4 : piece(pos, side, staggered, false)];
        float[][] hem = side.getAxis() == Direction.Axis.Y ? data.get(HEM) : null;
        float[] h = hem == null ? null : hem[side == Direction.UP ? 1 : 0];
        if (h == null) return quads;
        List<BakedQuad> out = new java.util.ArrayList<>(quads.size());
        for (BakedQuad q : quads) {
            int[] v = q.getVertices().clone();
            for (int k = 0, stride = v.length / 4; k < 4; k++) {
                float x = Float.intBitsToFloat(v[k * stride]), z = Float.intBitsToFloat(v[k * stride + 2]);
                int c = (x > 0.5f ? 1 : 0) | (z > 0.5f ? 2 : 0);
                v[k * stride] = Float.floatToRawIntBits(x + h[2 * c]);
                v[k * stride + 2] = Float.floatToRawIntBits(z + h[2 * c + 1]);
            }
            out.add(new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion()));
        }
        return out;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
