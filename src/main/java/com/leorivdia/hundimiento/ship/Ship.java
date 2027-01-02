package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Balance;
import com.leorivdia.hundimiento.core.Blast;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.Forecast;
import com.leorivdia.hundimiento.core.Girder;
import com.leorivdia.hundimiento.core.HullAnalyzer;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.Mould;
import com.leorivdia.hundimiento.core.Scantling;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.core.Traces;
import com.leorivdia.hundimiento.net.FlotsamPayload;
import com.leorivdia.hundimiento.net.LayoutPayload;
import com.leorivdia.hundimiento.net.SmokePayload;
import com.leorivdia.hundimiento.net.StatePayload;
import com.leorivdia.hundimiento.net.WaterPayload;
import com.leorivdia.hundimiento.net.WoundsPayload;
import com.leorivdia.hundimiento.wreck.Toughness;
import com.leorivdia.hundimiento.ShipWater;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Estado de inundacion de una estructura de Sable. */
public final class Ship {
    /** Empuje de Sable por metro cubico sumergido; el nuestro debe coincidir. */
    static final double WATER_WEIGHT = 10.5;
    /** Freno de Sable por bloque sumergido. */
    private static final double SOLID_DRAG = 1.7;
    private static final int SCAN_NANOS = 2_000_000;
    static final String TAG = "hundimiento";
    /** Pasos de agua que se mandan a los jugadores: los que alguno tiene cerca, y ademas los mas fuertes del resto. */
    private static final int NEAR_JETS = 140, FAR_JETS = 40;
    private static final double NEAR = 44;

    private record Section(LevelChunk chunk, LevelChunkSection section, int x, int y, int z) {
    }

    private record Analysis(HullLayout layout, FloodSim.Transfer transfer, byte[] packed, long millis, double[] balance) {
    }

    public final ServerSubLevel body;
    private final ServerLevel level;
    private final SeaMap sea = new SeaMap();

    private HullGrid grid;
    private FloodSim sim;
    private byte[] packed = new byte[0];
    private int version;
    private double solidVolume;

    private ArrayDeque<Section> scan;
    private final Set<Long> scanned = new HashSet<>();
    private int age;
    private boolean dirty, locked, tooBig;
    private long nextAnalysis, lastAnalysisMillis;
    private CompletableFuture<Analysis> running;

    private final Map<UUID, Integer> sent = new HashMap<>();
    private float[] sentWater = new float[0];
    private boolean sentJets;
    private WaterPayload.Jet[] jets = new WaterPayload.Jet[0];
    private final Fittings fittings = new Fittings();
    private final Backbone backbone = new Backbone(this);
    private final Pressure pressure = new Pressure();
    private Girder girder;
    /** Danos de cada bloque, de 0 a 1. A partir de 0.25 las costuras dejan pasar agua. */
    private final Long2FloatOpenHashMap wounds = new Long2FloatOpenHashMap();
    /** La huella de cada golpe, como la guarda Traces. Un bloque puede tener huella sin estar danado: solo aranado o ahumado. */
    private final Long2IntOpenHashMap traces = new Long2IntOpenHashMap();
    /** Pintura que le han dejado los que lo han rozado: color de los del mapa. */
    private final it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap smears = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
    private final LongOpenHashSet changedWounds = new LongOpenHashSet();
    private int woundsVersion;
    private boolean woundsChanged;
    private final Map<UUID, Integer> sentWounds = new HashMap<>();
    /** Mientras se trasladan bloques a otra mitad: no son roturas del casco. */
    boolean moving;
    /** Si se esta separando en dos, el traslado en marcha. */
    private Splitting splitting;
    private boolean studying;
    /** Volumen macizo del ultimo estudio, el que usa el calculo de fuerzas. */
    private double simVolume;
    /** Estudio terminado que se guarda hasta que acabe la separacion. */
    private Analysis held;
    /** Parte de cada sala que se lleva la otra mitad. */
    private double[] leaving;
    /** De 0 a 1: cuanto ha pasado de barco que se hunde a pecio que cae. */
    private double fall;
    private double floodWeight = WATER_WEIGHT, lastLift;
    private int brickCursor, solidCursor;
    private boolean anySea;
    private double waveHeight;
    /** Lo que pesa el agua en la que flota comparada con la del mar: la de rios y lagos pesa un 2,5 % menos, y el barco cala un poco mas. */
    private double salt = 1;
    /** Agua que le queda debajo de la quilla. */
    private double under = 1000;

    private final Vector3d up = new Vector3d(), tmp = new Vector3d(), impulse = new Vector3d(), torque = new Vector3d(),
            linear = new Vector3d(), angular = new Vector3d();

    // Energia perdida en choques durante este tick, y velocidades justo antes del peor golpe y ahora.
    double lost;
    private double worstLoss;
    private boolean tracked;
    private long lastCrash;
    private final Vector3d pre = new Vector3d(), preSpin = new Vector3d(), before = new Vector3d(), beforeSpin = new Vector3d(),
            after = new Vector3d(), afterSpin = new Vector3d(), work = new Vector3d(), work2 = new Vector3d();

    Ship(ServerSubLevel body) {
        this.body = body;
        this.level = body.getLevel();
        // Los trozos que se separan de otro barco nacen encajados en el: se les vigila un rato.
        if (body.getSplitFromSubLevel() != null) hurtUntil = level.getGameTime() + 400;
        CompoundTag data = saved();
        UUID mother = ShipManager.familyOf(body);
        family = data.hasUUID("familia") ? data.getUUID("familia") : mother != null ? mother : body.getUniqueId();
        piece = data.getBoolean("trozo") || mother != null;
        built = data.getDouble("eslora");
        crushed = data.getDouble("reventado");
        coal = data.getBoolean("carbon");
        broken = data.contains("roto") ? data.getBoolean("roto") : data.getLongArray("roturas").length > 0;
        for (long b : data.getLongArray("roturas")) loadedBreaks.add(b);
        for (long p : data.getLongArray("reventadas")) spent.add(p);
        // Un pecio ya posado no vuelve a arrugarse ni a soltar restos cada vez que se entra en el mundo.
        landings = data.getInt("posado");
        bedded = data.getBoolean("acostado");
        mired = data.getBoolean("enterrado");
        strand = new Strand(this, data.getBoolean("varado"));
        helm = new Helm(this, data);
        if (mired) mudLevel = data.getDouble("nivel");
        plating.load(data.getByteArray("chapa"));
        plating.loadAge(data);
        aftermath.load(data);
        flue.load(data);
        crest = data.contains("cresta") ? data.getDouble("cresta") : mudLevel + 4;
        if (data.contains("doblez")) bend = Bend.load(this, data.getCompound("doblez"));
        embedded = data.contains("clavado") ? data.getDouble("clavado") : Double.NaN;
        if (mired || !Double.isNaN(embedded)) aloneUntil = level.getGameTime() + 100;
        grown = data.getInt("algas");
        mourned = data.getBoolean("llorado") || data.getBoolean("trozo");
        tower = data.getBoolean("torre");
        if (data.contains("lastre")) {
            ListTag list = data.getList("lastre", Tag.TAG_DOUBLE);
            wanted = new double[]{list.getDouble(0), list.getDouble(1), list.getDouble(2)};
            ballast = wanted.clone();
        }
    }

    // ---------------------------------------------------------------- pecio

    /** Todos los trozos de un mismo barco comparten familia: no se destrozan entre ellos al rozarse. */
    private final UUID family;
    /** Si es parte de un barco roto. Ya no vuelve a partirse por su propio peso. */
    private boolean piece;
    /** Si es una chimenea o un mastil que se ha caido de su barco. */
    private final boolean tower;
    private final Masts masts = new Masts(this);
    private final Ruin ruin = new Ruin(this);
    /** Si se solto a golpes y nadie lo ha reparado: hace agua por todas partes. Un trozo separado a mano con cuidado, no. */
    private boolean broken;
    /** Segundos que tarda el mar en colarse por las costuras de medio barco. */
    private static final double SEEP = 45;
    private final LongArrayList loadedBreaks = new LongArrayList();
    /** Secciones por las que se ha partido: si iba a lo largo de x (1 o 0) y en que rebanada de la parcela. */
    private final List<int[]> breaks = new ArrayList<>();
    /** Lo que ya se ha aplastado cada columna, por abajo y por arriba. */
    final it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap pressed = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap(),
            slumped = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
    private Landing landing;
    /** Lo que le queda por acostarse y hundirse en la arena, y si ya esta en su sitio para siempre. */
    private @Nullable Mire mire;
    /** Hundido y ya clavado en el fondo blando. */
    private boolean stuck;
    private @Nullable Bend bend;
    /** El golpe contra el fondo que se esta calculando con el armazon. */
    private @Nullable Moulding moulding;
    private int moulded;
    private final Plating plating = new Plating(this);

    /** Solo para las pruebas: lo envejece de golpe, de 0 a 1. */
    public void grow(double age) {
        plating.age(age);
    }

    /** Solo para las pruebas: un muestrario de danos en un costado. at es un bloque del centro de ese costado. */
    public void batter(BlockPos at) {
        Vector3d in = new Vector3d(-1, 0, 0), out = new Vector3d(1, 0, 0);
        plating.push(at.getX() + 1, at.getY(), at.getZ() - 18, in, 6, 1.1);
        plating.sample(at.getX() + 1, at.getY(), at.getZ() + 2);
        for (int y = -2; y <= 1; y++) for (int z = -2; z <= 2; z++) level.destroyBlock(at.offset(0, y + 1, z + 18), false);
        plating.hole(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 18.5, out, 3, 2.4, 1.2);
        plating.push(at.getX() - 9, at.getY() + 11, at.getZ(), new Vector3d(0, -1, 0), 7, 1.2);
    }

    /** Solo para las pruebas: llena hasta esa parte la sala que haya ahi. */
    public void flood(BlockPos at, double part) {
        int r = roomAt(at);
        if (r > 0) sim.water[r] = part * sim.layout.roomCells[r];
    }

    /** Solo para las pruebas: saca esa parte del agua de todas las salas. */
    public void pump(double part) {
        for (int r = 1; r <= sim.layout.roomCount; r++) sim.water[r] *= 1 - part;
    }

    /** Solo para las pruebas: un golpe a medida en un bloque. */
    public void bruise(BlockPos at, float wound, int way, int axis, int scrape, int soot) {
        trace(at, way, axis, scrape, soot);
        if (wound > 0) setWound(at, wound);
    }

    Plating plating() {
        return plating;
    }

    List<Vector3d> funnels() {
        return masts.mouths();
    }

    Fittings fittings() {
        return fittings;
    }

    /** Un crujido en un bloque suyo. */
    void creak(BlockPos at) {
        Vector3d p = body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
        level.playSound(null, p.x, p.y, p.z, Toughness.isPlating(level.getBlockState(at)) ? Sounds.THUD : Sounds.WOOD_GROAN,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.3f, 0.75f + 0.35f * level.random.nextFloat());
    }

    private boolean bedded;
    /** Quieto para siempre dentro de un fondo blando. */
    private boolean mired;
    /** Altura del fondo sobre un casco que estaba clavandose al cerrar el mundo; NaN si no. */
    private double embedded;
    /** Parte de su planta que tenia fondo debajo cuando se quedo quieto. */
    private double firstHeld = Double.NaN;
    private int lightFor;
    /** Altura del fondo a su alrededor cuando se quedo quieto. */
    private double mudLevel = Double.NaN;
    /** Donde tiene que seguir, y como de girado, mientras este clavado. */
    private @Nullable Vector3d moored;
    private final Vector3d mooredAt = new Vector3d();
    private final Quaterniond mooredTurn = new Quaterniond();
    private @Nullable Vector3d bedAt;
    private int beds;
    private long nextLanding;
    private int landings, mud, still;
    private boolean sunk, asleep;
    /** Casi lleno: con un poco de aire en el techo se quedaria asomando a ras de agua para siempre, y al final tambien se hunde. */
    private boolean awash;
    /** Empuje que se ha aplicado de verdad en el ultimo paso. */
    private double upthrust;
    /** De 0 a 1: lo empapado que esta un trozo suelto que flota. */
    private double soaked;
    private boolean soaking;
    /** Lastre: cuanto se mueve el centro de masas para que el barco flote derecho. null si aun no se ha calculado. */
    private double[] wanted;
    private double[] ballast = new double[3];

    public UUID family() {
        return family;
    }

    public boolean isPiece() {
        return piece;
    }

    /** Si ya esta bajo el agua y pesa mas de lo que flota. */
    public boolean sunk() {
        return sunk;
    }

    /** Salas que han reventado por la presion. */
    public int bursts() {
        return pressure.bursts();
    }

    /** Resumen para las pruebas. */
    public String wreckState() {
        double cap = sim == null ? 1 : Math.max(1, sim.layout.totalRoomCells());
        return "en " + Math.round(body.logicalPose().position().x()) + " " + Math.round(body.logicalPose().position().z()) + ", altura " + Math.round(body.logicalPose().position().y() * 10) / 10.0 + ", v " + Math.round(motion().y * 100) / 100.0 + ", lleno " + Math.round(100 * (sim == null ? 0 : sim.totalWater()) / cap)
                + "%, aire " + (sim == null ? 0 : Math.round(1000 * trapped()) / 10.0) + "%, reventadas " + bursts() + ", castigo " + Math.round(100 * crushed) + ", arrancados " + ruin.lost() + ", caida " + Math.round(fall * 100) / 100.0 + ", posado " + landings + ", girado " + Math.round(swayed()) + ", hundido " + sunk + ", trozo " + piece + ", enganche " + hung + "+" + partings.size() + ", esfuerzo " + Math.round(100 * backbone.ratio()) + "%, ejes " + Math.round(up.x * 100) + " " + Math.round(up.y * 100) + " " + Math.round(up.z * 100) + ", caja " + Math.round(body.boundingBox().minY()) + " a " + Math.round(body.boundingBox().maxY()) + ", lastre " + (wanted == null ? "sin calcular" : Math.round(ballast[0] * 100) / 100.0 + " " + Math.round(ballast[1] * 100) / 100.0 + " " + Math.round(ballast[2] * 100) / 100.0)
                + (sim == null || sim.lift == 0 ? "" : ", brazo " + Math.round(100 * (sim.momentX / sim.lift - body.getMassTracker().getCenterOfMass().x() + sim.layout.ox)) / 100.0 + " " + Math.round(100 * (sim.momentY / sim.lift - body.getMassTracker().getCenterOfMass().y() + sim.layout.oy)) / 100.0)
                + ", masa " + Math.round(body.getMassTracker().getMass()) + ", empuje/peso " + (sim == null ? "" : Math.round(100 * sim.lift / (DimensionPhysicsData.getGravity(level).length() * body.getMassTracker().getMass()))) + "%";
    }

    public int landings() {
        return landings;
    }

    public boolean isLanding() {
        return landing != null;
    }

    HullGrid grid() {
        return grid;
    }

    static long columnKey(int axis, int u, int v) {
        return (long) axis << 60 ^ (u & 0x3FFFFFFFL) << 30 ^ v & 0x3FFFFFFFL;
    }

    // ---------------------------------------------------------------- mitades de un barco partido

    /** Otras mitades de las que se esta separando, y bisagras de chapa que todavia lo unen a alguna. */
    final List<Parting> partings = new ArrayList<>();
    private final List<Hinge> hinges = new ArrayList<>();
    private int hung;

    void hinge(Ship other, Hinge joint) {
        hinges.add(joint);
        hung++;
        other.hung++;
    }

    /** Se ha desgarrado lo ultimo que las unia. */
    void unhinge(Ship other, Hinge joint) {
        if (!hinges.remove(joint)) return;
        hung--;
        other.hung--;
        Parting.begin(this, other);
        hurt();
        other.hurt();
    }

    /** Si todavia sigue unido a la otra mitad. */
    public boolean isHinged() {
        return hung > 0;
    }

    /** Si hay agua alrededor. */
    boolean afloat() {
        return anySea;
    }

    private long lastBreak = -10_000, shedAt;

    /** Lo que mide a lo largo. */
    private double span() {
        SolidBricks s = sim.layout.solids;
        return s.count == 0 ? 0 : 1 + (sim.alongX ? s.maxX - s.minX : s.maxZ - s.minZ);
    }

    /** Trozos grandes en los que ya esta partido el barco del que viene. */
    private int kin() {
        int n = 0;
        for (Ship other : ShipManager.ships(level)) if (other.family.equals(family) && !other.scrap()) n++;
        return n;
    }

    /** Si el casco se ha partido justo debajo de ese punto, a menos de esa distancia. */
    boolean cutUnder(Vector3dc at, double reach) {
        for (int[] b : breaks) if (Math.abs((b[0] == 1 ? at.x() : at.z()) - b[1] - 0.5) < reach) return true;
        return false;
    }

    void jolt(double speed) {
        masts.jolt(speed);
    }

    /** Aire que le queda dentro, de 0 a 1. */
    double trapped() {
        double air = 0;
        for (int r = 1; r <= sim.layout.roomCount; r++) if (!sim.vented[r]) air += sim.airIn(r);
        return air / Math.max(1, sim.layout.totalRoomCells());
    }

    /** Lo castigada que llega al fondo la mitad de un barco por las salas que le han reventado al bajar, de 0 a 1. */
    private double crushed;

    /**
     * Cuanto aire se lleva abajo, contado por lo que empuja: el que habia, por la presion que lo aprieta. La proa del Titanic se fue llena de agua y llego entera; la popa se
     * llevo el aire de sus salas, que fueron reventando, y toco el fondo con las cuadernas dobladas y los remaches saltados.
     */
    private void wear() {
        double deep = level.getSeaLevel() - body.logicalPose().position().y();
        if (breaks.isEmpty() || deep < 20 || exposed() > 0.03) return;
        double held = trapped() * (1 + deep / 10);
        if (held > 0.2) crushed = Math.max(crushed, Math.min(1, (held - 0.2) / 0.45));
    }

    /** Lo que ha perdido de fuerza cada tramo, de punta a punta, contado desde la celda from: lo peor, junto a la rotura, donde el casco ya no cierra. Null si llega sano. */
    float @Nullable [] spent(boolean alongX, int from, int count) {
        if (crushed < 0.02 || breaks.isEmpty() || sim == null || sim.layout.solids.count == 0) return null;
        int[] b = breaks.getLast();
        if (b[0] == 1 != alongX) return null;
        double span = Math.max(8, span());
        float[] out = new float[count];
        for (int k = 0; k < count; k++) out[k] = (float) (crushed * Math.max(0.35, Math.min(1, 1.35 - Math.abs(from + k - b[1]) / span)));
        return out;
    }

    /** Lo que va perdiendo mientras se hunde. */
    Ruin ruin() {
        return ruin;
    }

    /**
     * Un pecio parado en la arena ya no choca con nada: lo sujeta Mire. Comparar decenas de miles de bloques de casco con los del fondo en cada paso,
     * para acabar descartandolos todos, era lo que hacia ir a tirones el mundo entero con un barco enorme en el fondo. Mientras no se le acerque otro
     * cuerpo, el motor de fisicas no lo compara con nada. A los jugadores no les afecta: andar por cubierta no pasa por el.
     */
    private boolean thin;
    /** Lo mas alto que llega la arena alrededor del casco. */
    private double crest = Double.NaN;

    /** Si ya se ha mirado en esta partida que tenga donde apoyarse. */
    private boolean propped;

    private boolean inert() {
        return !body.isRemoved() && (splitting == null || mired && bedded) && hung == 0 && hinges.isEmpty() && (mire != null && mire.stopped() || mired && bedded || perch != null || mire == null && !Double.isNaN(embedded));
    }

    /** Si es un pecio que se guardo metido en la arena: hay que sujetarlo antes de que el motor de fisicas lo compare con el fondo ni una vez. */
    static boolean buried(ServerSubLevel body) {
        CompoundTag user = body.getUserDataTag();
        if (user == null || !user.contains(TAG)) return false;
        CompoundTag data = user.getCompound(TAG);
        return data.getBoolean("enterrado") || data.contains("clavado") || data.getBoolean("varado");
    }

    void settle() {
        thin();
    }

    /**
     * Una chimenea caida sobre la cubierta de un pecio parado se queda ahi, y baja con el si se va enterrando. Sin esto seguiria chocando con el para
     * siempre, y por su culpa habria que seguir comparando el barco entero con el fondo.
     */
    private @Nullable Ship perch;
    private final Vector3d perchAt = new Vector3d(), roostAt = new Vector3d(Double.NaN);
    private final Quaterniond perchTurn = new Quaterniond(), roostTurn = new Quaterniond();
    private int settled;

    private void roost(long now) {
        if (perch != null) {
            Ship under = perch;
            if (under.body.isRemoved() || !under.inert() || under.perch != null || splitting != null) {
                perch = null;
                moored = null;
                settled = 0;
                return;
            }
            if (moored == null) return;
            Vector3d to = under.body.logicalPose().transformPosition(new Vector3d(perchAt));
            // Si el pecio pega un salto, que caiga por su cuenta.
            if (to.distance(moored) > 0.5) {
                perch = null;
                moored = null;
                settled = 0;
                return;
            }
            moored.set(to);
            under.body.logicalPose().orientation().mul(perchTurn, mooredTurn);
            return;
        }
        if (now % 100 != 3 || !tower && !scrap() || mired || mire != null || splitting != null || hung != 0) return;
        Pose3dc pose = body.logicalPose();
        boolean quiet = roostAt.isFinite() && roostAt.distance(pose.position()) < 0.15 && turn(roostTurn, pose.orientation()) < 1.5;
        roostAt.set(pose.position());
        roostTurn.set(pose.orientation());
        settled = quiet ? settled + 1 : 0;
        if (settled < 2) return;
        BoundingBox3dc a = body.boundingBox();
        for (Ship other : ShipManager.ships(level)) {
            if (other == this || other.tower || other.perch != null || other.body.isRemoved() || !other.inert()) continue;
            BoundingBox3dc b = other.body.boundingBox();
            if (a.minX() > b.maxX() || b.minX() > a.maxX() || a.minY() > b.maxY() || b.minY() > a.maxY() || a.minZ() > b.maxZ() || b.minZ() > a.maxZ()) continue;
            perch = other;
            mooredAt.set(pose.rotationPoint());
            moored = pose.transformPosition(new Vector3d(mooredAt));
            mooredTurn.set(pose.orientation());
            other.body.logicalPose().transformPositionInverse(new Vector3d(moored), perchAt);
            other.body.logicalPose().orientation().conjugate(perchTurn).mul(mooredTurn);
            return;
        }
    }

    /** Hasta cuando no choca con nada de nada: recien cargado, o si algo acaba de moverlo de su sitio. */
    private long aloneUntil;

    /** Un pecio clavado no se mueve, pase lo que pase: si un golpe imposible lo ha sacado de donde estaba, vuelve en el acto. */
    private void remain(long now) {
        if (!mired || moored == null || locked) return;
        Pose3dc pose = body.logicalPose();
        double far = pose.transformPosition(new Vector3d(mooredAt)).distance(moored), turned = turn(mooredTurn, pose.orientation());
        if (far < 0.7 && turned < 3) return;
        SubLevelPhysicsSystem system = SubLevelPhysicsSystem.require(level);
        RigidBodyHandle handle = system.getPhysicsHandle(body);
        Vector3d v = handle.getLinearVelocity(new Vector3d()).negate(), w = handle.getAngularVelocity(new Vector3d()).negate();
        if (!v.isFinite() || !w.isFinite()) return;
        Vector3d to = mooredTurn.transform(new Vector3d(pose.rotationPoint()).sub(mooredAt)).add(moored);
        system.getPipeline().teleport(body, to, mooredTurn);
        handle.addLinearAndAngularVelocity(v, w);
        aloneUntil = now + 400;
        thin();
        Hundimiento.LOG.info("El pecio {} se habia ido {} bloques y {} grados de su sitio: vuelve a el", body.getUniqueId(), Math.round(10 * far) / 10.0, Math.round(turned));
    }

    private boolean visited() {
        if (level.getGameTime() < aloneUntil) return false;
        BoundingBox3dc a = body.boundingBox();
        for (Ship other : ShipManager.ships(level)) {
            if (other == this || other.body.isRemoved() || other.inert() || other.plummets()) continue;
            BoundingBox3dc b = other.body.boundingBox();
            double room = 6 + 0.6 * Math.max(0, other.motion().length());
            if (a.minX() < b.maxX() + room && b.minX() < a.maxX() + room && a.minY() < b.maxY() + room && b.minY() < a.maxY() + room && a.minZ() < b.maxZ() + room && b.minZ() < a.maxZ() + room) return true;
        }
        return false;
    }

    /**
     * Un trozo pequeno clavado que toca un pecio mucho mayor no vuelve a chocar cuando algo se acerca: los dos estan quietos y encajados uno en otro, y
     * si los dos se hicieran solidos a la vez el motor de fisicas los separaria a empujones.
     */
    private boolean lodged() {
        BoundingBox3dc a = body.boundingBox();
        double own = body.getMassTracker().getMass();
        for (Ship other : ShipManager.ships(level)) {
            if (other == this || other.body.isRemoved() || !other.inert() || other.body.getMassTracker().getMass() < 5 * own && !(scrap() && other.scrap() && other.age > age)) continue;
            BoundingBox3dc b = other.body.boundingBox();
            if (a.minX() < b.maxX() && b.minX() < a.maxX() && a.minY() < b.maxY() && b.minY() < a.maxY() && a.minZ() < b.maxZ() && b.minZ() < a.maxZ()) return true;
        }
        return false;
    }

    /**
     * Pase lo que pase, ningun barco acaba debajo del suelo ni del mundo. Si uno aparece entero por debajo del fondo, se le devuelve encima, clavado un poco en la arena, y ahi se
     * queda para siempre.
     */
    private void unearth() {
        BoundingBox3dc b = body.boundingBox();
        double ground = 1e9;
        boolean any = false, gone = b.maxY() < level.getMinBuildHeight();
        BlockPos.MutableBlockPos over = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 9; k++) {
            int x = (int) Math.floor(b.minX() + (0.1 + 0.4 * (k % 3)) * (b.maxX() - b.minX())), z = (int) Math.floor(b.minZ() + (0.1 + 0.4 * (k / 3)) * (b.maxZ() - b.minZ()));
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
            if (top <= level.getMinBuildHeight()) continue;
            any = true;
            ground = Math.min(ground, top);
            // Al pie de un acantilado o dentro de una cueva tiene suelo mas alto al lado o encima, pero no esta enterrado: entre el y ese suelo hay agua.
            for (int up = 1; up < 4 && !gone; up++) if (level.getBlockState(over.set(x, (int) Math.floor(b.maxY()) + up, z)).getCollisionShape(level, over).isEmpty()) return;
        }
        if (!any || !gone && b.maxY() > ground - 1 || b.minY() > level.getMinBuildHeight() + 6 && !mired && mire == null) return;
        SubLevelPhysicsSystem system = SubLevelPhysicsSystem.require(level);
        RigidBodyHandle handle = system.getPhysicsHandle(body);
        Vector3d v = handle.getLinearVelocity(new Vector3d()).negate(), w = handle.getAngularVelocity(new Vector3d()).negate();
        if (!v.isFinite() || !w.isFinite()) return;
        double lift = ground - Math.min(6, 0.2 * (b.maxY() - b.minY())) - b.minY();
        Vector3d to = new Vector3d(body.logicalPose().position()).add(0, lift, 0);
        system.getPipeline().teleport(body, to, new Quaterniond(body.logicalPose().orientation()));
        handle.addLinearAndAngularVelocity(v, w);
        if (mire != null) mire.leave();
        mire = null;
        moored = null;
        perch = null;
        embedded = Double.NaN;
        mudLevel = ground;
        crest = ground + 3;
        landings = Math.max(1, landings);
        mired = bedded = sunk = true;
        firstHeld = Double.NaN;
        aloneUntil = level.getGameTime() + 400;
        rest();
        bedAt = null;
        thin();
        Hundimiento.LOG.warn("El barco {} estaba debajo del fondo: sube {} bloques y se queda clavado en el", body.getUniqueId(), Math.round(lift));
    }

    /** Un casco grande que se va al fondo, donde quien lo recoge es Mire y no el motor de fisicas. */
    private boolean plummets() {
        if (mired || perch != null || tower || scrap() || locked || Config.DEFORMACION.get() <= 0 || !Config.ROMPE_TERRENO.get()) return false;
        if (mire != null) return mire.touched();
        return !partings.isEmpty() && sunk && fall > 0.5 && landings == 0 && sim != null && splitting == null && hung == 0;
    }

    private void thin() {
        int[] box = null;
        // Mientras se clava lo sujeta el mod, y de una mitad que baja junto a la otra tampoco hay nada que comparar: si el motor de fisicas las viera encajadas, las sacaria a empujones.
        if (hauled || plummets()) box = new int[0];
        else if (inert()) box = perch == null && visited() && !lodged() ? above() : new int[0];
        if (java.util.Arrays.equals(box, touchable)) return;
        // Dos trozos del mismo pecio, metidos uno en otro, no vuelven a chocar entre ellos aunque algo se acerque.
        if ((box == null || box.length > 0) && inert()) {
            BoundingBox3dc a = body.boundingBox();
            for (Ship other : ShipManager.ships(level)) {
                if (other == this || other.body.isRemoved() || !other.inert() && !other.plummets()) continue;
                BoundingBox3dc b = other.body.boundingBox();
                if (a.minX() < b.maxX() && b.minX() < a.maxX() && a.minY() < b.maxY() && b.minY() < a.maxY() && a.minZ() < b.maxZ() && b.minZ() < a.maxZ()) Parting.keep(this, other);
            }
        }
        touchable = box;
        thin = box != null && box.length == 0;
        SubLevelPhysicsSystem.require(level).getPipeline().onStatsChanged(body);
    }

    /** La parte del casco que puede chocar: null si es todo, vacia si nada, o seis limites de bloque de la parcela. */
    private int @Nullable [] touchable;

    public int @Nullable [] touchable() {
        return touchable;
    }

    /**
     * Cuando algo se le acerca, un pecio clavado vuelve a poder chocar, pero solo con lo que asoma de la arena. Si se le devolviera el casco entero, el
     * motor de fisicas lo encontraria metido veinte bloques en el suelo y lo sacaria de un empujon a treinta metros por segundo. Va por secciones enteras.
     */
    private int[] above() {
        BoundingBox3ic b = body.getPlot().getBoundingBox();
        Pose3dc pose = body.logicalPose();
        Vector3d u = pose.orientation().transformInverse(new Vector3d(0, 1, 0));
        int axis = Math.abs(u.y) >= Math.max(Math.abs(u.x), Math.abs(u.z)) ? 1 : Math.abs(u.x) >= Math.abs(u.z) ? 0 : 2, i = (axis + 1) % 3, j = (axis + 2) % 3;
        double sand = 2 + (mire != null ? mire.crest() : crest);
        if (Double.isNaN(sand)) return new int[0];
        int[] low = {b.minX(), b.minY(), b.minZ()}, high = {b.maxX(), b.maxY(), b.maxZ()};
        double[] up = {u.x, u.y, u.z}, at = {pose.rotationPoint().x(), pose.rotationPoint().y(), pose.rotationPoint().z()};
        double limit = up[axis] > 0 ? -Double.MAX_VALUE : Double.MAX_VALUE;
        for (int c = 0; c < 4; c++) {
            double p = (c & 1) == 0 ? low[i] : high[i] + 1, q = (c & 2) == 0 ? low[j] : high[j] + 1;
            double t = at[axis] + (sand - pose.position().y() - up[i] * (p - at[i]) - up[j] * (q - at[j])) / up[axis];
            limit = up[axis] > 0 ? Math.max(limit, t) : Math.min(limit, t);
        }
        for (int k = 0; k < 3; k++) {
            low[k] &= ~15;
            high[k] |= 15;
        }
        if (up[axis] > 0) low[axis] = Math.max(low[axis], (int) Math.ceil(limit) + 15 & ~15);
        else high[axis] = Math.min(high[axis], ((int) Math.floor(limit) & ~15) - 1);
        return low[axis] > high[axis] ? new int[0] : new int[]{low[0], low[1], low[2], high[0], high[1], high[2]};
    }

    /** Si el motor de fisicas no tiene que compararlo con nada. */
    public boolean isThin() {
        return thin;
    }

    /** Medio barco muy largo puede volver a partirse por su propio peso mientras flota, pero no se hace migas. */
    boolean mayBreakAgain() {
        return sim != null && span() >= 45 && breaks.size() < 3 && hung == 0 && level.getGameTime() - lastBreak > 200 && kin() < 6;
    }

    /** A veces, dentro de unos segundos, suelta otro trozo por el extremo roto. Lo normal es que un barco se parta en dos y nada mas. */
    void shedLater() {
        if (sim != null && span() >= 24 && !scrap() && level.random.nextFloat() < (span() >= 60 ? 0.12f : 0.06f)) shedAt = level.getGameTime() + 60 + level.random.nextInt(160);
    }

    /** Centro de la ultima seccion por la que se ha roto y hacia donde mira, en el mundo. Null si esta entero. */
    public Vector3d @Nullable [] torn() {
        if (breaks.isEmpty() || sim == null || sim.layout.solids.count == 0) return null;
        int[] b = breaks.getLast();
        SolidBricks s = sim.layout.solids;
        HullLayout l = sim.layout;
        boolean x = b[0] == 1;
        double y = l.oy + (s.minY + s.maxY + 1) / 2.0, at = b[1] + 0.5, mid = x ? l.ox + (s.minX + s.maxX + 1) / 2.0 : l.oz + (s.minZ + s.maxZ + 1) / 2.0,
                across = x ? l.oz + (s.minZ + s.maxZ + 1) / 2.0 : l.ox + (s.minX + s.maxX + 1) / 2.0, way = at < mid ? -1 : 1;
        Pose3dc pose = body.logicalPose();
        return new Vector3d[]{pose.transformPosition(x ? new Vector3d(at, y, across) : new Vector3d(across, y, at)), pose.orientation().transform(x ? new Vector3d(way, 0, 0) : new Vector3d(0, 0, way))};
    }

    void brokeAt(boolean alongX, int slice) {
        piece = broken = true;
        lastBreak = level.getGameTime();
        // Lo que se habia calculado para el barco entero ya no vale.
        lastForecast = null;
        breaks.add(new int[]{alongX ? 1 : 0, slice});
        // Lo que pesa en la quilla y lo que compensa un costado sigue en su sitio en cada mitad; lo repartido a lo largo ya no vale.
        wanted = wanted == null ? new double[3] : wanted.clone();
        wanted[alongX ? 0 : 2] = 0;
        masts.forget();
        // Con el centro inundado, un casco ligero y alto volcaria antes de doblarse; en uno de verdad las maquinas y el combustible van abajo del todo.
        wanted[1] = Math.min(wanted[1], -0.15 * hullBeam);
    }

    /**
     * La rotura tuerce y arranca el mamparo mas cercano, y el mar pasa al siguiente compartimento. Con el centro inundado los extremos suben y
     * el barco se dobla por la mitad antes de soltarse, como en las fotos de los mercantes torpedeados.
     */
    void rend() {
        if (breaks.isEmpty() || grid == null || sim == null || !anySea) return;
        ruin.tear();
        // El armazon ya ha dejado los bordes como tenian que quedar.
        if (!plating.moulded()) plating.torn();
        int[] b = breaks.getLast();
        boolean alongX = b[0] == 1;
        Direction d = alongX ? Direction.EAST : Direction.SOUTH;
        int c0 = alongX ? grid.oz : grid.ox, nc = alongX ? grid.nz : grid.nx;
        for (int k = 2; k <= 26; k++) for (int s = -1; s <= 1; s += 2) {
            List<BlockPos> wall = new ArrayList<>();
            for (int y = grid.oy; y < grid.oy + grid.ny; y++) for (int c = c0; c < c0 + nc; c++) {
                int x = alongX ? b[1] + s * k : c, z = alongX ? c : b[1] + s * k, i = grid.indexOfBlock(x, y, z);
                if (i < 0 || grid.mask[i] != 0) continue;
                BlockPos at = new BlockPos(x, y, z);
                int one = roomAt(at.relative(d)), two = roomAt(at.relative(d.getOpposite()));
                if (one != two && one != 0 && two != 0) wall.add(at);
            }
            if (wall.size() < 5) continue;
            // Cede sobre todo por abajo, donde mas empuja el agua.
            int low = Math.max(4, wall.size() * 2 / 3);
            for (int n = Math.min(14, low); n > 0; n--) {
                BlockPos at = wall.remove(level.random.nextInt(Math.min(low--, wall.size())));
                setWound(at, 0.95f);
                leak(at, 0.45f);
            }
            return;
        }
    }

    /** De 0 a 1, lo cerca que esta una columna de un extremo por el que se partio el barco. */
    float nearBreak(int axis, int u, int v, boolean alongX) {
        float best = 0;
        double reach = 4 + 0.16 * Math.max(grid.nx, grid.nz);
        for (int[] b : breaks) {
            int along = b[0] == 1 ? 0 : 2;
            if (along == axis) continue;
            int at = (axis + 1) % 3 == along ? u : v;
            best = Math.max(best, (float) (1 - Math.abs(at - b[1]) / reach));
        }
        return Math.max(0, best);
    }

    /** Si cabe un bloque ahi: dentro de la rejilla y en un trozo de parcela que exista. */
    boolean hasRoomFor(BlockPos pos) {
        var plot = body.getPlot();
        return grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ()) >= 0
                && plot.getChunkHolder(plot.toLocal(new net.minecraft.world.level.ChunkPos(pos))) != null;
    }

    /** El casco toca fondo. Devuelve true si el golpe queda atendido y no hay que romper nada mas. */
    boolean touchdown(Vector3dc point, double energy) {
        long now = level.getGameTime();
        if (landing != null || now < nextLanding || grid == null || scan != null || splitting != null || Config.DEFORMACION.get() <= 0) return true;
        // Ya acostado en el fondo, lo que se asiente no cuenta como otro golpe.
        if (bedded) return true;
        Vector3d v = speedBefore(point, new Vector3d());
        double speed = Math.max(-v.y, 0.4 * v.length());
        nextLanding = now + 5;
        // Aunque baje despacio pesa miles de toneladas: la primera vez que apoya, el barro cede y el casco se resiente.
        if (landings == 0 && speed > 0.2) speed = Math.max(speed, 1.6);
        if (speed < 0.7 || landings >= 6) return true;
        if (tower) {
            // Una chimenea suelta es poca cosa: se clava un poco en el barro y ya no rebota.
            landings++;
            mud = 80;
            nextLanding = now + 40;
            return true;
        }
        cast(v, speed);
        landing = Landing.plan(this, v, speed, energy, mire != null);
        if (landing == null) return true;
        pinned = !sunk && breaks.isEmpty();
        landings++;
        hurt();
        return true;
    }

    /** Si toco fondo con la otra punta todavia a flote. */
    private boolean pinned;

    /** Cuando toca volver a buscar a mano con que esta chocando. */
    long nextProbe, nextDish;

    /** Si lleva bastante agua dentro como para darlo por perdido. */
    boolean flooding() {
        return sunk || sim != null && sim.totalWater() > 0.1 * sim.layout.totalRoomCells() && sim.totalWater() > 5;
    }

    Vector3d motion() {
        if (body.isRemoved()) return new Vector3d();
        return SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).getLinearVelocity(new Vector3d());
    }

    /** Si se mantiene cargada su zona mientras se hunde; -1 mientras no se sabe. */
    private int vigil = -1;

    /** Si alguien se lo esta llevando con el baston de fisicas. */
    private boolean hauled;

    /**
     * Un pecio sigue siendo un cuerpo con su peso: si alguien tira de el con fuerza bastante, se despega del fondo, y donde lo suelten vuelve a caer y a asentarse. Devuelve true
     * mientras lo llevan.
     */
    private boolean haul(long now) {
        if (now % 2 == 0 || hauled) {
            boolean was = hauled;
            hauled = !locked && splitting == null && (moulding == null || !moulding.going()) && PhysicsStaff.hauls(level, body);
            if (hauled != was) {
                if (hauled) Hundimiento.LOG.info("El barco {} se despega de donde estaba: se lo llevan", body.getUniqueId());
                else Hundimiento.LOG.info("El barco {} queda suelto", body.getUniqueId());
                if (hauled || landings > 0) {
                    if (mire != null) mire.stop();
                    if (moulding != null) moulding.drop();
                    mire = null;
                    moulding = null;
                    landing = null;
                    perch = null;
                    moored = null;
                    bedAt = null;
                    embedded = firstHeld = Double.NaN;
                    bedded = mired = false;
                    landings = beds = ashore = 0;
                }
                thin();
            }
        }
        if (!hauled) return false;
        asleep = false;
        still = 0;
        return true;
    }

    /** Lo propio de un barco hundido: posarse, soltar burbujas y dejar de gastar calculo cuando ya no se mueve. */
    private boolean tickWreck(long now) {
        if (now % 20 == 0) {
            int keep = !scrap() && ((sunk || fall > 0 || mire != null) && !bedded && Vigil.watched(this) || Vigil.beside(this, vigil == 1)) ? 1 : 0;
            if (keep != vigil) Vigil.set(this, keep == 1);
            vigil = keep;
        }
        if (haul(now)) return false;
        if (moulding != null && moulding.going()) Meter.watch();
        if (moulding != null && splitting == null && scan == null && moulding.tick()) {
            // El calculo ya lo ha dejado donde se queda.
            // Salvo en una cuesta: ahi, despues del golpe, sigue resbalando ladera abajo hasta donde lo frene la arena.
            // Tampoco si acaba de lado, sin nada debajo de lo que mas pesa: entonces termina de caer solo.
            if (moulding.leads() && mire != null && !mire.slides() && mire.balanced()) {
                mire.halt();
                moored = null;
                restedAt = now;
            }
            moulding = null;
            dirty = true;
            firstHeld = Double.NaN;
        }
        Meter.lap("moldeado");
        if (now % 10 == 0) foresee();
        Meter.lap("prever");
        if (landing != null && landing.tick()) {
            litter.addAll(landing.spoil());
            double load = 0.5;
            if (span() >= 40 && breaks.size() < 3 && kin() < 6) load = backbone.strike(landing.slices(), landing.speed(), landing.pressed() + (mire == null ? 0 : mire.stopping(landing.speed())), mire == null ? Double.MAX_VALUE : mire.thrust(landing.speed()), pinned);
            if (bend != null && bend.waiting() && splitting == null && !backbone.breaking()) bend.strike(pitch(), load, Config.DEFORMACION.get());
            masts.jolt(landing.speed());
            ruin.strike(landing.speed());
            landing = null;
            mud = 120;
            nextLanding = now + 40;
            dirty = true;
            hurt();
        }
        // Si se ha posado tan despacio que nadie ha notado el golpe, su propio peso lo asienta en el barro.
        if (sunk && landings == 0 && still == 60 && now % 10 == 0 && landing == null && !tower && grid != null && scan == null && splitting == null && Config.DEFORMACION.get() > 0) {
            double weight = body.getMassTracker().getMass();
            landing = Landing.plan(this, new Vector3d(0, -1.6, 0), 1.6, 1.3 * weight, mire != null);
            if (landing != null) {
                landings++;
                hurt();
            }
        }
        Meter.lap("golpe");
        if (landings > 0 && !bedded) ashore++;
        if (!tower && !bedded && now % 4 == 0 && (fall > 0.2 || landings > 0)) crushTowers();
        if (mire == null && !bedded && splitting == null && grid != null && scan == null && (!Double.isNaN(embedded) || now % 4 == 0 && nearSoil())) {
            mire = new Mire(this, embedded);
            moored = null;
        }
        if (bend != null) {
            if (splitting == null && (backbone.breaking() || mire == null && !bend.waiting())) bend.stop();
            if (splitting == null && landing == null) bend.tick();
            bend.sync();
        }
        Meter.lap("torres");
        // Si el golpe lo esta partiendo, primero acaba de partirse.
        if (mire != null && splitting == null && !backbone.breaking() && (mire.tick(landing == null && hung == 0 && (bend == null || !bend.busy()) && (sunk || !anySea) && !settling(now)) || rattled > 300 || swallowed(now))) {
            mudLevel = mire.level();
            crest = mire.crest();
            if (rattled > 300 || swallowed(now)) {
                mire.stop();
                if (Double.isNaN(mudLevel)) mudLevel = body.boundingBox().minY() + 1;
                if (Double.isNaN(crest)) crest = mudLevel + 3;
                rattled = 0;
                Hundimiento.LOG.info("El trozo {} estaba atrapado en el fondo: se queda donde esta, a {} de alto", body.getUniqueId(), Math.round(body.boundingBox().maxY()));
            }
            mire = null;
            mired = bedded = true;
            embedded = Double.NaN;
            rest();
        }
        Meter.lap("arena");
        // Sobre roca no hay donde hundirse: en cuanto se para, ahi se queda.
        if (!bedded && landings > 0 && landing == null && hung == 0 && !scrap() && (sunk || !anySea) && still >= 60 && (mire == null || !mire.touched()) && !settling(now)) {
            if (mire != null) mire.stop();
            mire = null;
            bedded = true;
            rest();
        }
        if (now % 5 == 1 && splitting == null && !locked && (sunk || broken || mired) && !tower) unearth();
        // Una vez por partida: si no lo sostiene nada, que acabe de caer.
        if (mired && bedded && !propped && now % 40 == 10 && !scrap() && !recentlyHurt() && grid != null && scan == null) {
            propped = true;
            if (Mire.topples(this)) unbed("no tenia donde apoyarse");
        }
        if (mired && now % 200 == 50 && !recentlyHurt()) {
            double held = Mire.support(this);
            if (!Double.isNaN(held)) {
                if (Double.isNaN(firstHeld)) firstHeld = held;
                else if (held < 0.3 * firstHeld) unbed("se ha quedado sin fondo debajo: " + held + " de " + firstHeld);
            }
        }
        if (!litter.isEmpty() && landing == null && mire == null && (bedded || still > 200 || perch != null)) sweep();
        // Si se le quita el suelo de debajo y cae mas abajo, se vuelve a acostar.
        if (bedded && !mired && now % 10 == 0 && bedAt != null && beds < 6 && bedAt.distance(body.logicalPose().position()) > 1.3) {
            beds++;
            unbed("se ha movido");
        }
        if (bedded && bedAt == null) {
            bedAt = new Vector3d(body.logicalPose().position());
            bedTurn.set(body.logicalPose().orientation());
        }
        if (mud > 0) mud--;
        if (splitting == null && grid != null && scan == null) ruin.tick(now);
        if (body.isRemoved()) return true;
        Meter.lap("ruina");
        if (now % 10 == 3) {
            roost(now);
            thin();
        }
        Meter.lap("posado");
        double speed = motion().length();
        // La velocidad de un cuerpo apoyado tiembla en cada paso: se mira cuanto se ha movido de verdad en medio segundo.
        if (now % 10 == 0) {
            Pose3dc pose = body.logicalPose();
            boolean moved = pose.position().distanceSquared(restAt) > 0.0016 || Math.abs(pose.orientation().dot(restTurn)) < 0.9999999;
            still = moved || locked ? 0 : still + 10;
            if (landings == 0 || swayed == 0) touched.set(pose.orientation());
            if (landings > 0) swayed += turn(pose.orientation(), restTurn);
            restAt.set(pose.position());
            restTurn.set(pose.orientation());
        }
        // Mientras se va enterrando hay que seguir calculando lo que lo sujeta.
        if (asleep && (locked || landings == 0 || speed > 0.4 || dirty || landing != null || mire != null)) asleep = false;
        // Parado a media agua no es posado: si lo ha frenado algo un momento, o lo ha sujetado el baston de fisicas, tiene que seguir cayendo al soltarse.
        else if (!asleep && mire == null && sunk && still > 200 && !locked && landing == null && !dirty && running == null && landings > 0) {
            asleep = true;
            seaMark = seaHeight();
        }
        if (sunk && speed > 0.4 && now % 2 == 0 && sim.layout.solids.count > 0) {
            // El aire que queda en los rincones sale por un par de sitios que cambian despacio, no a saltos por todo el casco.
            int k = (int) (now / 2 % vents.length);
            if (vents[k] == null || level.random.nextInt(45) == 0) vents[k] = body.logicalPose().transformPositionInverse(somewhere(level.random));
            Vector3d p = body.logicalPose().transformPosition(new Vector3d(vents[k]));
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE_COLUMN_UP, p.x, p.y, p.z, 3, 0.3, 0.3, 0.3, 0.03);
        }
        if (now % 20 == 11 && (piece || tower) && body.boundingBox().maxY() < level.getMinBuildHeight() - 8) {
            // Se ha salido del mundo por debajo.
            body.markRemoved();
            return true;
        }
        // Un trozo pequeno ya parado pasa a ser parte del fondo.
        if (scrap() && !tower && landing == null && still > 50 && (sunk || !anySea)) {
            // Lo que ha apartado al caer se queda en el fondo, no se va con el.
            tidy();
            release();
            Rubble.bake(level, body);
            return true;
        }
        return false;
    }

    private double filled;
    private long filledAt;
    private boolean filling;

    /** Si apoya la proa pero todavia asoma por el otro lado y sigue entrando agua: le queda por caer y aun no puede acostarse. */
    private boolean settling(long now) {
        if (!anySea || ashore > 3600) return false;
        if (now - filledAt >= 100) {
            filling = now - filledAt < 140 ? sim.totalWater() - filled > 0.002 * sim.layout.totalRoomCells() : filling || landings == 1;
            filled = sim.totalWater();
            filledAt = now;
        }
        return filling && body.boundingBox().maxY() > seaHeight() + 1;
    }

    /** Si descansa sobre un pecio. */
    boolean perched() {
        return perch != null;
    }

    /** Pasa a ser escombro: la arena que tenia encima y alrededor queda libre de caer, o por donde estuvo quedaria un pozo de paredes rectas. */
    private void release() {
        if (mire != null) mire.stop();
    }

    /** El casco se le viene encima a una chimenea que ya estaba en el fondo: la aplasta, y sus chapas quedan como escombros que luego aparta al acostarse. */
    private void crushTowers() {
        BoundingBox3dc a = body.boundingBox();
        for (Ship other : List.copyOf(ShipManager.ships(level))) {
            if (!other.tower || other.landings == 0 || other.body.isRemoved()) continue;
            BoundingBox3dc b = other.body.boundingBox();
            if (a.minX() > b.maxX() || b.minX() > a.maxX() || a.minY() > b.maxY() + 3 || a.minZ() > b.maxZ() || b.minZ() > a.maxZ()) continue;
            boolean under = false;
            for (int k = 0; k < 9 && !under; k++) {
                double x = b.minX() + (0.1 + 0.4 * (k % 3)) * (b.maxX() - b.minX()), z = b.minZ() + (0.1 + 0.4 * (k / 3)) * (b.maxZ() - b.minZ());
                for (double y = (b.minY() + b.maxY()) / 2; y < b.maxY() + 2.5 && !under; y += 0.8) under = fills(x, y, z);
            }
            if (under) {
                other.release();
                Rubble.bake(level, other.body);
            }
        }
    }

    /** Si ese punto del mundo cae dentro de un bloque del casco. */
    private boolean fills(double x, double y, double z) {
        body.logicalPose().transformPositionInverse(work.set(x, y, z));
        int i = grid == null ? -1 : grid.indexOfBlock((int) Math.floor(work.x), (int) Math.floor(work.y), (int) Math.floor(work.z));
        return i >= 0 && grid.solid[i] != 0;
    }

    /** Altura del mar sobre un punto. */
    double seaAt(Vector3dc p) {
        BoundingBox3dc box = body.boundingBox();
        return sea.at(level, p.x(), p.z(), box.minY(), box.maxY(), level.getGameTime()).height;
    }

    private boolean stranded;

    /** Si esta sentado en el fondo y lleno hasta donde llega el mar: ya no va a volver a flotar por su cuenta. */
    private boolean beached(double lift, double weight) {
        if (landings == 0 || !anySea || tower || locked || splitting != null || lift > (stranded ? 0.97 : 0.9) * weight) return false;
        double top = seaAt(body.logicalPose().position()), room = 0, water = 0;
        if (!(top > -1e8)) return false;
        for (int r = 1; r <= sim.layout.roomCount; r++) {
            double low = sim.floor(r), high = sim.ceiling(r), part = high - low < 0.01 ? 0 : Math.max(0, Math.min(1, (top - low) / (high - low))), holds = part * sim.capacity(r);
            room += holds;
            water += Math.min(holds, sim.water[r]);
        }
        return room > 5 && water > (stranded ? 0.6 : 0.78) * room;
    }

    /** Suelta una chimenea o un mastil enteros, que pasan a ser un cuerpo aparte y vuelcan sobre su pie. */
    /** Si se puede soltar ahora un trozo entero. */
    boolean canFell() {
        return splitting == null && sim != null;
    }

    void fell(List<BlockPos> cells, Masts.Fall fall) {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet set = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(cells.size());
        int[] box = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (BlockPos p : cells) {
            set.add(p.asLong());
            for (int k = 0; k < 3; k++) {
                int v = k == 0 ? p.getX() : k == 1 ? p.getY() : p.getZ();
                box[2 * k] = Math.min(box[2 * k], v);
                box[2 * k + 1] = Math.max(box[2 * k + 1], v);
            }
        }
        if (splitting != null || sim == null || cells.size() < 3) return;
        held = null;
        studying = false;
        splitting = new Splitting(this, cells, new Side() {
            @Override
            public boolean moves(int x, int y, int z) {
                return x >= box[0] && x <= box[1] && y >= box[2] && y <= box[3] && z >= box[4] && z <= box[5] && set.contains(BlockPos.asLong(x, y, z));
            }

            @Override
            public boolean mixed(int x, int y, int z) {
                return x >= box[0] - 1 && x <= box[1] + 1 && y >= box[2] - 1 && y <= box[3] + 1 && z >= box[4] - 1 && z <= box[5] + 1;
            }
        }, null, fall);
    }

    /** Chimeneas y mastiles que se le han caido. */
    public int felled() {
        return masts.felled();
    }

    /** Si es una chimenea o un mastil caidos. */
    public boolean isTower() {
        return tower;
    }

    private final Vector3d[] vents = new Vector3d[3];
    private double seaMark;

    /** Altura media del mar sobre el casco; sin mar cuenta como muy baja. */
    private double seaHeight() {
        double total = 0;
        for (double h : sim.solidTop) total += Math.max(-200, h);
        return total / Math.max(1, sim.solidTop.length);
    }

    private final Vector3d restAt = new Vector3d();
    private final org.joml.Quaterniond restTurn = new org.joml.Quaterniond();

    /** Si lleva unos segundos quieto en el fondo. */
    /** Si ya ha acabado de enterrarse. */
    public boolean isBuried() {
        return bedded;
    }

    public boolean isResting() {
        return landings > 0 && landing == null && !isMoulding() && (mire == null || mire.stopped()) && still > 100 && (bedded || scrap() || Config.DEFORMACION.get() <= 0);
    }

    /** Grados girados en total desde que toco fondo, y como estaba entonces. */
    private double swayed;
    private final org.joml.Quaterniond touched = new org.joml.Quaterniond(), bedTurn = new org.joml.Quaterniond();

    private static double turn(org.joml.Quaterniondc a, org.joml.Quaterniondc b) {
        return Math.toDegrees(2 * Math.acos(Math.min(1, Math.abs(a.dot(b)))));
    }

    /** Grados que ha girado de mas, yendo y viniendo: caer de lado y quedarse no cuenta, balancearse si. */
    public double swayed() {
        return Math.max(0, swayed - turn(touched, body.logicalPose().orientation()));
    }

    /** Lo que se ha movido despues de quedar acostado: grados y bloques. */
    public double[] drift() {
        // Si pierde un trozo cambia su centro, pero no se ha movido: se mira un punto fijo del casco.
        if (bedded && moored != null) return new double[]{turn(mooredTurn, body.logicalPose().orientation()), body.logicalPose().transformPosition(new Vector3d(mooredAt)).distance(moored)};
        return bedded && bedAt != null ? new double[]{turn(bedTurn, body.logicalPose().orientation()), bedAt.distance(body.logicalPose().position())} : new double[2];
    }

    /** Ticks que lleva sin moverse. */
    int stillFor() {
        return still;
    }

    /** Se le ha quitado algo de lo que lo sujetaba: que vuelva a moverse. */
    void stir() {
        still = 0;
        asleep = false;
    }

    /** Trozo suelto y pequeno de un barco roto. */
    private boolean scrap() {
        if (!piece || sim == null) return false;
        if (tower) return true;
        double blocks = 0;
        for (float b : sim.layout.solids.blocks) if ((blocks += b) > 300) return false;
        return true;
    }

    public FloodSim sim() {
        return sim;
    }

    public boolean isLocked() {
        return locked;
    }

    public long analysisMillis() {
        return lastAnalysisMillis;
    }

    // ---------------------------------------------------------------- lectura de bloques

    private void startScan() {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        int sx = box.maxX() - box.minX() + 1, sy = box.maxY() - box.minY() + 1, sz = box.maxZ() - box.minZ() + 1;
        if (sx < 1 || sy < 1 || sz < 1) return;
        grid = createGrid(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        if (grid == null) return;
        // Un barco en obras crece; un trozo no: lleva la chapa del barco del que salio.
        if (!piece || built <= 0) built = Math.max(built, Math.max(sx, sz));
        flats.clear();
        holds.clear();
        timber.clear();
        // Lo primero, de que es: cada trozo de mundo lleva la lista de lo que tiene, asi que contarlo no cuesta nada.
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) for (LevelChunkSection section : holder.getChunk().getSections())
            if (section != null && !section.hasOnlyAir()) section.getStates().count((state, many) -> {
                if (!state.isAir() && !state.liquid()) timber.addTo(state, many);
            });
        wooden = isTimber();
        timber.clear();
        girder = new Girder(grid.ox, grid.oz, grid.nx, grid.nz).of(wooden ? Mould.WOOD : Mould.STEEL, built);
        int largest = Math.max(sx, Math.max(sy, sz));
        sea.shift = largest <= 24 ? 0 : largest <= 64 ? 1 : 2;
        solidVolume = 0;
        scanned.clear();
        scan = new ArrayDeque<>();
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir()) continue;
                scan.add(new Section(chunk, sections[i], chunk.getPos().x, chunk.getSectionYFromSectionIndex(i), chunk.getPos().z));
            }
        }
    }

    private HullGrid createGrid(int x0, int y0, int z0, int x1, int y1, int z1) {
        int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
        // Margen para seguir construyendo sin rehacer la rejilla a cada bloque.
        int slack = Math.min(12, Math.max(2, Math.max(sx, Math.max(sy, sz)) / 16));
        long nx = sx + 2L * slack, ny = sy + 2L * slack, nz = sz + 2L * slack;
        if (nx * ny * nz > Math.min(Config.MAX_CELDAS.get() * 1_000_000L, HullLayout.MAX_CELLS)) {
            if (!tooBig) Hundimiento.LOG.warn("El barco {} ocupa {}x{}x{} y supera el maximo configurado", body.getUniqueId(), sx, sy, sz);
            tooBig = true;
            return null;
        }
        return new HullGrid(x0 - slack, y0 - slack, z0 - slack, (int) nx, (int) ny, (int) nz);
    }

    private static long sectionKey(int x, int y, int z) {
        return (x & 0x3FFFFFL) << 42 | (z & 0x3FFFFFL) << 20 | y & 0xFFFFFL;
    }

    private void continueScan() {
        long end = System.nanoTime() + SCAN_NANOS;
        while (!scan.isEmpty() && System.nanoTime() < end) {
            Section s = scan.poll();
            int bx = s.x << 4, by = s.y << 4, bz = s.z << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState state = s.section.getBlockState(x, y, z);
                if (state.isAir()) continue;
                int i = grid.indexOfBlock(bx + x, by + y, bz + z);
                BlockPos at = new BlockPos(bx + x, by + y, bz + z);
                fittings.track(at, state);
                power.track(level, at, state);
                if (state.is(net.minecraft.world.level.block.Blocks.COAL_BLOCK)) coal = true;
                helm.steam.track(at, state);
                smoke.track(at, state);
                double volume = volumeOf(state, at);
                solidVolume += volume;
                beam(at, state, 1);
                if (i >= 0) {
                    grid.mask[i] = gaps.contains(at.asLong()) ? HullGrid.OPEN : BlockPassage.of(state);
                    grid.solid[i] = HullGrid.packVolume(volume);
                    if (com.leorivdia.hundimiento.plate.PortBlock.isOpen(state)) grid.cracks.put(i, com.leorivdia.hundimiento.plate.PortBlock.AREA);
                }
            }
            scanned.add(sectionKey(s.x, s.y, s.z));
        }
        if (scan.isEmpty()) {
            scan = null;
            scanned.clear();
            loadBreaches();
            loadWounds();
            dirty = true;
            nextAnalysis = 0;
        }
    }

    private double volumeOf(BlockState state, BlockPos pos) {
        return state.isAir() || PhysicsBlockPropertyHelper.getMass(level, pos, state) <= 0 ? 0 : PhysicsBlockPropertyHelper.getVolume(state);
    }

    private final Severed severed = new Severed();
    private final Gaps gaps = new Gaps(this);

    void onBlockChanged(BlockPos pos, BlockState before, BlockState after) {
        if (grid == null) return;
        if (scan != null && !scanned.contains(sectionKey(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4))
                && scan.stream().anyMatch(s -> s.x == pos.getX() >> 4 && s.y == pos.getY() >> 4 && s.z == pos.getZ() >> 4)) {
            return; // La lectura en curso ya recogera el cambio.
        }
        solidVolume += volumeOf(after, pos) - volumeOf(before, pos);
        // El dano se borra con el bloque; antes de restarlo de la viga hay que devolverle lo que habia perdido.
        if (before.getBlock() != after.getBlock()) heal(pos, before);
        beam(pos, before, -1);
        if (!moving && after.isAir() && !before.isAir() && sim != null && splitting == null) severed.cut(pos);
        fittings.track(pos, after);
        power.track(level, pos, after);
        helm.steam.track(pos, after);
        smoke.track(pos, after);
        if (before.getBlock() != after.getBlock()) gaps.forget(pos.asLong());
        byte mask = gaps.contains(pos.asLong()) ? HullGrid.OPEN : BlockPassage.of(after);
        int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i < 0) {
            if (mask == HullGrid.OPEN && volumeOf(after, pos) == 0 || !grow(pos)) return;
            i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        }
        beam(pos, after, 1);
        byte solid = HullGrid.packVolume(volumeOf(after, pos));
        if (grid.solid[i] != solid) {
            grid.solid[i] = solid;
            dirty = true;
        }
        if (before.getBlock() != after.getBlock() && grid.cracks.remove(i) != null) dirty = true;
        // Un ojo de buey abierto o sin cristal es un agujero en la chapa, no un bloque menos.
        if (com.leorivdia.hundimiento.plate.PortBlock.is(after)) {
            boolean open = com.leorivdia.hundimiento.plate.PortBlock.isOpen(after);
            if (open ? grid.cracks.put(i, com.leorivdia.hundimiento.plate.PortBlock.AREA) == null : com.leorivdia.hundimiento.plate.PortBlock.isOpen(before) && grid.cracks.remove(i) != null) {
                dirty = true;
                nextAnalysis = 0;
            }
        }
        pass(i, pos, mask);
    }

    /** La chapa se ha ido de esa celda: el bloque sigue ahi, pero el agua ya pasa. */
    void unplug(int i, BlockPos pos) {
        pass(i, pos, (byte) HullGrid.OPEN);
    }

    private void pass(int i, BlockPos pos, byte mask) {
        byte old = grid.mask[i];
        if (old == mask) return;
        grid.mask[i] = mask;
        boolean wasBarrier = (old & HullGrid.OPEN) == 0;
        if ((mask & HullGrid.OPEN) == 0) grid.breaches.clear(i);
        // Si al otro lado hay agua esperando, no puede quedarse un segundo en el aire: se estudia ya.
        // Vale igual para una puerta o una trampilla que se abre: ya dejaba pasar por algun lado, pero no por este.
        if ((mask & ~old & HullGrid.OPEN) != 0 && !moving && wetBeside(pos)) {
            nextAnalysis = 0;
            urgent = true;
        }
        if (wasBarrier && (mask & HullGrid.OPEN) != 0 && !locked && !moving && sim != null) grid.breaches.set(i);
        dirty = true;
    }

    private boolean wetBeside(BlockPos pos) {
        if (sim == null) return false;
        for (Direction d : Direction.values()) {
            BlockPos next = pos.relative(d);
            int r = roomAt(next);
            if (r > 0 && r < sim.water.length && sim.water[r] > 2) return true;
            if (r > 0 || isWall(next)) continue;
            // Al otro lado esta el mar.
            Vector3d p = body.logicalPose().transformPosition(new Vector3d(next.getX() + 0.5, next.getY() + 0.5, next.getZ() + 0.5));
            if (p.y < seaOver(p.x, p.z)) return true;
        }
        return false;
    }

    private boolean grow(BlockPos pos) {
        HullGrid old = grid;
        HullGrid bigger = createGrid(Math.min(old.ox + 1, pos.getX()), Math.min(old.oy + 1, pos.getY()), Math.min(old.oz + 1, pos.getZ()),
                Math.max(old.ox + old.nx - 2, pos.getX()), Math.max(old.oy + old.ny - 2, pos.getY()), Math.max(old.oz + old.nz - 2, pos.getZ()));
        if (bigger == null) return false;
        int dx = old.ox - bigger.ox, dy = old.oy - bigger.oy, dz = old.oz - bigger.oz;
        for (int y = 0; y < old.ny; y++) for (int z = 0; z < old.nz; z++) {
            System.arraycopy(old.mask, old.index(0, y, z), bigger.mask, bigger.index(dx, y + dy, z + dz), old.nx);
            System.arraycopy(old.solid, old.index(0, y, z), bigger.solid, bigger.index(dx, y + dy, z + dz), old.nx);
        }
        for (int i = old.breaches.nextSetBit(0); i >= 0; i = old.breaches.nextSetBit(i + 1)) {
            int layer = old.nx * old.nz, rest = i % layer;
            bigger.breaches.set(bigger.index(rest % old.nx + dx, i / layer + dy, rest / old.nx + dz));
        }
        for (Map.Entry<Integer, Float> e : old.cracks.entrySet()) {
            int layer = old.nx * old.nz, i = e.getKey(), rest = i % layer;
            bigger.cracks.put(bigger.index(rest % old.nx + dx, i / layer + dy, rest / old.nx + dz), e.getValue());
        }
        girder = girder.grown(bigger.ox, bigger.oz, bigger.nx, bigger.nz);
        grid = bigger;
        return true;
    }

    // ---------------------------------------------------------------- analisis en segundo plano

    /** Se ha abierto un agujero con agua al otro lado: no puede esperar a la siguiente vuelta. */
    private boolean urgent;

    private void updateAnalysis(long now) {
        if (splitting != null && !studying) return;
        if (running != null) {
            if (!running.isDone()) return;
            try {
                if (splitting != null) held = running.join();
                else apply(running.join());
            } catch (RuntimeException e) {
                Hundimiento.LOG.error("Fallo al analizar el barco {}", body.getUniqueId(), e);
            }
            running = null;
            // En un barco enorme, repartirlo otra vez cuesta tambien a los jugadores: se le da un respiro entre una y otra.
            nextAnalysis = urgent ? now : now + Math.max(5, Math.min(40, lastAnalysisMillis / 6));
        }
        if (held != null || !dirty || now < nextAnalysis || landing != null) return;
        dirty = false;
        urgent = false;
        HullGrid copy = grid.copy();
        HullLayout previous = sim == null ? null : sim.layout;
        // El lastre se reparte con el barco seco; si hace agua se queda como estaba.
        MassData mass = body.getMassTracker();
        boolean fresh = !piece && Config.LASTRE.get() && mass != null && !mass.isInvalid() && mass.getCenterOfMass() != null
                && (wanted == null || sim == null || sim.totalWater() < 0.01 * sim.layout.totalRoomCells());
        double weight = fresh ? mass.getMass() : 0, gravity = DimensionPhysicsData.getGravity(level).length();
        Vector3d com = fresh ? new Vector3d(mass.getCenterOfMass()).sub(copy.ox, copy.oy, copy.oz) : null;
        running = CompletableFuture.supplyAsync(() -> {
            long t = System.nanoTime();
            HullLayout layout = HullAnalyzer.analyze(copy);
            FloodSim.Transfer transfer = previous == null ? null : new FloodSim.Transfer(previous, layout);
            byte[] bytes = layout.encode();
            double[] balance = fresh ? Balance.of(layout, weight, com.x, com.y, com.z, gravity, WATER_WEIGHT) : null;
            return new Analysis(layout, transfer, bytes, (System.nanoTime() - t) / 1_000_000, balance);
        }, ShipManager.WORKERS);
    }

    private void apply(Analysis done) {
        HullLayout layout = done.layout;
        FloodSim next = new FloodSim(layout);
        if (sim != null) next.inherit(sim, done.transfer);
        else loadWater(next);
        // Olvida los huecos que ya no separan nada: eran cambios dentro de una misma sala o fuera del casco.
        if (grid.nx == layout.nx && grid.ny == layout.ny && grid.nz == layout.nz && grid.ox == layout.ox && grid.oy == layout.oy && grid.oz == layout.oz) {
            for (int i = grid.breaches.nextSetBit(0); i >= 0; i = grid.breaches.nextSetBit(i + 1)) {
                if (!layout.liveBreaches.get(i) && !dirty) grid.breaches.clear(i);
            }
        }
        if (sim == null) for (long b : loadedBreaks) {
            BlockPos center = body.getPlot().getCenterBlock();
            boolean alongX = b >> 32 == 1;
            breaks.add(new int[]{alongX ? 1 : 0, (int) b + (alongX ? center.getX() : center.getZ())});
        }
        if (sim == null && !piece && saved().isEmpty()) born = level.getGameTime();
        boolean first = sim == null;
        sim = next;
        packed = done.packed;
        lastAnalysisMillis = done.millis;
        version++;
        sentWater = new float[0];
        brickCursor = solidCursor = 0;
        SolidBricks solids = layout.solids;
        simVolume = 0;
        for (float v : solids.volume) simVolume += v;
        roomVolume = layout.totalRoomCells();
        if (solids.count > 0) {
            next.setFallShape(WATER_WEIGHT / DimensionPhysicsData.getGravity(level).length());
            next.alongX = solids.maxX - solids.minX >= solids.maxZ - solids.minZ;
            for (int[] b : breaks) {
                boolean x = b[0] == 1;
                next.openEnd(x, b[1] + 0.5 < (x ? layout.ox + (solids.minX + solids.maxX + 1) / 2.0 : layout.oz + (solids.minZ + solids.maxZ + 1) / 2.0) ? -1 : 1);
            }
            hullLength = 1 + (next.alongX ? solids.maxX - solids.minX : solids.maxZ - solids.minZ);
            hullBeam = 1 + (next.alongX ? solids.maxZ - solids.minZ : solids.maxX - solids.minX);
            slender = Math.max(0, Math.min(1, hullLength / hullBeam - 1.2));
            next.stations = new double[((next.alongX ? layout.nx : layout.nz) + FloodSim.STATION - 1) / FloodSim.STATION];
        }
        choosePockets();
        updatePose(body.logicalPose());
        updateSea(level.getGameTime(), true);
        sim.solveLevels();
        if (done.balance != null) {
            if (wanted == null) ballast = done.balance.clone();
            // Al construir a flote se quitan y se ponen bloques a cada momento: mientras no se abra una via de agua, el lastre se vuelve a repartir.
            if (wanted == null || !holed()) wanted = done.balance;
        }
        if (first && broken && !tower) reunite();
    }

    /** Si tiene algun hueco al mar por debajo del agua. */
    private boolean holed() {
        HullLayout l = sim.layout;
        for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) if (sim.openingSea[o] > sim.heightOf(l.px[o], l.py[o], l.pz[o]) - 0.5) return true;
        return false;
    }

    /** Si se salio del mundo justo mientras el barco se partia, al volver sus dos mitades siguen encajadas: que terminen de soltarse. */
    private void reunite() {
        if (Splitting.involves(body)) return;
        BoundingBox3dc box = body.boundingBox();
        for (Ship other : List.copyOf(ShipManager.ships(level))) {
            if (other == this || other.sim == null || other.tower || !other.broken || other.landings > 0 != landings > 0 || !other.family.equals(family) || Splitting.involves(other.body)) continue;
            BoundingBox3dc b = other.body.boundingBox();
            if (b.minX() > box.maxX() || b.maxX() < box.minX() || b.minY() > box.maxY() || b.maxY() < box.minY() || b.minZ() > box.maxZ() || b.maxZ() < box.minZ()) continue;
            if (landings > 0) Parting.keep(this, other);
            else Parting.begin(this, other);
        }
    }

    // ---------------------------------------------------------------- aire atrapado

    /**
     * Cuando un barco se hunde, en algunos camarotes el aire se queda contra el techo: en 2013 un cocinero aguanto asi dos dias y medio
     * a treinta metros de profundidad. Se eligen siempre los mismos, y entre todos nunca tanto aire como para que el pecio flote.
     */
    private void choosePockets() {
        MassData mass = body.getMassTracker();
        HullLayout l = sim.layout;
        if (mass == null || mass.isInvalid() || l.roomCount == 0) return;
        double spare = DimensionPhysicsData.getGravity(level).length() * mass.getMass() / WATER_WEIGHT - simVolume;
        if (Config.CASCO_SE_EMPAPA.get()) spare = Math.max(spare, (Config.DENSIDAD_HUNDIDO.get() - 1) * simVolume);
        double left = 0.5 * spare;
        long seed = family.getLeastSignificantBits();
        BlockPos center = body.getPlot().getCenterBlock();
        List<long[]> order = new ArrayList<>();
        for (int r = 1; r <= l.roomCount; r++) {
            if (l.roomCells[r] < 14 || l.roomCells[r] > 700) continue;
            int i = l.sample[r], layer = l.nx * l.nz, rest = i % layer;
            long h = seed ^ (l.ox + rest % l.nx - center.getX()) * 0x9E3779B97F4A7C15L ^ (l.oy + i / layer - center.getY()) * 0xC2B2AE3D27D4EB4FL ^ (l.oz + rest / l.nx - center.getZ()) * 0x165667B19E3779F9L;
            h = (h ^ h >>> 29) * 0xBF58476D1CE4E5B9L;
            long luck = (h ^ h >>> 32) >>> 1 & 0xFFFFFF;
            if (luck < 0.55 * 0xFFFFFF) order.add(new long[]{luck, r});
        }
        order.sort((a, b) -> Long.compare(a[0], b[0]));
        Set<Integer> empty = new HashSet<>();
        for (long p : spent) empty.add(roomAt(BlockPos.of(p).offset(center)));
        for (long[] o : order) {
            int r = (int) o[1];
            if (empty.contains(r)) continue;
            double want = Math.min(0.65 * l.roomCells[r], left);
            if (want < 0.3 * l.roomCells[r]) continue;
            sim.reserve[r] = FloodSim.ATM * want;
            left -= want;
        }
    }

    /** Una celda de cada sala cuya bolsa de aire ya ha reventado, respecto al centro de la parcela. */
    private final LongArrayList spent = new LongArrayList();

    /** Plantas que han crecido ya sobre el pecio, y si ya ha dejado sus restos en la superficie. */
    private int grown;
    private boolean mourned;

    /** Al desaparecer bajo el agua suben tablas y aceite. */
    private void mourn() {
        mourned = true;
        double blocks = 0;
        for (float b : sim.layout.solids.blocks) blocks += b;
        if (!Config.RESTOS.get() || blocks < 150) return;
        BoundingBox3dc box = body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, top = seaOver(x, z);
        if (top <= SeaMap.DRY / 2) return;
        // Tablas de lo mismo de lo que esta hecho el barco; lo que no flota no sube.
        Set<Integer> kinds = new java.util.LinkedHashSet<>();
        for (int k = 0; k < 60 && kinds.size() < 5; k++) {
            int b = level.random.nextInt(sim.layout.solids.count);
            BlockState state = level.getBlockState(BlockPos.containing(sim.layout.ox + sim.layout.solids.x[b], sim.layout.oy + sim.layout.solids.y[b], sim.layout.oz + sim.layout.solids.z[b]));
            if (state.is(net.minecraft.tags.BlockTags.PLANKS) || state.is(net.minecraft.tags.BlockTags.LOGS) || state.is(net.minecraft.tags.BlockTags.WOOL)) kinds.add(net.minecraft.world.level.block.Block.getId(state.getBlock().defaultBlockState()));
        }
        // Y lo suelto que flota de verdad: barriles, cajas y cojines de las camas.
        for (int k = 0; k < 400 && kinds.size() < 8; k++) {
            int b = level.random.nextInt(sim.layout.solids.count);
            BlockState state = level.getBlockState(BlockPos.containing(sim.layout.ox + sim.layout.solids.x[b] + level.random.nextInt(5) - 2, sim.layout.oy + sim.layout.solids.y[b] + level.random.nextInt(3) - 1, sim.layout.oz + sim.layout.solids.z[b] + level.random.nextInt(5) - 2));
            if (state.is(net.minecraft.world.level.block.Blocks.BARREL)) kinds.add(net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()));
            else if (state.is(net.minecraft.tags.BlockTags.BEDS)) kinds.add(net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.WHITE_WOOL.defaultBlockState()));
            else if (state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) kinds.add(net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()));
        }
        boolean oil = oily();
        if (kinds.isEmpty()) kinds.add(net.minecraft.world.level.block.Block.getId(net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState()));
        float radius = (float) Math.min(45, 3 + 0.28 * Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()));
        // Si se va al fondo ardiendo, el aceite que suelta arde encima del mar.
        boolean lit = oil && smoke.burnedAt(level.getGameTime());
        FlotsamPayload payload = new FlotsamPayload(x, top, z, radius, oil, lit ? 20 * (50 + level.random.nextInt(70)) : 0, kinds.stream().mapToInt(i -> i).toArray(), (int) Math.min(90, 8 + Math.sqrt(blocks) * 0.6), level.random.nextLong());
        PacketDistributor.sendToPlayersNear(level, null, x, top, z, 260, payload);
        if (lit) Slicks.light(level, x, top, z, radius, payload.fire());
    }

    /** La bolsa de aire de una sala se ha escapado. */
    void spend(int room) {
        HullLayout l = sim.layout;
        int i = l.sample[room], layer = l.nx * l.nz, rest = i % layer;
        spent.add(new BlockPos(l.ox + rest % l.nx, l.oy + i / layer, l.oz + rest / l.nx).subtract(body.getPlot().getCenterBlock()).asLong());
        sim.reserve[room] = 0;
        sim.air[room] = Math.min(sim.air[room], FloodSim.ATM * 0.05 * sim.airIn(room));
    }

    /** El aire llega arriba unos segundos despues: el mar hierve y salta. */
    void gush(double x, double y, double z, float size) {
        double top = seaOver(x, z);
        if (top > y) gushes.add(new double[]{x, top, z, size, level.getGameTime() + 6 * (top - y)});
    }

    private final List<double[]> gushes = new ArrayList<>();

    private void tickGushes(long now) {
        for (var it = gushes.iterator(); it.hasNext(); ) {
            double[] g = it.next();
            if (now < g[4]) continue;
            it.remove();
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, g[0], g[1] + 0.2, g[2], (int) (150 * g[3]), 1.4 * g[3], 0.4, 1.4 * g[3], 0.5);
            level.playSound(null, g[0], g[1], g[2], net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, net.minecraft.sounds.SoundSource.BLOCKS, 1.5f * (float) g[3], 0.5f);
        }
    }

    /** Metros cubicos a presion normal que gasta una persona por segundo. En la realidad son muchas horas; aqui, unos minutos. */
    private static final double BREATH = 1 / 110.0;

    /** Quien se queda encerrado en una bolsa de aire la va gastando: primero el aire se vicia, y al final ya no se puede respirar. */
    private void breathe() {
        if (sim.layout.roomCount == 0 || !anySea && !smoke.smoky()) return;
        BoundingBox3dc box = body.boundingBox();
        for (ServerPlayer player : level.players()) {
            Vec3 eye = player.getEyePosition();
            if (!player.isAlive() || player.isCreative() || player.isSpectator() || !box.contains(eye.x, eye.y, eye.z)) continue;
            int room = roomAt(eye.x, eye.y, eye.z);
            // El humo se queda arriba: agachado se respira mejor.
            if (room != 0 && smoke.at(room) > 0.05 && eye.y > sim.ceiling(room) - 1.5 * smoke.at(room) * (sim.ceiling(room) - sim.floor(room))) {
                Stale.smoke(player, smoke.at(room));
                continue;
            }
            // Con aire alrededor de la cabeza, cerrado y mas abajo que el mar.
            if (room == 0 || sim.vented[room] || sim.water[room] > 0.01 && sim.level[room] > eye.y || seaOver(eye.x, eye.z) < eye.y + 0.5) continue;
            sim.breathed[room] += BREATH;
            Stale.breathe(player, sim.freshAir(room));
        }
    }

    /** Altura del mar en un punto; muy baja si no hay. */
    double seaOver(double x, double z) {
        BoundingBox3dc box = body.boundingBox();
        return sea.at(level, x, z, box.minY(), box.maxY(), level.getGameTime()).height;
    }

    /** Si el agua llega a un bloque, sea macizo o no, ya venga de una sala o del mar. part es la altura dentro del bloque. */
    public boolean soaked(BlockPos pos, double part) {
        if (sim == null) return false;
        Vector3d p = body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
        double y = p.y - 0.5 + part;
        for (int k = -1; k < 6; k++) {
            BlockPos cell = k < 0 ? pos : pos.relative(Direction.from3DDataValue(k));
            int room = roomAt(cell);
            if (room != 0) {
                if (sim.water[room] > 0.05 && sim.level[room] > y) return true;
            } else if (anySea && !isWall(cell) && seaOver(p.x, p.z) > y) {
                return true;
            }
        }
        return false;
    }

    private final Power power = new Power();
    final Screws screws = new Screws();
    private final Smoke smoke = new Smoke();

    public Smoke smoke() {
        return smoke;
    }
    private final Magazine magazine = new Magazine();
    private byte sentPower;
    private byte[] sentSmoke = new byte[0];

    Magazine magazine() {
        return magazine;
    }

    /** Panoles de polvora que han estallado. */
    public int blown() {
        return magazine.blown();
    }

    public boolean isBurning() {
        return smoke.burning();
    }

    /** Humo de una sala, de 0 a 1. */
    public double smokeIn(int room) {
        return smoke.at(room);
    }

    /** Si las luces del barco funcionan, parpadean o ya se han apagado. */
    public byte powerState() {
        return power.state();
    }

    // ---------------------------------------------------------------- simulacion

    void tick(long now) {
        age++;
        Meter.begin();
        if (!sane()) return;
        // Siempre, aunque se este volviendo a mirar el casco por dentro: si la bisagra no cuenta, la proa no se suelta y se lleva la popa al fondo.
        if ((splitting == null || splitting.onlyFelled()) && !hinges.isEmpty()) for (Hinge joint : List.copyOf(hinges)) joint.tick();
        if (grid == null) {
            if (age >= 2 && !tooBig) startScan();
            return;
        }
        if (scan != null) {
            continueScan();
            return;
        }
        if (age % 5 == 0) locked = PhysicsStaff.isLocked(level, body);
        if (age % 40 == 1) updateWeather();
        if (age % (under < 6 ? 2 : 10) == 1 && anySea && !sunk && pre.length() > 0.4) sound();
        if (!tower && !scrap()) strand.tick(level, now, under, new Vector3d(pre), anySea && sim != null && !isBuried() && mire == null && landings == 0 && hung == 0, sunk || awash || sim != null && sim.totalWater() > 0.35 * sim.layout.totalRoomCells());
        if (now % 5 == 0 && splitting == null) {
            plating.weather(now);
            plating.sync();
        }
        if (landings == 0 && splitting == null && sim != null && !tower) plating.gaps(gaps, grid);
        Meter.lap("chapa");
        updateAnalysis(now);
        Meter.lap("planos");
        remain(now);
        if (hung > 0 && now % 100 == 17) {
            // Las bisagras de un trozo que ya ha desaparecido no cuentan.
            int real = hinges.size();
            for (Ship other : ShipManager.ships(level)) for (Hinge joint : other.hinges) if (joint.other() == this) real++;
            hung = real;
        }
        if (sim == null || waiting()) return;
        if (now % 10 == 0) syncWounds();
        Meter.lap("heridas");
        if (splitting != null) {
            if (splitting.tick()) splitting = null;
        } else {
            backbone.tick();
            Meter.lap("quilla");
            if (tickWreck(now)) return;
        }
        Meter.lap("pecio");
        // Un casco que se llena pierde estabilidad: el lastre que lo endereza cuenta cada vez menos, y puede acabar volcando.
        double tender = broken || sim.layout.roomCount == 0 ? 0 : 0.6 * Math.max(0, Math.min(1, sim.totalWater() / Math.max(1, sim.layout.totalRoomCells()) / 0.25 - 0.12));
        for (int k = 0; k < 3; k++) if (wanted != null) ballast[k] += (wanted[k] * (k == 1 ? 1 - tender : 1) - ballast[k]) * (broken || sim.totalWater() > 1 ? 0.04 : 0.15);
        if (now % 20 == 7) breathe();
        if (!gushes.isEmpty()) tickGushes(now);
        if (now % 20 == 13) magazine.tick(level, this, smoke);
        if (magazine.lit()) magazine.follow(level, this);
        if (sunk && !mourned) mourn();
        if (tower && !splashed && now % 2 == 0) splash();
        if (now % 5 == 2 && !tower && !locked && splitting == null && landing == null && !backbone.breaking()) {
            if (anySea && flooding() && !isMoulding()) masts.tick(now);
            else if (!flooding()) masts.forget();
            if (body.isRemoved()) return;
        }
        if (!loose.isEmpty() && !isMoulding() && splitting == null && scan == null && grid != null) shake();
        if (now % 10 == 4 && landings > 0 && !masts.lain.isEmpty() && !isMoulding() && splitting == null && scan == null && grid != null && !dirty && motion().length() < 0.4) masts.settle();
        if (masts.stooping() && splitting == null && scan == null && masts.stoop()) dirty = true;
        if (tower) flue.tick(now);
        aftermath.tick(level, now, fall);
        int pause = isResting() && sunk && (mire == null || mire.stopped()) ? Overgrowth.pause() : 0;
        if (shedAt > 0 && now >= shedAt && hung == 0 && splitting == null && landing == null && (mire == null || !mire.touched() || mire.sinceHit() > 200) && !breaks.isEmpty()) {
            shedAt = 0;
            if (kin() < 6) backbone.shed(breaks.getLast()[0] == 1, breaks.getLast()[1]);
        }
        if (pause > 0 && Math.floorMod(now + body.getUniqueId().hashCode(), pause) == 0) grown += Overgrowth.grow(level, this, grown);
        if (asleep && now % 40 != 0) {
            if (now % 5 == 0) sync();
            return;
        }
        if (asleep) {
            // Si el mar ha subido o bajado, el empuje guardado ya no vale.
            updateSea(now, false);
            if (Math.abs(seaHeight() - seaMark) > 0.5) {
                asleep = false;
                still = 0;
            }
        }
        if (sim.layout.roomCount == 0) {
            updateSea(now, false);
            if (now % 5 == 0) sync();
            return;
        }
        Meter.lap("resto");
        updatePose(body.logicalPose());
        updateSea(now, false);
        Meter.lap("mar");
        if (splitting == null) slam();
        if (sim.totalWater() > 20 && Config.ARMAZON.get()) Moulding.warm();
        double water = sim.totalWater();
        // Lleno, o con la cubierta ya a ras de agua y casi lleno: si no, un barco de lana con aire en un par de camarotes se quedaria asi para siempre.
        double full = sim.layout.totalRoomCells();
        awash = (water > 0.85 * full || water > 0.7 * full && sim.wetSolids > 0.8 * simVolume) && Config.CASCO_SE_EMPAPA.get();
        if (water > 0 && !locked) rock();
        if (locked ? !anySea && water > 0 : anySea || water > 0) {
            sim.dischargeCoefficient = Config.CAUDAL.get();
            // Un casco partido tiene las costuras abiertas por todas partes: el aire atrapado se le escapa mucho antes.
            sim.airLeakTime = Config.FUGA_DE_AIRE.get() * (piece ? 0.2 : 1);
            // El agua solo entra por huecos y grietas que se ven: un casco partido abre las suyas.
            if (broken && !sunk && !tower && splitting == null && landing == null && now % 10 == 4) sprout();
            Meter.lap("grietas");
            sim.step(Config.VELOCIDAD.get() / 20);
            Meter.lap("agua");
            if (splitting == null) updateFloodWeight();
        } else {
            Arrays.fill(sim.flow, 0);
            Arrays.fill(sim.airFlow, 0);
            if (water > 0) sim.solveLevels();
        }
        if (now % 5 == 0) {
            jets = collectJets();
            sync();
        }
        Meter.lap("chorros");
        if (now % 10 == 0 && (anySea || sim.totalWater() > 0)) fittings.tick(level, this);
        Meter.lap("grifos");
        if (now % 10 == 5) power.tick(level, this);
        helm.tick(level, now);
        Meter.lap("maquinas");
        if (now % 10 == 3) smoke.tick(level, this);
        Meter.lap("humo");
        if (now % 5 == 2) rattle.tick(level, this, now);
        Meter.lap("trastos");
        severed.tick(level, this, now);
        Meter.lap("cables");
        if (now % 100 == 31) Sweep.tick(level, this);
        Meter.lap("barrido");
        if (!locked && anySea && splitting == null) {
            if (now % 5 == 0) backbone.check(null, null, 0.25);
            Meter.lap("viga");
            if (now % 10 == 5) {
                wear();
                pressure.tick(level, this);
            }
            Meter.lap("presion");
        }
        if (now % 100 == 0 && !isMoulding()) save();
        Meter.lap("guardar");
    }

    private final Rattle rattle = new Rattle();
    private final Vector3d sway = new Vector3d(), lastMotion = new Vector3d();

    /** El agua suelta no sigue al barco al momento: se queda atras al girar, al frenar o al chocar, y luego se pasa de largo. */
    private void rock() {
        Vector3d speed = motion(), pull = new Vector3d(speed).sub(lastMotion).mul(20);
        lastMotion.set(speed);
        double size = pull.length();
        if (!(size < 400)) return;
        if (size > 7) pull.mul(7 / size);
        body.logicalPose().orientation().transformInverse(pull);
        sim.slosh(0.05, sway.lerp(pull, 0.3).x, sway.y, sway.z);
    }

    private void updatePose(Pose3dc pose) {
        pose.orientation().transformInverse(up.set(0, 1, 0));
        HullLayout l = sim.layout;
        Vector3dc c = pose.rotationPoint();
        double origin = pose.position().y() + up.x * (l.ox - c.x()) + up.y * (l.oy - c.y()) + up.z * (l.oz - c.z());
        sim.setPose(up.x, up.y, up.z, origin);
    }

    private void updateSea(long now, boolean all) {
        HullLayout l = sim.layout;
        Pose3dc pose = body.logicalPose();
        BoundingBox3dc box = body.boundingBox();
        double minY = box.minY(), maxY = box.maxY();
        if (splitting != null) {
            minY = Math.min(minY, splitting.lowest());
            maxY = Math.max(maxY, splitting.highest());
        }
        // En barcos enormes la altura del mar se repasa por partes: cambia muy despacio.
        // Y en un pecio clavado, casi nunca.
        // En lo hondo el mar que tiene encima no cambia de altura.
        boolean deep = sunk && sim.brickSea.length > 0 && sim.brickSea[0] > maxY + 10;
        int most = mired || mire != null && mire.stopped() ? 300 : deep ? 1200 : 6000, count = all ? l.brickCount : Math.min(l.brickCount, most);
        for (int k = 0; k < count; k++) {
            if (brickCursor >= l.brickCount) brickCursor = 0;
            int b = brickCursor++;
            pose.transformPosition(tmp.set(l.ox + l.bx[b], l.oy + l.by[b], l.oz + l.bz[b]));
            sim.brickSea[b] = sea.at(level, tmp.x, tmp.z, minY, maxY, now).height;
        }
        if (all || most == 6000 || now % (deep && most > 300 ? 8 : 20) == 0) for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) {
            pose.transformPosition(tmp.set(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            sim.openingSea[o] = sea.at(level, tmp.x, tmp.z, minY, maxY, now).height;
        }
        if (ShipManager.ownBuoyancy()) {
            SolidBricks s = l.solids;
            count = all ? s.count : Math.min(s.count, most);
            for (int k = 0; k < count; k++) {
                if (solidCursor >= s.count) solidCursor = 0;
                int b = solidCursor++;
                pose.transformPosition(tmp.set(l.ox + s.x[b], l.oy + s.y[b], l.oz + s.z[b]));
                SeaMap.Column c = sea.at(level, tmp.x, tmp.z, minY, maxY, now);
                sim.solidTop[b] = c.top;
                sim.solidFloor[b] = c.floor;
            }
        }
        sea.purge(now);
        // Si va cayendo hacia el agua no puede enterarse diez ticks tarde.
        if (all || now % 10 == 0 || !anySea && pre.y < -3) {
            anySea = false;
            for (double h : sim.brickSea) {
                if (h > SeaMap.DRY / 2) {
                    anySea = true;
                    break;
                }
            }
            for (int b = 0; b < sim.solidTop.length && !anySea; b++) anySea = sim.solidTop[b] > SeaMap.DRY / 2;
        }
    }

    /** Lo que se llena de agua de un compartimento, del total que mide: entre 0.8 y 0.95 segun lo que lleve dentro. */
    private static final double PERMEABILITY = 0.85;

    /** Un casco de madera maciza flotaria aun inundado; en la realidad se empapa y lleva lastre, asi que gana peso con el agua. */
    private void updateFloodWeight() {
        floodWeight = WATER_WEIGHT;
        if (!Config.CASCO_SE_EMPAPA.get()) return;
        double capacity = sim.layout.totalRoomCells();
        double gravity = DimensionPhysicsData.getGravity(level).length();
        double missing = Config.DENSIDAD_HUNDIDO.get() * WATER_WEIGHT * solidVolume - gravity * body.getMassTracker().getMass();
        if (missing > 0 && capacity > 0) floodWeight += Math.min(1.5 * WATER_WEIGHT, missing / capacity);
        if (!isMetal() || capacity <= 0) return;
        // En un barco de acero de verdad las cubiertas y los mamparos abultan centimetros, no un bloque: un compartimento inundado pierde el 85 por ciento de todo lo que mide (la permeabilidad
        // que se usa en los calculos de averias), y no solo lo que queda hueco entre bloque y bloque. Ya bajo el agua, pesa lo de siempre.
        double real = WATER_WEIGHT * Math.min(2.5, PERMEABILITY * (capacity + solidVolume) / capacity), under = Math.max(0, Math.min(1, (sim.wetSolids / Math.max(1, solidVolume) - 0.75) / 0.2));
        floodWeight = Math.max(floodWeight, real + (floodWeight - real) * under);
    }

    void physicsTick(SubLevelPhysicsSystem system, double dt) {
        if (splitting != null) {
            tracked = false;
            // A un pecio clavado se le puede soltar un trozo, pero el no se mueve.
            splitting.physics(system, dt, locked || mired);
            return;
        }
        if (locked || waiting() || body.isRemoved()) {
            tracked = false;
            return;
        }
        MassData mass = body.getMassTracker();
        if (mass == null || mass.isInvalid()) return;
        RigidBodyHandle handle = system.getPhysicsHandle(body);
        if (tracked) measureLoss(handle, mass);
        // Un pecio dormido repite el ultimo empuje sin volver a calcularlo.
        if (mire != null && mire.touched() && moulding != null && moulding.steer(handle, dt, DimensionPhysicsData.getGravity(level))) {
            lastStep = dt;
            handle.getLinearVelocity(pre).fma(dt, DimensionPhysicsData.getGravity(level));
            handle.getAngularVelocity(preSpin);
            tracked = false;
            return;
        }
        if (perch != null || mire != null && mire.stopped() || mire == null && !mired && !Double.isNaN(embedded)) anchor(handle, mass, dt);
        else if (mired) {
            // Solo se vuelve a mirar cuanto flota si algo ha cambiado: si alguien lo ha achicado y pesa menos que el agua, se suelta.
            boolean light = !asleep && !broken && sim != null && push(mass.getMass(), mass.getInertiaTensor(), mass.getCenterOfMass(), handle.getLinearVelocity(work), handle.getAngularVelocity(work2), dt)
                    && upthrust > 1.02 * weight();
            lightFor = light ? lightFor + 1 : 0;
            if (lightFor > 100) unbed("vuelve a flotar");
            else anchor(handle, mass, dt);
        } else if (asleep && impulse.isFinite() && torque.isFinite()) handle.applyLinearAndAngularImpulse(impulse, torque, false);
        else applyForces(handle, mass, dt);
        // Velocidad con la que entra en el calculo de choques de este paso.
        handle.getLinearVelocity(pre).fma(dt, DimensionPhysicsData.getGravity(level));
        handle.getAngularVelocity(preSpin);
        lastStep = dt;
        if (recentlyHurt() || inMud() || pre.lengthSquared() > 1e6) calm(handle);
        tracked = true;
    }

    /** Un palo o una chapa fina se cuela por la arena como un clavo: en cuanto lo tapa del todo, ahi se queda, o acabaria cayendo por debajo del mundo. */
    private boolean swallowed(long now) {
        if (now % 5 != 0 || mire == null || !mire.touched()) return false;
        BoundingBox3dc b = body.boundingBox();
        int x = (int) Math.floor((b.minX() + b.maxX()) / 2), z = (int) Math.floor((b.minZ() + b.maxZ()) / 2);
        return level.isLoaded(new BlockPos(x, 0, z)) && b.maxY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z) - 3;
    }

    /** Si cuando cayo se decidio que acabaria de costado o boca abajo. */
    boolean meantToCapsize() {
        return Math.abs(lean) > 0.9 || Math.abs(roll()) > 1.7;
    }

    /** Pasos que lleva temblando en el mismo sitio, atrapado entre otro casco y el fondo, y donde. */
    private int rattled;
    private final Vector3d rattledAt = new Vector3d(Double.NaN);

    private long hurtUntil;

    /** Apunta que el casco acaba de recibir un golpe o de partirse. */
    void hurt() {
        hurtUntil = level.getGameTime() + 400;
    }

    boolean recentlyHurt() {
        return level.getGameTime() < hurtUntil;
    }

    private double lastStep;

    /** Dos piezas encajadas pueden empujarse con una fuerza absurda: ningun trozo de barco gira ni sale volando asi. */
    private void calm(RigidBodyHandle handle) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        double reach = 0.5 * Math.max(box.maxX() - box.minX() + 1, Math.max(box.maxY() - box.minY() + 1, box.maxZ() - box.minZ() + 1));
        boolean held = mired || stuck, moored = mired || perch != null || mire != null && mire.stopped();
        // El peso no se nota entero dentro de un paso: lo que de verdad se va a mover sale de quitarle la parte que llega tarde. Si se frenara contando el peso entero, el casco
        // subiria diez centimetros por segundo y acabaria saliendose de su propia huella.
        Vector3d late = new Vector3d(DimensionPhysicsData.getGravity(level)).mul(lastStep * (Mire.EVEN - 1));
        if (!mired && stuck && pre.length() > 9) {
            Vector3dc here = body.logicalPose().position();
            if (!(here.distance(rattledAt) < 3)) {
                rattledAt.set(here);
                rattled = 0;
            }
            rattled++;
        }
        double turn = preSpin.length(), most = Math.max(mired ? 0.15 : 0, (held ? 5 : 25) / Math.max(1, reach)), speed = pre.length(), top = held ? 9 : 60;
        if (moored) {
            // Lo sujeta el barro: aqui solo se le quita un empujon imposible.
            speed = late.add(pre).length();
            if (speed < 1.5 && turn * reach < 1.5) return;
            Vector3d stop = speed < 1.5 ? new Vector3d() : late.negate(new Vector3d()), stay = new Vector3d(preSpin).negate();
            if (!stop.isFinite() || !stay.isFinite()) return;
            handle.addLinearAndAngularVelocity(stop, stay);
            pre.add(stop);
            preSpin.zero();
            return;
        }
        if (mire != null && mire.touched()) {
            // Clavado en el fondo solo puede ir a menos, y nunca hacia arriba.
            double limit = mire.limit();
            top = Math.min(top + 6, limit + 0.02);
            most = Math.min(most, (0.8 * limit + 0.01) / Math.max(1, reach));
            late.add(pre);
            if (late.y > 0.05) {
                Vector3d down = new Vector3d(0, -late.y, 0);
                late.y = 0;
                handle.addLinearAndAngularVelocity(down, new Vector3d());
                pre.add(down);
            }
            speed = late.length();
        } else late.set(pre);
        if (!(turn > most) && !(speed > top)) return;
        if (held && age % 20 == 0 && (speed > 3 || turn * reach > 3)) Hundimiento.LOG.info("[barro] {} iba a {} m/s y giraba a {} m/s clavado en el fondo: se frena", body.getUniqueId(), Math.round(10 * speed) / 10.0, Math.round(10 * turn * reach) / 10.0);
        // Un pecio ya clavado no va a ninguna parte: se para del todo, y no solo hasta el tope.
        Vector3d slow = speed > top ? new Vector3d(late).mul(mired ? -1 : top / speed - 1) : new Vector3d();
        Vector3d still = turn > most ? new Vector3d(preSpin).mul(mired ? -1 : most / turn - 1) : new Vector3d();
        if (!slow.isFinite() || !still.isFinite()) return;
        handle.addLinearAndAngularVelocity(slow, still);
        pre.add(slow);
        preSpin.add(still);
    }

    private final Vector3d lastPosition = new Vector3d();
    private final Quaterniond lastTurn = new Quaterniond();

    /**
     * Un cuerpo en una posicion imposible hace que Sable recorra una zona infinita y el juego se quede colgado sin guardar. Si
     * ocurre, vuelve quieto a su ultimo sitio; y si ni asi, se retira.
     */
    private boolean sane() {
        Vector3dc p = body.logicalPose().position();
        if (p.isFinite() && body.logicalPose().orientation().isFinite() && Math.abs(p.x()) < 3e7 && Math.abs(p.z()) < 3e7 && Math.abs(p.y()) < 1e5) {
            lastPosition.set(p);
            lastTurn.set(body.logicalPose().orientation());
            return true;
        }
        SubLevelPhysicsSystem system = SubLevelPhysicsSystem.require(level);
        RigidBodyHandle handle = system.getPhysicsHandle(body);
        Vector3d v = handle.getLinearVelocity(new Vector3d()).negate(), w = handle.getAngularVelocity(new Vector3d()).negate();
        Hundimiento.LOG.warn("El barco {} estaba en una posicion imposible y vuelve a su ultimo sitio", body.getUniqueId());
        if (v.isFinite() && w.isFinite() && age > 1) {
            system.getPipeline().teleport(body, lastPosition, lastTurn);
            handle.addLinearAndAngularVelocity(v, w);
            return true;
        }
        body.markRemoved();
        return false;
    }

    /** Hasta que punto lo sostiene el agua, de 0 a 1. */
    private double buoyed;

    /** Que parte de su lana frena como la tela de un globo: toda en el aire, nada si es un barco y esta en el agua. */
    public double sailcloth() {
        return sim == null || !Config.NAVEGACION.get() ? 1 : 1 - buoyed;
    }

    private void applyForces(RigidBodyHandle handle, MassData mass, double dt) {
        if (sim == null) {
            holdUntilReady(handle, mass, dt);
            return;
        }
        handle.getLinearVelocity(work);
        handle.getAngularVelocity(work2);
        if (!push(mass.getMass(), mass.getInertiaTensor(), mass.getCenterOfMass(), work, work2, dt)) return;
        if (!partings.isEmpty()) partings.removeIf(p -> p.push(this, mass.getMass(), dt, impulse));
        // Despierta el cuerpo solo si el empuje ha cambiado; un barco en calma puede dormirse.
        // Cuenta el empuje de verdad, con lo que se va empapando: si no, medio barco dormido en aguas tranquilas no se hundiria nunca.
        // El motor de fisicas duerme lo que se mueve despacio: algo que pesa mas que su empuje no puede dormirse a media agua.
        double weight = DimensionPhysicsData.getGravity(level).length() * mass.getMass();
        boolean heavy = upthrust < 0.995 * weight;
        // Un pecio ya acostado no se despierta por los cambios minimos del agua: se queda quieto de verdad.
        boolean wake = stuck || (sunk || heavy && anySea) && (still < 150 || landings == 0) || Math.abs(upthrust - lastLift) > (bedded ? 0.05 * weight : 1e-3 * (Math.abs(lastLift) + 1));
        if (helm.running()) wake = true;
        if (wake) lastLift = upthrust;
        handle.applyLinearAndAngularImpulse(impulse, torque, wake);
    }

    /** Solo para las pruebas: lo que se mueve y lo que lo frena, en ejes del barco. */
    public String motionReport() {
        return String.format(java.util.Locale.ROOT, "empuje %.2f del peso, macizo mojado %.2f, v %.2f %.2f %.2f, impulso %.1f %.1f %.1f, freno %.0f %.0f %.0f, mojados %.0f, desplaza %.0f, eslora %.0f manga %.0f afinado %.2f, caida %.2f, despierto %s",
                upthrust / Math.max(1, weight()), sim.wetSolids / Math.max(1, simVolume), linear.x, linear.y, linear.z, impulse.x, impulse.y, impulse.z, sim.dragX, sim.dragY, sim.dragZ, sim.wetBlocks, sim.displaced, hullLength, hullBeam, slender, fall, !asleep);
    }

    /** Solo para las pruebas: agua, nivel y presion del aire de las salas grandes. */
    public String roomReport() {
        StringBuilder b = new StringBuilder("mar a ").append(Math.round(10 * seaHeight()) / 10.0).append(':');
        for (int r = 1; r <= sim.layout.roomCount; r++) {
            if (sim.capacity(r) < 100) continue;
            b.append(String.format(java.util.Locale.ROOT, " %d %.0f/%.0f nivel %.1f presion %.2f%s reserva %.0f;", r, sim.water[r], sim.capacity(r), sim.level[r], sim.gauge[r], sim.vented[r] ? " abierta" : "", sim.reserve[r] / FloodSim.ATM));
        }
        HullLayout l = sim.layout;
        for (int o = 0; o < l.openingCount; o++) {
            if (l.oa[o] == 0 && l.area[o] > 30 || l.oa[o] != 0 && Math.abs(sim.flow[o]) < 3) continue;
            b.append(String.format(java.util.Locale.ROOT, " hueco %d-%d de %.0f m2 a %.1f, mar %.1f, pasan %.1f;", l.oa[o], l.ob[o], l.area[o], sim.heightOf(l.px[o], l.py[o], l.pz[o]), sim.openingSea[o], sim.flow[o]));
        }
        return b.toString();
    }

    Vector3dc impulse() {
        return impulse;
    }

    Vector3dc torque() {
        return torque;
    }

    /**
     * Calcula el impulso y el giro que da el agua en un paso, en ejes del barco. Recibe la masa y el movimiento en lugar de leerlos
     * del cuerpo, porque un barco que se esta partiendo se mueve todavia como una sola pieza. Devuelve false si no hay nada que hacer.
     */
    boolean push(double mass, Matrix3dc inertia, Vector3dc com, Vector3dc velocity, Vector3dc spin, double dt) {
        boolean rooms = sim.layout.roomCount > 0, solids = ShipManager.ownBuoyancy();
        if (!rooms && !solids || !anySea && sim.totalWater() <= 0 && !strand.active()) return false;
        Pose3dc pose = body.logicalPose();
        updatePose(pose);
        updateWaves(pose);
        sim.computeForces(salt * WATER_WEIGHT, salt * floodWeight);

        HullLayout l = sim.layout;
        double cx = com.x() - l.ox, cy = com.y() - l.oy, cz = com.z() - l.oz;
        pose.orientation().transformInverse(linear.set(velocity));
        pose.orientation().transformInverse(angular.set(spin));
        sim.setMotion(linear.x, linear.y, linear.z, angular.x, angular.y, angular.z, cx, cy, cz);
        sim.fall = fall;
        if (solids) sim.addSolids(salt * WATER_WEIGHT, SOLID_DRAG, linear.x, linear.y, linear.z, angular.x, angular.y, angular.z, cx, cy, cz);
        buoyed = anySea && mass > 0 ? Math.min(1, 2 * Math.max(0, sim.lift) / (DimensionPhysicsData.getGravity(level).length() * mass)) : 0;
        if (sim.lift == 0 && sim.displaced == 0 && !strand.active()) return false;

        // Con todo el casco bajo el agua y mas peso que empuje deja de ser un barco: cae cada vez mas deprisa hasta su velocidad limite.
        double weight = DimensionPhysicsData.getGravity(level).length() * mass;
        // Un trozo suelto de madera se va empapando y acaba en el fondo, y medio barco tambien: ninguno se queda flotando para siempre.
        double lift = sim.lift;
        // Un tubo de chapa abierto por los dos lados se va a pique enseguida.
        if (tower) lift = Math.min(lift, 0.5 * weight);
        boolean scrap = scrap();
        // El que se suelta de un pecio ya en el fondo sale tan empapado como el: madera seca no le queda.
        boolean drenched = piece && landings > 0;
        soaking = (scrap || broken || awash || drenched) && anySea;
        if (drenched && anySea) soaked = 1;
        if (soaking) {
            // Medio barco de acero con las salas llenas no tiene nada que lo sostenga: en unos segundos pesa bajo el agua como el hierro que es, y cuelga de la otra mitad.
            boolean iron = broken && !scrap && !tower && isMetal() && sim.totalWater() > 0.9 * sim.layout.totalRoomCells();
            soaked = Math.min(1, soaked + dt / (tower ? 12 : iron ? 10 : scrap ? 40 : 150));
            lift = Math.min(lift, weight * (1.3 - (iron ? 0.85 : 0.45) * soaked));
        } else if (soaked > 0) soaked = Math.max(0, soaked - dt / 60);
        // Ya en el fondo pesa como un pecio de verdad, que el agua apenas sostiene: si ha quedado de pie, se tumba.
        boolean aground = landings > 0 && fall > 0.5;
        if (aground) lift = Math.min(lift, 0.5 * weight);
        // Medio barco, con la rotura abierta de par en par, no se queda asomando la punta: se lanza al fondo un poco antes.
        boolean falling = solids && sim.wetSolids > (broken ? 0.88 : 0.97) * simVolume && lift < weight;
        fall = Math.max(0, Math.min(0.97, fall + (falling ? dt / 2 : -dt)));
        sunk = solids && sim.wetSolids > (sunk ? 0.85 : 0.95) * simVolume && lift < weight * (sunk ? 1.02 : 1);
        // Donde no hay agua para taparlo, un barco lleno que descansa en el fondo es un pecio igual, aunque asome media obra muerta.
        if (level.getGameTime() % 10 == 0) stranded = beached(lift, weight);
        if (stranded) {
            sunk = true;
            fall = Math.max(fall, Math.min(0.9, fall + 1.5 * dt));
        }
        upthrust = lift;
        if (mire != null && mire.touched() && (stuck || sunk && anySea)) {
            // Ya clavado, parte del casco esta metido en la arena y no en el agua: sus empujes y sus giros dejan de significar nada. Manda su peso.
            stuck = sunk = true;
            fall = Math.max(fall, 0.9);
            upthrust = Math.min(lift, 0.5 * weight);
            impulse.set(up).mul(0.35 * weight * dt).fma(-Math.min(0.2, 0.8 * dt) * mass, linear);
            inertia.transform(angular, tmp);
            torque.set(tmp).mul(-Math.min(0.2, 1.5 * dt));
            if (tipping != null) tipOver(weight, dt);
            mire.hold(true, mass, inertia, com, up, linear, angular, weight * dt, impulse, torque, dt);
            return impulse.isFinite() && torque.isFinite();
        }
        stuck = false;
        impulse.set(up).mul(lift * dt);
        double keel = weight * (1 - fall);
        // Hundido, lo pesado de un barco sigue abajo: tiende a caer derecho.
        double low = solids && fall > 0 && !tower ? (aground ? 0.3 : 1) * fall * weight * Math.min(1.5, 0.012 * Math.max(l.nx, l.nz) + 0.02 * Math.min(l.nx, l.nz)) : 0;
        // Lo que decide al hundirse no cambia en el fondo: solo se olvida si lo reflotan.
        if (fall <= 0 && !flooding()) lean = Double.NaN;
        else if (fall > 0.3 && Double.isNaN(lean) && hung == 0 && landings == 0 && !scrap) poise();
        // En el fondo descansa sobre la cara que tenga mas cerca: la quilla, un costado o la cubierta.
        if (aground && !Double.isNaN(lean)) lean = Math.round(roll() / (Math.PI / 2)) * (Math.PI / 2);
        double tilt = Double.isNaN(lean) ? 0 : lean, across = low * Math.sin(tilt);
        low *= Math.cos(tilt);
        // La madera casi flota y mantendria el pecio de pie sobre su extremo mas pesado; a un casco inundado de verdad apenas le pasa.
        double hold = solids ? 1 - (aground ? 0.97 : 0.85) * fall : 1;
        // Si el empuje esta recortado, su giro se recorta igual: si no, un casco posado y ligero acabaria volcando poco a poco.
        if (sim.lift > lift && sim.lift > 0) hold *= Math.max(0, lift) / sim.lift;
        torque.set((sim.momentX - sim.lift * cx) * hold - keel * ballast[0] + (sim.alongX ? 0 : across), (sim.momentY - sim.lift * cy) * hold - keel * ballast[1] + low,
                (sim.momentZ - sim.lift * cz) * hold - keel * ballast[2] + (sim.alongX ? across : 0));
        torque.cross(up).mul(dt);
        if (tipping != null) tipOver(weight, dt);
        if (aground && !bedded && ashore < 1200) topple(weight, dt);
        if (solids && fall > 0.05) planing(dt);
        if (solids) sail(mass, weight, cx, cy, cz, dt);
        if (solids && fall < 0.5 && !aground) helm.push(mass, weight, inertia, cx, cy, cz, linear, angular, up, dt, v -> resistance(v, mass, weight), impulse, torque);
        if (solids && fall < 0.05 && !aground) groundswell(pose, dt);
        double cradle = born < 0 || !solids ? 0 : 1 - (level.getGameTime() - born) / 240.0;
        if (cradle > 0) {
            // Recien montado entra en el agua despacio, como en una botadura, en lugar de saltar y quedarse tumbado.
            impulse.fma(-Math.min(0.4, 2.5 * cradle * dt) * mass * linear.dot(up), up);
            inertia.transform(angular, tmp);
            torque.fma(-Math.min(0.4, 5 * cradle * dt), tmp);
        }
        if (mire == null && (mud > 0 || landing != null)) {
            // El fondo lo frena mientras se arruga.
            double grip = Math.min(0.5, 3.5 * dt);
            impulse.fma(-grip * mass, linear);
            inertia.transform(angular, tmp);
            torque.fma(-Math.min(0.3, 0.6 * dt), tmp);
        }
        if (solids) {
            // El freno nunca puede invertir el movimiento en un solo paso.
            double most = (SOLID_DRAG * (1 - fall) + fall * sim.strongestForm() * (linear.length() + angular.length() * Math.max(sim.layout.nx, sim.layout.nz) / 2.0)) * simVolume * dt / mass;
            double k = most > 0.5 ? 0.5 / most * dt : dt;
            impulse.add(sim.dragX * k, sim.dragY * k, sim.dragZ * k);
            torque.add(sim.dragTorqueX * k, sim.dragTorqueY * k, sim.dragTorqueZ * k);
        }

        // Freno del casco: fuerte en vertical por las olas que levanta, suave al avanzar.
        double damping = Config.AMORTIGUACION.get() * (1 - 0.8 * fall);
        if (sim.displaced > 0 && damping > 0) {
            double waterMass = sim.displaced * 0.95;
            double vertical = linear.dot(up);
            double limit = 0.25 * mass;
            double kv = Math.min(limit, damping * 0.35 * waterMass * dt), kh = Math.min(limit, damping * 0.004 * waterMass * dt);
            impulse.fma(-kh, linear).fma(-(kv - kh) * vertical, up);
            double kr = Math.min(0.25, damping * 0.15 * Math.min(1.5, waterMass / mass) * dt);
            inertia.transform(angular, tmp);
            torque.fma(-kr, tmp);
        }
        strand.push(pose, mass, weight, inertia, cx, cy, cz, l.ox, l.oy, l.oz, linear, angular, up, dt, impulse, torque);
        if (fall > 0.02 && !aground && hung == 0 && solids && !tower) plunge(mass, inertia, weight, dt);
        if (mire != null) mire.hold(false, mass, inertia, com, up, linear, angular, weight * dt, impulse, torque, dt);
        return impulse.isFinite() && torque.isFinite();
    }

    private double[] shape;
    private double heavy = Double.NaN, nod;
    private @Nullable HullGrid heavyOf;
    private long shapeAt = Long.MIN_VALUE;

    /**
     * La caida de un barco hundido, a la velocidad de los de verdad. Pesa bajo el agua lo que un barco de acero de su tamano, arranca con la inercia del
     * agua que lleva dentro y la que arrastra, y lo frena la forma del casco: uno pequeno baja a unos cinco metros por segundo y un transatlantico a mas de
     * diez, como se calcula que cayo el Titanic. Todo se reparte entre lo que pesa en el juego y lo que habria que mover, para que los choques no cambien.
     */
    private void plunge(double mass, Matrix3dc inertia, double weight, double dt) {
        long now = level.getGameTime();
        if (shape == null || now - shapeAt > 200) {
            shape = Mire.shape(grid, up);
            shapeAt = now;
            if (heavyOf != grid) {
                heavyOf = grid;
                heavy = slender > 0 && grid.solid.length < 4_000_000 ? com.leorivdia.hundimiento.core.Mould.heavy(Moulding.copy(this, grid), sim.alongX) : Double.NaN;
            }
        }
        double area = shape[0], height = shape[1], load = com.leorivdia.hundimiento.core.Soil.load(height, mass / (area * height)) * area;
        double part = Math.min(1, mass / (area * height * com.leorivdia.hundimiento.core.Soil.MOVING)) * dt, mix = Math.min(1, fall / 0.9);
        Vector3d push = new Vector3d(sim.dragX, sim.dragY, sim.dragZ).fma(-load, up).mul(part).fma(weight * dt, up);
        push.fma(DimensionPhysicsData.getUniversalDrag(level) * mass * dt, linear);
        SolidBricks s = sim.layout.solids;
        double x = s.maxX - s.minX + 1, y = s.maxY - s.minY + 1, z = s.maxZ - s.minZ + 1, lever = load * Math.min(1.5, 0.012 * Math.max(sim.layout.nx, sim.layout.nz) + 0.02 * Math.min(sim.layout.nx, sim.layout.nz));
        double tilt = Double.isNaN(lean) ? 0 : lean, across = lever * Math.sin(tilt);
        Vector3d turn = new Vector3d(sim.alongX ? 0 : across, lever * Math.cos(tilt), sim.alongX ? across : 0).cross(up);
        // El agua que arrastra lo va atravesando hasta que baja de plano (momento de Munk).
        double water = WATER_WEIGHT / DimensionPhysicsData.getGravity(level).length() * (simVolume + roomVolume);
        double ax = 0.9 * (y + z) / (y + z + 2 * x), ay = 0.9 * (x + z) / (x + z + 2 * y), az = 0.9 * (x + y) / (x + y + 2 * z);
        Vector3d munk = linear.cross(tmp.set(ax * linear.x, ay * linear.y, az * linear.z).mul(water), new Vector3d());
        // De costado no cuenta, igual que en planing: la seccion de un casco es casi tan ancha como alta, y los palos y las chimeneas no son casco. Contandolo, los pecios bajaban medio tumbados.
        if (slender > 0) {
            if (sim.alongX) munk.x = 0;
            else munk.z = 0;
        }
        turn.fma(-1.5, munk);
        turn.add(sim.dragTorqueX, sim.dragTorqueY, sim.dragTorqueZ);
        // Lo que pesa bajo el agua no cae en el centro de lo que pesan los bloques: si la parte maciza queda hacia una punta, esa punta va delante.
        if (!Double.isNaN(heavy)) {
            double off = heavy - (sim.alongX ? body.getMassTracker().getCenterOfMass().x() - sim.layout.ox : body.getMassTracker().getCenterOfMass().z() - sim.layout.oz);
            turn.fma(-load, (sim.alongX ? tmp.set(off, 0, 0) : tmp.set(0, 0, off)).cross(up));
        }
        double length = sim.alongX ? x : z, speed = linear.length();
        if (slender > 0) {
            // En los ensayos con modelos, las dos mitades del Titanic bajaban cabeceando: pican, se enderezan, se paran y vuelven a picar. Sale del agua que se desprende de la popa y de la proa
            // por turnos. Cada cuanto lo dice el numero de Strouhal (0,12 por la manga); la fuerza esta ajustada para que el vaiven sea de unos diez grados, como en esos ensayos.
            nod += dt * 2 * Math.PI * 0.12 * speed / Math.max(4, Math.min(x, z)) * (1 + 0.5 * level.random.nextGaussian());
            double heave = 0.1 * 0.5 * WATER_WEIGHT / DimensionPhysicsData.getGravity(level).length() * speed * speed * area * length * Math.sin(nod + body.getUniqueId().hashCode());
            if (sim.alongX) turn.z += heave;
            else turn.x += heave;
            // Para cabecear hay que mover tambien toda el agua de los lados: pesa mas que al girar sobre la quilla.
            if (sim.alongX) turn.z /= 1.6;
            else turn.x /= 1.6;
        }
        turn.mul(part);
        inertia.transform(angular, tmp);
        // Contra el balanceo y el giro frenan los costados y las casetas; el cabeceo ya lo frena lo que tiene que apartar cada punta.
        double calm = Math.min(0.2, 0.3 * dt), still = slender > 0 ? Math.min(0.2, 0.05 * dt) : calm;
        turn.sub(tmp.x * (sim.alongX ? calm : still), tmp.y * calm, tmp.z * (sim.alongX ? still : calm));
        // Medio barco que baja con la rotura por delante no corta el agua: va dando vueltas, como la popa del Titanic.
        if (!breaks.isEmpty() && fall > 0.8 && partings.isEmpty() && body.boundingBox().maxY() < seaHeight() - 8) {
            double want = (body.getUniqueId().hashCode() & 1) == 0 ? 0.09 : -0.09, spin = angular.dot(up);
            want *= Math.min(1, linear.length() / 6);
            inertia.transform(tmp.set(up).mul(want - spin), tmp);
            turn.fma(Math.min(0.1, 0.4 * dt), tmp);
        }
        impulse.lerp(push, mix);
        torque.lerp(turn, mix);
    }

    // ---------------------------------------------------------------- en el barro

    /** Si el fondo blando lo sujeta el mod y no el motor de fisicas. */
    /** Si la arena no es una pared para el: esta metido en ella, hundido o varado. */
    boolean throughSand() {
        return inMud() || strand.active();
    }

    /** Embarrancado a flote en arena o barro. */
    private final Strand strand;
    /** El timon y las maquinas, si lleva. */
    final Helm helm;

    /** Eslora del casco. */
    double hull() {
        return hullLength;
    }

    /** Si lleva un motor de Create en marcha, que no necesita vapor. */
    boolean motorised() {
        return power.motorised();
    }

    /** Un aviso a todos los que estan a bordo o al lado. */
    void shout(String key) {
        BoundingBox3dc box = body.boundingBox();
        for (ServerPlayer player : level.players()) {
            if (player.getX() < box.minX() - 8 || player.getX() > box.maxX() + 8 || player.getY() < box.minY() - 8 || player.getY() > box.maxY() + 8 || player.getZ() < box.minZ() - 8 || player.getZ() > box.maxZ() + 8) continue;
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key).withStyle(net.minecraft.ChatFormatting.RED), true);
        }
    }

    /** Si se ha quedado sin energia. */
    boolean dark() {
        return power.isDark();
    }

    /** Lo que frena el agua al casco a esa velocidad por derecho, con las mismas cuentas que sail. */
    private double resistance(double v, double mass, double weight) {
        double wave = Math.pow(Math.abs(v) / Math.sqrt(9.81 * hullLength) / 0.32, 6), draft = Math.max(0, sim.lift) / (WATER_WEIGHT * 0.8 * hullLength * hullBeam);
        double water = 0.5 * WATER_WEIGHT / (weight / mass), rub = water * (0.004 * hullLength * (hullBeam + 2 * draft) + 0.15 * hullBeam * draft) * Math.abs(v);
        double full = SOLID_DRAG * (1 - fall) * sim.wetBlocks, thick = full + buoyed * DimensionPhysicsData.getUniversalDrag(level) * mass;
        double all = Config.NAVEGACION.get() ? slender * Math.min(full, mass / 150 + rub * (1 + wave)) + (1 - slender) * thick : thick;
        return (all + Config.AMORTIGUACION.get() * 0.004 * sim.displaced * 0.95) * Math.abs(v);
    }

    public boolean stranded() {
        return strand.active();
    }

    boolean inMud() {
        return mire != null || mired || !Double.isNaN(embedded) || piece && age < 40;
    }

    double weight() {
        return DimensionPhysicsData.getGravity(level).length() * body.getMassTracker().getMass();
    }

    /** Cuanto se mueven sus extremos por lo que gira, en m/s. */
    double spinning() {
        BoundingBox3dc box = body.boundingBox();
        return SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).getAngularVelocity(new Vector3d()).length() * 0.5 * Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ());
    }

    /** Si es un casco que se va a pique y tiene el fondo cerca. */
    private boolean nearSoil() {
        if (Config.DEFORMACION.get() <= 0 || !Config.ROMPE_TERRENO.get() || sim == null || locked || !(tower || !scrap() && (flooding() || broken) && anySea)) return false;
        BoundingBox3dc box = body.boundingBox();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 9; k++) {
            int x = (int) Math.floor(box.minX() + 0.5 * (k % 3) * (box.maxX() - box.minX())), z = (int) Math.floor(box.minZ() + 0.5 * (k / 3) * (box.maxZ() - box.minZ()));
            if (level.isLoaded(at.set(x, 0, z)) && box.minY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z) + 14) return true;
        }
        return false;
    }

    /** El casco empieza a clavarse en el fondo. */
    void sink() {
        Vector3d v = motion();
        double speed = Math.max(-v.y, 0.4 * v.length());
        boolean first = landings == 0;
        landings = Math.min(6, landings + 1);
        hurt();
        if (tower || !first && speed < 1 || landing != null || splitting != null) return;
        if (first) cast(v, Math.max(speed, 1.6));
        if (bend == null && first && !Config.ARMAZON.get()) {
            bend = Bend.plan(this, sim.alongX, pitch(), Config.DEFORMACION.get());
            if (bend != null) Hundimiento.LOG.info("El casco {} se clava de punta con {} grados y puede doblarse", body.getUniqueId(), Math.round(Math.toDegrees(pitch())));
        }
        speed = Math.max(speed, 1.6);
        landing = Landing.plan(this, v, speed, 0.5 * body.getMassTracker().getMass() * speed * speed, true);
        pinned = !sunk && breaks.isEmpty();
    }

    /** Empieza a calcular lo que el golpe le hace al casco. Como mucho dos veces: lo que viene despues ya es solo asentarse. */
    private void cast(Vector3dc v, double speed) {
        if (moulding != null && !moulding.going()) {
            if (moulding.fits(speed, 0)) {
                moulding.touch();
                moulded++;
                return;
            }
            // No ha llegado como se esperaba: se cuenta otra vez.
            moulding.drop();
            moulding = null;
        }
        if (moulding != null || moulded >= 2 || moulded == 1 && speed < 4 || tower || splitting != null || scan != null || !Config.ARMAZON.get() || Config.DEFORMACION.get() <= 0) return;
        moulding = Moulding.start(this, new Vector3d(v), speed, 0);
        if (moulding == null) return;
        moulding.touch();
        moulded++;
    }

    /** Mientras cae se mira cuanto le queda: el golpe se empieza a calcular antes, para que al tocar el fondo se le vea arrugarse sin esperar. */
    private void foresee() {
        if (moulding != null && moulding.going() || moulding == null && masts.pending()) return;
        // Mientras se suelta una chimenea o se vuelve a mirar el casco, el calculo sigue: si despues ya no es el mismo barco, se vera.
        if (moulding != null && (splitting != null || scan != null || grid == null || sim == null)) return;
        if (!sunk || landings > 0 || moulded > 0 || tower || splitting != null || scan != null || grid == null || sim == null || backbone.breaking() || !Config.ARMAZON.get() || Config.DEFORMACION.get() <= 0) return;
        Vector3d v = motion();
        double speed = v.length();
        if (v.y > -1.2) return;
        SolidBricks s = sim.layout.solids;
        HullLayout l = sim.layout;
        SeaFloor floor = SeaFloor.of(level);
        double gap = 1e9;
        Vector3d p = new Vector3d();
        for (int c = 0; c < 8; c++) {
            body.logicalPose().transformPosition(p.set(l.ox + ((c & 1) == 0 ? s.minX : s.maxX + 1), l.oy + ((c & 2) == 0 ? s.minY : s.maxY + 1), l.oz + ((c & 4) == 0 ? s.minZ : s.maxZ + 1)));
            double top = floor.silt.top((int) Math.floor(p.x), (int) Math.floor(p.z));
            if (!Double.isNaN(top)) gap = Math.min(gap, p.y - top);
        }
        double left = gap / -v.y;
        // Con tiempo de sobra se espera a que coja su velocidad de caida: con esa es con la que va a llegar.
        boolean steady = speed < 1.08 * lastFall;
        // Si todavia va a mas, se cuenta con la velocidad a la que llegara y no con la de ahora: si no, habria que tirar el calculo y empezar otra vez a mitad de camino.
        double soon = speed > 1.01 * lastFall && left > 6 ? Math.max(speed, Math.min(14, 1.5 * speed)) : speed;
        lastFall = speed;
        if (moulding != null) {
            if (moulding.fits(speed, Math.max(0, left))) return;
            moulding.drop();
            moulding = null;
            return;
        }
        if (left < 0.3 || left > Moulding.lead((int) simVolume) || !steady && left > 10) return;
        moulding = Moulding.start(this, v.mul(soon / speed), soon, left * speed / soon);
    }

    /** Si ahora mismo lo mueve el calculo del golpe. */
    boolean led() {
        return moulding != null && moulding.leads();
    }

    /** Si se le puede tocar el casco sin estropear el calculo de un golpe que ya viene. */
    boolean free() {
        return moulding == null && moulded == 0 && splitting == null && scan == null && grid != null;
    }

    List<List<BlockPos>> stacks() {
        return masts.stacks();
    }

    List<Stoop.Lain> lain() {
        return masts.lain;
    }

    boolean isStooping() {
        return masts.stooping();
    }

    /** Trozos que el golpe ha dejado sin tocar el casco, a falta de ver si se sostienen. */
    private final java.util.ArrayDeque<List<BlockPos>> loose = new java.util.ArrayDeque<>();

    void loosen(List<BlockPos> blocks) {
        loose.add(blocks);
    }

    /** Cada tick mira uno de esos trozos: el que no tiene nada debajo se suelta y cae. */
    private void shake() {
        List<BlockPos> blocks = new ArrayList<>(loose.poll());
        blocks.removeIf(p -> level.getBlockState(p).isAir());
        if (blocks.isEmpty() || leaves(blocks)) return;
        Hundimiento.LOG.info("Un trozo de {} bloques de {} se ha quedado en el aire: se suelta, de {} a {}, y es de {}", blocks.size(), body.getUniqueId(), blocks.getFirst().toShortString(), blocks.getLast().toShortString(), level.getBlockState(blocks.get(blocks.size() / 2)).getBlock());
        var bounds = java.util.Objects.requireNonNull(dev.ryanhcode.sable.companion.math.BoundingBox3i.from(blocks)).expand(1, 1, 1);
        ShipManager.onSplit(level, bounds, blocks);
        ServerSubLevel piece = dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level, blocks.getFirst(), blocks, bounds);
        if (piece.getSelfMassTracker().getCenterOfMass() == null || piece.getSelfMassTracker().getMass() <= 0) piece.markRemoved();
        dirty = true;
    }

    /** Si el golpe contra el fondo ya se ha contado entero. */
    boolean moulded() {
        return moulded > 0;
    }

    private long restedAt = Long.MIN_VALUE / 2;

    /**
     * Si un trozo que se separa ahora de este barco se queda clavado donde esta: el golpe lo ha dejado ya en su sitio, apoyado en la arena o en el resto del casco. Si no tiene nada
     * debajo, que caiga.
     */
    boolean leaves(java.util.Collection<BlockPos> blocks) {
        if (level.getGameTime() - restedAt > 400 || !(mired || mire != null && mire.stopped())) return false;
        java.util.Set<BlockPos> own = new java.util.HashSet<>(blocks);
        SeaFloor floor = SeaFloor.of(level);
        Vector3d p = new Vector3d();
        int held = 0, seen = 0, stride = Math.max(1, blocks.size() / 3000), k = 0;
        for (BlockPos b : blocks) {
            if (k++ % stride != 0) continue;
            seen++;
            body.logicalPose().transformPosition(p.set(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5));
            double top = floor.silt.top((int) Math.floor(p.x), (int) Math.floor(p.z));
            if (!Double.isNaN(top) && p.y - 1.4 < top) held++;
            else {
                body.logicalPose().transformPositionInverse(p.sub(0, 1.3, 0));
                BlockPos under = BlockPos.containing(p.x, p.y, p.z);
                if (!own.contains(under) && !own.contains(b.below()) && !level.getBlockState(under).isAir()) held++;
            }
        }
        return held > 0.02 * seen;
    }

    /** Lo que hay que apuntar en los datos de un trozo asi. */
    void pin(CompoundTag user) {
        CompoundTag data = user.getCompound(TAG);
        data.putBoolean("acostado", true);
        data.putBoolean("enterrado", true);
        data.putInt("posado", 1);
        data.putDouble("nivel", mired ? mudLevel : mire.level());
        data.putDouble("cresta", mired ? crest : mire.crest());
    }

    double volume() {
        return simVolume;
    }

    /** Lo deprisa que caia hace medio segundo. */
    private double lastFall;

    /** Si todavia se esta calculando el golpe. */
    public boolean isMoulding() {
        return moulding != null && moulding.going() || backbone.laying();
    }

    /** Inclinacion a lo largo, en radianes, sin signo. */
    private double pitch() {
        return Math.asin(Math.min(1, Math.abs(upAlong(sim.alongX))));
    }

    /** Lo derecho que esta: 1 con la cubierta hacia arriba y -1 boca abajo. */
    double upright() {
        return up.y;
    }

    void groan(float volume) {
        if (sim == null || sim.layout.solids.count == 0) return;
        Vector3d p = somewhere(level.random);
        boolean metal = isMetal();
        level.playSound(null, p.x, p.y, p.z, metal ? Sounds.GROAN : Sounds.WOOD_GROAN, net.minecraft.sounds.SoundSource.BLOCKS,
                volume, 0.85f + 0.25f * level.random.nextFloat());
    }

    private void rest() {
        if (bend != null && bend.degrees() > 0.2) Hundimiento.LOG.info("El pecio {} queda {}", body.getUniqueId(), bend);
        bedAt = new Vector3d(body.logicalPose().position());
        bedTurn.set(body.logicalPose().orientation());
        hurt();
    }

    /** Se ha quedado sin suelo, o lo estan sacando: deja de estar clavado. */
    private void unbed(String why) {
        Hundimiento.LOG.info("El pecio {} deja de estar clavado: {}; a {} bloques de donde se quedo, girado {}, {}", body.getUniqueId(), why, bedAt == null ? -1 : bedAt.distance(body.logicalPose().position()), turn(bedTurn, body.logicalPose().orientation()), Mire.report(this));
        lightFor = 0;
        // Sigue metido en la arena: hasta que se vuelva a mirar cuanto lo sujeta, no puede chocar con ella.
        if (mired) embedded = mudLevel;
        bedded = mired = asleep = false;
        bedAt = null;
        moored = null;
        firstHeld = Double.NaN;
        ashore = 0;
        still = 0;
    }

    private static final boolean WATCH = System.getProperty("hundimiento.prueba") != null;
    private int watched;

    /** Clavado en el barro no lo mueve nada: ni el agua ni su peso. */
    private void anchor(RigidBodyHandle handle, MassData mass, double dt) {
        Pose3dc pose = body.logicalPose();
        double pull = DimensionPhysicsData.getGravity(level).length() * mass.getMass() * dt;
        pose.orientation().transformInverse(tmp.set(0, 1, 0));
        handle.getLinearVelocity(work);
        handle.getAngularVelocity(work2);
        pose.orientation().transformInverse(work);
        pose.orientation().transformInverse(work2);
        impulse.set(tmp).mul(Mire.EVEN * pull).fma(-mass.getMass(), work);
        boolean spins = work2.lengthSquared() > 4e-4;
        if (spins) {
            handle.getAngularVelocity(torque).negate();
            handle.addLinearAndAngularVelocity(new Vector3d(), torque);
            torque.set(0);
        } else mass.getInertiaTensor().transform(work2, torque).negate();
        // Un punto fijo del casco marca el sitio: aunque algo lo empuje un poco, vuelve.
        if (moored == null) {
            mooredAt.set(pose.rotationPoint());
            moored = pose.transformPosition(new Vector3d(mooredAt));
            mooredTurn.set(pose.orientation());
        }
        pose.transformPosition(work.set(mooredAt));
        // Dormido para el motor de fisicas, los empujones no lo mueven: si su sitio se ha movido, porque el pecio en el que descansa sigue bajando, hay que despertarlo.
        boolean wake = work.distance(moored) > 0.05 || turn(mooredTurn, pose.orientation()) > 0.4;
        if (level.getGameTime() % 200 == 7 && (work.distance(moored) > 0.4 || turn(mooredTurn, pose.orientation()) > 2)) {
            StringBuilder near = new StringBuilder();
            for (Ship o : ShipManager.ships(level)) {
                if (o == this || o.body.isRemoved()) continue;
                BoundingBox3dc p = body.boundingBox(), q = o.body.boundingBox();
                if (q.minX() > p.maxX() || q.maxX() < p.minX() || q.minZ() > p.maxZ() || q.maxZ() < p.minZ() || q.minY() > p.maxY() || q.maxY() < p.minY()) continue;
                near.append(' ').append(o.body.getUniqueId().toString(), 0, 8).append(o.mired ? " clavado" : o.mire != null ? " hundiendose" : " suelto").append(' ').append(Math.round(o.body.getMassTracker().getMass()));
            }
            Hundimiento.LOG.info("[barro] {} se ha ido {} bloques y {} grados de su sitio, v {} giro {}, junto a:{}", body.getUniqueId(), Math.round(100 * work.distance(moored)) / 100.0, Math.round(10 * turn(mooredTurn, pose.orientation())) / 10.0,
                    Math.round(100 * handle.getLinearVelocity(new Vector3d()).length()) / 100.0, Math.round(1000 * handle.getAngularVelocity(new Vector3d()).length()) / 1000.0, near);
        }
        moored.sub(work, work).mul(0.1 / dt);
        if (work.length() > 0.4) work.normalize(0.4);
        pose.orientation().transformInverse(work);
        impulse.fma(mass.getMass(), work);
        // Y tampoco gira.
        Quaterniond back = pose.orientation().conjugate(new Quaterniond()).mul(mooredTurn);
        if (back.w < 0) back.set(-back.x, -back.y, -back.z, -back.w);
        work2.set(back.x, back.y, back.z).mul(2 * 0.1 / dt);
        if (work2.length() > 0.1) work2.normalize(0.1);
        mass.getInertiaTensor().transform(work2);
        torque.add(work2);
        if (WATCH && watched < 6 && (handle.getLinearVelocity(new Vector3d()).length() > 0.7 || handle.getAngularVelocity(new Vector3d()).length() > 0.4)) {
            watched++;
            Hundimiento.LOG.info("[clavado] {} tick {} v {} giro {} masa {} inercia {} empuje {} par {} lejos {} thin {} mired {} perch {} caja {}", body.getUniqueId().toString().substring(0, 8), age, handle.getLinearVelocity(new Vector3d()), handle.getAngularVelocity(new Vector3d()),
                    mass.getMass(), mass.getInertiaTensor().m11(), impulse, torque, pose.transformPosition(new Vector3d(mooredAt)).distance(moored), thin, mired, perch != null, java.util.Arrays.toString(touchable));
        }
        handle.applyLinearAndAngularImpulse(impulse, torque, wake);
    }

    // ---------------------------------------------------------------- navegar

    /** Eslora y manga del casco, y cuanto tiene de barco alargado, de 0 a 1: una balsa cuadrada no tiene proa ni quilla. */
    private double hullLength = 1, hullBeam = 1, slender;
    /** Cuando se termino de estudiar por primera vez un barco recien montado; -1 si ya existia. */
    private long born = -1;

    /**
     * Como se mueve un casco por el agua. De proa la corta: lo frenan el roce del agua por toda la chapa mojada, mas si esta sucia de algas, y la que
     * aparta con la proa, las dos con el cuadrado de la velocidad; por eso sin motor sigue avanzando varias esloras. Al acercarse a la velocidad que
     * le corresponde por su eslora levanta una ola que ya no puede adelantar y cada vez cuesta mas correr. Nunca frena mas que Sable. De costado, en cambio, la quilla no le deja resbalar: al girar va por donde apunta la proa, y como el agua empuja por debajo
     * del centro de masas, se tumba un poco hacia fuera de la curva. Solo cuenta el movimiento horizontal: hundirse no lo empuja hacia delante.
     */
    private void sail(double mass, double weight, double cx, double cy, double cz, double dt) {
        if (slender <= 0 || sim.wetBlocks <= 0 || fall > 0.9 || !Config.NAVEGACION.get()) return;
        Vector3d bow = sim.alongX ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1);
        bow.fma(-bow.dot(up), up);
        if (bow.lengthSquared() < 0.1) return;
        bow.normalize();
        Vector3d side = up.cross(bow, new Vector3d());
        double rx = sim.wetX - cx, ry = sim.wetY - cy, rz = sim.wetZ - cz;
        // Velocidad en el centro de lo que esta bajo el agua: asi el freno siempre quita energia, tambien al balancearse.
        Vector3d flow = angular.cross(rx, ry, rz, new Vector3d()).add(linear);
        double ahead = flow.dot(bow);

        double wave = Math.pow(Math.abs(ahead) / Math.sqrt(9.81 * hullLength) / 0.32, 6);
        // Calado que le corresponde por lo que pesa, y con el la chapa mojada y lo que abre la proa. Es un casco de cubos: corta el agua peor que uno de verdad.
        double draft = Math.max(0, sim.lift) / (WATER_WEIGHT * 0.8 * hullLength * hullBeam), skin = hullLength * (hullBeam + 2 * draft), front = hullBeam * draft;
        double water = 0.5 * WATER_WEIGHT / (weight / mass), rub = water * (0.004 * skin + 0.15 * front) * Math.abs(ahead);
        // Con poco fondo el agua no tiene por donde pasar: la ola se hace mayor, cuesta mas correr y el barco se asienta (Barrass).
        double shoal = under < 2.5 * draft ? Math.pow(1 - under / (2.5 * draft), 2) : 0;
        if (shoal > 0) {
            wave += shoal * Math.pow(Math.abs(ahead) / Math.sqrt(9.81 * (draft + under)) / 0.6, 4);
            double sink = Math.min(0.6 * under, shoal * 0.8 * Math.pow(1.944 * ahead, 2) / 100);
            impulse.fma(-Math.min(0.15 * weight, sink * plane()) * dt, up);
        }
        // En una curva el casco va algo cruzado y ofrece el costado: por eso un barco pierde un tercio de la velocidad al girar cerrado.
        double drift = Math.min(0.5, 0.35 * hullLength * Math.abs(up.dot(angular)) / Math.max(0.5, Math.abs(ahead)));
        rub += water * 1.1 * hullLength * draft * drift * drift * Math.abs(ahead);
        double full = SOLID_DRAG * (1 - fall) * sim.wetBlocks, easy = Math.min(full, mass / 150 + rub * (1 + wave));
        // Sable le quita ademas a todo lo que se mueve, este donde este, una parte de su velocidad: eso ya va incluido en el roce de aqui.
        double relief = slender * (full - easy + buoyed * DimensionPhysicsData.getUniversalDrag(level) * mass) * ahead;
        sim.dragX += relief * bow.x;
        sim.dragY += relief * bow.y;
        sim.dragZ += relief * bow.z;
        sim.dragTorqueX += relief * (ry * bow.z - rz * bow.y);
        sim.dragTorqueY += relief * (rz * bow.x - rx * bow.z);
        sim.dragTorqueZ += relief * (rx * bow.y - ry * bow.x);

        // A buena marcha el barco se monta en su propia ola: la proa sube y la popa se hunde un poco.
        double froude = Math.abs(ahead) / Math.sqrt(9.81 * hullLength), squat = Math.min(1, Math.pow(froude / 0.3, 2)) * 0.016 * weight * hullLength * (1 - fall) * Math.min(1, sim.lift / Math.max(1, weight));
        if (squat > 0) torque.fma(-Math.signum(ahead) * squat * dt, side);

        double grip = Math.max(0, Math.min(0.25, dt * slender * (1 - fall) * Math.min(1, sim.lift / Math.max(1, weight)) * Math.abs(ahead) / (0.025 * hullLength))) * mass;
        double roll = up.cross(side, new Vector3d()).dot(angular), arm = rx * up.x + ry * up.y + rz * up.z, most = 0.013 * hullBeam * weight * dt;
        double push = -grip * (linear.dot(side) + arm * roll);
        if (Math.abs(arm * push) > most) {
            // Tope para que un barco poco estable no vuelque en una curva cerrada.
            arm = Math.signum(arm) * most / Math.abs(push);
            push = -grip * (linear.dot(side) + arm * roll);
        }
        if (Math.abs(push) < 1e-9) return;
        impulse.fma(push, side);
        torque.fma(arm * push, up.cross(side, new Vector3d()));
    }

    /** Si la vertical de ese punto atraviesa el casco. */
    private boolean crosses(double x, double z) {
        BoundingBox3dc box = body.boundingBox();
        if (grid == null || x < box.minX() || x > box.maxX() || z < box.minZ() || z > box.maxZ()) return false;
        for (double y = box.minY() + 0.4; y < box.maxY(); y += 0.9) {
            body.logicalPose().transformPositionInverse(work.set(x, y, z));
            int i = grid.indexOfBlock((int) Math.floor(work.x), (int) Math.floor(work.y), (int) Math.floor(work.z));
            if (i >= 0 && grid.solid[i] != 0) return true;
        }
        return false;
    }

    /** Restos de barco que el casco ha apartado al posarse y que todavia no tienen sitio. */
    private final java.util.ArrayDeque<BlockState> litter = new java.util.ArrayDeque<>();

    java.util.ArrayDeque<BlockState> litter() {
        return litter;
    }

    /** Lo que no ha cabido en el reborde de arena queda suelto alrededor: ningun bloque se pierde. */
    private int misplaced;

    private void sweep() {
        BoundingBox3dc box = body.boundingBox();
        for (int k = 0; k < 40 && !litter.isEmpty(); k++) {
            BlockState state = litter.poll();
            // Casi todo queda enterrado, como en un pecio de verdad: solo asoma algun trozo suelto.
            if (!com.leorivdia.hundimiento.wreck.Toughness.isSoil(state) && level.random.nextInt(40) != 0) {
                boolean hidden = false;
                for (int tries = 0; tries < 12 && !hidden; tries++)
                    hidden = Rubble.bury(level, (int) Math.floor(box.minX() - 3 + level.random.nextDouble() * (box.maxX() - box.minX() + 6)), (int) Math.floor(box.minZ() - 3 + level.random.nextDouble() * (box.maxZ() - box.minZ() + 6)), state, level.random);
                if (hidden) continue;
            }
            BlockPos at = BlockPos.containing(box.minX() + level.random.nextDouble() * (box.maxX() - box.minX()), box.maxY() + 1, box.minZ() + level.random.nextDouble() * (box.maxZ() - box.minZ()));
            if (!Rubble.put(level, at, new com.leorivdia.hundimiento.wreck.Debris.Piece(BlockPos.ZERO, state, null), level.random)) {
                // Ahi no cabia: se intenta en otro sitio antes de darlo por suelto.
                if (++misplaced < 400) {
                    litter.add(state);
                    continue;
                }
                Spill.leave(level, at, state);
            }
        }
    }

    /** Coloca de una vez todo lo que quedara por repartir: el barco desaparece o se cierra el mundo. */
    void tidy() {
        if (moulding != null) moulding.hurry();
        backbone.hurry();
        while (!litter.isEmpty()) sweep();
    }

    /** Bloques apartados que todavia no tienen sitio. */
    public int unplaced(net.minecraft.world.level.block.Block block) {
        int n = 0;
        for (BlockState state : litter) if (state.is(block)) n++;
        return n;
    }

    /** Aparta por el costado mas cercano algo que iba a caer encima del casco. */
    void shrug(BlockPos.MutableBlockPos at) {
        double x = at.getX() + 0.5, z = at.getZ() + 0.5;
        if (sim == null || !crosses(x, z)) return;
        Vector3d way = body.logicalPose().orientation().transform(sim.alongX ? new Vector3d(0, 0, 1) : new Vector3d(1, 0, 0));
        way.y = 0;
        if (way.length() < 0.5) {
            // Tumbado sobre un costado: lo que cruza el casco de lado a lado es su altura.
            body.logicalPose().orientation().transform(way.set(0, 1, 0));
            way.y = 0;
        }
        if (way.length() < 0.1) way.set(1, 0, 0);
        way.normalize();
        Vector3dc c = body.logicalPose().position();
        if ((x - c.x()) * way.x + (z - c.z()) * way.z < 0) way.negate();
        for (int k = 1; k < 80; k++) {
            if (crosses(x + way.x * k, z + way.z * k)) continue;
            // Un paso mas, para que no quede rozando la chapa.
            at.set((int) Math.floor(x + way.x * (k + 1)), at.getY(), (int) Math.floor(z + way.z * (k + 1)));
            return;
        }
    }

    /** Si tiene debajo o al lado algun trozo suelto que todavia no ha pasado a ser parte del fondo. */
    private boolean crowded() {
        BoundingBox3dc a = body.boundingBox();
        for (Ship other : ShipManager.ships(level)) {
            if (other == this || other.tower || !other.scrap()) continue;
            BoundingBox3dc b = other.body.boundingBox();
            if (a.minX() < b.maxX() + 1 && b.minX() < a.maxX() + 1 && a.minY() < b.maxY() + 2 && b.minY() < a.maxY() + 2 && a.minZ() < b.maxZ() + 1 && b.minZ() < a.maxZ() + 1) return true;
        }
        return false;
    }

    /** Ticks que lleva en el fondo sin haberse acostado todavia. */
    private int ashore;

    /** Escora hacia la que tiende mientras cae, en radianes; NaN si no se esta hundiendo. */
    private double lean = Double.NaN;

    /** Escora que tiene ahora, en radianes. */
    private double roll() {
        return Math.atan2(sim.alongX ? up.z : up.x, up.y);
    }

    /**
     * Como va a caer, decidido al quedar bajo el agua. El que se hundio volcado sigue volcado; a alguno se le corre la carga y se tumba por el
     * camino; los demas bajan casi derechos. Por eso en el fondo del mar hay pecios de pie, de costado y boca abajo.
     */
    private void poise() {
        RandomSource random = level.random;
        double roll = roll(), side = Math.abs(roll) > 0.05 ? Math.signum(roll) : random.nextBoolean() ? 1 : -1;
        if (Math.abs(roll) > 0.9) lean = side * Math.min(Math.PI, Math.max(Math.abs(roll), 1.3 + 0.5 * random.nextDouble()));
        // Si no venia tumbado, lo pesado va abajo y cae derecho, con la escora que le quede de como se hundio. Nada de darse la vuelta porque si.
        else lean = 0.4 * roll + 0.15 * (2 * random.nextDouble() - 1);
        Hundimiento.LOG.info("El casco {} cae con una escora de {} grados hacia {}", body.getUniqueId(), Math.round(Math.toDegrees(roll)), Math.round(Math.toDegrees(lean)));
    }

    /** Hacia donde esta volcando una chimenea recien soltada, en el mundo. */
    private @Nullable Vector3d tipping;
    private long tipUntil;
    private boolean splashed;

    void tip(Vector3d way) {
        tipping = new Vector3d(way);
        tipUntil = level.getGameTime() + 160;
    }

    /** Con el pie vencido, los cables rotos tiran de ella y su propio peso la tumba, tambien si la base ya esta bajo el agua. */
    private void tipOver(double weight, double dt) {
        if (up.y < 0.2 || level.getGameTime() > tipUntil) {
            tipping = null;
            return;
        }
        Vector3d axis = new Vector3d(0, 1, 0).cross(body.logicalPose().orientation().transformInverse(new Vector3d(tipping)));
        if (axis.lengthSquared() < 1e-4 || angular.dot(axis.normalize()) > 1.2) return;
        SolidBricks s = sim.layout.solids;
        torque.fma(0.45 * weight * (s.maxY - s.minY + 1) * dt, axis);
    }

    /** El golpe de una chimenea contra el agua. */
    private void splash() {
        BoundingBox3dc box = body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, top = seaAt(new Vector3d(x, box.minY(), z));
        if (up.y > 0.75 || top <= SeaMap.DRY / 2 || box.minY() > top - 0.5) return;
        splashed = true;
        // Si ya estaba entera bajo el agua no salpica.
        if (box.maxY() < top) return;
        double wide = Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ());
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, x, top + 0.3, z, (int) Math.min(500, 60 * wide), wide / 3, 0.4, wide / 3, 0.5);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, x, top + 0.6, z, (int) Math.min(60, 5 * wide), wide / 4, 0.5, wide / 4, 0.12);
        level.playSound(null, x, top, z, net.minecraft.sounds.SoundEvents.PLAYER_SPLASH_HIGH_SPEED, net.minecraft.sounds.SoundSource.BLOCKS, (float) Math.min(3, 0.8 + wide / 8), 0.5f);
    }

    /** Lo empinado que esta de proa a popa: 0 si esta plano y 1 si esta de pie. */
    double steepness() {
        return sim == null ? 0 : Math.abs(sim.alongX ? up.x : up.z);
    }

    /** Un barco de pie sobre un extremo no se aguanta: lo que tiene en alto pesa y lo tumba, a poder ser sobre la quilla. */
    private void topple(double weight, double dt) {
        double steep = tower ? up.y : sim.alongX ? up.x : up.z, push = Math.min(1, (Math.abs(steep) - (mire == null ? 0.35 : 0.22)) / 0.25);
        if (push <= 0) return;
        // Hacia donde ya se inclina el extremo que esta en alto, con algo de querencia hacia el lado de la quilla.
        Vector3d lean = tower ? new Vector3d(0.05, Math.signum(steep), 0.03) : new Vector3d(sim.alongX ? Math.signum(steep) : 0, 0, sim.alongX ? 0 : Math.signum(steep));
        lean.fma(-lean.dot(up), up);
        if (!tower) lean.add(0, -0.35, 0).fma(0.35 * up.y, up);
        if (lean.lengthSquared() < 1e-4) return;
        Vector3d axis = up.cross(lean.normalize(), new Vector3d());
        if (angular.dot(axis) > 0.3) return;
        SolidBricks s = sim.layout.solids;
        torque.fma(push * 0.4 * weight * Math.max(hullBeam, s.maxY - s.minY + 1) * dt, axis);
    }

    /**
     * Un cuerpo alargado que cae de punta no es estable: el agua que arrastra lo va atravesando hasta que baja de plano, como una
     * hoja (momento de Munk). Por eso los barcos hundidos no se clavan de pie.
     */
    private void planing(double dt) {
        SolidBricks s = sim.layout.solids;
        double x = s.maxX - s.minX + 1, y = s.maxY - s.minY + 1, z = s.maxZ - s.minZ + 1;
        double water = WATER_WEIGHT / DimensionPhysicsData.getGravity(level).length() * (simVolume + roomVolume);
        double ax = 0.9 * (y + z) / (y + z + 2 * x), ay = 0.9 * (x + z) / (x + z + 2 * y), az = 0.9 * (x + y) / (x + y + 2 * z);
        tmp.set(ax * linear.x, ay * linear.y, az * linear.z).mul(water);
        Vector3d turn = linear.cross(tmp, new Vector3d());
        // De costado no cuenta: arriba lleva casetas y toldos, que frenan, y abajo las maquinas, que pesan. Por eso casi todos bajan de pie.
        if (!tower && slender > 0) {
            if (sim.alongX) turn.x = 0;
            else turn.z = 0;
        }
        torque.fma(-1.5 * fall * dt, turn);
    }

    private double roomVolume;

    /** Mar de fondo: dos trenes de olas de aguas profundas. En un barco largo se compensan solas a lo largo del casco. */
    private void updateWaves(Pose3dc pose) {
        double size = Config.OLEAJE.get() * waveHeight;
        HullLayout l = sim.layout;
        if (size < 0.003 || Math.max(l.nx, l.nz) > 200) {
            sim.waves = null;
            return;
        }
        if (sim.waves == null) sim.waves = new double[2][5];
        double seconds = level.getGameTime() % 1_728_000 / 20.0;
        Vector3dc c = pose.rotationPoint();
        for (int i = 0; i < 2; i++) {
            double k = 2 * Math.PI / (i == 0 ? 19 : 12), angle = i == 0 ? 0.6 : 2.1;
            double dx = Math.cos(angle) * k, dz = Math.sin(angle) * k;
            pose.orientation().transformInverse(tmp.set(dx, 0, dz));
            double[] w = sim.waves[i];
            w[0] = tmp.x;
            w[1] = tmp.y;
            w[2] = tmp.z;
            double origin = pose.position().x() * dx + pose.position().z() * dz + tmp.x * (l.ox - c.x()) + tmp.y * (l.oy - c.y()) + tmp.z * (l.oz - c.z());
            w[3] = (origin - Math.sqrt(9.81 * k) * seconds) % (2 * Math.PI);
            w[4] = size * (i == 0 ? 0.65 : 0.35);
        }
    }

    /**
     * La mar de fondo larga. En un barco enorme las olas cortas se compensan solas a lo largo del casco; esta tambien casi del todo, y queda un vaiven muy
     * lento de unos centimetros.
     */
    private void groundswell(Pose3dc pose, double dt) {
        double size = 1.5 * Config.OLEAJE.get() * waveHeight;
        if (size < 0.004 || !anySea) return;
        double k = 2 * Math.PI / 130, seconds = level.getGameTime() % 1_728_000 / 20.0, cos = Math.cos(0.6), sin = Math.sin(0.6);
        Vector3d bow = sim.alongX ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1), world = pose.orientation().transform(bow, new Vector3d());
        double half = 0.5 * k * hullLength * (world.x * cos + world.z * sin), phase = k * (pose.position().x() * cos + pose.position().z() * sin) - Math.sqrt(9.81 * k) * seconds;
        double even = Math.abs(half) < 1e-3 ? 1 : Math.sin(half) / half, odd = Math.abs(half) < 1e-3 ? half / 3 : (Math.sin(half) / half - Math.cos(half)) / half;
        double plane = salt * WATER_WEIGHT * 0.8 * hullLength * hullBeam * size * Math.min(1, sim.lift / (plane() + 1));
        impulse.fma(plane * even * Math.sin(phase) * dt, up);
        torque.fma(plane * 0.5 * hullLength * odd * Math.cos(phase) * dt, bow.cross(up));
    }

    /** Peso del agua de una capa de un metro del tamano de la cubierta. */
    private double plane() {
        return WATER_WEIGHT * 0.8 * hullLength * hullBeam;
    }

    /** Agua que queda entre la quilla y el fondo, mirando a proa, en medio y a popa. */
    private void sound() {
        BoundingBox3dc box = body.boundingBox();
        double keel = box.minY(), best = 1000;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 5; k++) {
            double f = 0.1 + 0.2 * k;
            at.set((int) Math.floor(box.minX() + f * (box.maxX() - box.minX())), (int) Math.floor(keel) - 1, (int) Math.floor(box.minZ() + f * (box.maxZ() - box.minZ())));
            int n = 0;
            while (n < 48 && level.isLoaded(at) && level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER)) {
                at.move(0, -1, 0);
                n++;
            }
            best = Math.min(best, n + keel - Math.floor(keel));
        }
        under = best >= 48 ? 1000 : best;
    }

    private void updateWeather() {
        var at = BlockPos.containing(body.logicalPose().position().x(), level.getSeaLevel(), body.logicalPose().position().z());
        double open = level.isLoaded(at) && level.getBiome(at).is(BiomeTags.IS_OCEAN) ? 1 : 0.3;
        waveHeight = open * (0.07 + 0.12 * level.getRainLevel(1) + 0.18 * level.getThunderLevel(1));
        if (level.isLoaded(at)) {
            boolean sea = open == 1 || level.getBiome(at).is(BiomeTags.IS_BEACH);
            salt += Math.max(-0.002, Math.min(0.002, (sea ? 1 : 0.975) - salt));
        }
    }

    /** Mientras se estudia un barco recien montado o cargado, lo sostiene para que no se hunda por falta de empuje. */
    private void holdUntilReady(RigidBodyHandle handle, MassData mass, double dt) {
        if (tooBig || age > 600) return;
        BoundingBox3dc box = body.boundingBox();
        SeaMap.Column c = sea.at(level, (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2, box.minY(), box.maxY(), level.getGameTime());
        if (c.top <= box.minY()) return;
        handle.getLinearVelocity(linear);
        double gravity = DimensionPhysicsData.getGravity(level).length();
        handle.addLinearAndAngularVelocity(tmp.set(0, gravity * dt - 0.3 * Math.min(0, linear.y), 0), angular.set(0));
    }

    // ---------------------------------------------------------------- consultas

    ServerLevel level() {
        return level;
    }

    Girder girder() {
        return girder;
    }

    public Backbone backbone() {
        return backbone;
    }

    /** Si ya es un pecio cayendo al fondo, y a que velocidad en m/s. */
    public double falling() {
        return fall;
    }

    public double speed() {
        return pre.length();
    }

    /** Parte del casco que asoma fuera del agua, de 0 a 1. */
    public double exposed() {
        return simVolume <= 0 ? 0 : 1 - sim.wetSolids / simVolume;
    }

    double upAlong(boolean alongX) {
        return alongX ? up.x : up.z;
    }

    /** Si una celda de la parcela cae dentro de la caja del barco. */
    public boolean covers(BlockPos pos) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        return pos.getX() >= box.minX() && pos.getX() <= box.maxX() && pos.getY() >= box.minY() && pos.getY() <= box.maxY()
                && pos.getZ() >= box.minZ() && pos.getZ() <= box.maxZ();
    }

    /** Hacia donde mira la proa, si alguien lleva el timon. */
    @org.jetbrains.annotations.Nullable net.minecraft.core.Direction bow() {
        return helm.bow();
    }

    boolean isWall(BlockPos pos) {
        int i = grid == null ? -1 : grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        return i >= 0 && grid.mask[i] == 0;
    }

    /** Si un punto del mundo esta dentro del casco o pegado a el. */
    boolean occupies(double x, double y, double z) {
        if (grid == null || !body.boundingBox().contains(x, y, z)) return false;
        body.logicalPose().transformPositionInverse(work.set(x, y, z));
        BlockPos at = BlockPos.containing(work.x, work.y, work.z);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos next = at.offset(dx, dy, dz);
            if (isWall(next) || roomAt(next) != 0) return true;
        }
        return false;
    }

    /** Bloque del casco que ocupa un punto del mundo, o null. */
    @org.jetbrains.annotations.Nullable BlockPos blockAt(Vector3dc p) {
        if (grid == null || !body.boundingBox().contains(p.x(), p.y(), p.z())) return null;
        body.logicalPose().transformPositionInverse(work.set(p));
        int i = grid.indexOfBlock((int) Math.floor(work.x), (int) Math.floor(work.y), (int) Math.floor(work.z));
        return i < 0 || grid.solid[i] == 0 ? null : BlockPos.containing(work.x, work.y, work.z);
    }

    /** Si un bloque del mundo se meteria dentro de la chapa. */
    boolean overlaps(double x, double y, double z) {
        return overlaps(x, y, z, 0.38);
    }

    /** reach: a que distancia del centro del bloque se miran sus esquinas. */
    public boolean overlaps(double x, double y, double z, double reach) {
        if (grid == null || !close(x, y, z, reach)) return false;
        for (int k = 0; k < 9; k++) {
            double r = k == 8 ? 0 : reach;
            body.logicalPose().transformPositionInverse(work.set(x + ((k & 1) == 0 ? r : -r), y + ((k & 2) == 0 ? r : -r), z + ((k & 4) == 0 ? r : -r)));
            int i = grid.indexOfBlock((int) Math.floor(work.x), (int) Math.floor(work.y), (int) Math.floor(work.z));
            if (i >= 0 && grid.solid[i] != 0) return true;
        }
        return false;
    }

    private boolean close(double x, double y, double z, double margin) {
        BoundingBox3dc box = body.boundingBox();
        return x > box.minX() - margin && x < box.maxX() + margin && y > box.minY() - margin && y < box.maxY() + margin && z > box.minZ() - margin && z < box.maxZ() + margin;
    }

    /**
     * Si un bloque de tierra puesto ahi se clavaria en la chapa, aunque sea por una esquina: las fisicas lo resolverian empujando el casco, y
     * poco a poco lo levantarian del fondo. Se miran las esquinas del bloque y tambien las de la chapa.
     */
    boolean jams(double x, double y, double z) {
        if (grid == null || !close(x, y, z, 0.9)) return false;
        if (overlaps(x, y, z, 0.49)) return true;
        Pose3dc pose = body.logicalPose();
        pose.transformPositionInverse(work.set(x, y, z));
        int bx = (int) Math.floor(work.x), by = (int) Math.floor(work.y), bz = (int) Math.floor(work.z);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            int i = grid.indexOfBlock(bx + dx, by + dy, bz + dz);
            if (i < 0 || grid.solid[i] == 0) continue;
            for (int k = 0; k < 8; k++) {
                pose.transformPosition(work.set(bx + dx + (k & 1), by + dy + (k >> 1 & 1), bz + dz + (k >> 2)));
                if (Math.abs(work.x - x) < 0.48 && Math.abs(work.y - y) < 0.48 && Math.abs(work.z - z) < 0.48) return true;
            }
        }
        return false;
    }

    /** Un punto cualquiera del casco, en el mundo. */
    Vector3d somewhere(RandomSource random) {
        SolidBricks s = sim.layout.solids;
        int b = random.nextInt(Math.max(1, s.count));
        return body.logicalPose().transformPosition(new Vector3d(sim.layout.ox + s.x[b], sim.layout.oy + s.y[b], sim.layout.oz + s.z[b]));
    }

    private Object metalOf;
    private boolean metalHull;

    /** Si el casco es de chapa. Se mira una vez por cada forma del casco y siempre los mismos bloques, para que un barco mixto no cambie de sonido a cada golpe. */
    /** De acero o de madera: lo dice el costado. Por dentro, un transatlantico de lana lleva tres veces mas madera en cubiertas y camarotes que chapa en el casco. */
    boolean isMetal() {
        if (metalOf == sim.layout || grid == null) return metalHull;
        HullGrid g = grid;
        int metal = 0, seen = 0;
        boolean along = g.nx >= g.nz;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        // Unas cuantas rectas desde fuera, por las dos bandas: lo primero que se encuentra es el forro.
        for (int k = 0; k < 400; k++) {
            int y = 1 + (int) ((0.05 + 0.45 * (k * 0.6180339 % 1)) * (g.ny - 2)), l = 1 + (int) ((k * 0.7548777 % 1) * ((along ? g.nx : g.nz) - 2)), across = along ? g.nz : g.nx;
            boolean far = (k & 1) == 1;
            for (int c = far ? across - 1 : 0; c >= 0 && c < across; c += far ? -1 : 1) {
                int x = along ? l : c, z = along ? c : l;
                if (g.solid[g.index(x, y, z)] == 0) continue;
                BlockState state = level.getBlockState(at.set(g.ox + x, g.oy + y, g.oz + z));
                if (state.isAir() || !state.isCollisionShapeFullBlock(level, at)) continue;
                seen++;
                if (Toughness.isPlating(state)) metal++;
                break;
            }
        }
        boolean was = metalHull, first = metalOf == null;
        metalOf = sim.layout;
        metalHull = metal * 2 > seen;
        if (first || was != metalHull) Hundimiento.LOG.info("El casco {} es de {}: {} de {} bloques del forro son chapa", body.getUniqueId(), metalHull ? "acero" : "madera", metal, seen);
        return metalHull;
    }

    // ---------------------------------------------------------------- danos

    /** Suma o resta un bloque en la viga del casco. */
    private void beam(BlockPos pos, BlockState state, int sign) {
        if (state.isAir()) return;
        double mass = PhysicsBlockPropertyHelper.getMass(level, pos, state);
        if (mass <= 0) return;
        long key = pos.asLong();
        boolean deck = sign > 0 ? lying(pos) : flats.contains(key);
        if (sign < 0) flats.remove(key);
        else if (deck) flats.add(key);
        timber.addTo(state, sign);
        girder.add(pos.getX(), pos.getY(), pos.getZ(), mass, hold(state, deck), deck, sign);
    }

    /** Los tabiques de madera de un barco de acero son carpinteria: separan camarotes, pero no aguantan el casco. */
    private static final double PANEL = 0.03;

    private double hold(BlockState state, boolean deck) {
        boolean panel = !deck && !wooden && Scantling.steel(Moulding.material(state)) == com.leorivdia.hundimiento.core.Steel.WOOD;
        return panel ? PANEL * hold(state) : hold(state);
    }

    /** Bloques que hacen de cubierta y no de pared. Se decide al ponerlos y se recuerda, para restar luego lo mismo que se sumo. */
    private final LongOpenHashSet flats = new LongOpenHashSet();
    /** Eslora con la que se construyo: la que decide el espesor de su chapa. Medio barco roto sigue llevando la chapa del barco entero. */
    private double built;
    private final it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap<BlockState> holds = new it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap<>();

    double built() {
        return built;
    }

    /** Si el casco es de madera: lo que mas hay entre lo que aguanta. */
    boolean isTimber() {
        int[] count = new int[2];
        for (var e : timber.reference2IntEntrySet()) count[Scantling.steel(Moulding.material(e.getKey())) == com.leorivdia.hundimiento.core.Steel.WOOD ? 1 : 0] += e.getIntValue();
        return count[1] > 1.5 * count[0];
    }

    private boolean wooden;

    boolean isTimberHull() {
        return wooden;
    }

    /** Cuantos bloques hay de cada clase. */
    private final it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<BlockState> timber = new it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<>();

    /** Kilonewtons que aguanta un metro de la chapa a la que representa ese bloque: ver Scantling. */
    private double hold(BlockState state) {
        return holds.computeIfAbsent(state, k -> {
            // Una barandilla, un palo, una reja o una alfombra no son chapa del casco, aunque sean de hierro.
            if (!(state.getBlock() instanceof com.leorivdia.hundimiento.plate.HullBlock) && filled(state) < 0.35) return 0.0;
            int what = Moulding.material(state);
            // Unas tablas en la cubierta de un barco de acero van encima de chapa; unos clavos de hierro en uno de madera no lo hacen de acero.
            return Scantling.hold(what == Mould.WOOD || what == Mould.STEEL ? wooden ? Mould.WOOD : Mould.STEEL : what, built);
        });
    }

    private static double filled(BlockState state) {
        double volume = 0;
        try {
            for (net.minecraft.world.phys.AABB b : state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) volume += b.getXsize() * b.getYsize() * b.getZsize();
        } catch (RuntimeException e) {
            return 1;
        }
        return volume;
    }

    private boolean lying(BlockPos pos) {
        return (wall(pos.west()) || wall(pos.east())) && (wall(pos.north()) || wall(pos.south())) && !wall(pos.below()) && !wall(pos.above());
    }

    private boolean wall(BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return !s.isAir() && !s.hasBlockEntity() && PhysicsBlockPropertyHelper.getVolume(s) >= 0.25;
    }

    public float woundAt(BlockPos pos) {
        return wounds.get(pos.asLong());
    }

    public int woundCount() {
        return wounds.size();
    }

    void setWound(BlockPos pos, float value) {
        if (grid == null) return;
        int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i < 0 || grid.solid[i] == 0) return;
        long key = pos.asLong();
        float old = wounds.put(key, value);
        girder.weaken(pos.getX(), pos.getY(), pos.getZ(), hold(level.getBlockState(pos), flats.contains(key)), flats.contains(key), value - old);
        if (!traces.containsKey(key)) traces.put(key, Traces.pack(inward(pos), 0, 0, 0, level.getGameTime()));
        changedWounds.add(key);
        woundsChanged = true;
        if (value < 0.25f || grid.mask[i] != 0) return;
        // Una costura abierta deja pasar entre 2 y 12 decimetros cuadrados de agua.
        float area = 0.02f + 0.10f * (value - 0.25f) / 0.75f;
        Float leak = grid.cracks.put(i, area);
        if (leak == null || Math.abs(leak - area) > 0.02f) dirty = true;
    }

    /** Hacia donde hundiria a ese bloque un golpe desde fuera del barco, como las direcciones del juego; si no da a la calle, no se sabe. */
    private int inward(BlockPos pos) {
        int best = Traces.UNKNOWN;
        for (Direction d : Direction.values()) {
            BlockPos next = pos.relative(d);
            int i = grid.indexOfBlock(next.getX(), next.getY(), next.getZ());
            if (i >= 0 && grid.solid[i] != 0 || roomAt(next) != 0) continue;
            best = d.getOpposite().get3DDataValue();
            if (d.getAxis().isHorizontal()) break;
        }
        return best;
    }

    int traceAt(BlockPos pos) {
        return traces.get(pos.asLong());
    }

    /** Apunta como ha sido un golpe: hacia donde (como las direcciones del juego, o UNKNOWN), por que eje paso el roce (1 x, 2 y, 3 z), lo marcado que queda y el hollin, de 0 a 7. */
    void trace(BlockPos pos, int way, int axis, int scrape, int soot) {
        if (grid == null) return;
        int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i < 0 || grid.solid[i] == 0) return;
        long key = pos.asLong();
        int old = traces.get(key), now = Traces.merge(old, Traces.pack(way, axis, Math.min(7, scrape), Math.min(7, soot), level.getGameTime()));
        if (now == old) return;
        traces.put(key, now);
        changedWounds.add(key);
        woundsChanged = true;
    }

    /** Al rozar con algo se le pega su color. */
    void smear(BlockPos pos, int color) {
        long key = pos.asLong();
        if (color <= 0 || color > 63 || !traces.containsKey(key) || smears.get(key) == color) return;
        smears.put(key, (byte) color);
        changedWounds.add(key);
        woundsChanged = true;
    }

    /** Una puerta que esta cediendo deja pasar agua por las juntas; area en m2. */
    void leak(BlockPos pos, float area) {
        int i = grid == null ? -1 : grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i < 0) return;
        Float old = grid.cracks.put(i, area);
        if (old == null || Math.abs(old - area) > 0.008f) dirty = true;
    }

    /**
     * Un casco partido hace agua por las costuras: remaches saltados, chapas torcidas. En las salas que siguen secas por debajo del mar se van abriendo
     * grietas en el costado, y por ellas se ve entrar el agua. Nunca se llena una sala sin que haya por donde.
     */
    private void sprout() {
        HullLayout l = sim.layout;
        if (grid == null || scan != null || l.roomCount == 0) return;
        RandomSource random = level.random;
        int left = 1 + Math.min(5, l.roomCount / 12);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 40 && left > 0; k++) {
            int r = 1 + random.nextInt(l.roomCount);
            if (l.roomCells[r] < 12 || sim.water[r] > 0.75 * l.roomCells[r] || l.brickStart[r + 1] == l.brickStart[r]) continue;
            // Las que ya hacen agua por un hueco o por bastantes grietas no necesitan mas.
            double open = 0;
            for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) if (l.ob[o] == r && sim.openingSea[o] > sim.heightOf(l.px[o], l.py[o], l.pz[o])) open += l.area[o];
            if (open > 0.3 + l.roomCells[r] / 260.0) continue;
            int b = l.brickStart[r] + random.nextInt(l.brickStart[r + 1] - l.brickStart[r]);
            at.set(l.ox + (int) (l.bx[b] + random.nextGaussian() * 2), l.oy + (int) (l.by[b] + random.nextGaussian() * 2), l.oz + (int) (l.bz[b] + random.nextGaussian() * 2));
            if (roomAt(at) != r) continue;
            Direction way = Direction.from3DDataValue(random.nextInt(6));
            if (way == Direction.UP) continue;
            for (int step = 0; step < 48; step++) {
                at.move(way);
                int i = grid.indexOfBlock(at.getX(), at.getY(), at.getZ());
                if (i < 0) break;
                if (grid.mask[i] != 0) continue;
                BlockPos beyond = at.relative(way);
                int j = grid.indexOfBlock(beyond.getX(), beyond.getY(), beyond.getZ());
                if (roomAt(at.relative(way.getOpposite())) != r || roomAt(beyond) != 0 || j >= 0 && grid.solid[j] != 0 || woundAt(at) > 0.25f) break;
                Vector3d p = body.logicalPose().transformPosition(new Vector3d(beyond.getX() + 0.5, beyond.getY() + 0.5, beyond.getZ() + 0.5));
                if (seaAt(p) < p.y + 0.6) break;
                setWound(at.immutable(), 0.45f + 0.4f * random.nextFloat());
                leak(at.immutable(), 0.12f + 0.16f * random.nextFloat());
                left--;
                break;
            }
        }
    }

    /** Repara un bloque agrietado. */
    public void heal(BlockPos pos) {
        heal(pos, level.getBlockState(pos));
    }

    void heal(BlockPos pos, BlockState state) {
        if (grid == null) return;
        if (!smears.isEmpty()) smears.remove(pos.asLong());
        if (!traces.isEmpty() && traces.remove(pos.asLong()) != 0) {
            changedWounds.add(pos.asLong());
            woundsChanged = true;
        }
        if (wounds.isEmpty() || !wounds.containsKey(pos.asLong())) return;
        changedWounds.add(pos.asLong());
        girder.weaken(pos.getX(), pos.getY(), pos.getZ(), hold(state, flats.contains(pos.asLong())), flats.contains(pos.asLong()), -wounds.remove(pos.asLong()));
        woundsChanged = true;
        int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i >= 0 && grid.cracks.remove(i) != null) dirty = true;
    }

    private void syncWounds() {
        if (woundsChanged) {
            woundsChanged = false;
            woundsVersion++;
        }
        Collection<UUID> tracking = body.getTrackingPlayers();
        sentWounds.keySet().retainAll(tracking);
        if (woundsVersion == 0) return;
        WoundsPayload whole = null, news = null;
        for (UUID id : tracking) {
            int has = sentWounds.getOrDefault(id, 0);
            if (has == woundsVersion) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            // Al que va al dia le basta con lo que ha cambiado.
            boolean partial = has == woundsVersion - 1 && !changedWounds.isEmpty();
            if (partial ? news == null : whole == null) {
                LongOpenHashSet keys = changedWounds;
                if (!partial) {
                    keys = new LongOpenHashSet(traces.keySet());
                    keys.addAll(wounds.keySet());
                }
                WoundsPayload p = packWounds(!partial, keys);
                if (partial) news = p;
                else whole = p;
            }
            PacketDistributor.sendToPlayer(player, partial ? news : whole);
            sentWounds.put(id, woundsVersion);
        }
        changedWounds.clear();
    }

    private WoundsPayload packWounds(boolean whole, LongOpenHashSet keys) {
        int n = Math.min(WoundsPayload.MAX, keys.size()), i = 0;
        long[] at = new long[n];
        byte[] how = new byte[n];
        int[] marks = new int[n];
        byte[] colors = new byte[n];
        for (long key : keys) {
            if (i == n) break;
            at[i] = key;
            colors[i] = smears.get(key);
            marks[i] = traces.get(key);
            how[i] = (byte) (wounds.containsKey(key) ? Math.round(wounds.get(key) * 100) : marks[i] != 0 ? 0 : -1);
            i++;
        }
        return new WoundsPayload(body.getUniqueId(), whole, at, how, marks, colors);
    }

    // ---------------------------------------------------------------- choques

    private double kinetic(MassData mass, Vector3dc v, Vector3dc spin) {
        body.logicalPose().orientation().transformInverse(work.set(spin));
        mass.getInertiaTensor().transform(work, work2);
        return 0.5 * (mass.getMass() * v.lengthSquared() + work.dot(work2));
    }

    private void measureLoss(RigidBodyHandle handle, MassData mass) {
        handle.getLinearVelocity(after);
        handle.getAngularVelocity(afterSpin);
        double loss = kinetic(mass, pre, preSpin) - kinetic(mass, after, afterSpin);
        if (!(loss > 0)) return;
        lost += loss;
        if (loss > worstLoss) {
            worstLoss = loss;
            before.set(pre);
            beforeSpin.set(preSpin);
        }
    }

    /** Mide el ultimo paso de fisicas del tick. */
    void closeStep(SubLevelPhysicsSystem system) {
        if (!tracked || body.isRemoved()) return;
        tracked = false;
        MassData mass = body.getMassTracker();
        if (mass != null && !mass.isInvalid()) measureLoss(system.getPhysicsHandle(body), mass);
    }

    void forgetLoss() {
        lost = worstLoss = 0;
    }

    /** Velocidad de un punto del barco justo antes del golpe, en m/s. */
    Vector3d speedBefore(Vector3dc point, Vector3d out) {
        if (lost <= 0) {
            out.set(pre);
            work.set(preSpin);
        } else {
            out.set(before);
            work.set(beforeSpin);
        }
        point.sub(body.logicalPose().position(), work2);
        return out.add(work.cross(work2));
    }

    boolean alive() {
        if (body.isRemoved() || body.getMassTracker().isInvalid()) return false;
        RigidBodyHandle handle = SubLevelPhysicsSystem.require(level).getPhysicsHandle(body);
        return handle != null && handle.isValid();
    }

    String describe() {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        return (box.maxX() - box.minX() + 1) + "x" + (box.maxY() - box.minY() + 1) + "x" + (box.maxZ() - box.minZ() + 1) + " masa " + (long) body.getMassTracker().getMass()
                + " de " + before + " a " + after;
    }

    double lostMomentum() {
        return before.distance(after) * body.getMassTracker().getMass();
    }

    /** Coeficientes de la energia que supone devolver una fraccion f de la velocidad perdida: a f2 + b f. */
    double[] lossTerms() {
        MassData mass = body.getMassTracker();
        double m = mass.getMass();
        Vector3d dv = before.sub(after, new Vector3d()), spin = beforeSpin.sub(afterSpin, new Vector3d()), current = new Vector3d(afterSpin);
        body.logicalPose().orientation().transformInverse(spin);
        body.logicalPose().orientation().transformInverse(current);
        Vector3d turned = mass.getInertiaTensor().transform(spin, new Vector3d());
        return new double[]{0.5 * (m * dv.lengthSquared() + spin.dot(turned)), m * after.dot(dv) + current.dot(turned)};
    }

    void giveBack(double fraction) {
        Vector3d dv = before.sub(after, new Vector3d()).mul(fraction), spin = beforeSpin.sub(afterSpin, new Vector3d()).mul(fraction);
        if (dv.isFinite() && spin.isFinite()) SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).addLinearAndAngularVelocity(dv, spin);
    }

    /** Si ya toca otro chirrido: uno cada pocos ticks, que si no se pisan. */
    boolean mayGrind() {
        long now = level.getGameTime();
        if (now - lastGrind < 7) return false;
        lastGrind = now;
        return true;
    }

    private long lastGrind;
    private final Aftermath aftermath = new Aftermath(this);
    private final Flue flue = new Flue(this);

    boolean isMired() {
        return mired;
    }

    /** Si alguna vez ha llevado carbon en las carboneras: quema eso, y no hay tanques de fueloil que se abran. */
    private boolean coal;

    /** Si lleva combustible que se pueda escapar. */
    boolean oily() {
        return !coal && (!power.isEmpty() || isMetal());
    }

    boolean mayCrash() {
        long now = level.getGameTime();
        if (now - lastCrash < 4) return false;
        lastCrash = now;
        return true;
    }

    double[] newSlices() {
        return sim == null || sim.stations == null ? null : new double[sim.alongX ? grid.nx : grid.nz];
    }

    int sliceOf(BlockPos cell) {
        return sim.alongX ? cell.getX() - grid.ox : cell.getZ() - grid.oz;
    }

    /** Un golpe: dobla el casco y, si es fuerte, derrumba cubiertas y estructuras altas. */
    void hit(double energy, double[] slices, double force, boolean broke, Vector3dc point) {
        if (broke) hurt();
        if (sim == null) return;
        double change = before.distance(after);
        if (slices != null && change > 1e-6) {
            // Direccion del golpe vista desde el barco: lo que dobla el casco es lo que empuja de traves.
            Vector3d push = body.logicalPose().orientation().transformInverse(after.sub(before, new Vector3d()).div(change));
            bend(slices, force * push.y, force * (sim.alongX ? push.z : push.x));
        }
        if (broke && change > 1 && !sunk) collapse(energy, point);
    }

    private double jolted, joltAt;
    private long joltTime = -100;

    /** Un latido de la burbuja de una explosion: levanta el casco por ese lado y todo lo de dentro retumba. */
    void heave(Vec3 from, double power) {
        MassData mass = body.getMassTracker();
        if (mass == null || mass.isInvalid() || mass.getMass() <= 0 || isBuried()) return;
        BoundingBox3dc box = body.boundingBox();
        double x = Math.max(box.minX(), Math.min(box.maxX(), from.x)), z = Math.max(box.minZ(), Math.min(box.maxZ(), from.z)), dx = x - from.x, dy = Math.max(1, box.minY() - from.y), dz = z - from.z;
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz), kick = 3 * power * power * power * 10 / (2 + far * far);
        // Nunca mas de lo que da un salto pequeno: 0,6 m/s.
        double up = Math.min(0.6, kick / mass.getMass() * 40);
        if (up < 0.01) return;
        Vector3d c = new Vector3d(body.logicalPose().position()), arm = new Vector3d(x - c.x, 0, z - c.z), spin = arm.cross(new Vector3d(0, 1, 0)).mul(up * 0.35 / Math.max(20, arm.lengthSquared()));
        SubLevelPhysicsSystem.require(level).getPhysicsHandle(body).addLinearAndAngularVelocity(new Vector3d(0, up, 0), spin);
        masts.jolt(2 * up);
        creak(body.getPlot().getCenterBlock());
    }

    /** El empujon de una explosion. Las que revientan casi a la vez y en el mismo sitio empujan juntas. */
    void jolt(double[] slices, double force) {
        double center = 0;
        for (int i = 0; i < slices.length; i++) center += i * slices[i];
        long now = level.getGameTime();
        boolean same = now - joltTime <= 10 && Math.abs(center - joltAt) < 12;
        jolted = same ? Blast.together(jolted, force) : force;
        joltAt = center;
        joltTime = now;
        bend(slices, jolted, 0);
    }

    /** Reparte una fuerza por las rebanadas y comprueba si el casco aguanta. */
    void bend(double[] slices, double up, double side) {
        double[] vertical = new double[slices.length], lateral = new double[slices.length];
        for (int i = 0; i < slices.length; i++) {
            vertical[i] = slices[i] * up;
            lateral[i] = slices[i] * side;
        }
        backbone.check(vertical, lateral, 0.05);
    }

    /** Estado del mar de 0 a 1, donde 1 es el peor temporal previsto en las normas de construccion naval. */
    double seaState() {
        return Math.max(0, Math.min(1, Config.OLEAJE.get() * (waveHeight - 0.06) / 0.31 * 0.6));
    }

    /** Con el golpe caen cubiertas y mamparos ligeros de los alrededores. */
    private void collapse(double energy, Vector3dc point) {
        RandomSource random = level.random;
        SolidBricks s = sim.layout.solids;
        int left = (int) Math.min(6, 0.04 * energy / (300 * Config.RESISTENCIA.get()));
        double reach = 6 + Math.min(30, Math.sqrt(energy) / 12);
        Vector3d local = body.logicalPose().transformPositionInverse(new Vector3d(point));
        Vector3d speed = new Vector3d(before).mul(0.6);
        List<BlockPos> emptied = new ArrayList<>();
        for (int k = 0; k < 400 && left > 0; k++) {
            int b = random.nextInt(Math.max(1, s.count));
            BlockPos at = BlockPos.containing(sim.layout.ox + s.x[b], sim.layout.oy + s.y[b], sim.layout.oz + s.z[b]);
            BlockState state = level.getBlockState(at);
            if (state.isAir() || state.hasBlockEntity() || local.distanceSquared(at.getX(), at.getY(), at.getZ()) > reach * reach) continue;
            // Solo planchas finas: con hueco a los dos lados y sin mar detras.
            if (!thin(at)) continue;
            if (Toughness.energy(state) * Config.RESISTENCIA.get() > energy) continue;
            left--;
            emptied.addAll(Breaker.tear(this, at, 1 + random.nextInt(6), new Vector3d(speed), random));
        }
        Breaker.dropLoose(this, emptied, speed, random);
    }

    private boolean thin(BlockPos at) {
        for (Direction d : new Direction[]{Direction.UP, Direction.NORTH, Direction.EAST}) {
            BlockPos a = at.relative(d), b = at.relative(d.getOpposite());
            if (roomAt(a) != 0 && roomAt(b) != 0) return true;
        }
        return false;
    }

    /** Los lados del barco que ahora miran hacia abajo, primero el que mas. */
    private Direction[] facingDown() {
        List<Direction> down = new ArrayList<>();
        double[] low = new double[6];
        for (Direction d : Direction.values()) {
            low[d.ordinal()] = body.logicalPose().orientation().transform(new Vector3d(d.getStepX(), d.getStepY(), d.getStepZ())).y;
            if (low[d.ordinal()] < -0.3) down.add(d);
        }
        down.sort(java.util.Comparator.comparingDouble(d -> low[d.ordinal()]));
        return down.toArray(new Direction[0]);
    }

    private double wetBefore;
    private long nextSplash;

    /**
     * Caer al mar desde alto es casi como caer al suelo: el agua no se aparta a tiempo y el fondo recibe un golpe que crece con el cuadrado de
     * la velocidad. Las botaduras de costado de verdad caen dos o tres metros sin danos; desde mas de cinco empiezan a saltar costuras.
     */
    private void slam() {
        double wet = simVolume <= 0 ? 0 : sim.wetSolids / simVolume, fresh = wet - wetBefore, v = -pre.y;
        wetBefore = wet;
        if (v < 10 || fresh < 0.002 || wet > 0.7 || locked || !Config.CHOQUES.get() || born >= 0 && level.getGameTime() - born < 240) return;
        RandomSource random = level.random;
        SolidBricks s = sim.layout.solids;
        // El golpe lo recibe la chapa que mira al agua, y cede por panos enteros, entre cuaderna y cuaderna, no bloque a bloque.
        int panels = (int) Math.max(1, Math.min(6, fresh * simVolume * 0.08)), hits = 0;
        List<BlockPos> emptied = new ArrayList<>();
        Direction[] under = facingDown();
        for (int k = 0; k < 400 && panels > 0; k++) {
            int b = random.nextInt(Math.max(1, s.count));
            // Lo que esta entrando en el agua ahora mismo.
            if (Math.abs(sim.heightOf(s.x[b], s.y[b], s.z[b]) - sim.solidTop[b]) > 2.5) continue;
            BlockPos at = BlockPos.containing(sim.layout.ox + s.x[b], sim.layout.oy + s.y[b], sim.layout.oz + s.z[b]);
            Direction face = null;
            for (Direction d : under) if (face == null && isWall(at) && !isWall(at.relative(d)) && roomAt(at.relative(d)) == 0) face = d;
            if (face == null) continue;
            panels--;
            double kick = 70 * (v / 10) * (v / 10) * (0.5 + random.nextDouble()) / Config.RESISTENCIA.get();
            int wide = 1 + random.nextInt(2), tall = 1 + random.nextInt(2);
            List<BlockPos> torn = new ArrayList<>();
            for (int i = -wide; i <= wide; i++) for (int j = -tall; j <= tall; j++) {
                BlockPos p = switch (face.getAxis()) {
                    case X -> at.offset(0, j, i);
                    case Y -> at.offset(i, 0, j);
                    case Z -> at.offset(i, j, 0);
                };
                if (!isWall(p) || isWall(p.relative(face))) continue;
                BlockState state = level.getBlockState(p);
                // En el centro del pano es donde mas se abomba.
                double dose = kick * (1 - 0.3 * Math.abs(i) / wide - 0.3 * Math.abs(j) / tall) / Toughness.energy(state);
                if (dose < 0.05) continue;
                hits++;
                float wound = woundAt(p);
                if (wound + dose < 1 || state.hasBlockEntity()) setWound(p, (float) Math.min(0.95, wound + dose));
                else torn.add(p);
            }
            if (torn.isEmpty()) continue;
            Breaker.launch(this, torn, new Vector3d(random.nextDouble() - 0.5, 0.3 * v, random.nextDouble() - 0.5), random);
            emptied.addAll(torn);
        }
        if (hits == 0) return;
        hurt();
        Breaker.dropLoose(this, emptied, new Vector3d(), random);
        if (level.getGameTime() < nextSplash) return;
        nextSplash = level.getGameTime() + 40;
        BoundingBox3dc box = body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, y = seaOver(x, z);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, x, y + 0.3, z, 500, (box.maxX() - box.minX()) / 2.5, 0.6, (box.maxZ() - box.minZ()) / 2.5, 0.9);
        level.playSound(null, x, y, z, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), net.minecraft.sounds.SoundSource.BLOCKS, 2, 0.5f);
        level.playSound(null, x, y, z, net.minecraft.sounds.SoundEvents.PLAYER_SPLASH_HIGH_SPEED, net.minecraft.sounds.SoundSource.BLOCKS, 3, 0.5f);
    }

    // ---------------------------------------------------------------- partirse en dos

    interface Side {
        boolean moves(int x, int y, int z);

        /** Si cerca de ese bloque puede haber otros que van con la otra mitad. */
        default boolean mixed(int x, int y, int z) {
            return true;
        }
    }

    /**
     * Prepara la separacion de una parte del barco: reparte el agua, marca como hueco la seccion por la que se abre y devuelve
     * los datos que se lleva la otra mitad, con posiciones respecto a anchor.
     */
    CompoundTag halve(Side side, BlockPos anchor, CompoundTag data) {
        return halve(side, anchor, data, false);
    }

    /** Con bare lo que se va es una chimenea o un mastil: donde estaba no queda ninguna sala abierta, solo el mar. */
    CompoundTag halve(Side side, BlockPos anchor, CompoundTag data, boolean bare) {
        HullLayout l = sim.layout;
        double[] gone = new double[l.roomCount + 1];
        int[] sample = new int[l.roomCount + 1];
        Arrays.fill(sample, -1);
        LongArrayList holes = new LongArrayList();
        int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int y = 0, i = 0; y < l.ny; y++) for (int z = 0; z < l.nz; z++) for (int x = 0; x < l.nx; x++, i++) {
            int r = l.labels[i] & 0xFFFF;
            if (r == 0) continue;
            int bx = l.ox + x, by = l.oy + y, bz = l.oz + z;
            boolean moves = side.moves(bx, by, bz);
            if (moves) {
                gone[r]++;
                if (sample[r] < 0) sample[r] = i;
            }
            if (!side.mixed(bx, by, bz)) continue;
            for (int[] d : around) {
                if (side.moves(bx + d[0], by + d[1], bz + d[2]) == moves) continue;
                if (moves) {
                    holes.add(new BlockPos(bx + d[0], by + d[1], bz + d[2]).subtract(anchor).asLong());
                } else {
                    int j = grid.indexOfBlock(bx + d[0], by + d[1], bz + d[2]);
                    if (j >= 0 && !bare) grid.breaches.set(j);
                }
            }
        }
        ListTag rooms = new ListTag();
        for (int r = 1; r <= l.roomCount; r++) {
            if (gone[r] == 0) continue;
            gone[r] /= l.roomCells[r];
            double water = sim.water[r] * gone[r];
            if (water < 0.01) continue;
            int layer = l.nx * l.nz, rest = sample[r] % layer;
            CompoundTag room = new CompoundTag();
            room.putLong("celda", new BlockPos(l.ox + rest % l.nx, l.oy + sample[r] / layer, l.oz + rest / l.nx).subtract(anchor).asLong());
            room.putDouble("agua", water);
            rooms.add(room);
        }
        leaving = gone;
        data.putUUID("familia", family);
        data.putBoolean("trozo", true);
        data.putDouble("eslora", built);
        if (crushed > 0) data.putDouble("reventado", crushed);
        if (coal) data.putBoolean("carbon", true);
        if (plating.size() > 0) data.putByteArray("chapa", plating.save(anchor));
        plating.saveAge(data);
        aftermath.save(data);
        flue.save(data);
        data.putBoolean("roto", broken || recentlyHurt());
        data.putLongArray("roturas", packBreaks(anchor));
        data.putLongArray("huecos", holes.toLongArray());
        data.put("salas", rooms);
        if (splitting != null && wanted != null) data.put("lastre", pack(wanted));
        dirty = true;
        CompoundTag user = new CompoundTag();
        user.put(TAG, data);
        return user;
    }

    private long[] packBreaks(BlockPos center) {
        long[] out = new long[breaks.size()];
        for (int k = 0; k < out.length; k++) {
            int[] b = breaks.get(k);
            out[k] = (long) b[0] << 32 | (b[1] - (b[0] == 1 ? center.getX() : center.getZ())) & 0xFFFFFFFFL;
        }
        return out;
    }

    /** Lo mismo cuando la parte que se va es un monton de bloques: el espacio interior va con la pared que tenga mas cerca. */
    CompoundTag halve(Collection<BlockPos> moved, BlockPos anchor) {
        HullGrid g = grid;
        byte[] owner = new byte[g.mask.length];
        int[] queue = new int[owner.length];
        int head = 0, tail = 0;
        for (BlockPos p : moved) {
            int i = g.indexOfBlock(p.getX(), p.getY(), p.getZ());
            if (i < 0 || owner[i] != 0) continue;
            owner[i] = 2;
            queue[tail++] = i;
        }
        for (int i = 0; i < owner.length; i++) {
            if (owner[i] != 0 || g.solid[i] == 0) continue;
            owner[i] = 1;
            queue[tail++] = i;
        }
        int layer = g.nx * g.nz;
        int[] steps = {1, -1, g.nx, -g.nx, layer, -layer};
        while (head < tail) {
            int i = queue[head++];
            for (int step : steps) {
                int j = i + step;
                if (j < 0 || j >= owner.length || owner[j] != 0) continue;
                owner[j] = owner[i];
                queue[tail++] = j;
            }
        }
        // Un palo o un mamparo suelto no se lleva el aire de las salas que tenia alrededor: solo un trozo de casco que de verdad las encierra.
        int air = 0;
        for (int i = 0; i < owner.length; i++) if (owner[i] == 2 && g.solid[i] == 0 && sim.layout.labels.length == owner.length && sim.layout.labels[i] != 0) air++;
        boolean hollow = air < moved.size() * Math.max(2, 0.3 * Math.sqrt(moved.size()));
        Side side = (x, y, z) -> {
            int i = g.indexOfBlock(x, y, z);
            return i >= 0 && owner[i] == 2 && (hollow || g.solid[i] != 0);
        };
        CompoundTag tag = halve(side, anchor, woundsOf(side, anchor));
        giveWater();
        return tag;
    }

    CompoundTag woundsOf(Side side, BlockPos anchor) {
        CompoundTag data = new CompoundTag();
        putWounds(data, anchor, side);
        return data;
    }

    /** Resta el agua que se ha llevado la otra parte. */
    private void giveWater() {
        if (leaving != null && sim != null && leaving.length == sim.water.length) {
            for (int r = 1; r < leaving.length; r++) {
                sim.water[r] *= 1 - leaving[r];
                sim.air[r] *= 1 - leaving[r];
            }
        }
        leaving = null;
    }

    /** Empieza a pasar unos bloques a un cuerpo nuevo. El primero de la lista queda en el centro de su parcela. */
    void separate(List<BlockPos> moved, Side side, Hinge.Plan plan) {
        if (splitting != null || sim == null) return;
        held = null;
        studying = false;
        splitting = new Splitting(this, moved, side, plan, null);
    }

    /** El cuerpo ha desaparecido: si se estaba separando, la otra mitad queda libre. */
    void abandon() {
        tidy();
        for (Hinge joint : List.copyOf(hinges)) joint.undo();
        for (Parting p : partings) p.end();
        partings.clear();
        power.forget(level);
        if (splitting != null) splitting.finish();
        if (landing != null) landing.stop();
        if (mire != null) mire.leave();
        if (vigil == 1 && body.isRemoved()) Vigil.set(this, false);
        splitting = null;
    }

    public boolean isSplitting() {
        return splitting != null;
    }

    /** Si es la mitad nueva de un barco que todavia se esta separando: espera quieta a que la suelten. */
    private boolean waiting() {
        return splitting == null && Splitting.involves(body);
    }

    /** Estudia lo que queda del barco, sin usarlo hasta que termine la separacion. */
    void study() {
        studying = true;
        dirty = true;
        nextAnalysis = 0;
    }

    boolean studied() {
        return held != null;
    }

    void adopt() {
        giveWater();
        Analysis ready = held;
        held = null;
        studying = false;
        if (ready != null) apply(ready);
        else dirty = true;
    }

    private void putWounds(CompoundTag data, BlockPos center, Side side) {
        LongOpenHashSet keys = new LongOpenHashSet(traces.keySet());
        keys.addAll(wounds.keySet());
        LongArrayList at = new LongArrayList();
        ByteArrayList how = new ByteArrayList();
        IntArrayList marks = new IntArrayList();
        ByteArrayList colors = new ByteArrayList();
        for (long key : keys) {
            BlockPos pos = BlockPos.of(key);
            if (side != null && !side.moves(pos.getX(), pos.getY(), pos.getZ())) continue;
            at.add(pos.subtract(center).asLong());
            how.add((byte) Math.round(wounds.get(key) * 100));
            marks.add(traces.get(key));
            colors.add(smears.get(key));
        }
        if (at.isEmpty()) return;
        if (!smears.isEmpty()) data.putByteArray("pinturas", colors.toByteArray());
        data.putLongArray("heridas", at.toLongArray());
        data.putByteArray("gravedad", how.toByteArray());
        data.putIntArray("huellas", marks.toIntArray());
    }

    private void loadWounds() {
        BlockPos center = body.getPlot().getCenterBlock();
        long[] at = saved().getLongArray("heridas");
        byte[] how = saved().getByteArray("gravedad");
        int[] marks = saved().getIntArray("huellas");
        byte[] colors = saved().getByteArray("pinturas");
        for (int i = 0; i < Math.min(at.length, how.length); i++) {
            BlockPos pos = BlockPos.of(at[i]).offset(center);
            if (i < marks.length && marks[i] != 0 && grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ()) >= 0) {
                traces.put(pos.asLong(), marks[i]);
                if (i < colors.length && colors[i] != 0) smears.put(pos.asLong(), colors[i]);
                changedWounds.add(pos.asLong());
                woundsChanged = true;
            }
            if (how[i] > 0) setWound(pos, how[i] / 100f);
        }
    }

    // ---------------------------------------------------------------- pronostico

    private CompletableFuture<Forecast.Result> forecast;

    private Forecast.Result lastForecast;
    private long nextForecast;

    /** Ultimo pronostico terminado; pide otro si ha pasado ese numero de ticks. Puede ser null. */
    public Forecast.Result forecastEvery(int ticks) {
        long now = level.getGameTime();
        if (now >= nextForecast && (forecast == null || forecast.isDone())) {
            nextForecast = now + ticks;
            forecast().thenAccept(r -> level.getServer().execute(() -> lastForecast = r));
        }
        return lastForecast;
    }

    /** Calcula en segundo plano cuanto le queda al barco. Mientras se calcula devuelve el mismo resultado pendiente. */
    public CompletableFuture<Forecast.Result> forecast() {
        if (forecast != null && !forecast.isDone()) return forecast;
        MassData mass = body.getMassTracker();
        if (sim == null || sim.layout.solids.count == 0 || mass == null || mass.isInvalid()) return CompletableFuture.completedFuture(null);
        HullLayout l = sim.layout;
        FloodSim copy = new FloodSim(l);
        copy.copyState(sim);
        copy.dischargeCoefficient = Config.CAUDAL.get();
        copy.airLeakTime = Config.FUGA_DE_AIRE.get() * (piece ? 0.2 : 1);
        copy.seepTime = broken ? SEEP : 0;
        BoundingBox3dc box = body.boundingBox();
        double surface = sea.at(level, (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2, box.minY(), box.maxY(), level.getGameTime()).height;
        if (surface <= SeaMap.DRY / 2) {
            for (double h : sim.brickSea) surface = Math.max(surface, h);
            if (surface <= SeaMap.DRY / 2) return CompletableFuture.completedFuture(null);
        }
        updateFloodWeight();
        Vector3dc com = mass.getCenterOfMass();
        Forecast.Body weight = new Forecast.Body(mass.getMass(), com.x() - l.ox + ballast[0], com.y() - l.oy + ballast[1], com.z() - l.oz + ballast[2],
                DimensionPhysicsData.getGravity(level).length(), salt * WATER_WEIGHT, salt * floodWeight);
        Pose3dc pose = body.logicalPose();
        updatePose(pose);
        Vector3dc c = pose.rotationPoint();
        double origin = pose.position().y() + up.x * (l.ox - c.x()) + up.y * (l.oy - c.y()) + up.z * (l.oz - c.z()), top = surface;
        double ux = up.x, uy = up.y, uz = up.z;
        forecast = CompletableFuture.supplyAsync(() -> new Forecast(copy, weight, ux, uy, uz, origin, top).run(6 * 3600, 8_000_000_000L), ShipManager.WORKERS);
        return forecast;
    }

    /** Sala del punto del mundo, o 0. */
    private int roomAt(double x, double y, double z) {
        if (sim == null || !body.boundingBox().contains(x, y, z)) return 0;
        body.logicalPose().transformPositionInverse(tmp.set(x, y, z));
        return sim.layout.roomAtBlock((int) Math.floor(tmp.x), (int) Math.floor(tmp.y), (int) Math.floor(tmp.z));
    }

    /** Sala de un bloque del barco, o 0 si es exterior. */
    public int roomAt(BlockPos block) {
        return sim == null ? 0 : sim.layout.roomAtBlock(block.getX(), block.getY(), block.getZ());
    }

    double surfaceAt(double x, double y, double z) {
        int room = roomAt(x, y, z);
        return room == 0 ? ShipWater.OUTSIDE : sim.water[room] > 0.01 ? sim.surfaceOver(room, tmp.x - sim.layout.ox, tmp.y - sim.layout.oy, tmp.z - sim.layout.oz) : ShipWater.DRY;
    }

    Vec3 currentAt(double x, double y, double z) {
        return jets.length == 0 ? Vec3.ZERO : ShipWater.current(sim.layout, body.logicalPose(), jets, x, y, z);
    }

    /** Lo que no es de ninguna sala es la mar, salvo que haya un bloque: detras de una puerta que da a una pared, a un mueble o a otra puerta no hay agua que empuje. */
    public static boolean walled(net.minecraft.world.level.BlockGetter level, BlockPos block) {
        BlockState s = level.getBlockState(block);
        return !s.isAir() && !s.getCollisionShape(level, block).isEmpty();
    }

    /** Lo mismo, pero solo el agua, sin el aire apretado: lo que nota quien intenta abrir una puerta a mano. */
    double waterAt(BlockPos block, double x, double y, double z) {
        int room = roomAt(block);
        return room == 0 ? headAt(block, x, y, z) : sim.water[room] < 0.5 ? 0 : Math.max(0, sim.headAt(room, y) - sim.gauge[room]);
    }

    /** Presion en metros de agua junto a un bloque, para saber si aguanta una puerta. */
    double headAt(BlockPos block, double x, double y, double z) {
        int room = roomAt(block);
        if (room != 0) return sim.headAt(room, y);
        if (walled(level, block)) return 0;
        BoundingBox3dc box = body.boundingBox();
        return Math.max(0, sea.at(level, x, z, box.minY(), box.maxY(), level.getGameTime()).height - y);
    }

    /** Saca agua de la sala de un bloque si llega hasta el. */
    public boolean takeWater(BlockPos block, double volume, boolean simulate) {
        int room = roomAt(block);
        if (room == 0 || sim.water[room] < 0.5) return false;
        body.logicalPose().transformPosition(tmp.set(block.getX() + 0.5, block.getY() + 0.1, block.getZ() + 0.5));
        if (tmp.y > sim.level[room]) return false;
        if (!simulate) sim.changeWater(room, -volume);
        return true;
    }

    /** Vierte agua en la sala de un bloque; si da al exterior, cae por la borda. */
    public boolean pourWater(BlockPos block, double volume, boolean simulate) {
        if (sim == null) return false;
        int room = roomAt(block);
        if (room == 0) return true;
        if (sim.water[room] >= sim.capacity(room)) return false;
        if (!simulate) sim.changeWater(room, volume);
        return true;
    }

    boolean take(Vec3 point, double volume) {
        int room = roomAt(point.x, point.y, point.z);
        if (room == 0 || sim.water[room] < 0.05) return false;
        sim.changeWater(room, -volume);
        return true;
    }

    boolean pour(Vec3 point, double volume) {
        int room = roomAt(point.x, point.y, point.z);
        if (room == 0 || sim.water[room] >= sim.capacity(room)) return false;
        sim.changeWater(room, volume);
        return true;
    }

    public WaterPayload.Jet[] jets() {
        return jets;
    }

    public void drain() {
        if (sim == null) return;
        for (int r = 1; r <= sim.layout.roomCount; r++) sim.setWater(r, 0);
        sentWater = new float[0];
        save();
    }

    // ---------------------------------------------------------------- envio a los jugadores

    private void sync() {
        Collection<UUID> tracking = body.getTrackingPlayers();
        sent.keySet().retainAll(tracking);
        if (tracking.isEmpty()) return;
        List<ServerPlayer> outdated = new ArrayList<>(), current = new ArrayList<>();
        for (UUID id : tracking) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            if (sent.getOrDefault(id, -1) != version) outdated.add(player);
            else current.add(player);
        }
        for (ServerPlayer player : outdated) {
            int parts = Math.max(1, (packed.length + LayoutPayload.MAX_PART - 1) / LayoutPayload.MAX_PART);
            for (int i = 0; i < parts; i++) {
                byte[] piece = Arrays.copyOfRange(packed, i * LayoutPayload.MAX_PART, Math.min(packed.length, (i + 1) * LayoutPayload.MAX_PART));
                PacketDistributor.sendToPlayer(player, new LayoutPayload(body.getUniqueId(), version, i, parts, piece));
            }
            PacketDistributor.sendToPlayer(player, new StatePayload(body.getUniqueId(), power.state()));
            sent.put(player.getUUID(), version);
        }
        if (sentPower != power.state()) {
            sentPower = power.state();
            StatePayload state = new StatePayload(body.getUniqueId(), sentPower);
            for (ServerPlayer player : current) PacketDistributor.sendToPlayer(player, state);
        }
        if (smoke.smoky() || sentSmoke.length > 0) {
            byte[] now = smoke.smoky() ? smoke.pack() : new byte[0];
            boolean moved = now.length != sentSmoke.length;
            for (int r = 1; r < now.length && !moved; r++) moved = Math.abs((now[r] & 0xFF) - (sentSmoke[r] & 0xFF)) > 5;
            if (moved || !outdated.isEmpty()) {
                SmokePayload cloud = new SmokePayload(body.getUniqueId(), version, now);
                for (ServerPlayer player : moved ? current : List.<ServerPlayer>of()) PacketDistributor.sendToPlayer(player, cloud);
                for (ServerPlayer player : outdated) PacketDistributor.sendToPlayer(player, cloud);
                if (moved) sentSmoke = now;
            }
        }
        int rooms = sim.layout.roomCount;
        float[] water = new float[rooms + 1];
        boolean changed = sentWater.length != water.length;
        for (int r = 1; r <= rooms; r++) {
            water[r] = (float) Math.min(sim.water[r], sim.capacity(r));
            if (!changed && Math.abs(water[r] - sentWater[r]) > 1e-3 * sim.capacity(r) + 0.01) changed = true;
        }
        changed |= jets.length > 0 || sentJets;
        if (!changed && outdated.isEmpty()) return;
        WaterPayload payload = new WaterPayload(body.getUniqueId(), version, water, jets);
        for (ServerPlayer player : outdated) PacketDistributor.sendToPlayer(player, payload);
        if (changed) {
            for (ServerPlayer player : current) PacketDistributor.sendToPlayer(player, payload);
            sentWater = water;
            sentJets = jets.length > 0;
        }
    }

    private WaterPayload.Jet[] collectJets() {
        HullLayout l = sim.layout;
        List<Integer> active = new ArrayList<>();
        boolean[] gaping = broken ? sim.gaping() : null;
        for (int o = 0; o < l.openingCount; o++) {
            if (gaping != null && (l.oa[o] == 0 || l.ob[o] == 0) && gaping[l.oa[o] + l.ob[o]]) continue;
            if (Math.abs(sim.flow[o]) > (l.crack[o] ? 0.005f : 0.02f) || sim.airFlow[o] > 0) active.add(o);
        }
        if (active.size() > FAR_JETS) {
            // Un transatlantico que se inunda tiene cientos de pasos de agua: el de la ventana que se acaba de romper al lado de alguien va siempre, por pequeno que sea.
            List<Vector3d> eyes = new ArrayList<>();
            for (UUID id : body.getTrackingPlayers()) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
                if (player != null) eyes.add(body.logicalPose().transformPositionInverse(new Vector3d(player.getX(), player.getEyeY(), player.getZ())).sub(l.ox, l.oy, l.oz));
            }
            Map<Integer, Double> far = new HashMap<>();
            for (int o : active) {
                double best = 1e9;
                for (Vector3d e : eyes) best = Math.min(best, e.distance(l.px[o], l.py[o], l.pz[o]));
                far.put(o, best);
            }
            List<Integer> near = new ArrayList<>(active), rest = new ArrayList<>();
            near.removeIf(o -> far.get(o) > NEAR && rest.add(o));
            if (near.size() > NEAR_JETS) {
                near.sort((a, b) -> Double.compare(far.get(a), far.get(b)));
                rest.addAll(near.subList(NEAR_JETS, near.size()));
                near = near.subList(0, NEAR_JETS);
            }
            rest.sort((a, b) -> Float.compare(strength(b), strength(a)));
            active = new ArrayList<>(near);
            active.addAll(rest.subList(0, Math.min(rest.size(), FAR_JETS)));
        }
        WaterPayload.Jet[] jets = new WaterPayload.Jet[active.size()];
        for (int i = 0; i < jets.length; i++) {
            int o = active.get(i);
            boolean forward = sim.flow[o] >= 0;
            jets[i] = new WaterPayload.Jet(l.px[o], l.py[o], l.pz[o], l.ex[o], l.ey[o], l.ez[o], l.axis[o],
                    (byte) (forward ? l.dir[o] : -l.dir[o]), forward ? l.ob[o] : l.oa[o], forward ? l.oa[o] : l.ob[o],
                    Math.abs(sim.flow[o]), sim.speed[o], sim.airFlow[o], l.crack[o]);
        }
        return jets;
    }

    private float strength(int opening) {
        return Math.abs(sim.flow[opening]) + 0.2f * sim.airFlow[opening];
    }

    // ---------------------------------------------------------------- guardado

    /** Las posiciones se guardan respecto al centro de la parcela, que puede cambiar al recargar. */
    void save() {
        if (sim == null) return;
        CompoundTag data = new CompoundTag();
        BlockPos center = body.getPlot().getCenterBlock();
        long[] breaches = grid.breaches.stream().mapToLong(i -> {
            int layer = grid.nx * grid.nz, rest = i % layer;
            return new BlockPos(grid.ox + rest % grid.nx, grid.oy + i / layer, grid.oz + rest / grid.nx).subtract(center).asLong();
        }).toArray();
        data.putLongArray("huecos", breaches);
        ListTag rooms = new ListTag();
        HullLayout l = sim.layout;
        for (int r = 1; r <= l.roomCount; r++) {
            if (sim.water[r] < 0.01) continue;
            int i = l.sample[r], layer = l.nx * l.nz, rest = i % layer;
            CompoundTag room = new CompoundTag();
            room.putLong("celda", new BlockPos(l.ox + rest % l.nx, l.oy + i / layer, l.oz + rest / l.nx).subtract(center).asLong());
            room.putDouble("agua", Math.min(sim.water[r], sim.capacity(r)));
            if (!sim.vented[r] && sim.gauge[r] > 0.2) room.putDouble("aire", sim.air[r]);
            rooms.add(room);
        }
        data.put("salas", rooms);
        if (!spent.isEmpty()) data.putLongArray("reventadas", spent.toLongArray());
        if (landings > 0) data.putInt("posado", landings);
        // Lo que descansa encima de un pecio se guarda como si estuviera clavado: al volver a entrar no puede empujarlo.
        boolean fixed = mired || perch != null;
        if (bedded || fixed) data.putBoolean("acostado", true);
        if (fixed) data.putBoolean("enterrado", true);
        if (strand.active()) data.putBoolean("varado", true);
        helm.save(data);
        if (fixed) data.putDouble("nivel", mired ? mudLevel : body.boundingBox().minY());
        if (mired && !Double.isNaN(crest)) data.putDouble("cresta", crest);
        if (bend != null && bend.degrees() > 0) data.put("doblez", bend.save());
        if (mire != null && mire.touched()) data.putDouble("clavado", mire.level());
        if (plating.size() > 0) data.putByteArray("chapa", plating.save());
        plating.saveAge(data);
        aftermath.save(data);
        flue.save(data);
        if (grown > 0) data.putInt("algas", grown);
        if (mourned) data.putBoolean("llorado", true);
        if (tower) data.putBoolean("torre", true);
        putWounds(data, center, null);
        data.putUUID("familia", family);
        data.putBoolean("trozo", piece);
        data.putDouble("eslora", built);
        if (crushed > 0) data.putDouble("reventado", crushed);
        if (coal) data.putBoolean("carbon", true);
        data.putBoolean("roto", broken);
        data.putLongArray("roturas", packBreaks(center));
        if (wanted != null) data.put("lastre", pack(wanted));
        CompoundTag user = body.getUserDataTag();
        if (user == null) {
            if (breaches.length == 0 && rooms.isEmpty() && wounds.isEmpty() && traces.isEmpty() && !piece && landings == 0 && !tower && !fixed) return;
            user = new CompoundTag();
        }
        user.put(TAG, data);
        body.setUserDataTag(user);
    }

    private static ListTag pack(double[] values) {
        ListTag list = new ListTag();
        for (double d : values) list.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        return list;
    }

    private CompoundTag saved() {
        CompoundTag user = body.getUserDataTag();
        return user == null ? new CompoundTag() : user.getCompound(TAG);
    }

    private void loadBreaches() {
        BlockPos center = body.getPlot().getCenterBlock();
        for (long key : saved().getLongArray("huecos")) {
            BlockPos pos = BlockPos.of(key).offset(center);
            int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
            if (i >= 0 && grid.mask[i] != 0) grid.breaches.set(i);
        }
    }

    private void loadWater(FloodSim target) {
        BlockPos center = body.getPlot().getCenterBlock();
        ListTag rooms = saved().getList("salas", Tag.TAG_COMPOUND);
        for (int k = 0; k < rooms.size(); k++) {
            BlockPos pos = BlockPos.of(rooms.getCompound(k).getLong("celda")).offset(center);
            int room = target.layout.roomAtBlock(pos.getX(), pos.getY(), pos.getZ());
            if (room == 0) continue;
            target.setWater(room, rooms.getCompound(k).getDouble("agua"));
            if (rooms.getCompound(k).contains("aire")) target.air[room] = rooms.getCompound(k).getDouble("aire");
        }
    }
}
