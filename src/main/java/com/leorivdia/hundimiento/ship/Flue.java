package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Squash;
import com.leorivdia.hundimiento.core.Strain;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3d;

import java.util.List;

/** Una chimenea caida que llega al fondo, o a una cubierta: su chapa no aguanta ni el golpe ni su peso, y se aplasta en el mismo momento en que toca. */
final class Flue {
    private static final double[] STAGES = {0.4, 0.75, 1};

    private final Ship ship;
    private boolean done, hollow, looked;
    private int stage;
    private long next;
    private int blow;
    private int[] cells;
    private double[] up;
    private List<Strain.Cast> shown = List.of();

    Flue(Ship ship) {
        this.ship = ship;
    }

    void save(CompoundTag data) {
        if (done) data.putBoolean("aplastada", true);
    }

    void load(CompoundTag data) {
        done = data.getBoolean("aplastada");
    }

    void tick(long now) {
        if (done || !ship.isTower() || Config.DEFORMACION.get() <= 0 || now < next) return;
        if (stage == 0) {
            if (ship.landings() == 0 && !ship.perched()) return;
            if (!looked) look();
            if (!hollow) {
                done = true;
                return;
            }
            Vector3d u = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
            up = new double[]{u.x, u.y, u.z};
            blow = ship.level().random.nextInt() | 1;
        }
        List<Strain.Cast> made = Squash.tube(cells, up, STAGES[stage], blow);
        if (made.isEmpty()) {
            done = true;
            return;
        }
        ship.plating().mould(made, shown);
        shown = made;
        next = now + 3;
        if (++stage < STAGES.length) return;
        done = true;
        cells = null;
        shown = List.of();
        Hundimiento.LOG.info("La chimenea {} se ha aplastado contra el fondo", ship.body.getUniqueId());
    }

    /** Si es un tubo ancho y hueco, y no un palo ni un pedazo de caseta. */
    private void look() {
        HullGrid g = ship.grid();
        looked = true;
        if (g == null) return;
        it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList();
        int[] low = {1 << 30, 1 << 30, 1 << 30}, high = {-1 << 30, -1 << 30, -1 << 30};
        for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) {
            BlockPos p = new BlockPos(g.ox + x, g.oy + y, g.oz + z);
            if (ship.level().getBlockState(p).isAir()) continue;
            int[] q = {p.getX(), p.getY(), p.getZ()};
            for (int a = 0; a < 3; a++) {
                out.add(q[a]);
                low[a] = Math.min(low[a], q[a]);
                high[a] = Math.max(high[a], q[a]);
            }
        }
        cells = out.toIntArray();
        int[] size = {high[0] - low[0] + 1, high[1] - low[1] + 1, high[2] - low[2] + 1};
        java.util.Arrays.sort(size);
        double full = cells.length / 3.0 / Math.max(1.0, (double) size[0] * size[1] * size[2]);
        hollow = cells.length > 120 && size[0] >= 4 && size[2] >= 7 && full < 0.72;
    }
}
