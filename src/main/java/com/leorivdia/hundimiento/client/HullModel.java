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
    /** Lo que cambia en cada costado: por donde pasa la chapa si no es plana, hacia donde mira, por donde va el filete, y la luz que le da. */
    private record Side(float @Nullable [] o, @Nullable Vector3f normal, float @Nullable [] line, int light) {
    }

    private static final ModelProperty<Side[]> SIDES = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();
    /** Por dibujo: seis lados por cada trozo. Los bloques del mismo dibujo comparten caras y solo cambia el tinte. */
    private static final Map<String, List<BakedQuad>[][]> READY = new HashMap<>();

    private final List<BakedQuad>[][] faces;
    private final boolean staggered, plated;
    private final HullBlock.Mark mark;
    private final int paint;
    private final TextureAtlasSprite blank;

    private HullModel(BakedModel plain, List<BakedQuad>[][] faces, boolean staggered, boolean plated, HullBlock block, TextureAtlasSprite blank) {
        super(plain);
        mark = block.mark;
        paint = block.paint;
        this.blank = blank;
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
            return new HullModel(plain, deck, block.style.staggered, false, block, sprites.apply(ShapedModel.BLANK));
        }
        return new HullModel(plain, READY.computeIfAbsent(block.style.art + (block.dark() ? "_o" : plated ? "_c" : ""), art -> bake(art, plated, sprites)), block.style.staggered, plated, block, sprites.apply(ShapedModel.BLANK));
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

    /** Las caras por las que puede pasar el casco. */
    private static final Direction[] HULL = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN};

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        ModelData.Builder out = data.derive().with(WHERE, pos.immutable());
        if (!plated) return out.build();
        Side[] sides = null;
        for (Direction d : HULL) {
            BlockPos front = pos.relative(d);
            BlockState beside = level.getBlockState(front);
            if (beside.canOcclude() && beside.isSolidRender(level, front) || beside.getBlock() instanceof ShapedPlate && beside.getValue(ShapedPlate.FACING) == d) continue;
            double[] skin = SkinLook.skin(level, pos, d);
            float[] o = null, line = d.getAxis() == Direction.Axis.Y ? null : SkinLook.line(level, pos, d);
            Vector3f normal = null;
            if (skin != null) for (int k = 0; k < 4 && o == null; k++) if (Math.abs(skin[k] - 1) > 2e-3) {
                o = new float[]{(float) skin[0], (float) skin[1], (float) skin[2], (float) skin[3]};
                normal = ShapedModel.normal(d, (float) (skin[4] + skin[5] + skin[6] + skin[7]) / 4, (float) (skin[8] + skin[9] + skin[10] + skin[11]) / 4);
            }
            if (o == null && line == null) continue;
            if (sides == null) sides = new Side[6];
            sides[d.get3DDataValue()] = new Side(o, normal, line, net.minecraft.client.renderer.LevelRenderer.getLightColor(level, front));
        }
        if (sides != null) out.with(SIDES, sides);
        if (mark == HullBlock.Mark.PORT) {
            BlockState before = level.getBlockState(pos.relative(state.getValue(PortBlock.FACING)));
            out.with(COVERED, before.getBlock() instanceof ShapedPlate);
        }
        return out.build();
    }

    /** Si delante lleva una plancha conformada, que ya dibuja el cristal y el aro. */
    private static final ModelProperty<Boolean> COVERED = new ModelProperty<>();
    private static final float[] FLAT = {1, 1, 1, 1};

    @Override
    public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return mark == HullBlock.Mark.PORT ? net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent()) : super.getRenderTypes(state, random, data);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        boolean port = mark == HullBlock.Mark.PORT, clear = type == RenderType.translucent();
        Direction out = port ? state == null ? Direction.NORTH : state.getValue(PortBlock.FACING) : null;
        if (side == null) {
            if (!port) return List.of();
            List<BakedQuad> all = new java.util.ArrayList<>();
            boolean covered = Boolean.TRUE.equals(data.get(COVERED));
            Side there = data.get(SIDES) == null ? null : data.get(SIDES)[out.get3DDataValue()];
            float[] o = there != null && there.o != null ? there.o : FLAT;
            if (!covered && (clear || type == null)) PortLook.glass(all, out, o, state == null ? PortBlock.Pane.CERRADO : state.getValue(PortBlock.PANE), 0, blank);
            if (!clear) {
                if (covered) PortLook.tube(all, out, blank);
                else PortLook.ring(all, out, o, 0, blank);
                PortLook.trim(all, out.getOpposite(), FLAT, blank);
            }
            return all;
        }
        if (clear) return List.of();
        BlockPos pos = data.get(WHERE);
        List<BakedQuad> base = faces[side.get3DDataValue()][pos == null ? 4 : piece(pos, side, staggered, plated)];
        Side there = data.get(SIDES) == null ? null : data.get(SIDES)[side.get3DDataValue()];
        boolean holed = port && side.getAxis() == out.getAxis();
        if (there == null && !holed) return base;
        float[] o = there != null && there.o != null ? there.o : FLAT;
        Vector3f normal = there != null && there.normal != null ? there.normal : new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
        List<BakedQuad> all = new java.util.ArrayList<>();
        TextureAtlasSprite sprite = base.getFirst().getSprite();
        if (holed) PortLook.plate(all, side, o, normal, ShapedModel.light(normal, side), sprite);
        else if (o != FLAT) ShapedModel.sheet(all, side, o, normal, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, new TextureAtlasSprite[]{sprite, sprite, sprite});
        else all.addAll(base);
        if (there != null && there.line != null && !holed) ShapedModel.line(all, side, o, normal, there.line, mark == HullBlock.Mark.STRIPE, paint, blank);
        if (there != null && o != FLAT) all.replaceAll(q -> lit(q, there.light));
        return all;
    }

    /** Una cara metida hacia dentro del bloque cogeria la luz de dentro, que es ninguna, y saldria un cuadrado oscuro: lleva la de fuera. */
    private static BakedQuad lit(BakedQuad q, int light) {
        int[] v = q.getVertices().clone();
        for (int k = 0, stride = v.length / 4; k < 4; k++) v[k * stride + net.neoforged.neoforge.client.model.IQuadTransformer.UV2] = light;
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), false);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
