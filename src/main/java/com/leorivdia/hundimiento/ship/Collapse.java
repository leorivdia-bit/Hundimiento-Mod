package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.plate.HullBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lo que se viene abajo de un pecio con los anos. En los de verdad lo primero que cede es lo mas fino: los techos de las casetas y las cubiertas altas se comban entre los mamparos, se
 * abren por donde mas han bajado y acaban cayendo sobre la de debajo, mientras que el casco, que es mucho mas grueso, sigue en pie. Aqui pasa lo mismo y hasta un limite: nunca se toca el
 * costado ni se abre mas que una parte pequena de los techos, asi que el barco se reconoce siempre.
 */
final class Collapse {
    /** Cuando empieza, en la cuenta del oxido, y que parte de lo que cede llega a abrirse. */
    private static final double FIRST = 0.12, LAST = 0.95, OPENS = 0.35;

    private final Ship ship;
    /** Los que ya han cedido. */
    private int done;

    Collapse(Ship ship) {
        this.ship = ship;
    }

    int done() {
        return done;
    }

    void resume(int done) {
        this.done = done;
    }

    void tick(ServerLevel level, long now) {
        if (now % 20 != 9 || Config.VEJEZ.get() <= 0 || Config.DEFORMACION.get() <= 0 || !ship.isMetal()) return;
        HullGrid g = ship.grid();
        if (g == null || ship.sim() == null || ship.isMoulding() || ship.isSplitting() || ship.upright() < 0.55) return;
        double age = ship.plating().aged();
        boolean alongX = ship.sim().alongX;
        SolidBricks s = ship.sim().layout.solids;
        int first = alongX ? g.ox + s.minX : g.oz + s.minZ, length = Math.max(1, alongX ? s.maxX - s.minX : s.maxZ - s.minZ), total = Math.min(60, length / 4);
        if (length < 14 || done >= total || age < FIRST + (LAST - FIRST) * done / total) return;
        // Siempre los mismos para el mismo barco, y repartidos a lo largo.
        Random random = new Random(ship.body.getUniqueId().getLeastSignificantBits() * 31 + done);
        int cross = alongX ? g.oz + s.minZ : g.ox + s.minX, wide = Math.max(1, alongX ? s.maxZ - s.minZ : s.maxX - s.minX);
        done++;
        if (done * 4 / total != (done - 1) * 4 / total) ship.plating().slump(0.35);
        for (int k = 0; k < 12; k++) {
            int a = first + (int) (length * ((done * 0.618034 + 0.06 * random.nextDouble()) % 1)), c = cross + (int) (wide * (0.5 + 0.38 * (2 * random.nextDouble() - 1)));
            BlockPos p = roof(g, alongX ? a : c, alongX ? c : a);
            if (p == null) continue;
            give(level, p, random);
            return;
        }
    }

    /** Lo mas alto de esa columna, si es un techo con un cuarto debajo. */
    private BlockPos roof(HullGrid g, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, g.oy + g.ny - 1, z);
        for (int k = 0; k < g.ny; k++, p.move(0, -1, 0)) {
            if (g.indexOfBlock(p.getX(), p.getY(), p.getZ()) < 0 || !ship.isWall(p)) continue;
            return ship.isWall(p.below()) || ship.roomAt(p.below()) == 0 ? null : p.immutable();
        }
        return null;
    }

    private void give(ServerLevel level, BlockPos p, Random random) {
        double reach = 2.5 + 2 * random.nextDouble();
        ship.plating().push(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, new Vector3d(0, -1, 0), reach + 1.5, 0.8 + 0.6 * random.nextDouble());
        boolean opens = random.nextDouble() < OPENS;
        if (opens) {
            // Se abre por donde mas ha bajado: un agujero alargado y de borde irregular, del techo y de nada mas.
            double turn = Math.PI * random.nextDouble(), la = 1.3 + 1.5 * random.nextDouble(), lb = 0.8 + 0.8 * random.nextDouble(), co = Math.cos(turn), si = Math.sin(turn);
            List<BlockPos> gone = new ArrayList<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            queue.add(p);
            while (!queue.isEmpty() && gone.size() < 24) {
                BlockPos q = queue.poll();
                double dx = q.getX() - p.getX(), dz = q.getZ() - p.getZ(), u = (dx * co + dz * si) / la, v = (dz * co - dx * si) / lb;
                if (gone.contains(q) || u * u + v * v > 0.7 + 0.6 * Strain.hash(q.getX(), q.getY(), q.getZ())) continue;
                if (!(level.getBlockState(q).getBlock() instanceof HullBlock) || ship.isWall(q.below()) || ship.roomAt(q.below()) == 0) continue;
                gone.add(q);
                for (Direction d : Direction.Plane.HORIZONTAL) queue.add(q.relative(d));
            }
            for (BlockPos q : gone) level.setBlock(q, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
            if (!gone.isEmpty()) ship.plating().edges(gone, new Vector3d(0, -1, 0), 0.9);
        }
        Vector3d q = ship.body.logicalPose().transformPosition(new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5));
        level.playSound(null, q.x, q.y, q.z, opens ? Sounds.TEAR : Sounds.CLANG, SoundSource.BLOCKS, 1.6f, 0.45f);
        Hundimiento.LOG.debug("El techo de {} cede en {}{}", ship.body.getUniqueId(), p, opens ? " y se abre" : "");
    }
}
