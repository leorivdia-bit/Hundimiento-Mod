package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.plate.TrimBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Regalas, barandillas y palos. Cada bloque busca a los que tiene delante y detras, hasta veinte, y se dibuja sobre la curva que los une: en planta sigue el costado y de perfil el arrufo,
 * sin escalones. Las esquinas de verdad, como las de una caseta, se respetan.
 */
final class TrimModel extends BakedModelWrapper<BakedModel> {
    /** Los tramos que salen de este bloque, cada uno con sus puntos, contados desde la esquina del bloque, y hacia donde cae el mar; si debajo lleva regala, y que tramos llevan poste donde empiezan. */
    private record Run(float[][][] arms, float[][] sea, boolean capped, boolean[] posts) {
    }

    private static final ModelProperty<Run> RUN = new ModelProperty<>();
    private static final int REACH = 20;
    private final TrimBlock block;
    private final TextureAtlasSprite blank, plate, night;
    private final int black;
    private final int paint;

    TrimModel(BakedModel plain, TrimBlock block, Function<Material, TextureAtlasSprite> sprites) {
        super(plain);
        this.block = block;
        blank = sprites.apply(ShapedModel.BLANK);
        // La amurada es la misma chapa que el costado: un trozo de plancha sin costuras.
        plate = sprites.apply(new net.minecraft.client.resources.model.Material(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco_c", 0, 0, 4)));
        night = sprites.apply(new net.minecraft.client.resources.model.Material(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS, HullModel.sprite("casco_o", 0, 0, 4)));
        black = com.leorivdia.hundimiento.plate.Hulls.get(com.leorivdia.hundimiento.plate.Hulls.Style.REMACHADA, net.minecraft.world.item.DyeColor.BLACK).tint();
        paint = 0xFF000000 | block.paint;
    }

    // ---------------------------------------------------------------- por donde va

    private boolean upright() {
        return block.kind == TrimBlock.Kind.MAST || block.kind == TrimBlock.Kind.TOPMAST || block.kind == TrimBlock.Kind.STANCHION;
    }

    /** La caida de un palo: lo que se aparta su centro de la columna en el pie y en la punta de este bloque, a lo largo de x y de z, y entre que alturas se dibuja. */
    private static final ModelProperty<float[]> LEAN = new ModelProperty<>();

    private static boolean mast(BlockAndTintGetter level, BlockPos p) {
        return SkinLook.at(level, p).getBlock() instanceof TrimBlock t && (t.kind == TrimBlock.Kind.MAST || t.kind == TrimBlock.Kind.TOPMAST);
    }

    /** Cuantos bloques de palo hay seguidos hacia arriba (o hacia abajo) sin contar este. */
    private static int run(BlockAndTintGetter level, BlockPos p, int way) {
        int n = 0;
        while (n < 80 && mast(level, p.above(way * (n + 1)))) n++;
        return n;
    }

    /** El bloque de al lado de end por el que el palo sigue hacia ese lado, o null si acaba ahi. */
    private static @Nullable Direction joint(BlockAndTintGetter level, BlockPos end, int way) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = end.relative(d);
            if (mast(level, q) && mast(level, q.above(way)) && !mast(level, q.above(-way))) return d;
        }
        return null;
    }

    /** Lo que sube con el arrufo cada bloque de un palo tumbado: todo el lo mismo, lo de su pie. */
    private static final java.util.Map<Long, Float> RISEN = new java.util.concurrent.ConcurrentHashMap<>();

    static float @Nullable [] risen(BlockPos pos) {
        Float up = RISEN.isEmpty() ? null : RISEN.get(pos.asLong());
        return up == null || !laid(pos) ? null : new float[]{up, up, up, up, 0};
    }

    /** El pie de ese palo: de todos los bloques unidos a este, el de mas abajo. */
    private static BlockPos root(BlockAndTintGetter level, BlockPos pos) {
        java.util.ArrayList<BlockPos> all = new java.util.ArrayList<>();
        java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
        all.add(pos.immutable());
        seen.add(pos.immutable());
        BlockPos low = pos;
        for (int i = 0; i < all.size() && i < 160; i++) {
            BlockPos p = all.get(i);
            if (p.getY() < low.getY()) low = p;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) if (!seen.contains(q) && mast(level, q)) {
                BlockPos own = q.immutable();
                seen.add(own);
                all.add(own);
            }
        }
        return low;
    }

    /** Si ese bloque de palo ya esta tumbado. */
    static boolean laid(BlockPos pos) {
        return Strains.any() && com.leorivdia.hundimiento.core.Strain.laid(Strains.near(pos), pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * Un palo caido se pone a tramos, cada uno un bloque mas alla que el de debajo y montado con el una fila. Se dibuja como lo que es, un palo derecho: la linea pasa por la mitad de
     * cada junta.
     */
    private float[] lean(BlockAndTintGetter level, BlockPos pos) {
        // Tumbado, el servidor ya lo ha puesto derecho: cada bloque es un tramo recto entero, y los de al lado ya no dicen nada de como iba de pie.
        if (laid(pos)) {
            BlockPos root = root(level, pos);
            if (RISEN.size() > 20_000) RISEN.clear();
            RISEN.put(pos.asLong(), Loft.lift(Loft.hull(root), root, 0.5, 0, 0.5));
            return new float[]{0, 0, 0, 0, 0, 1};
        }
        int up = run(level, pos, 1), down = run(level, pos, -1);
        BlockPos top = pos.above(up), foot = pos.below(down);
        Direction ahead = joint(level, top, 1), back = joint(level, foot, -1);
        // Sube con la cubierta en la que esta plantado, todo el palo por igual: no con lo que suba el arrufo en cada rebanada por la que pasa.
        BlockPos base = foot;
        for (int k = 0; k < 20; k++) {
            Direction b = k == 0 ? back : joint(level, base, -1);
            if (b == null) break;
            BlockPos q = base.relative(b);
            base = q.below(run(level, q, -1));
        }
        float lift = Loft.lift(Loft.hull(base), base, 0.5, 0, 0.5);
        if (ahead == null && back == null) return new float[]{0, 0, 0, 0, lift, 1 + lift};
        int n = up + down;
        // Lo que se aparta por bloque: la punta de un palo sigue con la caida del tramo que tiene al lado.
        float dx, dz, x0, z0;
        if (ahead != null && back != null) {
            dx = (ahead.getStepX() - back.getStepX()) / 2f / Math.max(1, n);
            dz = (ahead.getStepZ() - back.getStepZ()) / 2f / Math.max(1, n);
            x0 = back.getStepX() / 2f;
            z0 = back.getStepZ() / 2f;
        } else {
            Direction d = ahead != null ? ahead : back;
            BlockPos q = (ahead != null ? top : foot).relative(d);
            int rows = Math.max(1, run(level, q, ahead != null ? 1 : -1));
            float way = ahead != null ? 1 : -1;
            dx = way * d.getStepX() / (float) rows;
            dz = way * d.getStepZ() / (float) rows;
            x0 = ahead != null ? d.getStepX() / 2f - n * dx : d.getStepX() / 2f;
            z0 = ahead != null ? d.getStepZ() / 2f - n * dz : d.getStepZ() / 2f;
        }
        // En el centro de la fila de abajo del tramo el palo esta en x0; cada junta la dibujan a medias los dos tramos.
        float y0 = down == 0 && back != null ? 0.5f : 0, y1 = up == 0 && ahead != null ? 0.5f : 1;
        return new float[]{x0 + (down + y0 - 0.5f) * dx, z0 + (down + y0 - 0.5f) * dz, x0 + (down + y1 - 0.5f) * dx, z0 + (down + y1 - 0.5f) * dz, y0 + lift, y1 + lift};
    }

    private boolean follows(BlockAndTintGetter level, BlockPos p) {
        return block.follows(SkinLook.at(level, p));
    }

    /** Los que van unidos a este: primero los de al lado, y si no llegan a dos, los de las esquinas. */
    private List<BlockPos> beside(BlockAndTintGetter level, BlockPos p) {
        List<BlockPos> out = new ArrayList<>(4);
        for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = 0; dy < 3; dy++) {
            BlockPos q = p.relative(d).above(dy == 2 ? -1 : dy);
            if (follows(level, q)) {
                out.add(q);
                break;
            }
        }
        if (out.size() >= 2) return out;
        for (int k = 0; k < 4 && out.size() < 2; k++) for (int dy = 0; dy < 3; dy++) {
            BlockPos q = p.offset(k < 2 ? 1 : -1, dy == 2 ? -1 : dy, (k & 1) == 0 ? 1 : -1);
            if (!follows(level, q)) continue;
            boolean known = false;
            for (BlockPos o : out) known |= Math.abs(o.getX() - q.getX()) + Math.abs(o.getZ() - q.getZ()) <= 1;
            if (!known) out.add(q);
            break;
        }
        return out;
    }

    /** Si ahi la fila dobla en esquina, y no en curva: viene derecha de un lado y sigue derecha por el otro. */
    private boolean corner(BlockAndTintGetter level, BlockPos before, BlockPos p, BlockPos after) {
        int ax = p.getX() - before.getX(), az = p.getZ() - before.getZ(), bx = after.getX() - p.getX(), bz = after.getZ() - p.getZ();
        if (ax * az != 0 || bx * bz != 0 || ax * bx + az * bz != 0) return false;
        return flat(level, before.offset(-ax, 0, -az)) && flat(level, after.offset(bx, 0, bz));
    }

    private boolean flat(BlockAndTintGetter level, BlockPos p) {
        return follows(level, p) || follows(level, p.above()) || follows(level, p.below());
    }

    /** La fila que sale de start hacia first, sin contar start. Se para en las esquinas y en los cruces. */
    private List<BlockPos> walk(BlockAndTintGetter level, BlockPos start, BlockPos first, boolean[] hard) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos before = start, at = first;
        while (out.size() < REACH) {
            out.add(at);
            List<BlockPos> next = beside(level, at);
            BlockPos last = before;
            next.removeIf(q -> q.equals(last));
            if (next.size() != 1) {
                hard[0] = next.size() > 1;
                break;
            }
            if (corner(level, before, at, next.getFirst())) {
                hard[0] = true;
                break;
            }
            before = at;
            at = next.getFirst();
        }
        return out;
    }

    /** El punto de la curva que mejor sigue a los bloques p alrededor de t: de segundo grado, y contando mas los de cerca. */
    private static float smooth(float[] p, int from, double t, double wide, int reach, boolean lowHard, boolean highHard) {
        double[] s = new double[5], r = new double[3];
        int n = p.length;
        for (int k = (int) Math.ceil(t - reach); k <= Math.floor(t + reach); k++) {
            int i = k + from;
            if (i < 0 || i >= n) continue;
            double x = k - t, w = Math.exp(-x * x / (2 * wide * wide)) * (i == 0 && lowHard || i == n - 1 && highHard ? 400 : 1), q = w;
            for (int e = 0; e < 5; e++, q *= x) {
                s[e] += q;
                if (e < 3) r[e] += q * p[i];
            }
        }
        s[2] += 1e-4;
        s[4] += 1e-2;
        double a = s[2] * s[4] - s[3] * s[3], b = s[1] * s[4] - s[3] * s[2], c = s[1] * s[3] - s[2] * s[2], det = s[0] * a - s[1] * b + s[2] * c;
        if (Math.abs(det) < 1e-9) return (float) (r[0] / Math.max(1e-9, s[0]));
        return (float) ((r[0] * a - s[1] * (r[1] * s[4] - s[3] * r[2]) + s[2] * (r[1] * s[3] - s[2] * r[2])) / det);
    }

    /**
     * El canto de arriba del casco que queda debajo de este bloque, tal y como se dibuja: un tramo por cada cara que da al mar, entre las mismas esquinas que la chapa. Asi la borda va cosida
     * a ella, y cada tramo al siguiente. null si debajo no hay casco.
     */
    private @Nullable Run rim(BlockAndTintGetter level, BlockPos pos, boolean capped) {
        for (int down = 1; down <= 2; down++) {
            BlockPos q = pos.below(down);
            BlockState s = SkinLook.at(level, q);
            if (!(s.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h) || !h.style.plated) continue;
            com.leorivdia.hundimiento.core.Plates plates = Loft.plates(level, q);
            float[][] c = new float[6][];
            for (int f = 0; f < 6; f++) c[f] = plates.face(q.getX(), q.getY(), q.getZ(), f);
            int inner = Loft.inner(Loft.hull(q), plates, q, s, c);
            List<float[][]> arms = new ArrayList<>(), sea = new ArrayList<>();
            List<Boolean> posts = new ArrayList<>();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                float[] e = c[d.get3DDataValue()];
                if (e == null || (inner >> d.get3DDataValue() & 1) != 0) continue;
                // El escalon de la cubierta, donde sube el arrufo, no es un canto: la borda pasa por encima y sigue.
                if (follows(level, q.relative(d)) && SkinLook.at(level, q.relative(d).below()).getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock) continue;
                // Un mamparo que pasa por debajo de la cubierta no es un canto: el canto es el que da a la calle tambien a la altura del suelo.
                if (down == 2 && !SkinLook.at(level, q.relative(d).above()).isAir()) continue;
                float[][] arm = new float[3][];
                for (int end = 0; end < 2; end++) {
                    int k = end == 0 ? 3 : 2;
                    float nx = e[6 * k + 3], nz = e[6 * k + 5], l = (float) Math.sqrt(nx * nx + nz * nz);
                    nx = l < 0.3f ? d.getStepX() : nx / l;
                    nz = l < 0.3f ? d.getStepZ() : nz / l;
                    arm[2 * end] = new float[]{e[6 * k] - INSET * nx, e[6 * k + 1] - 1, e[6 * k + 2] - INSET * nz, nx, nz};
                }
                if (Math.abs(arm[0][0] - arm[2][0]) + Math.abs(arm[0][2] - arm[2][2]) < 0.02f) continue;
                // Donde la borda muere contra una pared, entra un poco en ella: si no, queda una rendija.
                for (int end = 0; end < 2; end++) {
                    Direction on = Direction.fromAxisAndDirection(d.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z, end == 1 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
                    BlockState next = SkinLook.at(level, pos.relative(on));
                    if (next.isAir() || next.getBlock() instanceof TrimBlock || !next.canOcclude()) continue;
                    arm[2 * end][0] += 0.14f * on.getStepX();
                    arm[2 * end][2] += 0.14f * on.getStepZ();
                }
                float mx = arm[0][3] + arm[2][3], mz = arm[0][4] + arm[2][4], ml = Math.max(1e-3f, (float) Math.sqrt(mx * mx + mz * mz));
                arm[1] = new float[]{(arm[0][0] + arm[2][0]) / 2, (arm[0][1] + arm[2][1]) / 2, (arm[0][2] + arm[2][2]) / 2, mx / ml, mz / ml};
                arms.add(arm);
                sea.add(new float[][]{{d.getStepX(), d.getStepZ()}});
                // Un poste en una esquina si y otra no; la cuenta es de la esquina, asi que da igual quien la dibuje.
                boolean far = d.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                posts.add((q.getX() + q.getZ() + (far ? 1 : 0) & 1) == 0);
            }
            if (arms.isEmpty()) return null;
            float[][] out = new float[arms.size()][];
            boolean[] post = new boolean[arms.size()];
            for (int k = 0; k < out.length; k++) {
                out[k] = sea.get(k)[0];
                post[k] = posts.get(k);
            }
            return new Run(arms.toArray(new float[0][][]), out, capped, post);
        }
        return null;
    }

    /** La amurada que sigue a la ultima hilada negra lleva pintado el filete, como el resto del costado. */
    private static final ModelProperty<Boolean> BANDED = new ModelProperty<>();

    /** Lo que se mete la borda desde el canto de la chapa. */
    private static final float INSET = 0.06f;

    /** El sitio de un bloque en la curva: siempre el mismo, lo pregunte quien lo pregunte. En bloques desde su esquina. */
    private record Spot(float x, float y, float z) {
    }

    private static final Map<Long, Spot> SPOTS = new ConcurrentHashMap<>();
    private static volatile int known = -1;
    private static volatile long born;

    /** Si la fila cambia de rumbo por los dos lados, a no mas de seis bloques. */
    private boolean bends(BlockAndTintGetter level, BlockPos pos, List<BlockPos> near) {
        for (BlockPos first : near) {
            List<BlockPos> way = walk(level, pos, first, new boolean[1]);
            int dx = first.getX() - pos.getX(), dz = first.getZ() - pos.getZ(), turns = 0;
            BlockPos last = first;
            for (int k = 1; k < Math.min(6, way.size()); k++) {
                BlockPos q = way.get(k);
                int ex = q.getX() - last.getX(), ez = q.getZ() - last.getZ();
                if (ex != dx || ez != dz) turns++;
                dx = ex;
                dz = ez;
                last = q;
            }
            if (turns == 0) return false;
        }
        return true;
    }

    private Spot spot(BlockAndTintGetter level, BlockPos pos) {
        int now = Loft.version();
        if (known != now || System.nanoTime() - born > 2_000_000_000L || SPOTS.size() > 20000) {
            SPOTS.clear();
            known = now;
            born = System.nanoTime();
        }
        long key = pos.asLong() * 31 + block.kind.ordinal();
        Spot s = SPOTS.get(key);
        if (s != null) return s;
        List<BlockPos> near = beside(level, pos);
        // Solo se alisa una fila que de verdad describe una curva: varios quiebros a cada lado. Una recta o una pared en diagonal van de bloque a bloque, y una esquina es una esquina.
        boolean smooth = block.kind != TrimBlock.Kind.BOOM && com.leorivdia.hundimiento.Config.CASCO_CURVO.get() && near.size() == 2 && bends(level, pos, near) && !corner(level, near.get(0), pos, near.get(1));
        boolean[] h0 = {true}, h1 = {true};
        List<BlockPos> a = List.of(), b = List.of();
        if (smooth) {
            h0[0] = h1[0] = false;
            a = walk(level, pos, near.get(0), h0);
            b = walk(level, pos, near.get(1), h1);
        }
        int n = a.size() + 1 + b.size(), zero = a.size();
        float[] x = new float[n], y = new float[n], z = new float[n];
        Loft.Hull ship = Loft.hull(pos);
        for (int k = Math.max(0, zero - REACH); k < n; k++) {
            BlockPos p = k < zero ? a.get(zero - 1 - k) : k == zero ? pos : b.get(k - zero - 1);
            x[k] = p.getX() - pos.getX() + 0.5f;
            y[k] = p.getY() - pos.getY() + Loft.lift(ship, p, 0.5, 0, 0.5);
            z[k] = p.getZ() - pos.getZ() + 0.5f;
        }
        boolean risen = ship.rise() != null;
        // Una fila derecha es derecha: solo se alisa la que dobla.
        boolean dx = false, dz = false;
        for (int k = Math.max(0, zero - 7); k <= Math.min(n - 1, zero + 7); k++) {
            dx |= Math.abs(x[k] - x[zero]) > 0.01f;
            dz |= Math.abs(z[k] - z[zero]) > 0.01f;
        }
        if (!dx || !dz) {
            s = new Spot(0.5f, y[zero], 0.5f);
            SPOTS.put(key, s);
            return s;
        }
        s = new Spot(smooth(x, zero, 0, 2.0, 7, h0[0], h1[0]), smooth ? smooth(y, zero, 0, risen ? 2.5 : 7, risen ? 7 : REACH - 1, false, false) : y[zero], smooth(z, zero, 0, 2.0, 7, h0[0], h1[0]));
        SPOTS.put(key, s);
        return s;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (upright()) {
            float[] lean = block.kind == TrimBlock.Kind.STANCHION ? null : lean(level, pos);
            return lean == null ? data : data.derive().with(LEAN, lean).build();
        }
        if (block.kind == TrimBlock.Kind.BULWARK && com.leorivdia.hundimiento.plate.Sheer.banded(SkinLook.at(level, pos.below()))) data = data.derive().with(BANDED, true).build();
        List<BlockPos> near = beside(level, pos);
        boolean boom = block.kind == TrimBlock.Kind.BOOM, capped = block.kind != TrimBlock.Kind.RAIL_CAP && SkinLook.at(level, pos.below()).getBlock() instanceof TrimBlock t && (boom ? t.kind != TrimBlock.Kind.BOOM : t.kind == TrimBlock.Kind.RAIL_CAP);
        Run rim = boom ? null : rim(level, pos, capped);
        if (rim != null) return data.derive().with(RUN, rim).build();
        // Uno de relleno por dentro del canto: por ahi ya pasan los de al lado.
        if (!boom) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos q = pos.offset(dx, 0, dz);
            if ((dx | dz) != 0 && follows(level, q) && rim(level, q, capped) != null) return data.derive().with(RUN, new Run(new float[0][][], null, capped, new boolean[0])).build();
        }
        Spot here = spot(level, pos);
        List<float[][]> arms = new ArrayList<>();
        float[] c = {here.x, here.y, here.z};
        if (boom) near.removeIf(q -> Math.abs(q.getX() - pos.getX()) + Math.abs(q.getZ() - pos.getZ()) != 1);
        for (BlockPos q : near) {
            if (boom) {
                // Una pluma va de centro a centro de sus bloques, y nada mas.
                float[] m = {0.5f + 0.5f * (q.getX() - pos.getX()), (c[1] + spot(level, q).y + (q.getY() - pos.getY())) / 2, 0.5f + 0.5f * (q.getZ() - pos.getZ())};
                arms.add(new float[][]{{0.5f, c[1], 0.5f}, {(0.5f + m[0]) / 2, (c[1] + m[1]) / 2, (0.5f + m[2]) / 2}, m});
                continue;
            }
            Spot there = spot(level, q);
            // Hasta la mitad del camino: la otra mitad la pone el de al lado, desde el mismo punto.
            float[] m = {(c[0] + there.x + (q.getX() - pos.getX())) / 2, (c[1] + there.y + (q.getY() - pos.getY())) / 2, (c[2] + there.z + (q.getZ() - pos.getZ())) / 2};
            arms.add(new float[][]{c, {(c[0] + m[0]) / 2, (c[1] + m[1]) / 2, (c[2] + m[2]) / 2}, m});
        }
        // La punta de una pluma llega hasta lo que tenga detras: la caseta de la grua, el puntal del pescante.
        if (boom && near.size() == 1) {
            Direction back = Direction.getNearest(pos.getX() - near.getFirst().getX(), 0, pos.getZ() - near.getFirst().getZ());
            if (!SkinLook.at(level, pos.relative(back)).isAir()) {
                float ex = 0.5f + 0.5f * back.getStepX(), ez = 0.5f + 0.5f * back.getStepZ();
                arms.add(new float[][]{c, {(c[0] + ex) / 2, c[1], (c[2] + ez) / 2}, {ex, c[1], ez}});
            }
        }
        if (arms.isEmpty()) {
            arms.add(new float[][]{c, {c[0] + 0.2f, c[1], c[2]}, {c[0] + 0.4f, c[1], c[2]}});
            arms.add(new float[][]{c, {c[0] - 0.2f, c[1], c[2]}, {c[0] - 0.4f, c[1], c[2]}});
        }
        return data.derive().with(RUN, new Run(arms.toArray(new float[0][][]), null, capped, new boolean[]{near.size() != 2 || (pos.getX() + pos.getZ() & 1) == 0})).build();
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

    // ---------------------------------------------------------------- dibujo

    @Override
    public net.neoforged.neoforge.client.ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return net.neoforged.neoforge.client.ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        if (side != null) return List.of();
        List<BakedQuad> out = new ArrayList<>();
        switch (block.kind) {
            case MAST -> column(out, 0.375f, data.get(LEAN));
            case TOPMAST -> column(out, 0.1875f, data.get(LEAN));
            case STANCHION -> column(out, 0.125f, null);
            default -> {
                Run run = data.get(RUN);
                if (run == null) run = new Run(new float[][][]{{{0.5f, 0, 0.5f}, {0.25f, 0, 0.5f}, {0, 0, 0.5f}}, {{0.5f, 0, 0.5f}, {0.75f, 0, 0.5f}, {1, 0, 0.5f}}}, null, false, new boolean[]{true});
                if (block.kind == TrimBlock.Kind.BOOM) {
                    for (float[][] arm : run.arms) for (int k = 0; k < 2; k++) bar(out, raised(arm[k], 0.5f), raised(arm[k + 1], 0.5f), 0.125f, paint);
                    // Encima de un puntal, sale de el sin dejar hueco.
                    if (run.capped) bar(out, new Vector3f(0.5f, 0, 0.5f), raised(run.arms[0][0], 0.5f), 0.125f, paint);
                }
                else if (block.kind == TrimBlock.Kind.RAIL_CAP) cap(out, run, CAP, false);
                else if (block.kind == TrimBlock.Kind.BULWARK) {
                    cap(out, run, WALL, data.has(BANDED));
                    brace(out, run);
                }
                else railing(out, run);
            }
        }
        return out;
    }

    /** Un palo de caras rectas, de r de medio grueso, como los troncos y las vallas del juego. */
    private void column(List<BakedQuad> out, float r, float @Nullable [] lean) {
        Shape3 s = new Shape3(blank, Direction.NORTH);
        float a = 0.5f - r, b = 0.5f + r;
        float[] l = lean == null ? new float[]{0, 0, 0, 0, 0, 1} : lean;
        int c = paint & 0xFFFFFF;
        float[][] p = {{a, a}, {b, a}, {b, b}, {a, b}};
        for (int k = 0; k < 4; k++) {
            float[] u = p[k], v = p[(k + 1) & 3];
            s.face(Shape3.at(u[0] + l[0], l[4], u[1] + l[1]), Shape3.at(v[0] + l[0], l[4], v[1] + l[1]), Shape3.at(v[0] + l[2], l[5], v[1] + l[3]), Shape3.at(u[0] + l[2], l[5], u[1] + l[3]),
                    Shape3.at(k == 1 ? 1 : k == 3 ? -1 : 0, 0, k == 0 ? -1 : k == 2 ? 1 : 0), c);
        }
        for (int up = 0; up < 2; up++) {
            float x = l[2 * up], z = l[2 * up + 1], y = l[4 + up];
            s.face(Shape3.at(a + x, y, a + z), Shape3.at(b + x, y, a + z), Shape3.at(b + x, y, b + z), Shape3.at(a + x, y, b + z), Shape3.at(0, up == 0 ? -1 : 1, 0), c);
        }
        out.addAll(s.out);
    }

    /** Medio bloque de chapa de la borda. */
    private void wall(List<BakedQuad> out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f normal, int half, TextureAtlasSprite sprite, int color) {
        Direction look = Direction.getNearest(normal.x, normal.y, normal.z);
        float u0 = 0.5f * half, u1 = u0 + 0.5f;
        out.add(ShapedModel.quad(new Vector3f[]{a, b, c, d}, new float[][]{{u0, 0}, {u1, 0}, {u1, 1}, {u0, 1}}, look, sprite, 0, color, -1, normal, ShapedModel.light(normal, look)));
    }

    private void face(List<BakedQuad> out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f normal, int color) {
        Direction look = Direction.getNearest(normal.x, normal.y, normal.z);
        out.add(ShapedModel.quad(new Vector3f[]{a, b, c, d}, Shape3.grain(a, b, d), look, blank, 0, color, -1, normal, ShapedModel.light(normal, look)));
    }

    /** Una barra de seccion cuadrada entre dos puntos, de r de medio grueso. */
    private void bar(List<BakedQuad> out, Vector3f a, Vector3f b, float r, int color) {
        Vector3f way = new Vector3f(b).sub(a);
        float l = way.length();
        if (l < 1e-4f) return;
        way.div(l);
        Vector3f side = Math.abs(way.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(way.z, 0, -way.x).normalize(), up = new Vector3f(side).cross(way).normalize();
        // Un pelo mas larga por cada punta, para que no se vea la junta.
        boolean stout = r > 0.05f;
        Vector3f p = new Vector3f(way).mul(stout ? -0.9f * r : -0.5f * r).add(a), q = new Vector3f(way).mul(stout ? 0.9f * r : 0.5f * r).add(b);
        // Una viga gorda lleva tapa: donde dobla se veria hueca.
        if (stout) for (int k = 0; k < 2; k++) {
            Vector3f at = k == 0 ? p : q, s = new Vector3f(side).mul(r), u = new Vector3f(up).mul(r);
            face(out, new Vector3f(at).sub(s).sub(u), new Vector3f(at).add(s).sub(u), new Vector3f(at).add(s).add(u), new Vector3f(at).sub(s).add(u), new Vector3f(way).mul(k == 0 ? -1 : 1), color);
        }
        for (int k = 0; k < 4; k++) {
            Vector3f n = k == 0 ? side : k == 1 ? up : k == 2 ? new Vector3f(side).negate() : new Vector3f(up).negate(), t = k % 2 == 0 ? up : side;
            Vector3f c = new Vector3f(n).mul(r), e = new Vector3f(t).mul(r);
            face(out, new Vector3f(p).add(c).sub(e), new Vector3f(q).add(c).sub(e), new Vector3f(q).add(c).add(e), new Vector3f(p).add(c).add(e), new Vector3f(n), color);
        }
    }

    private static Vector3f raised(float[] p, float h) {
        return new Vector3f(p[0], p[1] + h, p[2]);
    }

    /** Lo que sube la regala por encima del pie de su bloque, de media. */
    private static final float CAP = 0.62f;

    private void railing(List<BakedQuad> out, Run run) {
        float base = run.capped ? CAP - 1 : 0;
        for (float[][] arm : run.arms) for (int s = 0; s < 2; s++) {
            // Sobre una cubierta plana a escalones la barandilla va con los bloques; sobre la regala, con la curva.
            bar(out, raised(arm[s], base + 1.05f), raised(arm[s + 1], base + 1.05f), 0.032f, paint);
            bar(out, raised(arm[s], base + 0.72f), raised(arm[s + 1], base + 0.72f), 0.018f, paint);
            bar(out, raised(arm[s], base + 0.40f), raised(arm[s + 1], base + 0.40f), 0.018f, paint);
        }
        for (int k = 0; k < run.posts.length; k++) {
            if (!run.posts[k]) continue;
            float[] c = run.arms[k][0];
            bar(out, new Vector3f(c[0], run.capped ? c[1] + base : Math.min(0, c[1]), c[2]), raised(c, base + 1.07f), 0.028f, paint);
        }
    }

    private static final int TEAK = 0xFF9C7650;
    /** Lo que levanta la amurada. */
    private static final float WALL = 1.0f;

    /** El puntal que sujeta la amurada por dentro: una escuadra de la regala a la cubierta. */
    private void brace(List<BakedQuad> out, Run run) {
        if (run.sea == null || run.posts.length == 0 || !run.posts[0]) return;
        float[] c = run.arms[0][1];
        float ix = -run.sea[0][0], iz = -run.sea[0][1];
        bar(out, new Vector3f(c[0] + ix * 0.75f, c[1], c[2] + iz * 0.75f), new Vector3f(c[0] + ix * 0.16f, c[1] + WALL - 0.08f, c[2] + iz * 0.16f), 0.04f, paint);
    }

    private void cap(List<BakedQuad> out, Run run, float CAP, boolean banded) {
        for (int k = 0; k < run.arms.length; k++) for (int s = 0; s < 2; s++) {
            float[][] arm = run.arms[k];
            Vector3f a = raised(arm[s], 0), b = raised(arm[s + 1], 0);
            Vector3f way = new Vector3f(b.x - a.x, 0, b.z - a.z);
            if (way.lengthSquared() < 1e-8f) continue;
            way.normalize();
            Vector3f side = new Vector3f(way.z, 0, -way.x);
            // side mira hacia fuera: hacia donde abajo no hay nada.
            float sea = run.sea == null ? 0 : side.x * run.sea[k][0] + side.z * run.sea[k][1];
            if (Math.abs(sea) < 1e-3f) sea = side.x + 0.7f * side.z;
            if (sea < 0) side.negate();
            float outer = banded ? INSET + 0.05f : block.kind == TrimBlock.Kind.BULWARK ? INSET : INSET + 0.03f, inner = block.kind == TrimBlock.Kind.BULWARK ? -0.10f : -0.17f;
            // Cada punta se aparta por donde mira la chapa en esa esquina, que es la misma para los dos tramos que se juntan en ella: si cada uno tirase por su lado quedaria una rendija.
            Vector3f sa = facing(arm[s], side), sb = facing(arm[s + 1], side);
            Vector3f ao = new Vector3f(sa).mul(outer).add(a), bo = new Vector3f(sb).mul(outer).add(b), ai = new Vector3f(sa).mul(inner).add(a), bi = new Vector3f(sb).mul(inner).add(b);
            float foot = -0.03f;
            Vector3f in = new Vector3f(side).negate();
            if (banded) {
                // Un pelo mas afuera, a paño con la chapa de debajo: si no, el filete daria un salto al llegar al pozo.
                wall(out, raised2(ao, foot), raised2(bo, foot), raised2(bo, ShapedModel.LINE0), raised2(ao, ShapedModel.LINE0), new Vector3f(side), s, night, black);
                face(out, raised2(ao, ShapedModel.LINE0), raised2(bo, ShapedModel.LINE0), raised2(bo, ShapedModel.LINE1), raised2(ao, ShapedModel.LINE1), new Vector3f(side), ShapedModel.GOLD);
                wall(out, raised2(ao, ShapedModel.LINE1), raised2(bo, ShapedModel.LINE1), raised2(bo, CAP), raised2(ao, CAP), new Vector3f(side), s, plate, paint);
            } else wall(out, raised2(ao, foot), raised2(bo, foot), raised2(bo, CAP), raised2(ao, CAP), new Vector3f(side), s, plate, paint);
            wall(out, raised2(ai, foot), raised2(bi, foot), raised2(bi, CAP), raised2(ai, CAP), in, s, plate, paint);
            // El pasamanos, que asoma un poco por cada lado: de teca en la borda del casco, y pintado en los antepechos de arriba.
            int TEAK = TrimModel.TEAK;
            Vector3f to = new Vector3f(sa).mul(0.05f), ti = new Vector3f(sa).mul(-0.05f), uo = new Vector3f(sb).mul(0.05f), ui = new Vector3f(sb).mul(-0.05f);
            Vector3f a0 = raised2(ao, CAP).add(to), b0 = raised2(bo, CAP).add(uo), a1 = raised2(ai, CAP).add(ti), b1 = raised2(bi, CAP).add(ui), h = new Vector3f(0, 0.05f, 0);
            face(out, new Vector3f(a0).add(h), new Vector3f(b0).add(h), new Vector3f(b1).add(h), new Vector3f(a1).add(h), new Vector3f(0, 1, 0), TEAK);
            face(out, new Vector3f(a0), new Vector3f(b0), new Vector3f(b1), new Vector3f(a1), new Vector3f(0, -1, 0), TEAK);
            face(out, new Vector3f(a0), new Vector3f(b0), new Vector3f(b0).add(h), new Vector3f(a0).add(h), new Vector3f(side), TEAK);
            face(out, new Vector3f(a1), new Vector3f(b1), new Vector3f(b1).add(h), new Vector3f(a1).add(h), in, TEAK);
        }
    }

    private static Vector3f facing(float[] p, Vector3f side) {
        if (p.length < 5 || p[3] * side.x + p[4] * side.z < 0.5f) return side;
        return new Vector3f(p[3], 0, p[4]);
    }

    private static Vector3f raised2(Vector3f p, float h) {
        return new Vector3f(p.x, p.y + h, p.z);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }
}
