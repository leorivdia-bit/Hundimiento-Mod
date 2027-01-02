package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.Girder;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * La espina dorsal del barco: cuando el agua embarcada o un golpe doblan el casco mas de lo que aguanta, se abre una grieta que
 * recorre la seccion de cubierta a quilla (o al reves) y el barco se parte en dos, como el Titanic.
 */
public final class Backbone {
    private final Ship ship;
    private double strain, ratio;
    private boolean cut, alongX, fromTop;
    private int slice, low, high;
    private double front, pace;
    /** Trozos que ha soltado esta rotura: en un barco enorme no hace falta que salgan cientos. */
    private int pieces;
    private static final int MAX_PIECES = 16;
    private int nextGroan;
    private final Girder.Load load = new Girder.Load();

    private long again = Long.MIN_VALUE;
    private int tries;

    Backbone(Ship ship) {
        this.ship = ship;
    }

    /**
     * Lo que se han ido aflojando las uniones de un casco que lleva rato casi al limite: los remaches empiezan a resbalar a la mitad de su carga, cada uno que salta deja mas a los
     * de al lado, y lo que aguanta un minuto no lo aguanta media hora (Mengot y Woytowich, 2010). De 0 a 1,5: cada punto quita un diez por ciento.
     */
    private double tired;
    private static final double WEARS = 1500;
    /**
     * Y mucho mas que el rato cuenta lo que se mueve la carga: cada tanto de agua que entra con el casco casi al limite dobla otras costuras, y las que ya resbalaron no vuelven. Esta es la parte
     * del barco que hay que llenar en ese estado para gastar un punto. Un barco tocado que se queda quieto, aguanta; uno que se sigue hundiendo, no.
     */
    private static final double FLOODS = 0.07;
    private double filled = -1;

    /** Esfuerzo actual comparado con el que aguanta el casco. */
    public double ratio() {
        return ratio;
    }

    public boolean breaking() {
        return cut || sorting != null;
    }

    /** up y side son las fuerzas de un golpe por rebanadas, hacia arriba y de lado, o null en el control normal. */
    void check(double[] up, double[] side, double seconds) {
        FloodSim sim = ship.sim();
        Girder girder = ship.girder();
        if (cut || sim == null || girder == null || sim.stations == null || !Config.SE_PARTE.get()) return;
        // Un pecio metido en la arena esta apoyado de punta a punta: ya no se parte.
        if (ship.isBuried()) return;
        // Bajo el agua el peso y el empuje se reparten y el casco deja de doblarse; y medio barco solo vuelve a partirse si es muy largo.
        // Y un trozo que nace ya en el fondo, encajado en otro, no flota ni se dobla por su peso: sus cuentas no valen.
        if (up == null && side == null && (ship.sunk() || ship.inMud() || sim.lift > 3 * ship.weight() || ship.level().getGameTime() < again || ship.isPiece() && !ship.mayBreakAgain())) {
            strain = ratio = 0;
            return;
        }
        double along = ship.upAlong(sim.alongX);
        load.stations = sim.stations;
        load.gravity = DimensionPhysicsData.getGravity(ship.level()).length();
        load.up = up == null && side == null ? reaction(girder, along) : up;
        load.side = side;
        load.upright = Math.sqrt(Math.max(0, 1 - along * along));
        SolidBricks s = sim.layout.solids;
        double length = 1 + (sim.alongX ? s.maxX - s.minX : s.maxZ - s.minZ), beam = 1 + (sim.alongX ? s.maxZ - s.minZ : s.maxX - s.minX);
        load.waves = Girder.waveMoment(length, beam, ship.seaState());
        Girder.Bending b = girder.bend(sim.alongX, load);
        boolean hit = up != null || side != null;
        ratio = b.ratio() / Config.RESISTENCIA.get();
        if (!hit) {
            double now = sim.totalWater() / Math.max(1, sim.layout.totalRoomCells()), more = filled < 0 ? 0 : Math.max(0, Math.min(0.02, now - filled));
            filled = now;
            tired = Math.min(1.5, tired + Math.max(0, Math.min(1.5, (ratio - 0.85) / 0.1)) * (seconds / WEARS + more / FLOODS));
            ratio *= 1 + 0.1 * tired;
        }
        // Partirse no puede esperar a las cuentas: cuando se ve venir, se van haciendo.
        if (!hit && ratio > 0.93 && ship.woundCount() + sim.totalWater() > 20 && !Rupture.rushed(ship.level())) {
            int at = b.slice() + (sim.alongX ? sim.layout.ox : sim.layout.oz);
            if (ahead == null || !ahead.handy() || !ahead.serves(ship, sim.alongX, at, b.fromTop()) && (ahead.ready() || spare)) ahead = Rupture.start(ship, sim.alongX, at, b.fromTop(), (int) length, false);
        } else if (ratio < 0.86 && !spare) ahead = null;
        // En un barco enorme, por si acaso y sin prisa, se tiene ya calculado como se abriria por el centro: asi no hay que esperar nada ni con una orden ni con una carga.
        if (!spare && ahead == null && !ship.isPiece() && !ship.sunk() && hullish(length) && ship.level().getGameTime() > ready && !Rupture.rushed(ship.level())) {
            if (ready == 0) ready = ship.level().getGameTime() + 200;
            else {
                spare = true;
                ahead = Rupture.start(ship, sim.alongX, middle(sim), true, (int) length, true);
            }
        }
        // Un barco sano nunca se parte por su propio peso, por raro que sea su reparto de bloques.
        boolean hurt = hit || ship.woundCount() > 20 || sim.totalWater() > 0.03 * sim.layout.totalRoomCells();
        if (!hurt || ratio < 1) {
            strain = Math.max(0, strain - 0.3 * seconds);
            if (hurt && ratio > 0.6 && --nextGroan <= 0) groan();
            return;
        }
        strain += (0.5 + ratio - 1) * seconds;
        if (--nextGroan <= 0) groan();
        // Una carga que se queda, como el peso del agua, lo acaba partiendo en cuanto pasa de lo que aguanta: en el acto. Un golpe, en cambio, dura poco, y lo que cuenta es lo que le da
        // tiempo a doblarlo: si pasa de lo que puede girar la seccion antes de rasgarse hasta la mitad de su alto, se parte.
        if (strain > 0.2 || hit && turned(girder, b, sim, ratio, PULSE, 1 + 0.95 * sim.totalWater() / Math.max(1, girder.mass())) >= 2) start(b.slice(), sim.alongX, b.fromTop());
    }

    /** Lo que dura el empujon de la burbuja de una explosion bajo el casco: la cuarta parte de su primer latido, de unas seis decimas con 20 kilos (Cole, 1948). */
    private static final double PULSE = 0.15;

    /** Lo que gira la seccion en un golpe, en veces lo que puede girar antes de que se empiece a rasgar: con 1 se abre la chapa mas estirada, y con 2 la grieta llega al eje y ya no la para nada. */
    private double turned(Girder girder, Girder.Bending b, FloodSim sim, double ratio, double time, double extra) {
        return girder.turn(sim.alongX, b.slice(), ratio, time, extra) / girder.give(ship.isTimberHull() ? com.leorivdia.hundimiento.core.Mould.WOOD : com.leorivdia.hundimiento.core.Mould.STEEL, !ship.isTimberHull());
    }

    /**
     * El golpe contra el fondo: si cae de punta, el resto del barco sigue empujando detras y le parte el lomo. slices es como se reparte la reaccion
     * del terreno por las rebanadas, speed la velocidad con la que llega y depth lo que se clava. Frena el barco, el agua que lleva dentro y la que
     * arrastra por fuera; y despues todo lo que el mar ya no sostiene se queda apoyado ahi. Asi se rajo la proa del Britannic, que toco fondo con la
     * popa todavia fuera del agua. Un pecio que ya cae entero por debajo del agua, en cambio, se frena en el barro: se dobla y se agrieta, como la proa
     * del Titanic, pero llega entero.
     */
    double strike(double[] slices, double speed, double depth, double most, boolean pinned) {
        FloodSim sim = ship.sim();
        Girder girder = ship.girder();
        if (cut || slices == null || sim == null || girder == null || sim.stations == null || !Config.SE_PARTE.get() || slices.length != (sim.alongX ? sim.layout.nx : sim.layout.nz)) return 0.5;
        load.stations = sim.stations;
        load.side = null;
        load.gravity = DimensionPhysicsData.getGravity(ship.level()).length();
        double along = ship.upAlong(sim.alongX), mass = girder.mass(), moving = 2 * (mass + 0.95 * sim.totalWater());
        load.upright = Math.sqrt(Math.max(0, 1 - along * along));
        load.waves = 0;
        double hit = Math.min(most, girder.thrust(sim.alongX, slices, moving, speed, depth)), rest = pinned ? unheld(mass) : 0;
        double[] up = new double[slices.length];
        for (int i = 0; i < up.length; i++) up[i] = slices[i] * (hit + rest);
        load.up = up;
        Girder.Bending b = girder.bend(sim.alongX, load);
        load.up = null;
        // No hay dos cascos iguales: el limite del acero cambia un siete por ciento arriba o abajo de una colada a otra.
        double blow = b.ratio() / Config.RESISTENCIA.get() * (0.93 + 0.14 * ship.level().random.nextDouble());
        // Lo que tarda en pararse: lo que traia, entre lo que lo frena.
        double time = moving * speed / Math.max(1, hit), gone = turned(girder, b, sim, blow, time, moving / Math.max(1, mass));
        Hundimiento.LOG.info("El golpe contra el fondo dobla el casco {} al {}% de lo que aguanta, durante {} s: gira {} veces lo que puede antes de rasgarse", ship.body.getUniqueId(), Math.round(100 * blow), Math.round(100 * time) / 100.0, Math.round(10 * gone) / 10.0);
        // Un casco que llega entero al fondo ya lo tiene resuelto el armazon, con todo el barco y las fuerzas de verdad: si se tiene que partir, se parte ahi, y en el acto.
        if (!pinned && ship.moulded()) return blow;
        if (gone >= 2) start(b.slice(), sim.alongX, b.fromTop());
        else if (blow > 1 && !pinned && !Config.ARMAZON.get()) buckle(b.slice(), sim.alongX, blow);
        return blow;
    }

    /** Peso que el mar ya no sostiene, en kN: con la proa en el fondo, descansa en ella. */
    private double unheld(double mass) {
        double held = 0;
        for (double s : ship.sim().stations) held += s;
        return Math.max(0, mass * load.gravity - held);
    }

    /** Reaccion del fondo en el extremo que apoya, mientras la otra punta sigue a flote. Null si no es el caso. */
    private double @org.jetbrains.annotations.Nullable [] reaction(Girder girder, double along) {
        if (ship.landings() == 0 || Math.abs(along) < 0.06) return null;
        FloodSim sim = ship.sim();
        SolidBricks s = sim.layout.solids;
        int first = sim.alongX ? s.minX : s.minZ, last = sim.alongX ? s.maxX : s.maxZ, wide = Math.max(3, (last - first) / 20);
        double[] up = new double[sim.alongX ? sim.layout.nx : sim.layout.nz];
        double rest = unheld(girder.mass()) / wide;
        // along es positivo si el extremo de coordenadas altas mira hacia arriba: entonces apoya el otro.
        for (int k = 0; k < wide; k++) up[Math.max(0, Math.min(up.length - 1, along > 0 ? first + k : last - k))] += rest;
        return up;
    }

    /** No llega a partirse, pero el casco queda rajado de arriba abajo por donde mas ha sufrido, como la proa del Titanic. */
    private void buckle(int slice, boolean alongX, double blow) {
        var l = ship.sim().layout;
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        int at = slice + (alongX ? l.ox : l.oz), c0 = alongX ? l.oz : l.ox, c1 = c0 + (alongX ? l.nz : l.nx);
        double wave = random.nextDouble() * 6;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = l.oy; y < l.oy + l.ny; y++) for (int c = c0; c < c1; c++) {
            int a = at + (int) Math.round(1.6 * Math.sin(0.7 * y + wave) + 0.8 * Math.sin(0.5 * c));
            p.set(alongX ? a : c, y, alongX ? c : a);
            if (level.getBlockState(p).isAir() || random.nextDouble() > 0.12 + 0.12 * blow) continue;
            ship.setWound(p.immutable(), Math.max(ship.woundAt(p), (float) (0.45 + 0.5 * random.nextDouble())));
        }
        Vector3d q = ship.somewhere(random);
        level.playSound(null, q.x, q.y, q.z, ship.isMetal() ? Sounds.CLANG : Sounds.SPLINTER, SoundSource.BLOCKS, 2.5f, 0.8f);
        ship.hurt();
    }

    /**
     * El extremo por el que se ha roto un barco queda en voladizo, con las cubiertas colgando: al rato se desprende otro trozo de casco entero, como
     * la seccion central del Titanic, que bajo suelta entre las dos mitades.
     */
    void shed(boolean alongX, int broken) {
        FloodSim sim = ship.sim();
        if (cut || ship.isSplitting() || sim == null || sim.alongX != alongX || !Config.SE_PARTE.get()) return;
        SolidBricks s = sim.layout.solids;
        int first = alongX ? s.minX : s.minZ, last = alongX ? s.maxX : s.maxZ, length = last - first + 1, at = broken - (alongX ? sim.layout.ox : sim.layout.oz);
        int wide = (int) Math.max(4, Math.min(14, length * (0.10 + 0.06 * ship.level().random.nextDouble()))), slice = at < (first + last) / 2 ? Math.max(first, at) + wide : Math.min(last, at) - wide;
        if (slice <= first + 3 || slice >= last - 3) return;
        start(slice, alongX, ship.level().random.nextBoolean());
        shedding = true;
        pace *= 1.6;
    }

    private boolean shedding;

    /** El casco se queja mucho antes de romperse. */
    private void groan() {
        ServerLevel level = ship.level();
        nextGroan = 6 + level.random.nextInt(10);
        Vector3d p = ship.somewhere(level.random);
        boolean metal = ship.isMetal();
        float volume = (float) Math.min(2.5, 0.6 + ratio * 0.8);
        level.playSound(null, p.x, p.y, p.z, metal ? Sounds.GROAN : Sounds.WOOD_GROAN, SoundSource.BLOCKS, volume, 0.8f + level.random.nextFloat() * 0.3f);
    }

    // ---------------------------------------------------------------- rotura

    /** Parte el barco sin esperar a que ceda, por donde mas esta sufriendo de la parte central. */
    public void force() {
        FloodSim sim = ship.sim();
        if (cut || ship.isSplitting() || sim == null) return;
        start(weakest(sim), sim.alongX, true);
    }

    /** La rebanada de la parte central que mas sufre, contada en la rejilla. */
    private int weakest(FloodSim sim) {
        SolidBricks s = sim.layout.solids;
        boolean x = sim.alongX;
        int first = x ? s.minX : s.minZ, last = x ? s.maxX : s.maxZ, slice = (first + last) / 2;
        if (ship.girder() != null && sim.stations != null) {
            load.stations = sim.stations;
            load.up = load.side = null;
            load.upright = 1;
            load.waves = Girder.waveMoment(last - first + 1, 1 + (x ? s.maxZ - s.minZ : s.maxX - s.minX), 0.3);
            Girder.Bending b = ship.girder().bend(x, load);
            if (b.ratio() > 0) slice = b.slice();
        }
        int edge = (int) (0.36 * (last - first));
        return Math.max(first + edge, Math.min(last - edge, slice));
    }

    private int middle(FloodSim sim) {
        return weakest(sim) + (sim.alongX ? sim.layout.ox : sim.layout.oz);
    }

    private boolean hullish(double length) {
        return length > 90 && Config.ARMAZON.get();
    }

    /** Si ya se ha calculado de antemano como se partiria, y desde cuando se puede. */
    private boolean spare;
    private long ready;

    void start(int slice, boolean alongX, boolean fromTop) {
        SolidBricks s = ship.sim().layout.solids;
        var l = ship.sim().layout;
        this.cut = true;
        // Si no llega a separarse nada, no se vuelve a intentar enseguida.
        again = ship.level().getGameTime() + 200L * ++tries;
        this.alongX = alongX;
        this.fromTop = fromTop;
        this.slice = slice + (alongX ? l.ox : l.oz);
        low = l.oy + s.minY;
        high = l.oy + s.maxY;
        ship.hurt();
        front = 0;
        pieces = 0;
        shedding = false;
        // En un barco pequeno los dientes de la rotura tambien son pequenos.
        double rough = Math.max(0.4, Math.min(1, Math.min(high - low + 1, alongX ? s.maxZ - s.minZ + 1 : s.maxX - s.minX + 1) / 15.0));
        crack = new Crack(alongX, this.slice, ship.level().random.nextLong(), l.oy, l.ny, alongX ? l.oz : l.ox, alongX ? l.nz : l.nx, rough);
        double length = alongX ? s.maxX - s.minX : s.maxZ - s.minZ;
        pace = (high - low + 1) / (20 * Math.max(1, Math.min(4, length / 60)));
        // Si se venia venir, ya esta calculado o a medias.
        rupture = ahead != null && ahead.handy() && ahead.serves(ship, alongX, this.slice, fromTop) ? ahead : Rupture.start(ship, alongX, this.slice, fromTop, (int) length + 1, false);
        ahead = null;
        // El estallido de la chapa al ceder se oye en el mismo instante.
        roar();
        Hundimiento.LOG.info("El casco {} se parte por la rebanada {} (esfuerzo {})", ship.body.getUniqueId(), this.slice, ratio);
    }

    /** Por donde va la grieta en cada punto de la seccion: rompe en zigzag, no a cuchillo. Se calcula una vez para todo el barco. */
    private static final class Crack {
        /** Lo mas que se desvia de la rebanada. */
        static final int WIDTH = 5;
        final boolean alongX;
        final int slice, y0, c0, ny, nc;
        final byte[] jag;
        /** Si lo ha calculado el armazon, de ahi sale de que lado queda cada cosa. */
        @org.jetbrains.annotations.Nullable Rupture torn;

        /** Hasta donde hay bloques de las dos mitades mezclados. */
        int width() {
            return torn == null ? WIDTH : Math.max(slice - torn.from - (alongX ? torn.box.ox : torn.box.oz), torn.to + (alongX ? torn.box.ox : torn.box.oz) - slice) + 1;
        }

        Crack(boolean alongX, int slice, long seed, int y0, int ny, int c0, int nc, double rough) {
            this.alongX = alongX;
            this.slice = slice;
            this.y0 = y0;
            this.ny = ny;
            this.c0 = c0;
            this.nc = nc;
            jag = new byte[ny * nc];
            for (int i = 0; i < ny; i++) for (int k = 0; k < nc; k++) {
                int y = y0 + i, across = c0 + k;
                jag[i * nc + k] = (byte) Math.round(rough * (Math.sin(y * 0.9 + (seed & 63)) * 1.3 + Math.sin(across * 0.7 + (seed >> 6 & 63)) * 1.5 + Math.sin((y + across) * 0.37 + (seed >> 12 & 63)) * 1.6));
            }
        }

        int at(int y, int across) {
            int i = Math.max(0, Math.min(ny - 1, y - y0)), k = Math.max(0, Math.min(nc - 1, across - c0));
            return slice + jag[i * nc + k];
        }

        /** Lado de un bloque respecto a la grieta: true si queda mas alla. */
        /** Las chimeneas por cuyo pie pasa la grieta: cada una se va entera con la mitad que se queda con mas pie, y no cortada a lo largo. */
        private final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap whole = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();

        void keep(List<List<BlockPos>> stacks) {
            whole.clear();
            for (List<BlockPos> stack : stacks) {
                int low = Integer.MAX_VALUE, yes = 0, no = 0;
                for (BlockPos p : stack) low = Math.min(low, p.getY());
                for (BlockPos p : stack) if (p.getY() <= low + 1) {
                    if (beyond(p.getX(), p.getY() - 1, p.getZ())) yes++;
                    else no++;
                }
                boolean side = yes > no;
                for (BlockPos p : stack) whole.put(p.asLong(), side);
            }
        }

        boolean beyond(int x, int y, int z) {
            if (!whole.isEmpty()) {
                long key = BlockPos.asLong(x, y, z);
                if (whole.containsKey(key)) return whole.get(key);
            }
            int along = alongX ? x : z, half = torn == null ? 0 : torn.side(x, y, z);
            if (half != 0) return half == 2;
            if (Math.abs(along - slice) > WIDTH) return along > slice;
            return along > at(y, alongX ? z : x);
        }
    }

    /** Si se estan recolocando los bloques de un casco que se acaba de partir. */
    boolean laying() {
        return rupture != null && rupture.laying();
    }

    void hurry() {
        if (rupture != null) rupture.hurry();
    }

    private Crack crack;
    private @org.jetbrains.annotations.Nullable Rupture rupture, ahead;

    void tick() {
        if (sorting != null) {
            sort();
            return;
        }
        if (!cut) return;
        if (rupture != null) {
            if (--nextGroan <= 0) groan();
            rupture.tear();
            if (!rupture.ready() || ship.isSplitting()) return;
            int now = rupture.finish();
            if (now == 0) return;
            boolean done = now > 0;
            crack.torn = done ? rupture : null;
            rupture = null;
            if (done) {
                roar();
                cut = false;
                strain = 0;
                split();
                return;
            }
        }
        double before = front;
        front += pace;
        tearLayer(fromTop ? high - (int) front : low + (int) before, fromTop ? high - (int) before : low + (int) front);
        if (front < high - low + 1) return;
        cut = false;
        strain = 0;
        split();
    }

    /** La grieta avanza unas capas: agrieta lo que toca y suelta algunos trozos. */
    private void tearLayer(int y0, int y1) {
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        var l = ship.sim().layout;
        int c0 = alongX ? l.oz : l.ox, c1 = c0 + (alongX ? l.nz : l.nx);
        List<BlockPos> emptied = new ArrayList<>();
        int loose = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) for (int c = c0; c < c1; c++) {
            int a = crack.at(y, c);
            at.set(alongX ? a : c, y, alongX ? c : a);
            BlockState state = level.getBlockState(at);
            if (state.isAir()) continue;
            ship.setWound(at, 0.95f);
            if (random.nextInt(8) == 0 && loose < 2 && pieces < MAX_PIECES && !state.hasBlockEntity()) {
                loose++;
                pieces++;
                Vector3d kick = new Vector3d((random.nextDouble() - 0.5) * 5, random.nextDouble() * 3, (random.nextDouble() - 0.5) * 5);
                emptied.addAll(Breaker.tear(ship, at.immutable(), 1 + random.nextInt(4), kick, random));
            }
            if (random.nextInt(6) == 0) {
                Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
                boolean metal = Toughness.isPlating(state);
                level.playSound(null, p.x, p.y, p.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.6f, 0.5f + random.nextFloat() * 0.15f);
                if (metal && random.nextInt(3) == 0) level.playSound(null, p.x, p.y, p.z, Sounds.TEAR, SoundSource.BLOCKS, 2.2f, 0.8f + 0.3f * random.nextFloat());
            }
        }
        Breaker.dropLoose(ship, emptied, new Vector3d(), random);
    }

    /** El estruendo de cuando cede del todo. */
    private void roar() {
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        var l = ship.sim().layout;
        boolean metal = ship.isMetal();
        for (int k = 0; k < 6; k++) {
            double y = low + (high - low) * random.nextDouble(), c = alongX ? l.oz + l.nz * random.nextDouble() : l.ox + l.nx * random.nextDouble();
            Vector3d p = ship.body.logicalPose().transformPosition(alongX ? new Vector3d(slice + 0.5, y, c) : new Vector3d(c, y, slice + 0.5));
            level.playSound(null, p.x, p.y, p.z, metal ? k % 2 == 0 ? Sounds.TEAR : Sounds.CLANG : Sounds.SPLINTER, SoundSource.BLOCKS, 2.6f, 0.6f + 0.4f * random.nextFloat());
        }
    }

    /** Altura de la cubierta principal en la seccion por la que se parte: la fila mas alta que cruza casi toda la manga. */
    private int deck(Crack cut) {
        ServerLevel level = ship.level();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int[] width = new int[high - low + 1];
        int most = 0;
        for (int y = low; y <= high; y++) {
            for (int c = cut.c0; c < cut.c0 + cut.nc; c++) {
                int a = cut.at(y, c);
                if (!level.getBlockState(at.set(cut.alongX ? a : c, y, cut.alongX ? c : a)).isAir()) width[y - low]++;
            }
            most = Math.max(most, width[y - low]);
        }
        for (int y = high; y > low; y--) if (width[y - low] >= 0.8 * most) return y;
        return high;
    }

    /** Separa el lado mas pequeno en otro cuerpo. Cada mitad conserva su agua, sus danos y el hueco por el que se partio. */
    private void split() {
        crack.keep(ship.stacks());
        sorting = new Sorting();
        sort();
    }

    /** De que lado queda cada bloque. En un transatlantico son mas de cien mil: se miran por partes, en unos pocos ticks, para que el juego no de un tiron justo al partirse. */
    private final class Sorting {
        final List<List<BlockPos>> near = new ArrayList<>(), far = new ArrayList<>();
        final java.util.ArrayDeque<Runnable> left = new java.util.ArrayDeque<>();
        int nearCount, farCount;

        Sorting() {
            var l = ship.sim().layout;
            int from = alongX ? l.ox : l.oz, n = alongX ? l.nx : l.nz;
            for (int i = 0; i < n + 64; i++) {
                near.add(new ArrayList<>());
                far.add(new ArrayList<>());
            }
            for (PlotChunkHolder holder : ship.body.getPlot().getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i] == null || sections[i].hasOnlyAir()) continue;
                    LevelChunkSection section = sections[i];
                    int bx = chunk.getPos().getMinBlockX(), by = chunk.getSectionYFromSectionIndex(i) << 4, bz = chunk.getPos().getMinBlockZ();
                    left.add(() -> {
                        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                            if (section.getBlockState(x, y, z).isAir()) continue;
                            boolean beyond = crack.beyond(bx + x, by + y, bz + z);
                            int k = Math.max(0, Math.min(n + 63, (alongX ? bx + x : bz + z) - from + 32));
                            (beyond ? far : near).get(k).add(new BlockPos(bx + x, by + y, bz + z));
                            if (beyond) farCount++;
                            else nearCount++;
                        }
                    });
                }
            }
        }
    }

    private @org.jetbrains.annotations.Nullable Sorting sorting;

    /** Un rato mas de reparto; cuando no queda nada, las dos mitades se separan. */
    private void sort() {
        long end = System.nanoTime() + (Rupture.rushed(ship.level()) ? Long.MAX_VALUE / 4 : Meter.room(3, 15));
        while (!sorting.left.isEmpty()) {
            sorting.left.poll().run();
            if (System.nanoTime() > end && !sorting.left.isEmpty()) return;
        }
        Sorting done = sorting;
        sorting = null;
        if (ship.sim() != null) part(done.near, done.far, done.nearCount, done.farCount);
    }

    private void part(List<List<BlockPos>> near, List<List<BlockPos>> far, int nearCount, int farCount) {
        var l = ship.sim().layout;
        int n = near.size() - 64;
        boolean moveFar = farCount <= nearCount;
        if (Math.min(farCount, nearCount) < 12) return;
        // Se empieza por el extremo: lo que falta por mover sigue siempre unido al resto por la zona de la grieta.
        List<BlockPos> moved = new ArrayList<>(Math.min(farCount, nearCount));
        for (int i = 0; i < n + 64; i++) moved.addAll(moveFar ? far.get(n + 63 - i) : near.get(i));
        Crack cut = crack;
        int width = cut.width() + 1;
        SolidBricks s = l.solids;
        ship.brokeAt(cut.alongX, cut.slice);
        // La bisagra queda en lo ultimo que aguanta: el fondo si la grieta bajo desde cubierta, y al reves.
        Hinge.Plan hinge = new Hinge.Plan(cut.alongX, fromTop, cut.slice + 0.5, low + 0.5, deck(cut) + 0.5,
                (cut.alongX ? l.oz + (s.minZ + s.maxZ + 1) / 2.0 : l.ox + (s.minX + s.maxX + 1) / 2.0), shedding ? 0 : cut.alongX ? s.maxX - s.minX + 1 : s.maxZ - s.minZ + 1, moveFar,
                cut.torn == null ? Hinge.WIDEST : cut.torn.angle());
        ship.separate(moved, new Ship.Side() {
            @Override
            public boolean moves(int x, int y, int z) {
                return cut.beyond(x, y, z) == moveFar;
            }

            @Override
            public boolean mixed(int x, int y, int z) {
                return Math.abs((cut.alongX ? x : z) - cut.slice) <= width;
            }
        }, hinge);
    }
}
