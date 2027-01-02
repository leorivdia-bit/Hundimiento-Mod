package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Corners;
import com.leorivdia.hundimiento.core.Plates;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.Hulls;
import com.leorivdia.hundimiento.plate.PortBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
import com.leorivdia.hundimiento.plate.TrimBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * El dibujo de la chapa del casco, sea un cubo o una plancha conformada. Cada cara que da a la calle va entre cuatro esquinas que comparte con las de al lado (ver core.Corners), y las
 * hiladas van una por fuera y otra por dentro, con su canto de verdad.
 */
final class ShapedModel extends BakedModelWrapper<BakedModel> {
    /**
     * c, las esquinas de cada cara abierta (ver Plates.face); inner, las caras que dan al interior; outer, si su hilada va por fuera; low, si es el bloque de abajo de la hilada; strake, cual es;
     * rims, en que cantos asoma (1, el de abajo; 2, el de arriba; 4 y 8, los de los lados, a lo largo del barco); deck, la cubierta que llega hasta el borde por arriba, si la hay; glow, la luz que le da a cada cara.
     */
    private record Place(BlockPos pos, float[][] c, int inner, boolean outer, boolean low, int rims, int strake, boolean alongX, @Nullable BlockState deck, int[][] glow, float[][] dim, int @Nullable [][] cabin, int torn, int through) {
    }

    private static final ModelProperty<Place> WHERE = new ModelProperty<>();
    /** Un dibujo liso y blanco, para pintar encima lo que haga falta. */
    static final Material BLANK = new Material(TextureAtlas.LOCATION_BLOCKS, com.leorivdia.hundimiento.Hundimiento.id("block/chapa/pintura"));
    private final TextureAtlasSprite[] light = new TextureAtlasSprite[8 * HullModel.PIECES], dark = new TextureAtlasSprite[8 * HullModel.PIECES];
    private final HullBlock block;
    private final TextureAtlasSprite blank;
    private final Function<Material, TextureAtlasSprite> sprites;
    /** Los colores con los que se tine cada dibujo: el de la chapa, y el blanco y el negro de la traca del filete. */
    private final int own, white, black;

    ShapedModel(BakedModel plain, HullBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        this.block = block;
        this.sprites = sprites;
        blank = sprites.apply(BLANK);
        for (int k = 0; k < light.length; k++) {
            int piece = k % HullModel.PIECES;
            light[k] = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco_c", k / HullModel.PIECES, piece / HullModel.LONG, piece % HullModel.LONG)));
            dark[k] = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco_o", k / HullModel.PIECES, piece / HullModel.LONG, piece % HullModel.LONG)));
        }
        own = block.tint();
        white = Hulls.get(Hulls.Style.REMACHADA, net.minecraft.world.item.DyeColor.WHITE).tint();
        black = Hulls.get(Hulls.Style.REMACHADA, net.minecraft.world.item.DyeColor.BLACK).tint();
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos at, BlockState state, ModelData data) {
        BlockPos pos = Loft.shown(at);
        Loft.Hull hull = Loft.hull(pos);
        Plates plates = Loft.plates(level, pos);
        float[][] c = new float[6][];
        int plane = Loft.plane(hull, pos);
        int[][] glow = new int[6][];
        for (int f = 0; f < 6; f++) {
            c[f] = plates.face(pos.getX(), pos.getY(), pos.getZ(), f);
            if (c[f] == null) continue;
            glow[f] = soft(level, pos.relative(Direction.from3DDataValue(f)), f);
        }
        int inner = Loft.inner(hull, plates, pos, state, c);
        // La cara de la traca del filete que queda por dentro de una amurada, al pie de un frente, no es costado: va pintada como el resto de la pared.
        if (block.mark == HullBlock.Mark.STRIPE) for (Direction d : Direction.Plane.HORIZONTAL)
            if (c[d.get3DDataValue()] != null && SkinLook.at(level, pos.relative(d)).getBlock() instanceof TrimBlock t && t.kind == TrimBlock.Kind.BULWARK) inner |= 1 << d.get3DDataValue();
        for (int f = 0; f < 6; f++) {
            if ((inner >> f & 1) == 0) continue;
            // Sus esquinas pueden caer en la misma chapa de fuera: se meten un poco, para que no asomen por ella.
            for (int k = 0; k < 4; k++) for (int q = 0; q < 3; q++) c[f][6 * k + q] -= 0.14f * c[f][6 * k + 3 + q];
        }
        // Las caras que han quedado al aire porque falta la chapa de al lado: no son pared pintada, son el canto del desgarro.
        int torn = 0;
        for (int f = 0; f < 6; f++) if (c[f] != null && Loft.gone(pos.relative(Direction.from3DDataValue(f)))) torn |= 1 << f;
        // Un casco alisado a mano: todas sus caras van con la curva, tambien los frentes de los escalones.
        if (c.length > 0 && com.leorivdia.hundimiento.core.Skin.faired(SkinLook.code(state))) torn |= 64;
        if (block instanceof ShapedPlate && state.isCollisionShapeFullBlock(level, at)) torn |= 128;
        // La luz de dentro del barco, para la cara de dentro de la chapa. null si detras hay algo macizo y no se llega a ver.
        int[][] cabin = new int[6][];
        boolean bent = state.getBlock() instanceof ShapedPlate && (state.getValue(ShapedPlate.A) != 2 || state.getValue(ShapedPlate.B) != 2 || state.getValue(ShapedPlate.C) != 2 || state.getValue(ShapedPlate.D) != 2);
        for (int f = 0; f < 6; f++) {
            BlockPos behind = pos.relative(Direction.from3DDataValue(f).getOpposite());
            cabin[f] = c[f] == null || f == 1 || (inner >> f & 1) != 0 || !bent && SkinLook.at(level, behind).isSolidRender(level, behind) ? null : soft(level, behind, f);
        }
        // La cubierta llega hasta la borda: el canto de la chapa no asoma por arriba como una sierra blanca.
        BlockState deck = null;
        if (c[1] != null) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = SkinLook.at(level, pos.relative(d));
            if (s.getBlock() instanceof HullBlock h && !h.style.plated && (h.style.role == Hulls.Role.STEEL_DECK || h.style.role == Hulls.Role.TIMBER)) deck = s;
        }
        return data.derive().with(WHERE, new Place(pos.immutable(), c, inner, block instanceof ShapedPlate && plates.outer(pos.getY(), plane), plates.low(pos.getY(), plane), rims(level, plates, pos, hull.alongX(), plane, (torn & 64) != 0), plates.strake(pos.getY(), plane), hull.alongX(), deck, glow, dim(level, pos, c), cabin, torn, block.mark == HullBlock.Mark.PORT ? net.minecraft.client.renderer.LevelRenderer.getLightColor(level, at) : 0)).build();
    }

    private @Nullable PortBlock.Pane pane(@Nullable BlockState s) {
        return block.mark != HullBlock.Mark.PORT ? null : s != null && s.hasProperty(PortBlock.PANE) ? s.getValue(PortBlock.PANE) : PortBlock.Pane.CERRADO;
    }

    private static Direction facing(@Nullable BlockState s) {
        return s == null ? Direction.NORTH : s.hasProperty(ShapedPlate.FACING) ? s.getValue(ShapedPlate.FACING) : s.hasProperty(PortBlock.FACING) ? s.getValue(PortBlock.FACING) : Direction.NORTH;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        Place place = data.get(WHERE);
        if (place == null) place = alone(state);
        // Un cubo reparte sus caras por lados, para que el juego se salte las tapadas; una plancha las da todas juntas.
        boolean cube = !(block instanceof ShapedPlate);
        boolean clear = type == RenderType.translucent();
        PortBlock.Pane pane = pane(state);
        List<BakedQuad> quads = new ArrayList<>();
        if (side == null && pane != null) {
            Direction f = facing(state);
            PortLook.Sheet sea = sheet(place, f, 0), cabin = sheet(place, f.getOpposite(), 0);
            if (clear || type == null) PortLook.glass(quads, block.square(), f, sea, cabin, pane, blank);
            if (!clear) PortLook.frame(quads, block.square(), f, sea, cabin, blank);
        }
        if (clear) return quads;
        if (cube && side == null) return quads;
        if (!cube && side != null) return List.of();
        for (Direction d : Direction.values()) {
            if (cube && d != side) continue;
            float[] c = place.c[d.get3DDataValue()];
            if (c == null) continue;
            int from = quads.size();
            draw(quads, place, d, c, pane != null && d.getAxis() == facing(state).getAxis());
            // Una cara metida hacia dentro del bloque cogeria la luz de dentro, que es ninguna: lleva la de la calle.
            if (place.glow != null) for (int k = from; k < quads.size(); k++) quads.set(k, lit(place.through == 0 ? quads.get(k) : level(quads.get(k), d), place.glow[d.get3DDataValue()], place.dim[d.get3DDataValue()], d, flush(quads.get(k), d, (place.torn & 128) != 0) ? 0 : place.through));
            if (place.cabin != null && place.cabin[d.get3DDataValue()] != null && pane == null && wide(c)) quads.add(lit(lining(place, d, c), place.cabin[d.get3DDataValue()], NO_SHADE, d, 0));
        }
        return quads;
    }

    /**
     * Por que lados de cada cara acaba la hilada que monta por fuera, cuatro por cara: abajo, arriba, y los dos a lo largo. Cuenta la cara de al lado y no el bloque: en un escalon del casco
     * el bloque de debajo tambien es chapa que monta, pero ahi no sigue la misma cara, y sin canto se veia la bodega por una raya del grueso de la plancha.
     */
    private static int rims(BlockAndTintGetter level, Plates plates, BlockPos pos, boolean alongX, int plane, boolean faired) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ(), out = 0;
        boolean below = faired ? plates.outer(y - 1, plane) : laps(level, plates, pos.below(), plane), above = laps(level, plates, pos.above(), plane);
        boolean back = laps(level, plates, pos.relative(alongX ? Direction.WEST : Direction.NORTH), plane - 1), ahead = laps(level, plates, pos.relative(alongX ? Direction.EAST : Direction.SOUTH), plane + 1);
        for (int f = 0; f < 6; f++) {
            int b = 0;
            if (!(below && (faired || plates.open(x, y - 1, z, f)))) b |= 1;
            if (!(above && (faired || plates.open(x, y + 1, z, f)))) b |= 2;
            if (!(back && plates.open(x - (alongX ? 1 : 0), y, z - (alongX ? 0 : 1), f))) b |= 4;
            if (!(ahead && plates.open(x + (alongX ? 1 : 0), y, z + (alongX ? 0 : 1), f))) b |= 8;
            out |= b << 4 * f;
        }
        return out;
    }

    /** Si la chapa de ahi monta por fuera. Solo la del casco alisado: un bloque suelto es un cubo y nada mas. */
    private static boolean laps(BlockAndTintGetter level, Plates plates, BlockPos pos, int plane) {
        return SkinLook.at(level, pos).getBlock() instanceof ShapedPlate && plates.outer(pos.getY(), plane);
    }

    /** En la mano, o donde no se sabe lo que hay alrededor. */
    private Place alone(@Nullable BlockState s) {
        float[][] c = new float[6][];
        for (int f = 0; f < 6; f++) {
            Direction d = Direction.from3DDataValue(f);
            c[f] = new float[24];
            for (int k = 0; k < 4; k++) {
                Vector3f p = at(d, k == 1 || k == 2 ? 1 : 0, k >= 2 ? 1 : 0, 1);
                c[f][6 * k] = p.x;
                c[f][6 * k + 1] = p.y;
                c[f][6 * k + 2] = p.z;
            }
        }
        if (s != null && s.getBlock() instanceof ShapedPlate) {
            Direction d = s.getValue(ShapedPlate.FACING);
            float[] o = c[d.get3DDataValue()];
            for (int k = 0; k < 4; k++) {
                Vector3f p = at(d, k == 1 || k == 2 ? 1 : 0, k >= 2 ? 1 : 0, (float) Corners.reach(s.getValue(k == 0 ? ShapedPlate.A : k == 1 ? ShapedPlate.B : k == 2 ? ShapedPlate.C : ShapedPlate.D)));
                o[6 * k] = p.x;
                o[6 * k + 1] = p.y;
                o[6 * k + 2] = p.z;
            }
        }
        // En la mano, la que se curva se distingue de la plana: mas estrecha por abajo, como un trozo de amura.
        if (s == null && block instanceof ShapedPlate) for (float[] o : c) for (int k = 0; k < 4; k++) {
            float in = 1 - 0.34f * (1 - o[6 * k + 1]);
            o[6 * k] = 0.5f + (o[6 * k] - 0.5f) * in;
            o[6 * k + 2] = 0.5f + (o[6 * k + 2] - 0.5f) * in;
        }
        return new Place(BlockPos.ZERO, c, 0, false, true, 0, 0, false, null, null, null, null, 0, 0);
    }

    /** La sombra de rincon de toda la vida: cada esquina de una cara se oscurece con los bloques que tiene delante. Las planchas curvas no cuentan, que forman una sola pared con ella. */
    private static float[][] dim(BlockAndTintGetter level, BlockPos pos, float[][] c) {
        float[][] out = new float[6][];
        for (int f = 0; f < 6; f++) {
            if (c[f] == null) continue;
            BlockPos front = pos.relative(Direction.from3DDataValue(f));
            Direction across = f < 2 || f < 4 ? Direction.EAST : Direction.SOUTH, up = f < 2 ? Direction.SOUTH : Direction.UP;
            out[f] = new float[4];
            for (int k = 0; k < 4; k++) {
                Direction a = k == 1 || k == 2 ? across : across.getOpposite(), b = k >= 2 ? up : up.getOpposite();
                boolean x = blocks(level, front.relative(a)), y = blocks(level, front.relative(b));
                int n = x && y ? 3 : (x ? 1 : 0) + (y ? 1 : 0) + (blocks(level, front.relative(a).relative(b)) ? 1 : 0);
                out[f][k] = n == 0 ? 1 : n == 1 ? 0.78f : n == 2 ? 0.62f : 0.48f;
            }
        }
        return out;
    }

    private static boolean blocks(BlockAndTintGetter level, BlockPos p) {
        BlockState s = SkinLook.at(level, p);
        return !(s.getBlock() instanceof ShapedPlate) && s.isCollisionShapeFullBlock(level, p) && s.canOcclude();
    }

    /** La luz en las cuatro esquinas de una cara: en cada una, la media de las celdas que la tocan. Si no, la pared de dentro sale a cuadros, cada plancha con la suya. */
    private static int[] soft(BlockAndTintGetter level, BlockPos front, int f) {
        Direction across = f < 4 ? Direction.EAST : Direction.SOUTH, up = f < 2 ? Direction.SOUTH : Direction.UP;
        int[] near = new int[9];
        int own = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, front);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 9; k++) {
            int a = k % 3 - 1, b = k / 3 - 1;
            int l = k == 4 ? own : net.minecraft.client.renderer.LevelRenderer.getLightColor(level, at.set(front.getX() + a * across.getStepX() + b * up.getStepX(), front.getY() + a * across.getStepY() + b * up.getStepY(), front.getZ() + a * across.getStepZ() + b * up.getStepZ()));
            // Una celda maciza no tiene luz ninguna: no cuenta.
            near[k] = l == 0 ? own : l;
        }
        int[] out = new int[4];
        for (int k = 0; k < 4; k++) {
            int a = k == 1 || k == 2 ? 1 : 0, b = k >= 2 ? 1 : 0, block = 0, sky = 0;
            for (int q = 0; q < 4; q++) {
                int l = near[a + (q & 1) + 3 * (b + (q >> 1))];
                block += l & 0xFFFF;
                sky += l >> 16 & 0xFFFF;
            }
            out[k] = sky / 4 << 16 | block / 4;
        }
        return out;
    }

    private static int mix(int[] light, float a, float b, int shift) {
        float v = ((light[0] >> shift & 0xFFFF) * (1 - a) + (light[1] >> shift & 0xFFFF) * a) * (1 - b) + ((light[3] >> shift & 0xFFFF) * (1 - a) + (light[2] >> shift & 0xFFFF) * a) * b;
        return Math.round(v);
    }

    /** Lo que alumbra esa luz en la pantalla, con el brillo que tenga puesto el jugador, igual que lo cuenta el juego. */
    private static float bright(int light) {
        float a = Math.min(1, (light & 0xFFFF) / 240f), b = Math.min(1, (light >> 16 & 0xFFFF) / 240f), x = Math.max(a / (4 - 3 * a), b / (4 - 3 * b)), up = 1 - (1 - x) * (1 - x) * (1 - x) * (1 - x);
        return 0.03f + 0.96f * (x + (up - x) * net.minecraft.client.Minecraft.getInstance().options.gamma().get().floatValue());
    }

    /** Una cara casi paralela al bloque, del todo: con una diezmilesima de menos el juego la ilumina con la luz que pasa por el ojo de buey y no con la de su lado. */
    private static BakedQuad level(BakedQuad q, Direction d) {
        int[] v = q.getVertices();
        int axis = d.getAxis() == Direction.Axis.X ? 0 : d.getAxis() == Direction.Axis.Y ? 1 : 2, stride = v.length / 4;
        float a = Float.intBitsToFloat(v[axis]);
        for (int k = 1; k < 4; k++) if (Math.abs(Float.intBitsToFloat(v[k * stride + axis]) - a) > 0.004f) return q;
        v = v.clone();
        for (int k = 1; k < 4; k++) v[k * stride + axis] = v[axis];
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /** Si el juego ilumina esa cara con la celda de delante y no con la suya: las paralelas al bloque que llegan a su borde, y todas las paralelas si el bloque choca como un cubo entero. */
    private static boolean flush(BakedQuad q, Direction d, boolean full) {
        int[] v = q.getVertices();
        int axis = d.getAxis() == Direction.Axis.X ? 0 : d.getAxis() == Direction.Axis.Y ? 1 : 2, stride = v.length / 4;
        float a = Float.intBitsToFloat(v[axis]);
        for (int k = 1; k < 4; k++) if (Float.intBitsToFloat(v[k * stride + axis]) != a) return false;
        return full || (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? a > 0.9999f : a < 1.0E-4f);
    }

    /** through, la luz que pasa por el hueco de un ojo de buey: el juego no deja que su bloque tenga menos que esa, asi que lo que sobra se le quita al color. */
    static BakedQuad lit(BakedQuad q, int[] light, float[] dim, Direction d, int through) {
        int[] v = q.getVertices().clone();
        boolean shade = dim[0] + dim[1] + dim[2] + dim[3] < 3.99f;
        for (int k = 0, stride = v.length / 4; k < 4; k++) {
            int o = k * stride;
            float x = clamp(Float.intBitsToFloat(v[o])), y = clamp(Float.intBitsToFloat(v[o + 1])), z = clamp(Float.intBitsToFloat(v[o + 2])), a = d.getAxis() == Direction.Axis.X ? z : x, b = d.getAxis() == Direction.Axis.Y ? z : y;
            v[o + net.neoforged.neoforge.client.model.IQuadTransformer.UV2] = mix(light, a, b, 16) << 16 | mix(light, a, b, 0);
            if (!shade && through == 0) continue;
            float m = (dim[0] * (1 - a) + dim[1] * a) * (1 - b) + (dim[3] * (1 - a) + dim[2] * a) * b;
            if (through != 0) {
                int l = v[o + net.neoforged.neoforge.client.model.IQuadTransformer.UV2], most = Math.max(l & 0xFFFF, through & 0xFFFF) | Math.max(l >> 16 & 0xFFFF, through >> 16 & 0xFFFF) << 16;
                m *= bright(l) / bright(most);
            }
            int at = o + net.neoforged.neoforge.client.model.IQuadTransformer.COLOR, c = v[at];
            v[at] = c & 0xFF000000 | Math.round((c >> 16 & 255) * m) << 16 | Math.round((c >> 8 & 255) * m) << 8 | Math.round((c & 255) * m);
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), false);
    }

    private static Vector3f corner(float[] c, int k) {
        return new Vector3f(c[6 * k], c[6 * k + 1], c[6 * k + 2]);
    }

    /** Hacia donde mira el casco en esa cara, o la propia cara si es plana. */
    private static Vector3f look(float[] c, Direction d) {
        Vector3f n = new Vector3f();
        for (int k = 0; k < 4; k++) n.add(c[6 * k + 3], c[6 * k + 4], c[6 * k + 5]);
        return n.length() > 0.5f ? n.normalize() : n.set(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    /** Hacia donde mira el casco en esa esquina: la misma para todas las caras que la comparten, asi lo que se levanta de la chapa sigue cosido. */
    private static Vector3f way(float[] c, int k, Vector3f other) {
        Vector3f v = new Vector3f(c[6 * k + 3], c[6 * k + 4], c[6 * k + 5]);
        return v.length() > 0.5f ? v.normalize() : v.set(other);
    }

    /** Lo que sobresale una hilada sale siempre de costado, nunca a lo largo: el filo de la proa es una sola pieza, y las hiladas mueren en el a paño. */
    private static Vector3f abeam(Place place, Vector3f v) {
        if (place.alongX) v.x = 0;
        else v.z = 0;
        // En un casco curvo, solo a lo ancho: asi el fondo plano no baja un escalon respecto al de al lado.
        if ((place.torn & 64) != 0) v.y = 0;
        return v;
    }

    private PortLook.Sheet sheet(Place place, Direction d, float raise) {
        float[] c = place.c[d.get3DDataValue()];
        if (c == null) return PortLook.Sheet.flat(d, 1);
        boolean inside = (place.inner >> d.get3DDataValue() & 1) != 0;
        Vector3f n = inside ? new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ()) : look(c, d);
        float lap = 0;
        if (place.outer && !inside) lap = Plates.LAP;
        Vector3f[] p = new Vector3f[4];
        for (int k = 0; k < 4; k++) p[k] = corner(c, k).add((inside ? new Vector3f(n) : way(c, k, n)).mul(raise)).add(abeam(place, way(c, k, n)).mul(lap));
        return new PortLook.Sheet(p, n);
    }

    static final int GOLD = 0xFFD9A63A;
    /** Por donde va el filete dentro de su traca. */
    static final float LINE0 = 0.70f, LINE1 = 0.84f;

    /** El acero sin pintar del canto de un desgarro. */
    private static final int TORN = 0xFF7A6A60;
    private static final float[] NO_SHADE = {1, 1, 1, 1};

    /** La cara de dentro de la chapa de fuera. Entre el costado, que va en curva, y los suelos y mamparos, que van a cuadros, quedan rendijas: por ellas se ve chapa, y no el cielo. */
    /** Las tiras que quedan entre dos escalones no llevan forro: por dentro las tapan las de al lado. */
    private static boolean wide(float[] c) {
        float[] g = Plates.normal(c);
        return g != null && g[3] > 0.15f;
    }

    private BakedQuad lining(Place place, Direction d, float[] c) {
        float[] g = Plates.normal(c);
        // Hacia dentro de verdad: en un escalon la tira de fondo puede mirar a popa, y con lo que mira ella sola el forro asomaba por fuera del casco como una raya blanca.
        Vector3f sea = look(c, d), n = g == null ? new Vector3f(sea) : new Vector3f(g[0], g[1], g[2]);
        if (n.dot(sea) < 0) n.negate();
        if (n.dot(sea) < 0.7f) n.set(sea);
        Vector3f[] p = new Vector3f[4];
        Vector3f mid = new Vector3f();
        for (int k = 0; k < 4; k++) mid.add(p[k] = corner(c, k));
        mid.mul(0.25f);
        for (int k = 0; k < 4; k++) p[k].add(new Vector3f(p[k]).sub(mid).mul(0.03f)).sub(new Vector3f(n).mul(0.03f));
        int along = (d.getAxis() == Direction.Axis.X ? place.pos.getZ() : place.pos.getX()) & 2047, piece = Math.floorMod(along, HullModel.LONG) + HullModel.LONG * (place.low ? 1 : 0);
        n.negate();
        return quad(p, new float[][]{{0, 0}, {1, 0}, {1, 1}, {0, 1}}, d.getOpposite(), light[piece], 0, 0xFFF2E7CF, -1, n, 0.8f);
    }

    private void draw(List<BakedQuad> quads, Place place, Direction d, float[] c, boolean holed) {
        float[] g = Plates.normal(c);
        if (g == null) {
            if ((place.torn & 64) == 0) return;
            g = new float[]{d.getStepX(), d.getStepY(), d.getStepZ(), 0};
        }
        int f = d.get3DDataValue();
        // El fondo de una plancha es de su color aunque quede por dentro: por el costado asoma un canto, y blanco pareceria una rendija. Y los frentes de los escalones, que se quedan en una tira, tambien.
        boolean inner = (place.inner >> f & 1) != 0 && !(d == Direction.DOWN && (block.dark() || block.mark == HullBlock.Mark.STRIPE || block instanceof ShapedPlate)) && !(block instanceof ShapedPlate && g[3] < 0.15f), level = d.getAxis() == Direction.Axis.Y;
        Vector3f n = inner ? new Vector3f(d.getStepX(), d.getStepY(), d.getStepZ()) : look(c, d);
        // El frente de un escalon (donde acaba el castillo o la toldilla) hace esquina con el costado y lleva sus mismas puntas, pero mira a otro lado: con la del costado saldria del reves y no se veria.
        boolean faired = (place.torn & 64) != 0 && !inner;
        if (!inner && !level && !faired && g[3] > 0.2f && n.x * d.getStepX() + n.z * d.getStepZ() < 0.35f) n.set(d.getStepX(), 0, d.getStepZ());
        // La de arriba de la borda mira arriba, aunque sus esquinas sean del costado.
        if (d == Direction.UP) n.set(0, 1, 0);
        float lit = faired && d != Direction.UP ? tone(n) : light(n, d);
        Vector3f[] p = new Vector3f[4];
        for (int k = 0; k < 4; k++) p[k] = corner(c, k);
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        if (d == Direction.UP && place.deck != null) {
            HullBlock h = (HullBlock) place.deck.getBlock();
            TextureAtlasSprite s = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS, HullModel.sprite(h.style.art, -1, HullModel.piece(place.pos, d, h.style.staggered, false) / HullModel.LONG, HullModel.piece(place.pos, d, h.style.staggered, false) % HullModel.LONG)));
            quads.add(quad(p, uv, d, s, 0, h.tint(), -1, n, lit));
            return;
        }
        // Que trozo de que plancha le toca.
        int along = (d.getAxis() == Direction.Axis.X ? place.pos.getZ() : place.pos.getX()) & 2047, strake = level ? (place.pos.getZ() & 2047) >> 1 : place.strake, row = level ? place.pos.getZ() & 1 : place.low ? 1 : 0;
        int u = along + 4 * strake, piece = Math.floorMod(u, HullModel.LONG) + HullModel.LONG * row + HullModel.PIECES * HullModel.set(strake, Math.floorDiv(u, HullModel.LONG));
        // La tira del fondo de un escalon es un pedazo mas de la misma plancha: con la junta y los remaches de la textura pareceria una raja.
        if (faired && d == Direction.DOWN) {
            u = ((place.alongX ? place.pos.getX() : place.pos.getZ()) & 2047) + 4 * place.strake;
            piece = Math.floorMod(u, HullModel.LONG) + HullModel.LONG * (place.low ? 1 : 0) + HullModel.PIECES * HullModel.set(place.strake, Math.floorDiv(u, HullModel.LONG));
            if (g[3] < 0.3f) uv = new float[][]{{0.3f, 0.45f}, {0.7f, 0.45f}, {0.7f, 0.55f}, {0.3f, 0.55f}};
        }
        boolean stripe = block.mark == HullBlock.Mark.STRIPE, night = block.dark() && !inner;
        TextureAtlasSprite paint = night ? dark[piece] : light[piece];
        int color = inner ? 0xFFF2E7CF : own;
        if (stripe && level) {
            night = d == Direction.DOWN;
            paint = night ? dark[piece] : light[piece];
            color = night ? black : white;
        }
        boolean torn = (place.torn >> f & 1) != 0;
        if (torn) {
            stripe = false;
            night = true;
            paint = dark[piece];
            color = TORN;
        }
        // En un casco curvo el fondo de un escalon es costado como lo demas: si queda en mitad de una hilada que monta por fuera, monta con ella.
        boolean under = faired && d == Direction.DOWN && (place.rims & 1) == 0;
        boolean out = !inner && (!level || under) && place.outer && !torn;
        Vector3f[] q = new Vector3f[4];
        for (int k = 0; k < 4; k++) q[k] = out ? new Vector3f(p[k]).add(abeam(place, way(c, k, n)).mul(Plates.LAP)) : new Vector3f(p[k]);
        if (!inner && !level && block instanceof ShapedPlate) swell(q);
        // Donde el casco se cierra por debajo las filas se cruzan en diagonal: un forro oscuro detras, para que por las juntas no asome la pintura de dentro.
        if (!inner && d != Direction.UP && block instanceof ShapedPlate && Math.abs(n.y) > 0.10f) {
            Vector3f[] back = new Vector3f[4];
            Vector3f mid = new Vector3f(p[0]).add(p[1]).add(p[2]).add(p[3]).mul(0.25f);
            for (int k = 0; k < 4; k++) back[k] = new Vector3f(p[k]).add(new Vector3f(p[k]).sub(mid).mul(faired ? 0.04f : 0.14f)).sub(way(c, k, n).mul(faired ? 0.07f : 0.05f));
            quads.add(quad(back, uv, d, paint, 0, color, -1, n, lit * 0.8f));
        }
        if (holed) PortLook.plate(quads, block.square(), d, new PortLook.Sheet(q, n), n, lit, paint, color, -1);
        else if (stripe && !level && !inner) {
            band(quads, d, q, n, lit, 0, LINE0, dark[piece], black, 0);
            band(quads, d, q, n, lit, LINE1, 1, light[piece], white, 0);
            band(quads, d, q, n, lit, LINE0, LINE1, blank, GOLD, 0.02f);
        } else {
            BakedQuad face = quad(q, uv, d, paint, 0, color, -1, n, lit);
            quads.add(face);
            // Las tiras finas entre dos escalones pueden salir retorcidas, con una mitad mirando adentro: esa no se dibujaria y se veria la bodega por ahi.
            if (faired && folded(q)) quads.add(turned(face));
        }
        if (!out || under) return;
        // Y el de los lados, donde la hilada se acaba o sube un bloque con el arrufo: sin el, por ese canto se veia el otro costado por dentro.
        if (place.alongX == (d.getAxis() == Direction.Axis.Z)) for (int far = 0; far < 2; far++) {
            if ((place.rims >> 4 * f + 2 + far & 1) == 0) continue;
            int a = far == 0 ? 0 : 1, b = far == 0 ? 3 : 2;
            Direction look = SIDES[(place.alongX ? 0 : 2) + far];
            Vector3f edge = new Vector3f(look.getStepX(), 0, look.getStepZ());
            float u0 = far == 0 ? 0 : 0.94f, u1 = far == 0 ? 0.06f : 1;
            Vector3f pa = new Vector3f(p[a]), pb = new Vector3f(p[b]), qa = new Vector3f(q[a]), qb = new Vector3f(q[b]);
            quads.add(quad(new Vector3f[]{pa, qa, qb, pb}, new float[][]{{u0, 0}, {u1, 0}, {u1, 1}, {u0, 1}}, look, paint, 0, stripe ? black : color, -1, edge, light(edge, look)));
        }
        // El canto de la hilada de fuera, por abajo y por arriba.
        for (int up = 0; up < 2; up++) {
            if ((place.rims >> 4 * f + up & 1) == 0) continue;
            int a = up == 0 ? 0 : 3, b = up == 0 ? 1 : 2;
            Direction look = up == 0 ? Direction.DOWN : Direction.UP;
            Vector3f edge = new Vector3f(0, up == 0 ? -1 : 1, 0);
            float v0 = up == 0 ? 0 : 0.94f, v1 = up == 0 ? 0.06f : 1;
            quads.add(quad(new Vector3f[]{new Vector3f(p[a]), new Vector3f(p[b]), new Vector3f(q[b]), new Vector3f(q[a])}, new float[][]{{0, v0}, {1, v0}, {1, v1}, {0, v1}}, look, stripe ? up == 0 ? dark[piece] : light[piece] : paint, 0,
                    stripe ? up == 0 ? black : white : color, -1, edge, light(edge, look)));
        }
    }

    private static final Direction[] SIDES = {Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH};

    /** Si sus dos triangulos miran a lados contrarios. */
    private static boolean folded(Vector3f[] q) {
        Vector3f side = new Vector3f(q[2]).sub(q[0]), a = new Vector3f(q[1]).sub(q[0]).cross(side), b = side.cross(new Vector3f(q[3]).sub(q[0]));
        return a.dot(b) <= 0;
    }

    /** La misma cara, vista por el otro lado. */
    private static BakedQuad turned(BakedQuad q) {
        int[] from = q.getVertices(), to = from.clone();
        int stride = from.length / 4;
        System.arraycopy(from, 3 * stride, to, stride, stride);
        System.arraycopy(from, stride, to, 3 * stride, stride);
        return new BakedQuad(to, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /** Un pelo mas grande por cada lado: donde una esquina cae a mitad del canto de al lado, no se ve luz entre las dos. */
    private static void swell(Vector3f[] q) {
        Vector3f mid = new Vector3f(q[0]).add(q[1]).add(q[2]).add(q[3]).mul(0.25f);
        for (Vector3f v : q) v.add(new Vector3f(v).sub(mid).mul(0.008f));
    }

    /** Una franja de la cara, de v0 a v1 de alto. */
    private static void band(List<BakedQuad> quads, Direction d, Vector3f[] q, Vector3f n, float lit, float v0, float v1, TextureAtlasSprite paint, int color, float lift) {
        Vector3f up = new Vector3f(n).mul(lift);
        Vector3f[] b = {new Vector3f(q[0]).lerp(q[3], v0).add(up), new Vector3f(q[1]).lerp(q[2], v0).add(up), new Vector3f(q[1]).lerp(q[2], v1).add(up), new Vector3f(q[0]).lerp(q[3], v1).add(up)};
        quads.add(quad(b, new float[][]{{0, v0}, {1, v0}, {1, v1}, {0, v1}}, d, paint, 0, color, -1, n, lit));
        if (lift == 0) return;
        for (int k = 0; k < 2; k++) {
            Vector3f e = new Vector3f(0, k == 0 ? -1 : 1, 0), x = b[3 * k], y = b[1 + k];
            quads.add(quad(new Vector3f[]{new Vector3f(x).sub(up), new Vector3f(y).sub(up), new Vector3f(y), new Vector3f(x)}, new float[][]{{0, 0}, {1, 0}, {1, 0.1f}, {0, 0.1f}}, k == 0 ? Direction.DOWN : Direction.UP, paint, 0, color, -1, e,
                    light(e, k == 0 ? Direction.DOWN : Direction.UP)));
        }
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return block.mark == HullBlock.Mark.PORT ? ChunkRenderTypeSet.of(RenderType.solid(), RenderType.translucent()) : ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public List<BakedModel> getRenderPasses(net.minecraft.world.item.ItemStack stack, boolean fabulous) {
        return List.of(this);
    }

    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose, boolean left) {
        super.applyTransform(context, pose, left);
        return this;
    }

    static Vector3f at(Direction face, float u, float v, float out) {
        float w = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : 1 - out;
        return switch (face.getAxis()) {
            case X -> new Vector3f(w, v, u);
            case Y -> new Vector3f(u, w, v);
            case Z -> new Vector3f(u, v, w);
        };
    }

    /** La luz de Minecraft cambia de golpe de una cara a otra; aqui va con lo que mira la chapa. Las cuestas suaves, con el tono de la cara: asi casan con los cubos de al lado. */
    static float light(Vector3f normal, Direction face) {
        float light = tone(normal);
        float side = Math.abs(normal.dot(face.getStepX(), face.getStepY(), face.getStepZ())), plain = face.getAxis() == Direction.Axis.X ? 0.6f : face.getAxis() == Direction.Axis.Z ? 0.8f : face == Direction.UP ? 1 : 0.5f;
        float mix = clamp((side - 0.72f) / 0.18f);
        return light + (plain - light) * mix * mix * (3 - 2 * mix);
    }

    private static float tone(Vector3f n) {
        return n.x * n.x * 0.6f + n.z * n.z * 0.8f + n.y * n.y * (n.y < 0 ? 0.5f : 1);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    /** normal, hacia donde mira de verdad, o null para sacarla de las esquinas y dejar la luz de siempre. */
    static BakedQuad quad(Vector3f[] p, float[][] uv, Direction look, TextureAtlasSprite sprite, int first, int color, int tint, @Nullable Vector3f normal, float light) {
        Vector3f n = new Vector3f(p[2]).sub(p[0]).cross(new Vector3f(p[3]).sub(p[1]));
        boolean back = normal != null ? n.dot(normal) < 0 : n.dot(look.getStepX(), look.getStepY(), look.getStepZ()) < 0;
        if (normal != null) n.set(normal);
        else n.normalize(back ? -1 : 1);
        // Con shaders la luz la pone el paquete: si ademas la llevara puesta, estas chapas saldrian mas oscuras que los cubos de al lado.
        boolean lit = normal != null && Shaders.on();
        if (normal != null && !lit) {
            int r = Math.round((color >> 16 & 255) * light), g = Math.round((color >> 8 & 255) * light), b = Math.round((color & 255) * light);
            color = color & 0xFF000000 | r << 16 | g << 8 | b;
        }
        QuadBakingVertexConsumer out = new QuadBakingVertexConsumer();
        out.setSprite(sprite);
        out.setDirection(look);
        out.setShade(normal == null || lit);
        out.setTintIndex(tint);
        out.setHasAmbientOcclusion(normal == null);
        for (int k = 0; k < 4; k++) {
            int i = (first + (back ? 4 - k : k)) & 3;
            out.addVertex(p[i].x, p[i].y, p[i].z).setColor(color).setUv(sprite.getU(uv[i][0]), sprite.getV(1 - uv[i][1])).setUv1(0, 10).setUv2(0, 0).setNormal(n.x, n.y, n.z);
        }
        return out.bakeQuad();
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
