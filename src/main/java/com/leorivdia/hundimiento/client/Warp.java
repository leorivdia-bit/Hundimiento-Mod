package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.core.Fringe;
import com.leorivdia.hundimiento.core.Relief;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.core.Tint;
import com.leorivdia.hundimiento.core.Torn;
import com.leorivdia.hundimiento.core.Wear;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * Como se dibuja un bloque de un casco castigado. Cada punto de su dibujo se mueve segun las ocho esquinas que tenga mas cerca; encima lleva los aranazos, la
 * pintura saltada, el hollin y el oxido; y si le han arrancado un trozo, se dibuja a pedazos. Uno por hilo.
 */
public final class Warp {
    private static final ThreadLocal<Warp> HERE = ThreadLocal.withInitial(Warp::new);

    /** Lo que se mueve cada esquina: x, y, z de cada una de las ocho; el bit 0 es x, el 1 y, el 2 z. */
    private final float[] corner = new float[24];
    /** La forma de la chapa, en cuartos de bloque donde hace falta. Si es null mandan las esquinas. */
    private final Relief shaped = new Relief();
    private Relief relief;
    /** Los cantos rotos de este bloque, y por que caras ya se han dibujado. */
    private List<Torn.Edge> edges = List.of();
    private int fringed;
    private final BlockPos.MutableBlockPos feel = new BlockPos.MutableBlockPos();
    private final Torn.Solid solid = this::hard;
    private final Strain.Probe probe = new Strain.Probe();
    private final float[] point = new float[3];
    private final BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
    private final Patina.Look look = new Patina.Look();
    private final Wounds.Near hurt = new Wounds.Near();
    private final double[] spot = new double[4];
    /** Hollin de cada esquina, de 0 a 1. */
    private final float[] smoke = new float[8];
    private final boolean[] hidden = new boolean[6];
    private boolean bent, loose, aged, sooty;
    /** Una lampara apagada: el dibujo del juego la pinta siempre encendida. */
    private boolean dead;
    /** Lo que tiene apuntado este bloque, de que esta hecho y los pedazos que le quedan. */
    private int mark, kind;
    private Aboard.Tide tide;
    private long cells = Wear.WHOLE;
    private BlockGetter level;
    private final BlockPos.MutableBlockPos here = new BlockPos.MutableBlockPos();

    /** Otro distinto para los restos sueltos: el de siempre puede estar a medias con un bloque del barco. */
    private static final ThreadLocal<Warp> SPARE = ThreadLocal.withInitial(Warp::new);

    static Warp spare() {
        return SPARE.get();
    }

    public static Warp get() {
        return HERE.get();
    }

    private boolean hard(int x, int y, int z) {
        BlockState there = level.getBlockState(feel.set(x, y, z));
        return !there.isAir() && !there.liquid();
    }

    /** Lo que se mueve lo que el juego dibuja aparte, como un cofre o una cama: se hace en cada fotograma, asi que solo se mira su centro. out recibe x, y, z. */
    public static boolean middle(BlockPos pos, float[] out) {
        return middle(pos, out, CENTER);
    }

    private static boolean middle(BlockPos pos, float[] out, Strain.Probe probe) {
        Strain.Entry[] entries = Strains.near(pos);
        Curve curve = Bends.at(pos.getX(), pos.getZ());
        if (entries == null && curve == null) return false;
        out[0] = out[1] = out[2] = 0;
        if (entries != null) {
            Strain.apply(entries, probe.at(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            out[0] = (float) probe.dx;
            out[1] = (float) probe.dy;
            out[2] = (float) probe.dz;
        }
        if (curve != null) {
            int slice = curve.alongX ? pos.getX() : pos.getZ();
            out[1] += curve.shift(slice, 0.5);
            out[curve.alongX ? 2 : 0] += curve.swerve(slice, 0.5);
        }
        return true;
    }

    /** Solo la usa el hilo que dibuja. */
    private static final Strain.Probe CENTER = new Strain.Probe();

    /** Si es una pieza menuda, y no chapa. */
    private boolean slight;

    /** Prepara un bloque. Devuelve false si se dibuja como siempre. */
    public boolean start(BlockGetter level, BlockState state, BlockPos pos) {
        bent = loose = sooty = false;
        cells = Wear.WHOLE;
        mark = 0;
        this.level = level;
        here.set(pos);
        open = -1;
        aged = look.start(level, state, pos);
        slight = state.getBlock() instanceof com.leorivdia.hundimiento.plate.FittingBlock || state.getBlock() instanceof com.leorivdia.hundimiento.plate.TrimBlock || state.getBlock() instanceof com.leorivdia.hundimiento.plate.AnchorBlock;
        boolean hurts = hurt.start(level, pos);
        shape(level, state, pos, hurts);
        if (Sway.hangs(state)) hang(level, pos);
        tide = aged ? null : Aboard.tide(pos.getX(), pos.getZ());
        dead = state.getLightEmission() > 0 && Lights.isOff(pos.asLong());
        return bent || loose || sooty || aged || mark != 0 || tide != null || dead;
    }

    /** Un farol colgado, con su cadena, se queda a plomo aunque el barco se incline: todo gira junto alrededor del gancho del techo. */
    private void hang(BlockGetter level, BlockPos pos) {
        org.joml.Quaternionfc turn = Sway.at(pos.getX(), pos.getZ());
        if (turn == null) return;
        int up = 0;
        while (up < 24 && Sway.hangs(level.getBlockState(next.setWithOffset(pos, 0, up + 1, 0)))) up++;
        if (!bent) java.util.Arrays.fill(corner, 0);
        else for (int c = 0; c < 8; c++) System.arraycopy(at(c & 1, c >> 1 & 1, c >> 2), 0, corner, 3 * c, 3);
        relief = null;
        org.joml.Vector3f p = new org.joml.Vector3f();
        for (int c = 0; c < 8; c++) {
            float x = (c & 1) - 0.5f, y = (c >> 1 & 1) - up - 1, z = (c >> 2) - 0.5f;
            turn.transform(p.set(x, y, z));
            corner[3 * c] += p.x - x;
            corner[3 * c + 1] += p.y - y;
            corner[3 * c + 2] += p.z - z;
        }
        bent = true;
    }

    /** Como se mueve una chimenea entera: lo que se mueve su pie, lo que se inclina y donde esta. null en los demas bloques. */
    private double @org.jetbrains.annotations.Nullable [] stand;

    /**
     * Una chimenea es un tubo: no se dobla con la cubierta de debajo, va de una pieza con su pie. Se baja hasta el aro del pie, se mira cuanto se mueve cada uno de sus bloques, y de ahi salen
     * lo que sube o se aparta entera y lo que se inclina. Todos sus bloques llegan al mismo aro y a los mismos numeros, asi que no se separa en rodajas.
     */
    private double @org.jetbrains.annotations.Nullable [] stand(BlockPos pos) {
        BlockPos.MutableBlockPos at = pos.mutable(), to = new BlockPos.MutableBlockPos();
        down:
        for (int n = 0; n < 64; n++) {
            for (int[] d : BELOW) if (funnel(to.setWithOffset(at, d[0], -1, d[1]))) {
                at.set(to);
                continue down;
            }
            break;
        }
        // El pie sigue la cubierta y no es plano: se cogen siempre los mismos tres metros de abajo, se llegue por donde se llegue. Con un aro distinto por cada lado, lo poco que cambiaba la
        // cuenta eran metros en la boca.
        if (!feet.contains(at.asLong()) || System.nanoTime() - measured > 50_000_000L) measure(at);
        if (base == null) return null;
        return new double[]{base[0], base[1], base[2], base[3], base[4], base[5] - pos.getX(), base[6] - pos.getY(), base[7] - pos.getZ()};
    }

    /** El pie de la ultima chimenea que se ha mirado, y como se mueve, en coordenadas de la parcela. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet feet = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private double @org.jetbrains.annotations.Nullable [] base;
    private long measured;

    private void measure(BlockPos from) {
        measured = System.nanoTime();
        base = null;
        java.util.List<BlockPos> foot = slab(from);
        int low = Integer.MAX_VALUE;
        for (BlockPos q : foot) low = Math.min(low, q.getY());
        if (low < from.getY()) for (BlockPos q : foot) if (q.getY() == low) {
            foot = slab(q);
            break;
        }
        feet.clear();
        double cx = 0, cy = 0, cz = 0;
        int n = foot.size();
        for (BlockPos q : foot) {
            feet.add(q.asLong());
            cx += (q.getX() + 0.5) / n;
            cy += (q.getY() + 0.5) / n;
            cz += (q.getZ() + 0.5) / n;
        }
        float[] m = new float[3];
        Strain.Probe mine = new Strain.Probe();
        double x = 0, y = 0, z = 0, xx = 0.5, zz = 0.5, xy = 0, zy = 0;
        for (BlockPos q : foot) {
            double rx = q.getX() + 0.5 - cx, rz = q.getZ() + 0.5 - cz;
            xx += rx * rx;
            zz += rz * rz;
            if (!middle(q, m, mine)) continue;
            x += m[0];
            y += m[1];
            z += m[2];
            xy += rx * m[1];
            zy += rz * m[1];
        }
        double bx = Math.max(-0.4, Math.min(0.4, xy / xx)), bz = Math.max(-0.4, Math.min(0.4, zy / zz));
        if (Math.abs(x) + Math.abs(y) + Math.abs(z) < 0.004 * n && Math.abs(bx) + Math.abs(bz) < 0.002) return;
        base = new double[]{x / n, y / n, z / n, bx, bz, cx, cy, cz};
    }

    /** Los bloques de chimenea unidos a ese que no quedan mas de dos por encima. */
    private java.util.List<BlockPos> slab(BlockPos from) {
        java.util.ArrayList<BlockPos> out = new java.util.ArrayList<>();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        BlockPos.MutableBlockPos to = new BlockPos.MutableBlockPos();
        out.add(from.immutable());
        seen.add(from.asLong());
        for (int i = 0; i < out.size() && out.size() < 400; i++) for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            to.setWithOffset(out.get(i), dx, dy, dz);
            if (to.getY() > from.getY() + 2 || seen.contains(to.asLong()) || !funnel(to)) continue;
            seen.add(to.asLong());
            out.add(to.immutable());
        }
        return out;
    }

    private static final int[][] BELOW = {{0, 0}, {0, 1}, {0, -1}, {1, 0}, {-1, 0}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private boolean funnel(BlockPos p) {
        return SkinLook.at(Minecraft.getInstance().level, p).getBlock() instanceof com.leorivdia.hundimiento.plate.FunnelBlock;
    }

    private static boolean floor(BlockState state) {
        return state.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h && !h.style.plated && switch (h.style.role) {
            case STEEL_DECK, DOUBLE_BOTTOM, TIMBER -> true;
            default -> false;
        };
    }

    private void shape(BlockGetter level, BlockState state, BlockPos pos, boolean hurts) {
        relief = null;
        stand = null;
        if (state.getBlock() instanceof com.leorivdia.hundimiento.plate.FunnelBlock) {
            edges = List.of();
            fringed = 0;
            // De los golpes de cerca solo le queda el hollin y los aranazos: abollarse, se abolla al caer.
            if (hurts) {
                for (int c = 0; c < 8; c++) {
                    Wear.corner(hurt, pos.getX() + (c & 1), pos.getY() + (c >> 1 & 1), pos.getZ() + (c >> 2), spot);
                    smoke[c] = (float) spot[3];
                    sooty |= smoke[c] > 0.02f;
                }
                mark = hurt.mark(pos.getX(), pos.getY(), pos.getZ());
                kind = Wounds.kind(state);
            }
            if (!Bends.any() && !Strains.any() || Minecraft.getInstance().level == null) return;
            stand = stand(pos);
            bent = stand != null;
            return;
        }
        edges = List.of();
        fringed = 0;
        Strain.Entry[] entries = Strains.near(pos);
        if (entries != null && floor(state)) entries = Strain.flat(entries);
        Curve curve = Bends.at(pos.getX(), pos.getZ());
        if (entries == null && curve == null && !hurts) return;
        if (hurts) for (int c = 0; c < 8; c++) {
            Wear.corner(hurt, pos.getX() + (c & 1), pos.getY() + (c >> 1 & 1), pos.getZ() + (c >> 2), spot);
            for (int k = 0; k < 3; k++) corner[3 * c + k] = (float) spot[k];
            smoke[c] = (float) spot[3];
            sooty |= smoke[c] > 0.02f;
        }
        relief = shaped;
        bent = relief.start(entries, curve, pos.getX(), pos.getY(), pos.getZ(), hurts ? corner : null) >= 0.004;
        boolean full = whole(level, state, pos);
        if (!full) relief.fine = false;
        if (hurts) {
            mark = hurt.mark(pos.getX(), pos.getY(), pos.getZ());
            kind = Wounds.kind(state);
            if (full) cells = Wear.carve(hurt, pos.getX(), pos.getY(), pos.getZ(), kind);
        }
        boolean rip = entries != null && Strain.tears(entries);
        if (rip && full) {
            long left = Torn.cells(entries, solid, pos.getX(), pos.getY(), pos.getZ());
            if (left != Wear.WHOLE) {
                if (!hurts) kind = Wounds.kind(state);
                cells = (cells & left) == 0 ? left : cells & left;
            }
            edges = Torn.edges(entries, solid, pos.getX(), pos.getY(), pos.getZ());
        }
        if (entries == null && !hurts) return;
        for (int side = 0; side < 6; side++) {
            hidden[side] = false;
            BlockState there = level.getBlockState(next.setWithOffset(pos, Direction.from3DDataValue(side)));
            if (there.isAir()) continue;
            boolean joined = entries == null || !bent || Strain.joined(entries, probe, pos.getX(), pos.getY(), pos.getZ(), side);
            if (joined && (hurts || rip) && whole(level, there, next)) {
                if (hurts) joined = !Wear.open(Wear.carve(hurt, next.getX(), next.getY(), next.getZ(), Wounds.kind(there)), side ^ 1);
                if (joined && rip) joined = !Wear.open(Torn.cells(entries, solid, next.getX(), next.getY(), next.getZ()), side ^ 1);
            }
            if (!joined) loose = true;
            hidden[side] = joined && there.isSolidRender(level, next);
        }
        if (cells != Wear.WHOLE || relief.fine || !edges.isEmpty()) loose = true;
    }

    /** Una cara ya terminada de un trozo suelto, y lo que se aclara u oscurece. */
    public record Shard(BakedQuad quad, float glow) {
    }

    /**
     * Un bloque arrancado del casco, con los bordes rotos y la chapa torcida. map dice que bloques forman el trozo y lo castigados que estan; el sitio es
     * inventado, pero siempre el mismo, para que el dibujo no cambie. Devuelve null si no es un cubo y hay que dibujarlo como siempre.
     */
    public List<Shard> shard(BlockState state, BlockPos pos, Wear.Map map, net.minecraft.client.resources.model.BakedModel model, net.minecraft.util.RandomSource random) {
        return shard(state, pos, map, model, random, 0);
    }

    /** age es lo que lleva en el fondo, de 0 a 1. */
    List<Shard> shard(BlockState state, BlockPos pos, Wear.Map map, net.minecraft.client.resources.model.BakedModel model, net.minecraft.util.RandomSource random, float age) {
        stand = null;
        if (!whole(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, state, BlockPos.ZERO)) return null;
        level = net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
        relief = null;
        edges = List.of();
        here.set(pos);
        open = -1;
        aged = age > 0 && look.alone(state, pos, age);
        slight = false;
        tide = null;
        kind = Wounds.kind(state);
        mark = Math.max(0, map.at(pos.getX(), pos.getY(), pos.getZ()));
        sooty = false;
        for (int c = 0; c < 8; c++) {
            Wear.corner(map, pos.getX() + (c & 1), pos.getY() + (c >> 1 & 1), pos.getZ() + (c >> 2), spot);
            for (int k = 0; k < 3; k++) corner[3 * c + k] = (float) spot[k];
            smoke[c] = (float) spot[3];
            sooty |= smoke[c] > 0.02f;
        }
        bent = true;
        cells = Wear.carve(map, pos.getX(), pos.getY(), pos.getZ(), kind);
        loose = true;
        for (int side = 0; side < 6; side++) {
            Direction d = Direction.from3DDataValue(side);
            int there = map.at(pos.getX() + d.getStepX(), pos.getY() + d.getStepY(), pos.getZ() + d.getStepZ());
            hidden[side] = there != Wear.NOTHING && !Wear.open(Wear.carve(map, pos.getX() + d.getStepX(), pos.getY() + d.getStepY(), pos.getZ() + d.getStepZ(), kind), side ^ 1);
        }
        List<Shard> out = new ArrayList<>();
        for (Direction d : Direction.values()) for (BakedQuad quad : model.getQuads(state, d, random)) {
            BakedQuad[] pieces = carved() ? cut(quad) : hidden[d.get3DDataValue()] ? NOTHING : new BakedQuad[]{quad};
            for (int i = 0; i < pieces.length; i++) {
                inner = carved() ? depths[i] : 0;
                BakedQuad bentQuad = bend(pieces[i]);
                out.add(new Shard(bentQuad, glow));
                for (BakedQuad q : extras) out.add(new Shard(q, glow));
                if (veiled != null) out.add(new Shard(veiled, glow));
            }
        }
        inner = 0;
        return out;
    }

    /** Si el bloque es un cubo entero: a los demas no se les puede arrancar un trozo asi como asi. */
    private static boolean whole(BlockGetter level, BlockState state, BlockPos pos) {
        // Un ojo de buey tiene su propio dibujo, con aro y cristal: no se trocea como una plancha lisa.
        return !state.hasBlockEntity() && !(com.leorivdia.hundimiento.plate.PortBlock.is(state)) && !(state.getBlock() instanceof com.leorivdia.hundimiento.plate.FunnelBlock) && state.isCollisionShapeFullBlock(level, pos) && !state.liquid();
    }

    /** Si a este bloque le faltan trozos, o tiene relieve fino: cada una de sus caras se dibuja a pedazos, con cut. */
    public boolean carved() {
        return cells != Wear.WHOLE || relief != null && relief.fine;
    }

    /** Si la cara da a un vecino que la tapa y no hace falta dibujarla. */
    public boolean skip(BakedQuad quad) {
        return loose && hidden[quad.getDirection().get3DDataValue()] && !carved() && outer(quad);
    }

    /** Si esta en la piel del bloque, y no por dentro. */
    private static boolean outer(BakedQuad quad) {
        int[] data = quad.getVertices();
        int stride = data.length / 4, side = quad.getDirection().get3DDataValue(), axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        for (int i = 0; i < 4; i++) if (Math.abs(Float.intBitsToFloat(data[i * stride + axis]) - (side & 1)) > 0.01f) return false;
        return true;
    }

    // ---------------------------------------------------------------- la luz de dentro de un roto

    private int open = -1;

    /** Una cara que da a un bloque macizo no recibe luz; si se ve por un roto, le llega la del lado que esta abierto. */
    public int light(BlockAndTintGetter level, BakedQuad quad, int own) {
        if (!loose || !level.getBlockState(next.setWithOffset(here, quad.getDirection())).isSolidRender(level, next)) return own;
        if (open < 0) {
            int sky = 0, block = 0;
            for (int side = 0; side < 6; side++) {
                next.setWithOffset(here, Direction.from3DDataValue(side));
                if (level.getBlockState(next).isSolidRender(level, next)) continue;
                int l = LevelRenderer.getLightColor(level, next);
                sky = Math.max(sky, l >> 16);
                block = Math.max(block, l & 0xFFFF);
            }
            open = sky << 16 | block;
        }
        return Math.max(own >> 16, open >> 16) << 16 | Math.max(own & 0xFFFF, open & 0xFFFF);
    }

    /** Si esa cara da a un bloque macizo, y por eso el juego la da casi negra. */
    public boolean buried(BlockAndTintGetter level, BakedQuad quad) {
        return loose && level.getBlockState(next.setWithOffset(here, quad.getDirection())).isSolidRender(level, next);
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
        if (stand != null) {
            double rx = x - stand[5], ry = y - stand[6], rz = z - stand[7];
            point[0] = (float) (stand[0] - stand[3] * ry);
            point[1] = (float) (stand[1] + stand[3] * rx + stand[4] * rz);
            point[2] = (float) (stand[2] - stand[4] * ry);
            return point;
        }
        if (relief != null) return relief.at(x, y, z);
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
    static float[] normal(float[] p) {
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
        return dress(quad, data, stride);
    }

    /** Lo que lleva encima una cara que ya esta en su sitio: luz, hollin, marcas y patina. */
    private BakedQuad dress(BakedQuad quad, int[] data, int stride) {
        glow = 1;
        if (bent) {
            float light = light(before, after);
            glow = 1 + 0.7f * (light - 1);
            float[] n = normal(after);
            if (n != null && stride >= 8) for (int i = 0; i < 4; i++) data[i * stride + 7] = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
        }
        veiled = null;
        drained = null;
        extras.clear();
        if (inner > 0) {
            glow *= 0.92f - 0.1f * inner;
            if (sooty) for (int i = 0; i < 4; i++) data[i * stride + 3] = times(data[i * stride + 3], Wear.smoke(0xFFFFFF, sootAt(i)));
            return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
        }
        int own = mark == 0 ? 0 : hue(quad.getSprite());
        // Sin corriente se ve el cristal lechoso del aplique, apagado: ni azul ni negro.
        if (dead) for (int i = 0; i < 4; i++) data[i * stride + 3] = times(data[i * stride + 3], 0x8E8B88);
        if (sooty) for (int i = 0; i < 4; i++) data[i * stride + 3] = times(data[i * stride + 3], Wear.smoke(0xFFFFFF, sootAt(i)));
        if (tide != null && leaf == 0) dirty(quad, data);
        if (leaf == 0 && mark != 0 && (!aged || look.ripe() < 0.6)) scar(quad, data, own);
        if (aged) {
            int shade = data[3];
            look.face(quad.getDirection(), quad.getSprite(), (shade & 255) << 16 | shade & 0xFF00 | shade >> 16 & 255, slight);
            if (leaf != 0) look.slide((before[0] + before[6]) / 2, (before[1] + before[7]) / 2, (before[2] + before[8]) / 2);
            for (int i = 0; i < 4; i++) {
                tints[i] = look.tint(before[3 * i], before[3 * i + 1], before[3 * i + 2]);
                if (sooty) tints[i] = Wear.smoke(tints[i], sootAt(i) * (1 - 0.7 * look.ripe()));
                if (look.washed()) data[i * stride + 3] = times(data[i * stride + 3], look.wash(tints[i]));
            }
            if (look.veil != null) {
                BakedQuad over = cover(quad, data, look.veil, look.full ? 0 : 0.003f, false);
                if (look.run != null && leaf == 0) drained = cover(quad, data, look.run, 0.005f, true);
                // Con la patina completa el dibujo de debajo ya no se ve: una cara menos.
                if (look.full) return over;
                veiled = over;
            }
        }
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** El hollin que le toca a una esquina de la cara que se esta doblando. */
    private double sootAt(int i) {
        float x = Math.max(0, Math.min(1, before[3 * i])), y = Math.max(0, Math.min(1, before[3 * i + 1])), z = Math.max(0, Math.min(1, before[3 * i + 2]));
        double out = 0;
        for (int c = 0; c < 8; c++) out += ((c & 1) == 0 ? 1 - x : x) * ((c & 2) == 0 ? 1 - y : y) * ((c & 4) == 0 ? 1 - z : z) * smoke[c];
        return out;
    }

    // ---------------------------------------------------------------- aranazos, pintura saltada y grietas

    private final List<BakedQuad> extras = new ArrayList<>();

    /** Las marcas del golpe que lleva encima la ultima cara que ha pasado por bend. */
    public List<BakedQuad> extras() {
        return extras;
    }

    private static int kind(BlockState state) {
        return Wounds.kind(state);
    }

    private final double[] under = new double[4];

    /** Lo que ha estado inundado y ya no: mugre por debajo de la marca del agua, y la raya donde se quedo quieta. */
    private void dirty(BakedQuad quad, int[] data) {
        Direction face = quad.getDirection();
        float[] plane = tide.at(here.getX() + face.getStepX(), here.getY() + face.getStepY(), here.getZ() + face.getStepZ());
        if (plane == null) return;
        int stride = data.length / 4;
        boolean below = false, above = false;
        for (int i = 0; i < 4; i++) {
            under[i] = tide.under(plane, here.getX() + (double) before[3 * i], here.getY() + (double) before[3 * i + 1], here.getZ() + (double) before[3 * i + 2]);
            if (under[i] > 0) {
                below = true;
                data[i * stride + 3] = times(data[i * stride + 3], 0xC6B598);
            } else above = true;
        }
        if (!below || !above && under[0] + under[1] + under[2] + under[3] > 4 || face.getAxis() == Direction.Axis.Y) return;
        TextureAtlasSprite sprite = Marks.get().tides()[(int) (3.99 * Strain.hash(here.getX(), here.getY(), here.getZ()))];
        int[] over = data.clone();
        float[] n = normal(after);
        int wide = face.getAxis() == Direction.Axis.X ? 2 : 0;
        for (int i = 0; i < 4; i++) {
            int at = i * stride, pair = -1;
            double deep = under[i], t = 0;
            if (deep < 0) {
                // El borde de arriba baja hasta la marca.
                for (int j = 0; j < 4; j++) if (j != i && under[j] > 0 && Math.abs(before[3 * j + wide] - before[3 * i + wide]) < 0.01f) pair = j;
                if (pair < 0) return;
                t = deep / (deep - under[pair]);
                deep = 0;
            }
            for (int k = 0; k < 3; k++) {
                float p = pair < 0 ? after[3 * i + k] : (float) (after[3 * i + k] + t * (after[3 * pair + k] - after[3 * i + k]));
                over[at + k] = Float.floatToRawIntBits(p + (n == null ? 0 : 0.004f * n[k]));
            }
            over[at + 3] = flip(0x8C7B62);
            over[at + 4] = Float.floatToRawIntBits(sprite.getU(Math.max(0, Math.min(1, before[3 * i + wide]))));
            over[at + 5] = Float.floatToRawIntBits(sprite.getV((float) Math.max(0, Math.min(1, deep))));
        }
        extras.add(new BakedQuad(over, -1, face, sprite, quad.isShade(), quad.hasAmbientOcclusion()));
    }

    /** La imprimacion de minio que lleva el acero debajo de la pintura. */
    private static final int PRIMER = 0x7A4434;

    /** Las marcas de un golpe en la cara que lo ha recibido: pintura rozada, surcos hasta el metal y desconchones; en un cristal, la estrella de grietas. */
    private void scar(BakedQuad quad, int[] data, int own) {
        int side = quad.getDirection().get3DDataValue(), way = Wear.way(mark), level = Wear.level(mark), axis = side < 2 ? 1 : side < 4 ? 2 : 0;
        Marks art = Marks.get();
        double luck = Strain.hash(here.getX(), here.getY(), here.getZ());
        if (kind == Wear.GLASS) {
            if (level >= 8) extras.add(paint(quad, data, art.stars()[(int) (luck * 2.99)][Math.min(3, level / 22)], 0.004f, Wear.bare(kind, 0), axis == 0 ? 2 : 0, axis == 1 ? 2 : 1, false));
            return;
        }
        if (way > 5 || side != (way ^ 1)) return;
        int bare = Wear.bare(kind, Wear.age(mark)), scrape = Wear.scrape(mark), along = Wear.axis(mark) - 1;
        // Un desconchon de vez en cuando y del color de lo que hay debajo, no una mancha igual en cada bloque.
        if (kind != Wear.WOOD && level >= 30 && luck < 0.05 + 0.0018 * level) extras.add(paint(quad, data, art.chips()[(int) (61 * luck) % 6][level < 60 ? 0 : level < 85 ? 1 : 2], 0.004f, Wear.blend(own, Wear.blend(bare, PRIMER, 0.55), 0.55), axis == 0 ? 2 : 0, axis == 1 ? 2 : 1, (here.getX() + here.getY() + here.getZ() & 1) == 0));
        if (scrape == 0 || along < 0 || along == axis) return;
        // Los surcos siguen de un bloque a otro: la fila la decide lo que no cambia a lo largo del roce.
        int across = 3 - along - axis, x = along == 0 ? 0 : here.getX(), y = along == 1 ? 0 : here.getY(), z = along == 2 ? 0 : here.getZ(), row = (int) (7.99 * Strain.hash(x, y, z + 31L * axis)), much = scrape < 3 ? 0 : scrape < 6 ? 1 : 2;
        boolean start = Wear.scrape(hurt.mark(here.getX() - (along == 0 ? 1 : 0), here.getY() - (along == 1 ? 1 : 0), here.getZ() - (along == 2 ? 1 : 0))) == 0,
                end = Wear.scrape(hurt.mark(here.getX() + (along == 0 ? 1 : 0), here.getY() + (along == 1 ? 1 : 0), here.getZ() + (along == 2 ? 1 : 0))) == 0;
        int rub = Wear.scuffed(own, kind, Wear.age(mark)), smear = Wear.smear(mark);
        // Lo que se roza deja su pintura: una franja del color del otro barco, mas viva cuanto mas reciente.
        if (smear != 0) rub = Wear.blend(rub, net.minecraft.world.level.material.MapColor.byId(smear).col, 0.85f - 0.07f * Wear.age(mark));
        extras.add(paint(quad, data, art.rubs()[row][much], 0.005f, rub, along, across, end));
        extras.add(paint(quad, data, (start || end ? art.tips() : art.lines())[row][much], 0.006f, bare, along, across, end && !start));
    }

    /** La misma cara con un dibujo encima. u y v son los ejes del bloque que siguen el ancho y el alto del dibujo. */
    private BakedQuad paint(BakedQuad quad, int[] shape, TextureAtlasSprite to, float lift, int color, int u, int v, boolean flip) {
        int[] data = shape.clone();
        int stride = data.length / 4;
        float[] n = normal(after);
        for (int i = 0; i < 4; i++) {
            int at = i * stride;
            for (int k = 0; k < 3 && n != null; k++) data[at + k] = Float.floatToRawIntBits(after[3 * i + k] + lift * n[k]);
            data[at + 3] = flip(sooty ? Wear.smoke(color, sootAt(i)) : color);
            float a = Math.max(0, Math.min(1, before[3 * i + u])), b = Math.max(0, Math.min(1, before[3 * i + v]));
            data[at + 4] = Float.floatToRawIntBits(to.getU(flip ? 1 - a : a));
            data[at + 5] = Float.floatToRawIntBits(to.getV(1 - b));
        }
        return new BakedQuad(data, -1, quad.getDirection(), to, quad.isShade(), quad.hasAmbientOcclusion());
    }

    // ---------------------------------------------------------------- bloques a los que les falta un trozo

    /** Lo hondo que esta la carita que se va a doblar, en cuartos de bloque: por dentro no lleva ni pintura ni manchas. */
    private int inner;

    public void depth(int layer) {
        inner = layer;
    }

    private final float[] shares = new float[16];

    /** Para cada punto de un trozo de cara, cuanto le toca de cada una de las cuatro esquinas de la cara entera. */
    public float[] share(BakedQuad whole, BakedQuad piece) {
        int side = whole.getDirection().get3DDataValue(), axis = side < 2 ? 1 : side < 4 ? 2 : 0, ua = axis == 0 ? 1 : 0, va = axis == 2 ? 1 : 2;
        int[] w = whole.getVertices(), q = piece.getVertices();
        int stride = w.length / 4, step = q.length / 4;
        for (int i = 0; i < 4; i++) {
            float u = Math.max(0, Math.min(1, Float.intBitsToFloat(q[i * step + ua]))), v = Math.max(0, Math.min(1, Float.intBitsToFloat(q[i * step + va]))), sum = 0;
            for (int k = 0; k < 4; k++) {
                float a = Float.intBitsToFloat(w[k * stride + ua]), b = Float.intBitsToFloat(w[k * stride + va]);
                sum += shares[4 * i + k] = Math.max(0, 1 - Math.abs(u - a)) * Math.max(0, 1 - Math.abs(v - b));
            }
            for (int k = 0; k < 4; k++) shares[4 * i + k] = sum < 1e-4f ? 0.25f : shares[4 * i + k] / sum;
        }
        return shares;
    }

    /** Las caritas en las que se queda una cara del bloque, con lo hondo que esta cada una en depths. */
    public BakedQuad[] cut(BakedQuad quad) {
        int side = quad.getDirection().get3DDataValue(), axis = side < 2 ? 1 : side < 4 ? 2 : 0, ua = axis == 0 ? 1 : 0, va = axis == 2 ? 1 : 2;
        int[] data = quad.getVertices();
        boolean plain_ = outer(quad);
        int stride = data.length / 4;
        // Que esquina de la cara es cada una. Lo que no ocupa la cara entera es un adorno, y se queda sin dibujar.
        int c00 = -1, c10 = -1, c01 = -1;
        int[] a = new int[4], b = new int[4];
        for (int i = 0; i < 4; i++) {
            float u = Float.intBitsToFloat(data[i * stride + ua]), v = Float.intBitsToFloat(data[i * stride + va]);
            a[i] = Math.round(u);
            b[i] = Math.round(v);
            plain_ &= Math.abs(u - a[i]) <= 0.02f && Math.abs(v - b[i]) <= 0.02f;
            if (a[i] == 0 && b[i] == 0) c00 = i;
            if (a[i] == 1 && b[i] == 0) c10 = i;
            if (a[i] == 0 && b[i] == 1) c01 = i;
        }
        // Una cara que no llena justo la del bloque (el borde de una cubierta que sigue el costado, un palo) se trocea por sus propias esquinas. Antes se tiraba, y quedaba un hueco.
        if (!plain_) return patch(quad, side, ua, va);
        if (c00 < 0 || c10 < 0 || c01 < 0) return NOTHING;
        float u0 = Float.intBitsToFloat(data[c00 * stride + 4]), v0 = Float.intBitsToFloat(data[c00 * stride + 5]), uu = Float.intBitsToFloat(data[c10 * stride + 4]) - u0, uv = Float.intBitsToFloat(data[c10 * stride + 5]) - v0,
                vu = Float.intBitsToFloat(data[c01 * stride + 4]) - u0, vv = Float.intBitsToFloat(data[c01 * stride + 5]) - v0;
        boolean covered = hidden[side], smooth = cells == Wear.WHOLE;
        if (smooth && covered) return NOTHING;
        if (!smooth && !covered && !Wear.open(cells, side) && !relief()) {
            int[] faces = Wear.faces(cells, side);
            boolean plain = true;
            for (int f : faces) plain &= (f & 3) == 0;
            if (plain) {
                depths[0] = 0;
                return new BakedQuad[]{quad};
            }
        }
        int[] faces = Wear.faces(cells, side), grid = new int[3];
        BakedQuad[] out = new BakedQuad[faces.length];
        if (depths.length < faces.length) depths = new int[64];
        Marks art = Marks.get();
        TextureAtlasSprite torn = (kind == Wear.WOOD ? art.split() : art.torn())[here.getX() + here.getY() + here.getZ() & 3];
        int own = hue(quad.getSprite()), color = flip(kind == Wear.WOOD || kind == Wear.STONE ? lighter(own) : Wear.bare(kind, Math.max(Wear.age(mark), aged ? 7 : 0)));
        int n = 0;
        for (int f : faces) {
            int layer = f & 3, fa = f >> 2 & 3, fb = f >> 4;
            if (layer == 0 && covered) continue;
            int[] cell = data.clone();
            for (int i = 0; i < 4; i++) {
                int at = i * stride;
                grid[axis] = (side & 1) == 1 ? 4 - layer : layer;
                grid[ua] = fa + a[i];
                grid[va] = fb + b[i];
                for (int k = 0; k < 3; k++) cell[at + k] = Float.floatToRawIntBits((float) (grid[k] / 4.0 + (smooth ? 0 : Wear.jag(here.getX(), here.getY(), here.getZ(), grid[0], grid[1], grid[2], k))));
                float u = Float.intBitsToFloat(cell[at + ua]), v = Float.intBitsToFloat(cell[at + va]);
                if (layer == 0) {
                    cell[at + 4] = Float.floatToRawIntBits(u0 + u * uu + v * vu);
                    cell[at + 5] = Float.floatToRawIntBits(v0 + u * uv + v * vv);
                } else {
                    cell[at + 3] = color;
                    cell[at + 4] = Float.floatToRawIntBits(torn.getU(u));
                    cell[at + 5] = Float.floatToRawIntBits(torn.getV(1 - v));
                }
            }
            depths[n] = layer;
            out[n++] = layer == 0 ? new BakedQuad(cell, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion())
                    : new BakedQuad(cell, -1, quad.getDirection(), torn, quad.isShade(), quad.hasAmbientOcclusion());
        }
        return n == out.length ? out : Arrays.copyOf(out, n);
    }

    private BakedQuad[] patch(BakedQuad quad, int side, int ua, int va) {
        boolean smooth = cells == Wear.WHOLE;
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        float low0 = 9, low1 = 9, high0 = -9, high1 = -9;
        for (int i = 0; i < 4; i++) {
            float u = Float.intBitsToFloat(data[i * stride + ua]), v = Float.intBitsToFloat(data[i * stride + va]);
            low0 = Math.min(low0, u);
            high0 = Math.max(high0, u);
            low1 = Math.min(low1, v);
            high1 = Math.max(high1, v);
        }
        // En un bloque mordido los adornos sueltos se quedan sin dibujar: no se sabe a que trozo van.
        if (!smooth && (high0 - low0 < 0.5f || high1 - low1 < 0.5f)) return NOTHING;
        if (high0 - low0 < 0.26f && high1 - low1 < 0.26f) {
            depths[0] = 0;
            return new BakedQuad[]{quad};
        }
        boolean[] kept = new boolean[16];
        for (int f : Wear.faces(cells, side)) if ((f & 3) == 0) kept[(f >> 2 & 3) + 4 * (f >> 4)] = true;
        BakedQuad[] out = new BakedQuad[16];
        int n = 0;
        // Por las esquinas de la cara, en su orden: de la primera a la segunda, y de la primera a la ultima.
        for (int q = 0; q < 4; q++) for (int p = 0; p < 4; p++) {
            int[] cell = data.clone();
            float mu = 0, mv = 0;
            for (int i = 0; i < 4; i++) {
                float s = (p + (i == 1 || i == 2 ? 1 : 0)) / 4f, t = (q + (i >= 2 ? 1 : 0)) / 4f;
                for (int k = 0; k < 6; k++) {
                    if (k == 3) continue;
                    float x = (1 - t) * ((1 - s) * Float.intBitsToFloat(data[k]) + s * Float.intBitsToFloat(data[stride + k])) + t * ((1 - s) * Float.intBitsToFloat(data[3 * stride + k]) + s * Float.intBitsToFloat(data[2 * stride + k]));
                    cell[i * stride + k] = Float.floatToRawIntBits(x);
                    if (k == ua) mu += x / 4;
                    if (k == va) mv += x / 4;
                }
            }
            int fa = Math.max(0, Math.min(3, (int) (4 * mu))), fb = Math.max(0, Math.min(3, (int) (4 * mv)));
            if (!smooth && !kept[fa + 4 * fb]) continue;
            depths[n] = 0;
            out[n++] = new BakedQuad(cell, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
        }
        return n == 16 ? out : Arrays.copyOf(out, n);
    }

    private boolean relief() {
        return relief != null && relief.fine;
    }

    // ---------------------------------------------------------------- los cantos rotos

    /** 0 si no es una lengua de un canto roto. */
    private int leaf;
    private final List<BakedQuad> fringe = new ArrayList<>(), fringeOver = new ArrayList<>();
    private final List<Float> fringeGlow = new ArrayList<>();

    /** Las lenguas de chapa que siguen a esa cara hacia el hueco, o null. Solo se dan una vez por cara; en fringeOver queda lo que va encima. */
    public List<BakedQuad> fringe(BakedQuad quad) {
        int side = quad.getDirection().get3DDataValue();
        if (edges.isEmpty() || (fringed >> side & 1) != 0 || !outer(quad)) return null;
        fringed |= 1 << side;
        fringe.clear();
        fringeOver.clear();
        fringeGlow.clear();
        Marks art = Marks.get();
        TextureAtlasSprite own = quad.getSprite(), torn = (kindOf() == Wear.WOOD ? art.split() : art.torn())[here.getX() + here.getY() + here.getZ() & 3];
        int bare = flip(kindOf() == Wear.WOOD ? lighter(hue(own)) : Wear.bare(kindOf(), Math.max(Wear.age(mark), aged ? 7 : 2)));
        for (Torn.Edge e : edges) {
            if (e.face() != side) continue;
            for (Fringe.Leaf l : e.leaves()) {
                Direction face = l.front() ? quad.getDirection() : quad.getDirection().getOpposite();
                TextureAtlasSprite sprite = l.front() ? own : torn;
                int[] data = new int[32];
                double middle = Math.floor((l.v0() + l.v1()) / 2);
                for (int i = 0; i < 4; i++) {
                    double[] p = l.p()[i], flat = l.flat(i);
                    float[] move = at((float) p[0], (float) p[1], (float) p[2]);
                    for (int k = 0; k < 3; k++) {
                        before[3 * i + k] = (float) flat[k];
                        data[8 * i + k] = Float.floatToRawIntBits(after[3 * i + k] = (float) p[k] + move[k]);
                    }
                    data[8 * i + 3] = l.front() ? -1 : bare;
                    data[8 * i + 4] = Float.floatToRawIntBits(sprite.getU((float) l.u(i)));
                    data[8 * i + 5] = Float.floatToRawIntBits(sprite.getV((float) Math.max(0, Math.min(1, l.v(i) - middle))));
                }
                BakedQuad bare_ = new BakedQuad(data, l.front() ? quad.getTintIndex() : -1, face, sprite, quad.isShade(), false);
                if (l.front()) {
                    leaf = 1;
                    try {
                        fringe.add(dress(bare_, data, 8));
                    } finally {
                        leaf = 0;
                    }
                    fringeGlow.add(glow);
                    if (veiled != null) fringeOver.add(veiled);
                } else {
                    float[] n = normal(after);
                    if (n != null) for (int i = 0; i < 4; i++) data[8 * i + 7] = (byte) (n[0] * 127) & 255 | ((byte) (n[1] * 127) & 255) << 8 | ((byte) (n[2] * 127) & 255) << 16;
                    fringe.add(bare_);
                    fringeGlow.add(0.62f);
                }
            }
        }
        veiled = drained = null;
        extras.clear();
        return fringe;
    }

    public List<BakedQuad> fringeOver() {
        return fringeOver;
    }

    public float fringeGlow(int i) {
        return fringeGlow.get(i);
    }

    /** El color de una cara de este bloque. */
    private int hue(TextureAtlasSprite sprite) {
        int paint = level == null ? -1 : Patina.paint(level.getBlockState(here));
        return paint >= 0 ? paint : Patina.average(sprite);
    }

    private int kindOf() {
        return kind(level.getBlockState(here));
    }

    private static final BakedQuad[] NOTHING = {};
    private int[] depths = new int[64];

    public int depthOf(int i) {
        return depths[i];
    }

    private static int lighter(int rgb) {
        int out = 0;
        for (int s = 0; s < 24; s += 8) out |= Math.min(255, (int) ((rgb >> s & 255) * 1.24 + 8)) << s;
        return out;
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
            // Una plancha conformada lleva su luz en el color, y lo de encima tiene que llevar la misma.
            if (!quad.isShade() && quad.getTintIndex() >= 0) data[at + 3] = times(data[at + 3], quad.getVertices()[at + 3] & 0xFFFFFF);
            data[at + 4] = Float.floatToRawIntBits(to.getU((float) look.veilU(x, y, z)));
            data[at + 5] = Float.floatToRawIntBits(to.getV((float) look.veilV(x, y, z)));
        }
        return new BakedQuad(data, -1, quad.getDirection(), to, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** Los carambanos de oxido que cuelgan del bloque, cuando pasa su cara de abajo; null si no le tocan. Dos planos cruzados, vistos por los dos lados. */
    public BakedQuad[] drips(BakedQuad quad) {
        if (!aged || cells != Wear.WHOLE || quad.getDirection() != look.up().getOpposite()) return null;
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
