package com.leorivdia.hundimiento.client;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Los cofres, camas y carteles que hay detras de una pared no se dibujan. Minecraft los dibuja todos, uno a uno, aunque esten tres cubiertas mas abajo, y un transatlantico lleva
 * mil seiscientos. Otro hilo tira unas lineas desde los ojos a cada uno: si todas chocan con bloque macizo, no se ve. Aqui solo se consulta lo ultimo que ha dicho.
 */
public final class Hidden {
    /** Mas cerca de esto se dibuja siempre: un paso basta para que asome por una esquina. */
    private static final double NEAR = 5;
    private static final float[][] SPOTS = {{0.5f, 0.5f, 0.5f}, {0.08f, 0.9f, 0.08f}, {0.92f, 0.9f, 0.92f}, {0.92f, 0.9f, 0.08f}, {0.08f, 0.9f, 0.92f}, {0.08f, 0.1f, 0.08f}, {0.92f, 0.1f, 0.92f}, {0.92f, 0.1f, 0.08f}, {0.08f, 0.1f, 0.92f}};

    /** Los que han pedido dibujarse desde el ultimo repaso. */
    private static final LongOpenHashSet asked = new LongOpenHashSet();
    /** Los tapados, segun el ultimo repaso. No se toca nunca: cada repaso trae uno nuevo. */
    private static volatile LongOpenHashSet covered = new LongOpenHashSet();
    private static volatile boolean busy;
    private static ClientShip ship;
    private static ClientLevel world;
    private static Vector3d before;
    static int drawn, skipped;

    private Hidden() {
    }

    static void clear() {
        asked.clear();
        covered = new LongOpenHashSet();
        ship = null;
        world = null;
        before = null;
    }

    public static boolean hides(BlockEntity entity) {
        if (ClientShips.all().isEmpty() || !(entity.getLevel() instanceof ClientLevel level)) return false;
        BlockPos at = entity.getBlockPos();
        ClientShip mine = ship != null && ship.layout != null && inside(ship, at) ? ship : ClientShips.owner(level, at);
        if (mine == null || mine.layout == null) return false;
        if (mine != ship || level != world) {
            // Con dos barcos juntos, solo se miran los de uno: aquel en el que se esta, o el ultimo.
            if (ship != null && level == world && ship.layout != null && !asked.isEmpty()) return false;
            clear();
            ship = mine;
            world = level;
        }
        // Solo lo que cabe en su bloque: una maquina de Create puede asomar por el de al lado.
        if (!"minecraft".equals(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).getNamespace())) return false;
        long key = at.asLong();
        asked.add(key);
        if (!covered.contains(key)) {
            drawn++;
            return false;
        }
        skipped++;
        return true;
    }

    private static boolean inside(ClientShip s, BlockPos p) {
        int x = p.getX() - s.layout.ox, y = p.getY() - s.layout.oy, z = p.getZ() - s.layout.oz;
        return x >= 0 && y >= 0 && z >= 0 && x < s.layout.nx && y < s.layout.ny && z < s.layout.nz;
    }

    /** Una vez por tick, si el repaso anterior ha terminado, encarga otro. */
    static void tick() {
        if (busy || asked.isEmpty() || ship == null || world == null || world != Minecraft.getInstance().level || ship.layout == null) return;
        ClientSubLevel body = ClientShips.body(ship);
        if (body == null) {
            clear();
            return;
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vector3d eye = body.logicalPose().transformPositionInverse(new Vector3d(camera.x, camera.y, camera.z));
        // Donde estaran los ojos dentro de un par de ticks: lo que vaya a asomar por la esquina ya estara puesto.
        Vector3d ahead = before == null || before.distanceSquared(eye) > 4 ? eye : new Vector3d(eye).fma(2.5, new Vector3d(eye).sub(before));
        before = eye;
        var l = ship.layout;
        int cx = SectionPos.blockToSectionCoord(l.ox), cz = SectionPos.blockToSectionCoord(l.oz), wide = SectionPos.blockToSectionCoord(l.ox + l.nx) - cx + 1, long_ = SectionPos.blockToSectionCoord(l.oz + l.nz) - cz + 1;
        LevelChunk[] chunks = new LevelChunk[wide * long_];
        for (int x = 0; x < wide; x++) for (int z = 0; z < long_; z++) if (world.getChunkSource().getChunk(cx + x, cz + z, ChunkStatus.FULL, false) instanceof LevelChunk full) chunks[x + wide * z] = full;
        Look look = new Look(asked.toLongArray(), chunks, cx, cz, wide, world.getMinSection(), new double[]{l.ox, l.oy, l.oz, l.ox + l.nx, l.oy + l.ny, l.oz + l.nz}, eye, ahead);
        asked.clear();
        busy = true;
        Crew.EYES.execute(() -> {
            try {
                covered = look.run();
            } catch (RuntimeException e) {
                // Un bloque que cambia justo mientras se mira: se dibuja todo hasta el repaso siguiente.
                covered = new LongOpenHashSet();
            } finally {
                busy = false;
            }
        });
    }

    /** Un repaso. Lee los bloques desde otro hilo, sin cambiar nada. */
    private record Look(long[] what, LevelChunk[] chunks, int cx, int cz, int wide, int low, double[] box, Vector3d eye, Vector3d ahead) {
        LongOpenHashSet run() {
            LongOpenHashSet out = new LongOpenHashSet(what.length);
            // Los que estaban tapados y siguen lejos se vuelven a mirar siempre: si no, algo apareceria tarde.
            boolean moving = eye.distanceSquared(ahead) > 1e-4;
            for (long key : what) {
                int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
                if (eye.distanceSquared(x + 0.5, y + 0.5, z + 0.5) < NEAR * NEAR || sees(eye, x, y, z) || moving && sees(ahead, x, y, z)) continue;
                out.add(key);
            }
            return out;
        }

        private boolean sees(Vector3d from, int x, int y, int z) {
            for (float[] s : SPOTS) if (clear(from, x, y, z, x + s[0], y + s[1], z + s[2])) return true;
            return false;
        }

        /** Si desde los ojos hasta ahi no se cruza ningun bloque macizo. */
        private boolean clear(Vector3d from, int gx, int gy, int gz, double tx, double ty, double tz) {
            double ex = from.x, ey = from.y, ez = from.z;
            // Fuera del barco no hay nada que tape: se empieza donde la linea entra en su caja.
            double in = Math.max(enter(ex, tx, box[0], box[3]), Math.max(enter(ey, ty, box[1], box[4]), enter(ez, tz, box[2], box[5])));
            if (in > 0 && in < 1) {
                ex += (tx - ex) * in;
                ey += (ty - ey) * in;
                ez += (tz - ez) * in;
            }
            double dx = tx - ex, dy = ty - ey, dz = tz - ez;
            int x = (int) Math.floor(ex), y = (int) Math.floor(ey), z = (int) Math.floor(ez), sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
            double ix = Math.abs(1 / dx), iy = Math.abs(1 / dy), iz = Math.abs(1 / dz);
            double nx = dx == 0 ? 2 : ix * (sx > 0 ? x + 1 - ex : ex - x), ny = dy == 0 ? 2 : iy * (sy > 0 ? y + 1 - ey : ey - y), nz = dz == 0 ? 2 : iz * (sz > 0 ? z + 1 - ez : ez - z);
            if (in > 0 && in < 1 && solid(x, y, z)) return false;
            for (int k = 0; k < 500; k++) {
                if (nx <= ny && nx <= nz) {
                    if (nx >= 1) return true;
                    x += sx;
                    nx += ix;
                } else if (ny <= nz) {
                    if (ny >= 1) return true;
                    y += sy;
                    ny += iy;
                } else {
                    if (nz >= 1) return true;
                    z += sz;
                    nz += iz;
                }
                if (x == gx && y == gy && z == gz) return true;
                if (solid(x, y, z)) return false;
            }
            return true;
        }

        /** En que parte de la linea se entra entre dos planos. */
        private static double enter(double from, double to, double low, double high) {
            return from < low ? (low - from) / (to - from) : from > high ? (high - from) / (to - from) : 0;
        }

        private boolean solid(int x, int y, int z) {
            int px = (x >> 4) - cx, pz = (z >> 4) - cz, k = (y >> 4) - low;
            if (px < 0 || pz < 0 || px >= wide || pz >= chunks.length / wide || chunks[px + wide * pz] == null) return false;
            LevelChunkSection[] all = chunks[px + wide * pz].getSections();
            if (k < 0 || k >= all.length || all[k].hasOnlyAir()) return false;
            BlockState s = all[k].getBlockState(x & 15, y & 15, z & 15);
            return s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }
    }
}
