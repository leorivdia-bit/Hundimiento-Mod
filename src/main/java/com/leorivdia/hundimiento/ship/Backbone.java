package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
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
    private long seed;
    private int nextGroan;
    private final Girder.Load load = new Girder.Load();

    Backbone(Ship ship) {
        this.ship = ship;
    }

    /** Esfuerzo actual comparado con el que aguanta el casco. */
    public double ratio() {
        return ratio;
    }

    public boolean breaking() {
        return cut;
    }

    /** up y side son las fuerzas de un golpe por rebanadas, hacia arriba y de lado, o null en el control normal. */
    void check(double[] up, double[] side, double seconds) {
        FloodSim sim = ship.sim();
        Girder girder = ship.girder();
        if (cut || sim == null || girder == null || sim.stations == null || !Config.SE_PARTE.get()) return;
        // Bajo el agua el peso y el empuje se reparten y el casco deja de doblarse; y una mitad ya rota no vuelve a partirse sola.
        if (up == null && side == null && (ship.sunk() || ship.isPiece())) {
            strain = ratio = 0;
            return;
        }
        double along = ship.upAlong(sim.alongX);
        load.stations = sim.stations;
        load.up = up;
        load.side = side;
        load.gravity = DimensionPhysicsData.getGravity(ship.level()).length();
        load.upright = Math.sqrt(Math.max(0, 1 - along * along));
        SolidBricks s = sim.layout.solids;
        double length = 1 + (sim.alongX ? s.maxX - s.minX : s.maxZ - s.minZ), beam = 1 + (sim.alongX ? s.maxZ - s.minZ : s.maxX - s.minX);
        load.waves = Girder.waveMoment(length, beam, ship.seaState());
        Girder.Bending b = girder.bend(sim.alongX, load);
        ratio = b.ratio() / Config.RESISTENCIA.get();
        // Un barco sano nunca se parte por su propio peso, por raro que sea su reparto de bloques.
        boolean hit = up != null || side != null, hurt = hit || ship.woundCount() > 20 || sim.totalWater() > 0.03 * sim.layout.totalRoomCells();
        if (!hurt || ratio < 1) {
            strain = Math.max(0, strain - 0.3 * seconds);
            if (hurt && ratio > 0.6 && --nextGroan <= 0) groan();
            return;
        }
        strain += (0.5 + ratio - 1) * seconds;
        if (--nextGroan <= 0) groan();
        // Un golpe solo parte el barco de inmediato si supera con creces lo que aguanta.
        if (strain > 1.5 || hit && ratio > 2.5) start(b.slice(), sim.alongX, b.fromTop());
    }

    /** El casco se queja mucho antes de romperse. */
    private void groan() {
        ServerLevel level = ship.level();
        nextGroan = 6 + level.random.nextInt(10);
        Vector3d p = ship.somewhere(level.random);
        boolean metal = ship.isMetal();
        float volume = (float) Math.min(2.5, 0.6 + ratio * 0.8);
        level.playSound(null, p.x, p.y, p.z, metal ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, volume, 0.5f + level.random.nextFloat() * 0.08f);
    }

    // ---------------------------------------------------------------- rotura

    /** Parte el barco por el centro sin esperar a que ceda. */
    public void force() {
        SolidBricks s = ship.sim().layout.solids;
        boolean x = ship.sim().alongX;
        start(x ? (s.minX + s.maxX) / 2 : (s.minZ + s.maxZ) / 2, x, true);
    }

    void start(int slice, boolean alongX, boolean fromTop) {
        SolidBricks s = ship.sim().layout.solids;
        var l = ship.sim().layout;
        this.cut = true;
        this.alongX = alongX;
        this.fromTop = fromTop;
        this.slice = slice + (alongX ? l.ox : l.oz);
        low = l.oy + s.minY;
        high = l.oy + s.maxY;
        ship.hurt();
        front = 0;
        pieces = 0;
        seed = ship.level().random.nextLong();
        double length = alongX ? s.maxX - s.minX : s.maxZ - s.minZ;
        pace = (high - low + 1) / (20 * Math.max(1, Math.min(4, length / 60)));
        Hundimiento.LOG.info("El casco {} se parte por la rebanada {} (esfuerzo {})", ship.body.getUniqueId(), this.slice, ratio);
    }

    /** Desvio de la grieta en cada punto de la seccion: rompe en zigzag, no a cuchillo. */
    private int jag(int y, int across) {
        return jag(seed, y, across);
    }

    private static int jag(long seed, int y, int across) {
        double a = Math.sin(y * 0.9 + (seed & 63)) * 1.3 + Math.sin(across * 0.7 + (seed >> 6 & 63)) * 1.5 + Math.sin((y + across) * 0.37 + (seed >> 12 & 63)) * 1.6;
        return (int) Math.round(a);
    }

    /** Lado de un bloque respecto a la grieta: true si queda mas alla. */
    private boolean beyond(int x, int y, int z) {
        return beyond(alongX, slice, seed, x, y, z);
    }

    private static boolean beyond(boolean alongX, int slice, long seed, int x, int y, int z) {
        return alongX ? x > slice + jag(seed, y, z) : z > slice + jag(seed, y, x);
    }

    void tick() {
        if (!cut) return;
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
            int a = slice + jag(y, c);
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
                boolean metal = Toughness.isMetal(state);
                level.playSound(null, p.x, p.y, p.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.6f, 0.5f + random.nextFloat() * 0.15f);
                if (metal && random.nextInt(3) == 0) level.playSound(null, p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.BLOCKS, 1.5f, 0.5f);
            }
        }
        Breaker.dropLoose(ship, emptied, new Vector3d(), random);
    }

    /** Separa el lado mas pequeno en otro cuerpo. Cada mitad conserva su agua, sus danos y el hueco por el que se partio. */
    private void split() {
        var l = ship.sim().layout;
        int from = alongX ? l.ox : l.oz, n = alongX ? l.nx : l.nz;
        List<List<BlockPos>> near = new ArrayList<>(), far = new ArrayList<>();
        for (int i = 0; i < n + 64; i++) {
            near.add(new ArrayList<>());
            far.add(new ArrayList<>());
        }
        int nearCount = 0, farCount = 0;
        for (PlotChunkHolder holder : ship.body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir()) continue;
                int bx = chunk.getPos().getMinBlockX(), by = chunk.getSectionYFromSectionIndex(i) << 4, bz = chunk.getPos().getMinBlockZ();
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (sections[i].getBlockState(x, y, z).isAir()) continue;
                    boolean beyond = beyond(bx + x, by + y, bz + z);
                    int k = Math.max(0, Math.min(n + 63, (alongX ? bx + x : bz + z) - from + 32));
                    (beyond ? far : near).get(k).add(new BlockPos(bx + x, by + y, bz + z));
                    if (beyond) farCount++;
                    else nearCount++;
                }
            }
        }
        boolean moveFar = farCount <= nearCount;
        if (Math.min(farCount, nearCount) < 12) return;
        // Se empieza por el extremo: lo que falta por mover sigue siempre unido al resto por la zona de la grieta.
        List<BlockPos> moved = new ArrayList<>(Math.min(farCount, nearCount));
        for (int i = 0; i < n + 64; i++) moved.addAll(moveFar ? far.get(n + 63 - i) : near.get(i));
        int cutSlice = slice;
        long cutSeed = seed;
        boolean cutAlongX = alongX;
        ship.brokeAt(cutAlongX, cutSlice);
        ship.separate(moved, (x, y, z) -> beyond(cutAlongX, cutSlice, cutSeed, x, y, z) == moveFar);
    }
}
