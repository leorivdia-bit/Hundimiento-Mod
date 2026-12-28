package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.HullAnalyzer;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.net.LayoutPayload;
import com.leorivdia.hundimiento.net.WaterPayload;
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
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix3dc;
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
    private static final String TAG = "hundimiento";
    private static final int MAX_JETS = 64;

    private record Section(LevelChunk chunk, LevelChunkSection section, int x, int y, int z) {
    }

    private record Analysis(HullLayout layout, FloodSim.Transfer transfer, byte[] packed, long millis) {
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
    private double floodWeight = WATER_WEIGHT, lastLift;
    private int brickCursor, solidCursor;
    private boolean anySea;
    private double waveHeight;

    private final Vector3d up = new Vector3d(), tmp = new Vector3d(), impulse = new Vector3d(), torque = new Vector3d(),
            linear = new Vector3d(), angular = new Vector3d();

    Ship(ServerSubLevel body) {
        this.body = body;
        this.level = body.getLevel();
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
                double volume = volumeOf(state, at);
                solidVolume += volume;
                if (i >= 0) {
                    grid.mask[i] = BlockPassage.of(state);
                    grid.solid[i] = HullGrid.packVolume(volume);
                }
            }
            scanned.add(sectionKey(s.x, s.y, s.z));
        }
        if (scan.isEmpty()) {
            scan = null;
            scanned.clear();
            loadBreaches();
            dirty = true;
            nextAnalysis = 0;
        }
    }

    private double volumeOf(BlockState state, BlockPos pos) {
        return state.isAir() || PhysicsBlockPropertyHelper.getMass(level, pos, state) <= 0 ? 0 : PhysicsBlockPropertyHelper.getVolume(state);
    }

    void onBlockChanged(BlockPos pos, BlockState before, BlockState after) {
        if (grid == null) return;
        if (scan != null && !scanned.contains(sectionKey(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4))
                && scan.stream().anyMatch(s -> s.x == pos.getX() >> 4 && s.y == pos.getY() >> 4 && s.z == pos.getZ() >> 4)) {
            return; // La lectura en curso ya recogera el cambio.
        }
        solidVolume += volumeOf(after, pos) - volumeOf(before, pos);
        fittings.track(pos, after);
        byte mask = BlockPassage.of(after);
        int i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        if (i < 0) {
            if (mask == HullGrid.OPEN && volumeOf(after, pos) == 0 || !grow(pos)) return;
            i = grid.indexOfBlock(pos.getX(), pos.getY(), pos.getZ());
        }
        byte old = grid.mask[i], solid = HullGrid.packVolume(volumeOf(after, pos));
        if (grid.solid[i] != solid) {
            grid.solid[i] = solid;
            dirty = true;
        }
        if (old == mask) return;
        grid.mask[i] = mask;
        boolean wasBarrier = (old & HullGrid.OPEN) == 0;
        if ((mask & HullGrid.OPEN) == 0) grid.breaches.clear(i);
        else if (wasBarrier && !locked && sim != null) grid.breaches.set(i);
        dirty = true;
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
        grid = bigger;
        return true;
    }

    // ---------------------------------------------------------------- analisis en segundo plano

    private void updateAnalysis(long now) {
        if (running != null) {
            if (!running.isDone()) return;
            try {
                apply(running.join());
            } catch (RuntimeException e) {
                Hundimiento.LOG.error("Fallo al analizar el barco {}", body.getUniqueId(), e);
            }
            running = null;
            nextAnalysis = now + Math.max(5, lastAnalysisMillis / 10);
        }
        if (!dirty || now < nextAnalysis) return;
        dirty = false;
        HullGrid copy = grid.copy();
        HullLayout previous = sim == null ? null : sim.layout;
        running = CompletableFuture.supplyAsync(() -> {
            long t = System.nanoTime();
            HullLayout layout = HullAnalyzer.analyze(copy);
            FloodSim.Transfer transfer = previous == null ? null : new FloodSim.Transfer(previous, layout);
            byte[] bytes = layout.encode();
            return new Analysis(layout, transfer, bytes, (System.nanoTime() - t) / 1_000_000);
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
        sim = next;
        packed = done.packed;
        lastAnalysisMillis = done.millis;
        version++;
        sentWater = new float[0];
        brickCursor = solidCursor = 0;
        updatePose(body.logicalPose());
        updateSea(level.getGameTime(), true);
        sim.solveLevels();
    }

    // ---------------------------------------------------------------- simulacion

    void tick(long now) {
        age++;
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
        updateAnalysis(now);
        if (sim == null) return;
        if (sim.layout.roomCount == 0) {
            updateSea(now, false);
            if (now % 5 == 0) sync();
            return;
        }
        updatePose(body.logicalPose());
        updateSea(now, false);
        double water = sim.totalWater();
        if (locked ? !anySea && water > 0 : anySea || water > 0) {
            sim.dischargeCoefficient = Config.CAUDAL.get();
            sim.airLeakTime = Config.FUGA_DE_AIRE.get();
            sim.step(Config.VELOCIDAD.get() / 20);
            updateFloodWeight();
        } else {
            Arrays.fill(sim.flow, 0);
            Arrays.fill(sim.airFlow, 0);
            if (water > 0) sim.solveLevels();
        }
        if (now % 5 == 0) {
            jets = collectJets();
            sync();
        }
        if (now % 10 == 0 && (anySea || sim.totalWater() > 0)) fittings.tick(level, this);
        if (now % 100 == 0) save();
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
        // En barcos enormes la altura del mar se repasa por partes: cambia muy despacio.
        int count = all ? l.brickCount : Math.min(l.brickCount, 6000);
        for (int k = 0; k < count; k++) {
            if (brickCursor >= l.brickCount) brickCursor = 0;
            int b = brickCursor++;
            pose.transformPosition(tmp.set(l.ox + l.bx[b], l.oy + l.by[b], l.oz + l.bz[b]));
            sim.brickSea[b] = sea.at(level, tmp.x, tmp.z, minY, maxY, now).height;
        }
        for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) {
            pose.transformPosition(tmp.set(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            sim.openingSea[o] = sea.at(level, tmp.x, tmp.z, minY, maxY, now).height;
        }
        if (ShipManager.ownBuoyancy()) {
            SolidBricks s = l.solids;
            count = all ? s.count : Math.min(s.count, 6000);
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
        if (all || now % 10 == 0) {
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

    /** Un casco de madera maciza flotaria aun inundado; en la realidad se empapa y lleva lastre, asi que gana peso con el agua. */
    private void updateFloodWeight() {
        floodWeight = WATER_WEIGHT;
        if (!Config.CASCO_SE_EMPAPA.get()) return;
        double capacity = sim.layout.totalRoomCells();
        double gravity = DimensionPhysicsData.getGravity(level).length();
        double missing = Config.DENSIDAD_HUNDIDO.get() * WATER_WEIGHT * solidVolume - gravity * body.getMassTracker().getMass();
        if (missing > 0 && capacity > 0) floodWeight += Math.min(1.5 * WATER_WEIGHT, missing / capacity);
    }

    void physicsTick(SubLevelPhysicsSystem system, double dt) {
        if (locked || body.isRemoved()) return;
        MassData mass = body.getMassTracker();
        if (mass == null || mass.isInvalid()) return;
        RigidBodyHandle handle = system.getPhysicsHandle(body);
        if (sim == null) {
            holdUntilReady(handle, mass, dt);
            return;
        }
        boolean rooms = sim.layout.roomCount > 0, solids = ShipManager.ownBuoyancy();
        if (!rooms && !solids || !anySea && sim.totalWater() <= 0) return;
        Pose3dc pose = body.logicalPose();
        updatePose(pose);
        updateWaves(pose);
        sim.computeForces(WATER_WEIGHT, floodWeight);

        HullLayout l = sim.layout;
        Vector3dc com = mass.getCenterOfMass();
        double cx = com.x() - l.ox, cy = com.y() - l.oy, cz = com.z() - l.oz;
        pose.orientation().transformInverse(handle.getLinearVelocity(linear));
        pose.orientation().transformInverse(handle.getAngularVelocity(angular));
        if (solids) sim.addSolids(WATER_WEIGHT, SOLID_DRAG, linear.x, linear.y, linear.z, angular.x, angular.y, angular.z, cx, cy, cz);
        if (sim.lift == 0 && sim.displaced == 0) return;

        impulse.set(up).mul(sim.lift * dt);
        torque.set(sim.momentX - sim.lift * cx, sim.momentY - sim.lift * cy, sim.momentZ - sim.lift * cz).cross(up).mul(dt);
        if (solids) {
            // El freno nunca puede invertir el movimiento en un solo paso.
            double most = SOLID_DRAG * solidVolume * dt / mass.getMass(), k = most > 0.5 ? 0.5 / most * dt : dt;
            impulse.add(sim.dragX * k, sim.dragY * k, sim.dragZ * k);
            torque.add(sim.dragTorqueX * k, sim.dragTorqueY * k, sim.dragTorqueZ * k);
        }

        // Freno del casco: fuerte en vertical por las olas que levanta, suave al avanzar.
        double damping = Config.AMORTIGUACION.get();
        if (sim.displaced > 0 && damping > 0) {
            double waterMass = sim.displaced * 0.95;
            double vertical = linear.dot(up);
            double limit = 0.25 * mass.getMass();
            double kv = Math.min(limit, damping * 0.35 * waterMass * dt), kh = Math.min(limit, damping * 0.02 * waterMass * dt);
            impulse.fma(-kh, linear).fma(-(kv - kh) * vertical, up);
            double kr = Math.min(0.25, damping * 0.15 * Math.min(1.5, waterMass / mass.getMass()) * dt);
            Matrix3dc inertia = mass.getInertiaTensor();
            inertia.transform(angular, tmp);
            torque.fma(-kr, tmp);
        }
        if (!impulse.isFinite() || !torque.isFinite()) return;
        // Despierta el cuerpo solo si el empuje ha cambiado; un barco en calma puede dormirse.
        boolean wake = Math.abs(sim.lift - lastLift) > 1e-3 * (Math.abs(lastLift) + 1);
        if (wake) lastLift = sim.lift;
        handle.applyLinearAndAngularImpulse(impulse, torque, wake);
    }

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

    private void updateWeather() {
        var at = BlockPos.containing(body.logicalPose().position().x(), level.getSeaLevel(), body.logicalPose().position().z());
        double open = level.isLoaded(at) && level.getBiome(at).is(BiomeTags.IS_OCEAN) ? 1 : 0.3;
        waveHeight = open * (0.07 + 0.12 * level.getRainLevel(1) + 0.18 * level.getThunderLevel(1));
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
        return room == 0 ? ShipWater.OUTSIDE : sim.water[room] > 0.01 ? sim.level[room] : ShipWater.DRY;
    }

    Vec3 currentAt(double x, double y, double z) {
        return jets.length == 0 ? Vec3.ZERO : ShipWater.current(sim.layout, body.logicalPose(), jets, x, y, z);
    }

    /** Presion en metros de agua junto a un bloque, para saber si aguanta una puerta. */
    double headAt(BlockPos block, double x, double y, double z) {
        int room = roomAt(block);
        if (room != 0) return sim.headAt(room, y);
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
            sent.put(player.getUUID(), version);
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
        for (int o = 0; o < l.openingCount; o++) {
            if (Math.abs(sim.flow[o]) > 0.02f || sim.airFlow[o] > 0) active.add(o);
        }
        if (active.size() > MAX_JETS) {
            active.sort((a, b) -> Float.compare(strength(b), strength(a)));
            active = active.subList(0, MAX_JETS);
        }
        WaterPayload.Jet[] jets = new WaterPayload.Jet[active.size()];
        for (int i = 0; i < jets.length; i++) {
            int o = active.get(i);
            boolean forward = sim.flow[o] >= 0;
            jets[i] = new WaterPayload.Jet(l.px[o], l.py[o], l.pz[o], l.ex[o], l.ey[o], l.ez[o], l.axis[o],
                    (byte) (forward ? l.dir[o] : -l.dir[o]), forward ? l.ob[o] : l.oa[o], forward ? l.oa[o] : l.ob[o],
                    Math.abs(sim.flow[o]), sim.speed[o], sim.airFlow[o]);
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
            rooms.add(room);
        }
        data.put("salas", rooms);
        CompoundTag user = body.getUserDataTag();
        if (user == null) {
            if (breaches.length == 0 && rooms.isEmpty()) return;
            user = new CompoundTag();
        }
        user.put(TAG, data);
        body.setUserDataTag(user);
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
            if (room != 0) target.setWater(room, rooms.getCompound(k).getDouble("agua"));
        }
    }
}
