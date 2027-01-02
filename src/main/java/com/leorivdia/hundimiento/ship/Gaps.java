package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Strain;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Los huecos que deja la chapa al irse de su sitio. Al partirse un barco los bloques de los bordes se dibujan doblados, a mas de medio metro de su celda, pero para el agua la celda seguia
 * cerrada: dentro quedaba un muro de agua de pie, en el aire, donde a la vista ya no habia pared. Aqui esas celdas se dan por abiertas, y el agua pasa por donde se ve el agujero.
 */
final class Gaps {
    /** Lo que tiene que haberse ido un bloque de su celda, en metros. */
    private static final double AWAY = 0.75;
    private static final long NANOS = 3_000_000;

    private record Job(int x0, int y0, int z0, int x1, int y1, int z1, Strain.Entry[] near) {
    }

    private final Ship ship;
    private final Strain.Probe probe = new Strain.Probe();
    private final LongOpenHashSet open = new LongOpenHashSet();
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private int seen, y, z;

    Gaps(Ship ship) {
        this.ship = ship;
    }

    boolean contains(long pos) {
        return !open.isEmpty() && open.contains(pos);
    }

    void forget(long pos) {
        open.remove(pos);
    }

    /** Mira las deformaciones nuevas, un rato en cada tick. */
    void tick(List<Strain.Entry> entries, HullGrid grid, int from) {
        seen = Math.min(seen, from);
        if (entries.size() > seen) {
            BlockPos c = ship.body.getPlot().getCenterBlock();
            for (; seen < entries.size(); seen++) {
                Strain.Entry e = entries.get(seen);
                if (!breaks(e)) continue;
                double[] b = e.box();
                int s = e.shift() + 1;
                int[] r = {Math.max((int) Math.floor(b[0]) - s, grid.ox - c.getX()), Math.max((int) Math.floor(b[1]) - s, grid.oy - c.getY()), Math.max((int) Math.floor(b[2]) - s, grid.oz - c.getZ()),
                        Math.min((int) Math.ceil(b[3]) + s, grid.ox + grid.nx - 1 - c.getX()), Math.min((int) Math.ceil(b[4]) + s, grid.oy + grid.ny - 1 - c.getY()), Math.min((int) Math.ceil(b[5]) + s, grid.oz + grid.nz - 1 - c.getZ())};
                if (r[0] > r[3] || r[1] > r[4] || r[2] > r[5]) continue;
                List<Strain.Entry> near = new ArrayList<>();
                for (Strain.Entry o : entries) {
                    if (!breaks(o)) continue;
                    double[] q = o.box();
                    int k = o.shift() + 1;
                    if (q[0] - k <= r[3] + 1 && q[3] + k >= r[0] && q[1] - k <= r[4] + 1 && q[4] + k >= r[1] && q[2] - k <= r[5] + 1 && q[5] + k >= r[2]) near.add(o);
                }
                if (jobs.isEmpty()) start(r[1], r[2]);
                jobs.add(new Job(r[0], r[1], r[2], r[3], r[4], r[5], near.toArray(new Strain.Entry[0])));
            }
        }
        if (jobs.isEmpty()) return;
        BlockPos c = ship.body.getPlot().getCenterBlock();
        int cx = c.getX(), cy = c.getY(), cz = c.getZ();
        long end = System.nanoTime() + NANOS;
        while (!jobs.isEmpty()) {
            Job j = jobs.peek();
            for (; y <= j.y1; y++, z = j.z0) {
                for (; z <= j.z1; z++) {
                    for (int px = j.x0; px <= j.x1; px++) {
                        int i = grid.indexOfBlock(cx + px, cy + y, cz + z);
                        if (i < 0 || (grid.mask[i] & HullGrid.OPEN) == HullGrid.OPEN) continue;
                        Strain.apply(j.near, probe.at(px, y, z, px + 0.5, y + 0.5, z + 0.5));
                        if (probe.dx * probe.dx + probe.dy * probe.dy + probe.dz * probe.dz < AWAY * AWAY) continue;
                        BlockPos at = new BlockPos(cx + px, cy + y, cz + z);
                        open.add(at.asLong());
                        ship.unplug(i, at);
                    }
                    if (System.nanoTime() > end) {
                        z++;
                        return;
                    }
                }
            }
            jobs.poll();
            if (!jobs.isEmpty()) start(jobs.peek().y0, jobs.peek().z0);
        }
    }

    /** Una abolladura mete la chapa hacia dentro, pero no la abre: solo cuentan las roturas. */
    private static boolean breaks(Strain.Entry e) {
        return e instanceof Strain.Cast || e instanceof Strain.Dent d && (d.kind == Strain.TEAR || d.kind == Strain.CURL);
    }

    private void start(int y0, int z0) {
        y = y0;
        z = z0;
    }
}
