package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.wreck.Debris;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que se queda sin nada que lo sujete. Sable tambien lo separa, pero recorriendo el barco entero poco a poco: en un transatlantico tarda minutos, y mientras tanto una
 * chimenea cortada por la base se queda flotando en el aire. Aqui se mira solo alrededor de lo que se acaba de romper.
 */
final class Severed {
    /** Un trozo con mas bloques que estos se da por agarrado: del resto ya se encarga Sable. */
    private static final int MOST = 9000, BUDGET = 12000;

    private final LongArrayList cuts = new LongArrayList();
    private long next;

    /** Se ha roto un bloque. */
    void cut(BlockPos at) {
        if (cuts.size() < 400) cuts.add(at.asLong());
    }

    void tick(ServerLevel level, Ship ship, long now) {
        if (cuts.isEmpty() || now < next || ship.isSplitting()) return;
        // Mientras el golpe lo arruga no hay nada que buscar: los trozos sueltos los cuenta el propio calculo al acabar.
        if (ship.backbone().laying()) return;
        if (ship.isMoulding() || ship.isStooping()) {
            cuts.clear();
            return;
        }
        next = now + 8;
        LongOpenHashSet safe = new LongOpenHashSet();
        List<List<BlockPos>> pieces = new ArrayList<>();
        int budget = BUDGET;
        boolean whole = false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int done = 0;
        for (int i = 0; i < cuts.size() && budget > 0; i++, done++) for (int n = 0; n < 27 && budget > 0; n++) {
            int dx = n % 3 - 1, dy = n / 9 - 1, dz = n / 3 % 3 - 1, far = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
            if (far == 0 || far == 3) continue;
            at.set(cuts.getLong(i)).move(dx, dy, dz);
            if (safe.contains(at.asLong()) || level.getBlockState(at).isAir()) continue;
            List<BlockPos> piece = new ArrayList<>();
            boolean held = follow(level, at.immutable(), safe, piece);
            budget -= piece.size();
            if (held) whole = true;
            else pieces.add(piece);
        }
        // Lo que no ha dado tiempo a mirar, la proxima vez.
        cuts.removeElements(0, done);
        if (pieces.isEmpty()) return;
        // Si ninguno es demasiado grande, el mayor es el barco.
        if (!whole) {
            int most = 0;
            for (int i = 1; i < pieces.size(); i++) if (pieces.get(i).size() > pieces.get(most).size()) most = i;
            pieces.remove(most);
        }
        pieces.sort((a, b) -> b.size() - a.size());
        boolean freed = false;
        for (List<BlockPos> piece : pieces) {
            if (piece.size() <= Debris.MAX_PIECES) {
                Breaker.launch(ship, piece, ship.motion(), level.random);
                continue;
            }
            if (freed) {
                // De uno en uno: el siguiente, cuando este ya se haya soltado.
                cuts.add(piece.getFirst().below().asLong());
                continue;
            }
            freed = true;
            release(ship, piece);
        }
    }

    /** Pregunta por bloques vecinos sin volver a buscar cada vez el trozo de mundo en el que estan. */
    private static final class Near {
        private final ServerLevel level;
        private int x = Integer.MIN_VALUE, y, z;
        private net.minecraft.world.level.chunk.LevelChunkSection section;

        Near(ServerLevel level) {
            this.level = level;
        }

        boolean air(BlockPos p) {
            int sx = p.getX() >> 4, sy = p.getY() >> 4, sz = p.getZ() >> 4;
            if (sx != x || sy != y || sz != z) {
                x = sx;
                y = sy;
                z = sz;
                section = level.isOutsideBuildHeight(p.getY()) ? null : level.getChunk(sx, sz).getSection(level.getSectionIndex(p.getY()));
            }
            return section == null || section.hasOnlyAir() || section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15).isAir();
        }
    }

    /** Recorre lo que esta pegado a ese bloque. Devuelve true si es demasiado grande para ser un trozo suelto, o si llega a algo que ya se sabe agarrado. */
    private static boolean follow(ServerLevel level, BlockPos from, LongOpenHashSet safe, List<BlockPos> out) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        seen.add(from.asLong());
        queue.enqueue(from.asLong());
        boolean held = false;
        Near near = new Near(level);
        while (!queue.isEmpty() && !held) {
            BlockPos at = BlockPos.of(queue.dequeueLong());
            out.add(at);
            held = out.size() > MOST;
            for (int n = 0; n < 27 && !held; n++) {
                int dx = n % 3 - 1, dy = n / 9 - 1, dz = n / 3 % 3 - 1, far = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (far == 0 || far == 3) continue;
                next.setWithOffset(at, dx, dy, dz);
                long key = next.asLong();
                if (safe.contains(key)) held = true;
                else if (!seen.contains(key) && !near.air(next)) {
                    seen.add(key);
                    queue.enqueue(key);
                }
            }
        }
        safe.addAll(seen);
        return held;
    }

    private static void release(Ship ship, List<BlockPos> cells) {
        cells.sort(java.util.Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
        int low = cells.getLast().getY(), count = 0;
        Vector3d base = new Vector3d(), mast = ship.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
        for (BlockPos p : cells) if (p.getY() == low) {
            base.add(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            count++;
        }
        Vector3d way = new Vector3d(mast.x, 0, mast.z);
        if (way.lengthSquared() < 1e-4) way.set(1, 0, 0);
        Hundimiento.LOG.info("Se suelta un trozo de {} bloques de {}: ya no lo sujetaba nada", cells.size(), ship.body.getUniqueId());
        ship.fell(cells, new Masts.Fall(way.normalize(), base.div(count), 0.05));
    }
}
