package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Mould;
import com.leorivdia.hundimiento.core.Strain;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Un palo de acero que vence por el pie y se acuesta sobre el barco sin soltarse de el, como el del Titanic: al hundirse de proa, el agua por la que baja el casco lo empuja hacia atras
 * hasta tumbarlo contra el puente. Aqui se calcula cuanto empuja el agua en cada momento, lo que pesa el palo, lo que aguanta la bisagra y contra que da al caer.
 */
final class Stoop {
    /** Un tubo de acero de ocho decimetros por cada bloque de grueso, y doce milimetros de chapa. */
    private static final double WIDE = 0.8, THICK = 0.012, YIELD = 270e6;
    /** Kilos por metro: el acero solo, y con el agua que lleva dentro y la que arrastra. */
    private static final double STEEL = 330, MOVING = 1300;
    /** Metros del pie en los que se reparte el codo. */
    private static final double ELBOW = 1.5;

    private final Ship ship;
    private final HullGrid box;
    private final Vector3d base, way, side;
    private final double height, girth, holds;
    /** Donde estaba cada bloque al empezar, y donde esta ahora. */
    private final List<BlockPos> first, now;
    private final int blow = ThreadLocalRandom.current().nextInt() | 1;
    private double angle, speed, shown;
    private int age;
    private List<Strain.Cast> pieces = List.of();

    Stoop(Ship ship, List<BlockPos> cells, Vector3dc base, double height, double girth, Vector3d way) {
        this.ship = ship;
        box = ship.grid();
        this.base = new Vector3d(base);
        this.height = height;
        this.girth = girth;
        this.way = new Vector3d(way.x, 0, way.z).normalize();
        side = new Vector3d(this.way).cross(0, 1, 0);
        holds = strength(girth);
        first = new ArrayList<>(cells);
        first.sort(Comparator.comparingInt(BlockPos::getY));
        now = new ArrayList<>(first);
        straighten();
    }

    /** La linea por la que va el palo de pie, x y z segun la altura, y entre que alturas de su fila se dibuja cada bloque; null los que no son palo, como la cofa. */
    private double[] line;
    private double[][] rows;

    /**
     * Un palo con caida se pone a tramos, cada uno un bloque mas alla que el de debajo y montado con el una fila, pero se ve como una sola percha derecha. Se tumba lo que se ve: con los
     * bloques tal como estan puestos, los tramos quedarian sueltos unos al lado de otros.
     */
    private void straighten() {
        Set<BlockPos> mast = new HashSet<>();
        for (BlockPos p : first) if (ship.level().getBlockState(p).getBlock() instanceof com.leorivdia.hundimiento.plate.TrimBlock t && (t.kind == com.leorivdia.hundimiento.plate.TrimBlock.Kind.MAST || t.kind == com.leorivdia.hundimiento.plate.TrimBlock.Kind.TOPMAST)) mast.add(p);
        if (mast.size() < 4) return;
        double n = mast.size(), my = 0, mx = 0, mz = 0, yy = 1e-6, xy = 0, zy = 0;
        for (BlockPos p : mast) {
            my += (p.getY() + 0.5) / n;
            mx += (p.getX() + 0.5) / n;
            mz += (p.getZ() + 0.5) / n;
        }
        for (BlockPos p : mast) {
            double y = p.getY() + 0.5 - my;
            yy += y * y;
            xy += y * (p.getX() + 0.5 - mx);
            zy += y * (p.getZ() + 0.5 - mz);
        }
        // Dos palos juntos, o una percha en cruz, no son una linea: esos van como estan.
        for (BlockPos p : mast) {
            double y = p.getY() + 0.5 - my;
            if (Math.abs(p.getX() + 0.5 - mx - y * xy / yy) > 1.3 || Math.abs(p.getZ() + 0.5 - mz - y * zy / yy) > 1.3) return;
        }
        line = new double[]{mx, mz, my, xy / yy, zy / yy};
        rows = new double[first.size()][];
        for (int i = 0; i < rows.length; i++) {
            BlockPos p = first.get(i);
            if (!mast.contains(p)) continue;
            boolean twin = false;
            for (int d = 0; d < 8; d++) twin |= mast.contains(p.offset(d < 3 ? -1 : d < 5 ? 0 : 1, 0, d < 3 ? d - 1 : d < 5 ? 2 * d - 7 : d - 6));
            boolean over = mast.contains(p.above()), under = mast.contains(p.below());
            rows[i] = new double[]{twin && over && !under ? 0.5 : 0, twin && under && !over ? 0.5 : 1};
        }
    }

    /** Un palo ya tumbado: el bloque de cubierta del que sale, donde han quedado los suyos, su grueso, y si descansa ya sobre algo o lo aguantaba solo el agua. */
    record Lain(BlockPos foot, List<BlockPos> cells, double girth, boolean rests) {
    }

    /** Las esquinas de cada bloque donde se ven al empezar, si el palo ya venia tumbado; o null si estaba de pie. */
    private Vector3d[][] seen;
    /** Lo tumbado que estaba ya. */
    private double from;

    /**
     * El barco ha llegado al fondo y ya no hay corriente que aguante el palo a medio caer: su propio peso termina de acostarlo hasta que da con la cubierta, con el puente o con la
     * borda. Devuelve null si ya no queda palo.
     */
    static @org.jetbrains.annotations.Nullable Stoop settle(Ship ship, Lain l) {
        List<BlockPos> cells = new ArrayList<>(l.cells);
        cells.removeIf(p -> ship.level().getBlockState(p).isAir());
        if (cells.size() < 6 || ship.grid() == null) return null;
        Vector3d foot = new Vector3d(l.foot.getX() + 0.5, l.foot.getY() + 1, l.foot.getZ() + 0.5);
        cells.sort(Comparator.comparingDouble(p -> foot.distanceSquared(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
        Vector3d[][] seen = new Vector3d[cells.size()][8];
        Vector3d[] mid = new Vector3d[cells.size()];
        for (int i = 0; i < seen.length; i++) {
            BlockPos p = cells.get(i);
            mid[i] = new Vector3d();
            for (int k = 0; k < 8; k++) mid[i].add(seen[i][k] = ship.plating().drawn(p, p.getX() + (k & 1), p.getY() + (k >> 1 & 1), p.getZ() + (k >> 2)));
            mid[i].div(8);
        }
        int n = Math.max(1, seen.length / 8);
        Vector3d low = new Vector3d(), high = new Vector3d();
        for (int i = 0; i < n; i++) {
            low.add(mid[i]);
            high.add(mid[seen.length - 1 - i]);
        }
        Vector3d m = high.div(n).sub(low.div(n));
        if (m.length() < 4) return null;
        m.normalize();
        Vector3d way = new Vector3d(m.x, 0, m.z);
        if (way.length() < 0.1) return null;
        Vector3d base = new Vector3d(mid[0]).fma(-0.5, m);
        double height = 1;
        for (Vector3d c : mid) height = Math.max(height, new Vector3d(c).sub(base).dot(m) + 0.5);
        Stoop s = new Stoop(ship, cells, base, height, l.girth, way);
        s.first.clear();
        s.first.addAll(cells);
        s.now.clear();
        s.now.addAll(cells);
        s.seen = seen;
        s.foot = l.foot;
        s.angle = s.shown = s.from = Math.acos(Math.max(-1, Math.min(1, m.y)));
        return s;
    }

    private BlockPos foot;

    /** Donde esta una esquina de un bloque con el palo a ese angulo. */
    private Vector3d corner(int i, int k, double angle) {
        if (seen == null) {
            BlockPos p = first.get(i);
            if (rows != null && rows[i] != null) {
                double y = p.getY() + rows[i][k >> 1 & 1], up = y - line[2];
                Vector3d rel = new Vector3d(line[0] + line[3] * up + (k & 1) - 0.5, y, line[1] + line[4] * up + (k >> 2) - 0.5).sub(base);
                return place(rel.dot(way), rel.y, rel.dot(side), angle);
            }
            Vector3d rel = new Vector3d(p.getX() + (k & 1), p.getY() + (k >> 1 & 1), p.getZ() + (k >> 2)).sub(base);
            return place(rel.dot(way), rel.y, rel.dot(side), angle);
        }
        Vector3d rel = new Vector3d(seen[i][k]).sub(base);
        double u = rel.dot(way), v = rel.y, w = rel.dot(side), h = u * Math.sin(from) + v * Math.cos(from), turn = (angle - from) * Math.max(0, Math.min(1, h / ELBOW));
        return new Vector3d(base).fma(u * Math.cos(turn) + v * Math.sin(turn), way).add(0, v * Math.cos(turn) - u * Math.sin(turn), 0).fma(w, side);
    }

    /** Un punto del palo: a lo alto desde el pie, y a lo ancho hacia el lado del que cae. */
    private Vector3d along(double h, double a, double angle) {
        return seen == null ? place(a, h, 0, angle) : new Vector3d(base).fma(h * Math.sin(angle) + a * Math.cos(angle), way).add(0, h * Math.cos(angle) - a * Math.sin(angle), 0);
    }

    private boolean resting;
    private String against = "";

    Lain lain() {
        List<BlockPos> left = new ArrayList<>(now);
        left.removeIf(java.util.Objects::isNull);
        return new Lain(foot == null ? first.getFirst().below() : foot, left, girth, resting || seen != null);
    }

    /** Lo que aguanta doblandose, en newton por metro, un palo asi de grueso. */
    static double strength(double girth) {
        double r = WIDE * girth / 2;
        return 4 * r * r * THICK * YIELD;
    }

    /** Si ese punto del barco esta bajo el mar. */
    static boolean wet(Ship ship, Vector3dc at) {
        Vector3d world = ship.body.logicalPose().transformPosition(new Vector3d(at));
        return ship.seaAt(world) > world.y;
    }

    /** Lo que empuja de lado a cada metro de algo asi de grueso que apunta hacia axis: el agua por la que pasa y su propio peso. En los ejes del barco, en newton. */
    static Vector3d load(Ship ship, Vector3dc at, Vector3dc axis, double wide, double steel, Vector3dc moving) {
        Pose3dc pose = ship.body.logicalPose();
        boolean wet = wet(ship, at);
        Vector3d q = pose.orientation().transformInverse(new Vector3d(0, -9.81 * steel * (wet ? 0.87 : 1), 0));
        q.fma(-q.dot(axis), axis);
        if (wet) {
            Vector3d flow = pose.orientation().transformInverse(ship.motion().negate()).sub(moving);
            flow.fma(-flow.dot(axis), axis);
            q.fma(0.5 * 1025 * 1.1 * wide * Math.min(30, flow.length()), flow);
        }
        return q;
    }

    /** Lo que empuja ahora a un palo que sigue en pie. */
    static Vector3d load(Ship ship, Vector3dc base, double height, double girth) {
        return load(ship, new Vector3d(base).add(0, 0.6 * height, 0), new Vector3d(0, 1, 0), WIDE * girth, STEEL * girth, new Vector3d());
    }

    /** Un tick mas. Devuelve true cuando ya se ha quedado quieto. */
    boolean tick() {
        age++;
        double dt = 0.005, inertia = MOVING * girth * girth * height * height * height / 3;
        boolean stopped = false;
        for (int k = 0; k < 10 && !stopped; k++) {
            Vector3d m = new Vector3d(0, Math.cos(angle), 0).fma(Math.sin(angle), way), t = new Vector3d(0, -Math.sin(angle), 0).fma(Math.cos(angle), way);
            double torque = 0;
            int parts = 6;
            for (int i = 0; i < parts; i++) {
                double r = (i + 0.5) * height / parts;
                torque += load(ship, new Vector3d(base).fma(r, m), m, WIDE * girth, STEEL * girth, new Vector3d(t).mul(speed * r)).dot(t) * r * height / parts;
            }
            double hinge = holds * Math.max(0.15, 1 / (1 + angle / 0.025));
            // La bisagra solo frena: no lo vuelve a levantar.
            if (speed <= 0 && torque < hinge) {
                stopped = age > 3;
                speed = 0;
                break;
            }
            speed = Math.max(0, speed + (torque - hinge) / inertia * dt);
            double next = angle + speed * dt;
            if (next > 1.75 || leans(next)) {
                stopped = resting = true;
                ship.level().playSound(null, spot().x, spot().y, spot().z, Sounds.TEAR, SoundSource.BLOCKS, 3, 0.6f);
                break;
            }
            angle = next;
        }
        // Con el pecio ya quieto solo lo mueve su propio peso bajo el agua, y arranca muy despacio: hay que dejarle llegar.
        if (age > (seen != null ? 2400 : 400)) stopped = true;
        if (stopped || (angle - shown) * height > 0.35) show();
        if (stopped) Hundimiento.LOG.info("Un palo de {} queda tumbado {} grados hacia {} {}, sin soltarse, {}", ship.body.getUniqueId(), Math.round(Math.toDegrees(angle)), Math.round(100 * way.x) / 100.0, Math.round(100 * way.z) / 100.0, resting ? "apoyado en " + against : "sin tocar nada");
        return stopped;
    }

    private Vector3d spot() {
        return ship.body.logicalPose().transformPosition(along(0.7 * height, 0, angle));
    }

    /** Donde va un punto del palo: a lo ancho por el lado hacia el que cae, a lo alto, y a lo ancho por el otro. */
    private Vector3d place(double a, double h, double b, double angle) {
        double at = angle * Math.max(0, Math.min(1, h / ELBOW)), half = h >= ELBOW ? angle / 2 : at / 2, low = Math.min(h, ELBOW), rest = h - low;
        return new Vector3d(base).add(0, low * Math.cos(half) + rest * Math.cos(at) - a * Math.sin(at), 0).fma(low * Math.sin(half) + rest * Math.sin(at) + a * Math.cos(at), way).fma(b, side);
    }

    /** Si a ese angulo ya toca algo del barco. */
    private boolean leans(double angle) {
        Set<BlockPos> own = new HashSet<>(now);
        for (double h = 3; h < height; h += 0.7) {
            Vector3d p = along(h, 0.45 * girth, angle);
            BlockPos at = BlockPos.containing(p.x, p.y, p.z);
            if (own.contains(at) || first.contains(at)) continue;
            BlockState s = ship.level().getBlockState(at);
            // Una barandilla o un farol no aguantan un palo de diecisiete toneladas.
            if (s.isAir() || s.liquid() || !s.isCollisionShapeFullBlock(ship.level(), at)) continue;
            against = s.getBlock().getDescriptionId() + " a " + Math.round(h) + " m del pie";
            return true;
        }
        return false;
    }

    private void show() {
        shown = angle;
        int n = first.size();
        Set<BlockPos> own = new HashSet<>(now), taken = new HashSet<>();
        Map<BlockPos, BlockPos> moves = new HashMap<>();
        int[] cells = new int[3 * n];
        byte[] step = new byte[3 * n], by = new byte[24 * n];
        Mould.Result r = new Mould.Result();
        List<Integer> lost = new ArrayList<>();
        int c = 0;
        for (int i = 0; i < n; i++) {
            BlockPos p = first.get(i), was = now.get(i);
            if (was == null) continue;
            Vector3d[] corner = new Vector3d[8];
            Vector3d mid = new Vector3d();
            for (int k = 0; k < 8; k++) {
                mid.add(corner[k] = corner(i, k, angle));
            }
            mid.div(8);
            BlockPos center = BlockPos.containing(mid.x, mid.y, mid.z), best = null;
            double least = 1e9;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos q = center.offset(dx, dy, dz);
                if (taken.contains(q) || !inside(q) || !own.contains(q) && !ship.level().getBlockState(q).isAir()) continue;
                double off = Math.max(Math.abs(q.getX() + 0.5 - mid.x), Math.max(Math.abs(q.getY() + 0.5 - mid.y), Math.abs(q.getZ() + 0.5 - mid.z)));
                // Que cada uno siga tocando al de antes, o el juego creeria que se ha soltado.
                if (!taken.isEmpty() && !touches(q, taken)) off += 1;
                if (off < least) {
                    least = off;
                    best = q;
                }
            }
            if (best == null) {
                lost.add(index(was));
                now.set(i, null);
                continue;
            }
            taken.add(best);
            if (!best.equals(was)) r.moves.add(new Mould.Move(index(was), index(best)));
            now.set(i, best);
            cells[3 * c] = best.getX();
            cells[3 * c + 1] = best.getY();
            cells[3 * c + 2] = best.getZ();
            int[] s = {best.getX() - p.getX(), best.getY() - p.getY(), best.getZ() - p.getZ()};
            for (int k = 0; k < 3; k++) step[3 * c + k] = (byte) s[k];
            for (int k = 0; k < 8; k++) {
                double[] d = {corner[k].x - best.getX() - (k & 1), corner[k].y - best.getY() - (k >> 1 & 1), corner[k].z - best.getZ() - (k >> 2)};
                // Lo que ya estaba movido antes se suma solo.
                if (seen != null) {
                    d[0] -= seen[i][k].x - p.getX() - (k & 1);
                    d[1] -= seen[i][k].y - p.getY() - (k >> 1 & 1);
                    d[2] -= seen[i][k].z - p.getZ() - (k >> 2);
                }
                for (int e = 0; e < 3; e++) by[24 * c + 3 * k + e] = (byte) Math.max(-127, Math.min(127, Math.round(d[e] * Strain.Cast.PARTS)));
            }
            c++;
        }
        r.lost = lost.stream().mapToInt(Integer::intValue).toArray();
        Moulding.Laying laying = new Moulding.Laying(ship, box, r);
        while (!laying.work(20_000_000)) ;
        List<Strain.Cast> next = new ArrayList<>();
        Strain.Cast cast = Strain.Cast.of(blow, cells, step, by, c);
        if (cast != null) next.add(cast);
        ship.plating().mould(next, pieces);
        pieces = next;
    }

    private boolean inside(BlockPos q) {
        int x = q.getX() - box.ox, y = q.getY() - box.oy, z = q.getZ() - box.oz;
        return x >= 1 && y >= 1 && z >= 1 && x < box.nx - 1 && y < box.ny - 1 && z < box.nz - 1;
    }

    private int index(BlockPos q) {
        return box.index(q.getX() - box.ox, q.getY() - box.oy, q.getZ() - box.oz);
    }

    private static boolean touches(BlockPos q, Set<BlockPos> some) {
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) if (dx * dy * dz == 0 && some.contains(q.offset(dx, dy, dz))) return true;
        return false;
    }
}
