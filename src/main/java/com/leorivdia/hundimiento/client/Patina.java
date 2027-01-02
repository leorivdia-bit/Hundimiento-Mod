package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Tint;
import com.leorivdia.hundimiento.net.PatinaPayload;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * El color de los pecios. El casco entero se va apagando hacia el pardo del fondo del mar, con chorretones que bajan de los bordes, lodo en lo que mira
 * hacia arriba y carambanos de oxido colgando. De que color y a que ritmo lo dice Tint; aqui se elige que dibujo lleva cada cara y con que tinte en
 * cada esquina. Cada trozo se vuelve a dibujar a su hora, para que no se note el cambio.
 */
public final class Patina {
    /** Pasos que da un trozo desde que se hunde hasta el final. */
    private static final int STEPS = 96, STAGES = 8;
    private static final float FASTEST = 1 / 1800f;

    private static final class Wreck {
        final long plot;
        float age, pace;
        long since;
        final Direction up;
        /** De 0 a 1: en agua poco honda crecen algas y todo tira a verde. */
        volatile float shallow;
        /** De 0 a 1: los carambanos de oxido son cosa de aguas hondas y quietas. En los pecios a menos de cien metros casi no hay; a mas de mil cubren un tercio y miden hasta dos. */
        volatile float deep;
        /** Lo que un punto de la parcela queda por encima del mar: x, y, z y lo que se suma. null si no asoma nada. */
        volatile double[] over;
        int[] drawn = new int[0];
        /** Lo que se esta ensenando: va detras de lo que tiene de verdad, sin saltos. */
        volatile float shown;

        Wreck(long plot, float age, float pace, Direction up, long since) {
            this.plot = plot;
            this.age = age;
            this.pace = pace;
            this.up = up;
            this.since = since;
        }

        private float real(long time) {
            return Math.max(0, Math.min(1, age + pace * (time - since)));
        }

        float now(long time) {
            return shown;
        }

        /** Aunque alguien acelere el tiempo, a la vista el oxido avanza poco a poco: como mucho, un siglo en minuto y medio. */
        void creep(long time) {
            float goal = real(time);
            shown = shown + Math.max(-FASTEST, Math.min(FASTEST, goal - shown));
        }
    }

    private static final Map<UUID, Wreck> WRECKS = new HashMap<>();
    private static final Map<UUID, PatinaPayload> WAITING = new HashMap<>();
    private static final Map<Block, Integer> COATS = new ConcurrentHashMap<>();
    private static volatile Wreck[] all = {};
    private static volatile long time;
    private static final int NONE = -1;
    private static volatile Art art;
    private static int cursor;
    /** Trozos que se han quedado atras. */
    private static int late;

    private Patina() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    // ---------------------------------------------------------------- que barcos y cuanto

    static void receive(PatinaPayload p) {
        WAITING.put(p.ship(), p);
        tick(false);
    }

    private static double[] over(ClientShip ship, ClientSubLevel body) {
        if (ship.sea < -1e8 || body.boundingBox().maxY() < ship.sea - 2) return null;
        var pose = body.logicalPose();
        org.joml.Vector3d u = pose.orientation().transformInverse(new org.joml.Vector3d(0, 1, 0));
        var p = pose.rotationPoint();
        return new double[]{u.x, u.y, u.z, pose.position().y() - u.x * p.x() - u.y * p.y() - u.z * p.z() - ship.sea};
    }

    static void tick() {
        tick(true);
    }

    private static void tick(boolean stepped) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        time = mc.level.getGameTime();
        for (var it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            PatinaPayload p = it.next().getValue();
            ClientShip ship = ClientShips.byId(p.ship());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            it.remove();
            BlockPos center = body.getPlot().getCenterBlock();
            Wreck old = WRECKS.get(p.ship()), fresh = new Wreck(key(center.getX(), center.getZ()), p.age(), p.pace(), Direction.from3DDataValue(p.up()), time);
            if (old != null && old.up == fresh.up) fresh.drawn = old.drawn;
            // Al encontrarse un pecio ya viejo se le ve viejo; el que envejece delante de uno, poco a poco.
            fresh.shown = old != null ? old.shown : p.age();
            WRECKS.put(p.ship(), fresh);
            all = WRECKS.values().toArray(new Wreck[0]);
        }
        if (all.length == 0) return;
        // Un trozo cada vez, y cada uno a su hora. Al volver a entrar en el mundo van todos atrasados: entonces se da prisa, que no se vea medio barco nuevo.
        int budget = late > 12 ? 9 : 2, behind = 0;
        for (var e : WRECKS.entrySet()) {
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            Wreck w = e.getValue();
            BoundingBox3ic box = body.getPlot().getBoundingBox();
            int x0 = box.minX() >> 4, y0 = box.minY() >> 4, z0 = box.minZ() >> 4, nx = (box.maxX() >> 4) - x0 + 1, ny = (box.maxY() >> 4) - y0 + 1, nz = (box.maxZ() >> 4) - z0 + 1, n = nx * ny * nz;
            if (w.drawn.length != n) w.drawn = new int[n];
            w.over = over(ship, body);
            double depth = (ship.sea > -1e8 ? ship.sea : mc.level.getSeaLevel()) - body.logicalPose().position().y();
            w.shallow = (float) Math.max(0, Math.min(1, (45 - depth) / 30));
            w.deep = (float) Math.max(0, Math.min(1, (depth - 15) / 120));
            if (stepped) w.creep(time);
            float age = w.now(time);
            for (int i = 0; i < n; i++) if (age > 0 && (int) (age * STEPS) - w.drawn[i] > 2) behind++;
            for (int k = 0; k < (late > 12 ? n : Math.min(n, 40)) && budget > 0; k++) {
                int i = Math.floorMod(cursor++, n), step = age <= 0 ? 0 : (int) (age * STEPS + (hash(i, n, 7) & 255) / 256f);
                if (w.drawn[i] == step || late > 12 && step - w.drawn[i] <= 2) continue;
                w.drawn[i] = step;
                budget--;
                mc.levelRenderer.setSectionDirty(x0 + i % nx, y0 + i / nx % ny, z0 + i / nx / ny);
            }
        }
        late = behind;
    }

    static void clear() {
        WRECKS.clear();
        WAITING.clear();
        all = new Wreck[0];
    }

    // ---------------------------------------------------------------- como se ve un bloque

    /** Todos los dibujos: patina de costado y de techo, chorretones y carambanos. */
    private record Art(TextureAtlas atlas, TextureAtlasSprite probe, TextureAtlasSprite[][] side, TextureAtlasSprite[][] crust, TextureAtlasSprite[][] top, TextureAtlasSprite[][] runs, TextureAtlasSprite[] drips) {
    }

    private static Art art() {
        TextureAtlas blocks = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite probe = blocks.getSprite(Hundimiento.id("block/patina/casco0_0"));
        Art now = art;
        if (now != null && now.atlas == blocks && now.probe == probe) return now;
        TextureAtlasSprite[] drips = new TextureAtlasSprite[4];
        for (int v = 0; v < 4; v++) drips[v] = blocks.getSprite(Hundimiento.id("block/patina/carambano" + v));
        OWN.clear();
        return art = new Art(blocks, probe, load(blocks, "casco", 64, STAGES), load(blocks, "costra", 64, STAGES), load(blocks, "lodo", 16, STAGES), load(blocks, "chorro", 4, 4), drips);
    }

    private static TextureAtlasSprite[][] load(TextureAtlas blocks, String name, int variants, int stages) {
        TextureAtlasSprite[][] out = new TextureAtlasSprite[variants][stages];
        for (int v = 0; v < variants; v++) for (int k = 0; k < stages; k++) out[v][k] = blocks.getSprite(Hundimiento.id("block/patina/" + name + v + "_" + k));
        return out;
    }

    /** El color medio de cada dibujo del juego; con el bit 24 si tiene huecos por los que se ve a traves. */
    private static final Map<TextureAtlasSprite, Integer> OWN = new ConcurrentHashMap<>();

    private static int own(TextureAtlasSprite sprite) {
        return OWN.computeIfAbsent(sprite, s -> {
            long r = 0, g = 0, b = 0, n = 0;
            int w = s.contents().width(), h = s.contents().height();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int c = s.getPixelRGBA(0, x, y);
                if ((c >>> 24) < 128) continue;
                r += c & 255;
                g += c >> 8 & 255;
                b += c >> 16 & 255;
                n++;
            }
            if (n == 0) return 1 << 24 | 0x808080;
            return (n < (long) w * h ? 1 << 24 : 0) | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        });
    }

    /** Un chorreton de oxido, segun los bloques que haya bajado desde donde empieza. */
    static TextureAtlasSprite run(int variant, int down) {
        return art().runs[variant & 3][Math.min(3, down)];
    }

    /** Por lo que hay que multiplicar el color de lo que no es un bloque corriente, como un cofre, una cama o un cartel, para que tambien se vea viejo; o -1 si no esta en un pecio. */
    public static int worn(BlockState state, BlockPos p) {
        Wreck[] list = all;
        if (list.length == 0) return -1;
        long key = key(p.getX(), p.getZ());
        for (Wreck w : list) {
            if (w.plot != key) continue;
            float age = w.now(time);
            if (age <= 0) return -1;
            int coat = COATS.computeIfAbsent(state.getBlock(), b -> classify(b, state));
            if (coat == NONE) return -1;
            double ripe = Tint.ripe(coat, age, p.getX(), p.getY(), p.getZ());
            if (ripe <= 0) return -1;
            int own = coat == Tint.CLOTH ? 0xC8B8A8 : coat == Tint.WOOD ? 0xA88050 : 0xB0B0B0;
            return Tint.wash(own, Tint.color(coat, own, false, ripe, w.shallow, p.getX(), p.getY(), p.getZ()));
        }
        return -1;
    }

    /** El color de un bloque de casco del mod, que va tenido, o -1 si es de otra clase. */
    static int paint(BlockState state) {
        return state.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock h ? h.paint : -1;
    }

    /** El color medio del dibujo de una cara. */
    static int average(TextureAtlasSprite sprite) {
        return own(sprite) & 0xFFFFFF;
    }

    /** El aspecto de un bloque de un pecio. Uno por hilo. */
    static final class Look {
        private float age, shallow, deep;
        private double[] over;
        private int coat;
        private Direction up;
        private BlockGetter level;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(), at = new BlockPos.MutableBlockPos();
        private Art art;
        private double ripe;
        /** Los dibujos que lleva la cara que se ha preparado con face, o null; y si la patina ya la tapa entera. */
        TextureAtlasSprite veil, run;
        boolean full;
        private int own, paint;
        private boolean top, wash;
        /** Donde empieza el cuadro del dibujo que le toca a esta cara. */
        private double u0, v0;
        private Direction side;

        /** Devuelve false si ese bloque no cambia de aspecto. */
        boolean start(BlockGetter level, BlockState state, BlockPos where) {
            Wreck[] list = all;
            if (list.length == 0) return false;
            long key = key(where.getX(), where.getZ());
            for (Wreck w : list) {
                if (w.plot != key) continue;
                age = w.now(time);
                if (age <= 0) return false;
                coat = COATS.computeIfAbsent(state.getBlock(), b -> classify(b, state));
                if (coat == NONE) return false;
                paint = paint(state);
                up = w.up;
                shallow = w.shallow;
                deep = w.deep;
                over = w.over;
                this.level = level;
                pos.set(where);
                art = art();
                ripe = Tint.ripe(coat, age, along(0.5, 0.5, 0.5), high(0.5, 0.5, 0.5), across(0.5, 0.5, 0.5));
                return ripe > 0 || Tint.ripe(coat, Math.min(1, age + 0.04), along(0, 0, 0), high(0, 0, 0), across(0, 0, 0)) > 0;
            }
            return false;
        }

        /** Para un trozo suelto, sin barco: con su propia edad y derecho. */
        boolean alone(BlockState state, BlockPos where, float age) {
            coat = COATS.computeIfAbsent(state.getBlock(), b -> classify(b, state));
            if (coat == NONE) return false;
            paint = paint(state);
            this.age = age;
            up = Direction.UP;
            shallow = 0;
            deep = 0.3f;
            over = null;
            level = net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
            pos.set(where);
            art = art();
            ripe = Tint.ripe(coat, age, along(0.5, 0.5, 0.5), high(0.5, 0.5, 0.5), across(0.5, 0.5, 0.5));
            return true;
        }

        // El barco puede haber quedado tumbado: las cuentas van con la vertical de verdad.
        private double high(double x, double y, double z) {
            double h = switch (up.getAxis()) {
                case X -> pos.getX() + x;
                case Y -> pos.getY() + y;
                case Z -> pos.getZ() + z;
            };
            return up.getAxisDirection() == Direction.AxisDirection.POSITIVE ? h : -h;
        }

        private double along(double x, double y, double z) {
            return up.getAxis() == Direction.Axis.X ? pos.getY() + y : pos.getX() + x;
        }

        private double across(double x, double y, double z) {
            return up.getAxis() == Direction.Axis.Z ? pos.getY() + y : pos.getZ() + z;
        }

        private double u(double x, double y, double z) {
            // El eje de una cara vertical que no es ni su frente ni la altura.
            if (side.getAxis() == up.getAxis() && up.getAxis() == Direction.Axis.X) return across(x, y, z);
            boolean first = side.getAxis() == up.getAxis() || side.getAxis() != (up.getAxis() == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X);
            return first ? along(x, y, z) : across(x, y, z);
        }

        private double v(double x, double y, double z) {
            return side.getAxis() != up.getAxis() ? -high(x, y, z) : up.getAxis() == Direction.Axis.X ? along(x, y, z) : across(x, y, z);
        }

        /** Prepara una cara: que dibujos lleva encima. */
        /** color, el que lleva la cara en sus esquinas: las piezas que se pintan asi, con un dibujo blanco debajo, no son blancas. small, si no es un bloque entero. */
        void face(Direction side, TextureAtlasSprite sprite, int color, boolean small) {
            this.side = side;
            veil = run = null;
            full = false;
            int c = own(sprite);
            own = paint >= 0 ? paint : blend(c & 0xFFFFFF, color);
            // Por una grieta se ve el canto de la chapa: ahi no llega el lodo.
            top = side == up && coat != Tint.GLASS && open(at.setWithOffset(pos, up));
            // Lo que tiene huecos, y lo que ya es claro y con dibujo propio, no se tapa: se tine.
            // En una bita o en una barandilla las manchas de la chapa, hechas para un costado entero, salen como un ajedrez: esas piezas se tinen.
            wash = small || c >>> 24 != 0 || Tint.cover(coat, 1) == 0 && !top;
            if (wash) return;
            // En una cubierta de madera el lodo nunca la tapa del todo: entre medias se siguen viendo las tablas.
            double cover = top ? Math.min(coat == Tint.WOOD ? 0.62 : 1, 2.2 * ripe) : Tint.cover(coat, ripe);
            int stage = (int) Math.ceil(cover * STAGES) - 1;
            if (stage < 0) return;
            u0 = Math.floor(u(0.5, 0.5, 0.5));
            v0 = Math.floor(v(0.5, 0.5, 0.5));
            boolean flat = side.getAxis() == up.getAxis();
            // El dibujo del costado sigue de un bloque a otro durante ocho, y cada franja empieza en otro sitio: no se ve que se repite.
            int row = (int) (long) v0, column = (int) (long) u0;
            // El costado de un barco tumbado no es una cubierta: se le siguen viendo las planchas, con todo lo que le ha crecido encima.
            if (flat && up.getAxis() != Direction.Axis.Y && coat != Tint.WOOD && coat != Tint.CLOTH) veil = art.crust[(row & 7) * 8 + (column + 3 * (hash(row >> 3, 5, side.getAxis().ordinal()) & 7) & 7)][Math.min(STAGES - 1, stage)];
            else veil = flat ? art.top[(row & 3) * 4 + (column & 3)][Math.min(STAGES - 1, stage)]
                    : art.side[(row & 7) * 8 + (column + 3 * (hash(row >> 3, 5, side.getAxis().ordinal()) & 7) & 7)][Math.min(STAGES - 1, stage)];
            full = stage >= STAGES - 1;
            if (!flat && ripe > 0.35) run = drain();
        }

        private static int blend(int a, int b) {
            return (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16 | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
        }

        /** El chorreton que baja por esta cara desde una ventana, un hueco, una borda o una cornisa que haya hasta cuatro bloques mas arriba. */
        private TextureAtlasSprite drain() {
            for (int n = 1; n <= 4; n++) {
                boolean end = open(at.setWithOffset(pos, up.getStepX() * n, up.getStepY() * n, up.getStepZ() * n));
                if (!end && open(at.move(side))) continue;
                int h = hash(at.setWithOffset(pos, up.getStepX() * n, up.getStepY() * n, up.getStepZ() * n).getX(), at.getY(), at.getZ() * 7 + side.ordinal()) >>> 5;
                return (h & 1) == 0 ? null : art.runs[h >> 2 & 3][n - 1];
            }
            return null;
        }

        private boolean open(BlockPos at) {
            return !level.getBlockState(at).isSolidRender(level, at);
        }

        /** Para una lengua de chapa que se sale de su bloque: el dibujo sigue en el cuadro de al lado. */
        void slide(double x, double y, double z) {
            u0 = Math.floor(u(x, y, z));
            v0 = Math.floor(v(x, y, z));
        }

        double veilU(double x, double y, double z) {
            return Math.max(0, Math.min(1, u(x, y, z) - u0));
        }

        double veilV(double x, double y, double z) {
            return Math.max(0, Math.min(1, v(x, y, z) - v0));
        }

        private double above(double x, double y, double z) {
            double[] o = over;
            return o == null ? -100 : o[0] * (pos.getX() + x) + o[1] * (pos.getY() + y) + o[2] * (pos.getZ() + z) + o[3];
        }

        /** El tinte de la patina en un punto de la cara preparada. */
        int tint(double x, double y, double z) {
            double a = along(x, y, z), h = high(x, y, z), c = across(x, y, z);
            return Tint.color(coat, own, top, Tint.ripe(coat, age, a, h, c), shallow, above(x, y, z), a, h, c);
        }

        /** Por lo que se multiplica el dibujo del propio bloque en ese punto, o blanco si no se toca. */
        int wash(int tint) {
            return washed() ? Tint.wash(own, tint) : 0xFFFFFF;
        }

        /** Lo que asoma entre las manchas de oxido es la pintura vieja, apagada, y no la recien dada. */
        boolean washed() {
            return wash || !full;
        }

        /** Lo cambiado que esta, de 0 a 1. */
        double ripe() {
            return ripe;
        }

        /** Los carambanos que cuelgan de este bloque, o null. */
        TextureAtlasSprite drip() {
            int luck = hash(pos.getX(), pos.getY(), pos.getZ()) >>> 7 & 7;
            if (ripe < 0.45 || coat == Tint.GLASS || coat == Tint.CLOTH || luck > 1 + 6 * deep) return null;
            Direction down = up.getOpposite();
            if (!open(at.setWithOffset(pos, down)) || open(at.set(pos))) return null;
            boolean edge = false;
            for (Direction d : Direction.values()) if (d.getAxis() != up.getAxis() && !edge) edge = open(at.setWithOffset(pos, d));
            // De un simple escalon del casco cuelgan pocos: donde se ven es en las bordas, las cornisas y los bordes rotos.
            if (edge && luck > 1) for (Direction d : Direction.values()) if (d.getAxis() != up.getAxis() && edge) edge = open(at.setWithOffset(pos, down).move(d));
            return edge ? art.drips[hash(pos.getX(), pos.getY(), pos.getZ()) >>> 11 & 3] : null;
        }

        float dripLength() {
            return (float) (0.3 + (0.5 + 1.2 * deep) * (ripe - 0.45) / 0.55 * (0.3 + (hash(pos.getX(), pos.getY(), pos.getZ()) >>> 14 & 255) / 255.0));
        }

        int dripTint() {
            double a = along(0.5, 0.5, 0.5), h = high(0.5, 0.5, 0.5), c = across(0.5, 0.5, 0.5);
            return Tint.rust(Tint.color(Tint.PAINT, 0x504030, false, 1, shallow, a, h, c), 0.6);
        }

        Direction up() {
            return up;
        }
    }

    /** De que haria las veces ese bloque en un barco de verdad: la lana y el hormigon de un casco son chapa pintada. */
    private static int classify(Block block, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty() && state.liquid()) return NONE;
        SoundType sound = state.getSoundType();
        String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (Toughness.isSoil(state) && !name.contains("snow") || name.contains("coral") || name.contains("kelp") || name.contains("seagrass") || name.contains("sediment") || sound == SoundType.GRASS || sound == SoundType.WET_GRASS) return NONE;
        // Nada se libra: los dorados y el laton se cubren de una costra verdosa, como el cobre.
        if (name.contains("gold") || name.contains("brass") || block instanceof WeatheringCopper || name.contains("copper") || sound == SoundType.COPPER) return Tint.COPPER;
        if (sound == SoundType.GLASS) return Tint.GLASS;
        if (name.contains("carpet") || state.is(BlockTags.BEDS) || state.is(BlockTags.BANNERS)) return Tint.CLOTH;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.NETHER_WOOD) return Tint.WOOD;
        MapColor color = block.defaultMapColor();
        int c = color.col, r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        if (r > 1.6 * g && r > 1.6 * b) return Tint.RED;
        if (Math.min(r, Math.min(g, b)) > 150) return Tint.WHITE;
        return Tint.PAINT;
    }

    private static int hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h = (h ^ h >>> 15) * 0x5bd1e995;
        return h ^ h >>> 13;
    }
}
