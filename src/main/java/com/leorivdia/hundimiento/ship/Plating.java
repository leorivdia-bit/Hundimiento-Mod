package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Crumple;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Scars;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.net.PatinaPayload;
import com.leorivdia.hundimiento.net.StrainPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * La forma de verdad de la chapa de un barco: lo que se ha doblado, abollado, arrugado y rajado, con decimales. Los bloques siguen en su
 * celda y con su fisica; esto solo dice como hay que dibujarlos. Todo se apunta contando desde el centro de la parcela.
 */
final class Plating {
    /** Deformaciones que guarda un casco como mucho: con mas ya no se distinguen y cuesta dibujarlas. */
    private static final int MOST = 320, FOLDS = 14;

    private final Ship ship;
    private final List<Strain.Entry> entries = new ArrayList<>();
    private final Map<UUID, Integer> sent = new HashMap<>();
    private int folds;

    Plating(Ship ship) {
        this.ship = ship;
    }

    int size() {
        return entries.size();
    }

    private boolean off() {
        return Config.DEFORMACION.get() <= 0;
    }

    /** Los bloques metidos hacia dentro desde la ultima vez que se apuntaron, y hacia donde. */
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet pressed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private Direction inwards = Direction.DOWN;

    /** Un golpe ha metido un bloque una celda hacia dentro; to es donde ha quedado. */
    void shoved(BlockPos to, Direction inward) {
        if (off()) return;
        if (inward != inwards || pressed.contains(to.relative(inward.getOpposite()).asLong()) && !pressed.contains(to.asLong()) || pressed.size() > 4000) settle();
        inwards = inward;
        pressed.add(to.asLong());
    }

    private void settle() {
        if (pressed.isEmpty()) return;
        BlockPos c = ship.body.getPlot().getCenterBlock();
        int[] cells = new int[3 * pressed.size()];
        int n = 0;
        for (long p : pressed) {
            cells[n++] = BlockPos.getX(p) - c.getX();
            cells[n++] = BlockPos.getY(p) - c.getY();
            cells[n++] = BlockPos.getZ(p) - c.getZ();
        }
        pressed.clear();
        Strain.Shove all = Strain.Shove.of(inwards.get3DDataValue(), cells);
        if (all != null && entries.size() < 2 * MOST) entries.add(all);
    }

    /** Lo que se ha ido de su sitio deja pasar el agua. */
    void gaps(Gaps gaps, HullGrid grid) {
        gaps.tick(entries, grid, Math.min(touched, entries.size()));
        touched = Integer.MAX_VALUE;
    }

    /** Desde donde ha cambiado la lista sin que haya crecido. */
    private int touched = Integer.MAX_VALUE;

    private void keep(List<Strain.Entry> fresh) {
        settle();
        BlockPos c = ship.body.getPlot().getCenterBlock();
        for (Strain.Entry e : fresh) {
            boolean fold = e instanceof Strain.Fold;
            if (fold ? folds >= FOLDS : entries.size() >= MOST) continue;
            if (fold) folds++;
            entries.add(e.moved(-c.getX(), -c.getY(), -c.getZ()));
        }
    }

    // ---------------------------------------------------------------- lo que le pasa

    /** El casco ha dado contra el fondo, y ya estan movidos todos los bloques que se movian. rock, si era roca; si era blando, sunk dice lo que se ha clavado cada columna. */
    void landing(Crumple c, HullGrid g, double speed, boolean rock, float[] sunk) {
        if (off()) return;
        Strain all = new Strain();
        Strain.Fold below = c.fold(false, g), above = c.fold(true, g);
        if (below != null) all.entries.add(below);
        if (above != null) all.entries.add(above);
        new Scars(all, g, c.axis, c.sense, ship.level().random.nextLong(), c::occupied).landing(c, speed * ship.ruin().frail(), Config.DEFORMACION.get(), rock, sunk);
        if (ship.ruin().frail() > 1.15 || speed > 6) new Scars(all, g, c.axis, c.sense, ship.level().random.nextLong(), c::occupied).sheet(Math.min(1.2, 0.4 + 0.08 * speed) * Math.min(1.3, Config.DEFORMACION.get()));
        keep(all.entries);
        Hundimiento.LOG.info("La chapa de {} queda con {} deformaciones, {} nuevas", ship.body.getUniqueId(), entries.size(), all.entries.size());
    }

    /** El casco se ha doblado por esa rebanada. toward es hacia que lado queda la punta. */
    void kink(double slice, int toward, double degrees) {
        HullGrid g = ship.grid();
        if (off() || g == null || ship.sim() == null) return;
        Strain all = new Strain();
        new Scars(all, g, 1, ship.upright() < 0 ? -1 : 1, ship.level().random.nextLong(), i -> g.solid[i] != 0).kink(slice - (ship.sim().alongX ? g.ox : g.oz), toward, degrees, Config.DEFORMACION.get());
        keep(all.entries);
    }

    /** Donde se dibuja ahora ese punto de ese bloque, en coordenadas de la parcela. */
    Vector3d drawn(BlockPos p, double x, double y, double z) {
        BlockPos c = ship.body.getPlot().getCenterBlock();
        Strain.Probe probe = new Strain.Probe().at(p.getX() - c.getX(), p.getY() - c.getY(), p.getZ() - c.getZ(), x - c.getX(), y - c.getY(), z - c.getZ());
        for (int i = entries.size() - 1; i >= 0; i--) entries.get(i).apply(probe);
        return new Vector3d(x + probe.dx, y + probe.dy, z + probe.dz);
    }

    /** Si ya tiene deformaciones calculadas con el armazon. */
    boolean moulded() {
        for (Strain.Entry e : entries) if (e instanceof Strain.Cast) return true;
        return false;
    }


    /** Lo que ha salido del armazon. Si before no esta vacio es la etapa anterior del mismo golpe: la nueva la sustituye. */
    void mould(List<Strain.Cast> casts, List<Strain.Cast> before) {
        settle();
        int at = entries.size();
        if (!before.isEmpty()) {
            // Puede haber varias piezas moviendose a la vez, como dos palos que caen: cada una sustituye solo lo suyo.
            Strain.Cast mine = before.getFirst();
            for (int i = entries.size() - 1; i >= 0; i--) if (entries.get(i) instanceof Strain.Cast c && c.sameBlow(mine)) {
                at = i;
                entries.remove(i);
            }
            int first = at;
            touched = Math.min(touched, at);
            for (var e : sent.entrySet()) e.setValue(Math.min(e.getValue(), first));
        }
        List<Strain.Entry> stage = new ArrayList<>();
        BlockPos c = ship.body.getPlot().getCenterBlock();
        for (Strain.Cast e : casts) stage.add(e.moved(-c.getX(), -c.getY(), -c.getZ()));
        entries.addAll(at, stage);
        for (Strain.Entry e : stage) if (e instanceof Strain.Cast made) made.ready();
        // Tiene que llegar en el mismo instante que los bloques que se han movido: si no, se ven unos segundos los escalones.
        sync();
    }

    /** Se ha doblado tanto que se ha rasgado. (oy, oc) dice hacia donde mira el lado que se ha abierto: en alto y de costado, en ejes de la parcela. */
    void mouth(double slice, int toward, double oy, double oc, double degrees) {
        HullGrid g = ship.grid();
        if (off() || g == null || ship.sim() == null) return;
        int sense = ship.upright() < 0 ? -1 : 1;
        Strain all = new Strain();
        new Scars(all, g, 1, sense, ship.level().random.nextLong(), i -> g.solid[i] != 0).mouth(slice - (ship.sim().alongX ? g.ox : g.oz), toward, oy * sense, oc, degrees, Config.DEFORMACION.get());
        keep(all.entries);
    }

    /** Se ha partido: los bordes del corte quedan levantados y rajados. */
    void torn() {
        Vector3d[] end = ship.torn();
        HullGrid g = ship.grid();
        if (off() || end == null || g == null || ship.sim() == null) return;
        boolean alongX = ship.sim().alongX;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d cut = pose.transformPositionInverse(new Vector3d(end[0])), way = pose.orientation().transformInverse(new Vector3d(end[1]));
        Strain all = new Strain();
        new Scars(all, g, 1, 1, ship.level().random.nextLong(), i -> g.solid[i] != 0).torn(alongX ? cut.x - g.ox : cut.z - g.oz, (alongX ? way.x : way.z) > 0 ? -1 : 1, Math.min(1.4, Config.DEFORMACION.get()));
        keep(all.entries);
    }

    /** Algo empuja la chapa en un sitio y la hunde hacia toward. radius y depth en bloques. */
    void push(double x, double y, double z, Vector3d toward, double radius, double depth) {
        if (off() || depth < 0.12 || toward.lengthSquared() < 1e-6) return;
        RandomSource r = ship.level().random;
        depth = Math.min(1.4, depth * Math.min(1.5, Config.DEFORMACION.get()));
        // Otro golpe en el mismo sitio lo hunde un poco mas, no otra vez entero.
        depth -= dented(x, y, z, toward, radius);
        if (depth < 0.12) return;
        double[] t = along(toward);
        List<Strain.Entry> all = new ArrayList<>();
        Vector3d down = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, -1, 0));
        if (toward.dot(down) > 0.7 * toward.length()) {
            // Un techo o una cubierta no se abolla: ceden los baos y se hunde en dos planos.
            deck(x, y, z, toward, radius, depth);
            return;
        }
        all.add(new Strain.Dent(Strain.DISH, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1], t[2], radius * (1 + 0.4 * r.nextDouble()), radius, 2.5, depth));
        // La chapa que se hunde tira de la de alrededor, que se arruga.
        if (radius > 2.4) all.add(new Strain.Dent(Strain.WRINKLE, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1] + 0.6 * (r.nextDouble() - 0.5), t[2], 1.7 * radius, 1.2 * radius, 2.2, 0.45 * depth));
        keep(all);
    }

    /** Un pano de cubierta cede entre los mamparos, los costados o los puntales que lo aguantan, y no donde caiga: cada pano, una sola vez. */
    private void deck(double x, double y, double z, Vector3d toward, double radius, double depth) {
        BlockPos at = BlockPos.containing(x, y, z);
        Direction down = Direction.getNearest(toward.x, toward.y, toward.z);
        if (!ship.isWall(at)) {
            at = ship.isWall(at.relative(down)) ? at.relative(down) : ship.isWall(at.relative(down.getOpposite())) ? at.relative(down.getOpposite()) : null;
            if (at == null) return;
        }
        Direction.Axis first = down.getAxis() == Direction.Axis.Y ? ship.sim() == null || ship.sim().alongX ? Direction.Axis.X : Direction.Axis.Z : Direction.Axis.Y,
                second = down.getAxis() == Direction.Axis.Y ? first == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X : down.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        int most = (int) Math.ceil(2.2 * radius);
        Direction a1 = Direction.get(Direction.AxisDirection.POSITIVE, first), b1 = Direction.get(Direction.AxisDirection.POSITIVE, second);
        int fa = held(at, a1, down, most), ba = held(at, a1.getOpposite(), down, most), fb = held(at, b1, down, most), bb = held(at, b1.getOpposite(), down, most);
        double a = (fa + ba) / 2.0, b = (fb + bb) / 2.0;
        if (Math.min(a, b) < 1.4) return;
        double cx = at.getX() + 0.5 + a1.getStepX() * (fa - ba) / 2.0 + b1.getStepX() * (fb - bb) / 2.0, cy = at.getY() + 0.5 + a1.getStepY() * (fa - ba) / 2.0 + b1.getStepY() * (fb - bb) / 2.0,
                cz = at.getZ() + 0.5 + a1.getStepZ() * (fa - ba) / 2.0 + b1.getStepZ() * (fb - bb) / 2.0;
        BlockPos c = ship.body.getPlot().getCenterBlock();
        for (Strain.Entry e : entries) {
            if (!(e instanceof Strain.Dent d) || d.kind != Strain.HIP || Math.abs(cy - c.getY() - d.cy) + Math.abs(cx - c.getX() - d.cx) + Math.abs(cz - c.getZ() - d.cz) > 40) continue;
            double du = Math.abs((cx - c.getX() - d.cx) * d.tx + (cy - c.getY() - d.cy) * d.ty + (cz - c.getZ() - d.cz) * d.tz), dn = Math.abs((cx - c.getX() - d.cx) * d.nx + (cy - c.getY() - d.cy) * d.ny + (cz - c.getZ() - d.cz) * d.nz),
                    dv = Math.sqrt(Math.max(0, Math.pow(cx - c.getX() - d.cx, 2) + Math.pow(cy - c.getY() - d.cy, 2) + Math.pow(cz - c.getZ() - d.cz, 2) - du * du - dn * dn));
            // Dos panos encimados harian lomas.
            if (dn < 2 && du < a + d.a - 0.5 && dv < b + d.b - 0.5) return;
        }
        // Una plancha estirada no baja mas que un quinto de lo que mide hasta su apoyo sin romperse.
        double drop = Math.min(1.5 * depth, 0.34 * Math.min(a, b));
        if (drop < 0.12) return;
        keep(List.of(new Strain.Dent(Strain.HIP, ship.level().random.nextInt(1 << 20), cx, cy, cz, down.getStepX(), down.getStepY(), down.getStepZ(), a1.getStepX(), a1.getStepY(), a1.getStepZ(), a, b, 1.1, drop)));
    }

    /** Cuantos bloques de cubierta hay hasta algo que la aguante por debajo, o hasta que se acaba. */
    private int held(BlockPos from, Direction way, Direction down, int most) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 1; n <= most; n++) {
            p.setWithOffset(from, way.getStepX() * n, way.getStepY() * n, way.getStepZ() * n);
            if (!ship.isWall(p)) return n;
            p.move(down);
            if (ship.isWall(p)) return n;
        }
        return most;
    }

    /** Lo hundida que esta ya la chapa ahi. */
    private double dented(double x, double y, double z, Vector3d toward, double radius) {
        BlockPos c = ship.body.getPlot().getCenterBlock();
        double most = 0, n = toward.length();
        for (Strain.Entry e : entries) {
            if (!(e instanceof Strain.Dent d) || d.kind != Strain.DISH && d.kind != Strain.SAG && d.kind != Strain.HIP) continue;
            double dx = x - c.getX() - d.cx, dy = y - c.getY() - d.cy, dz = z - c.getZ() - d.cz, far = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (far > 0.8 * Math.max(d.a, radius) || (d.nx * toward.x + d.ny * toward.y + d.nz * toward.z) / n < 0.7) continue;
            most += d.depth * (1 - 0.5 * far / Math.max(d.a, radius));
        }
        return most;
    }

    /** Una raja en mitad de un golpe: abierta en el centro y cerrada en las puntas, con los labios hacia dentro. */
    void gash(double x, double y, double z, Vector3d toward, double reach, double open) {
        if (off() || toward.lengthSquared() < 1e-6) return;
        RandomSource r = ship.level().random;
        double[] t = along(toward);
        keep(List.of(new Strain.Dent(Strain.GASH, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1] + 0.5 * (r.nextDouble() - 0.5), t[2], reach, Math.max(1.5, 0.5 * reach), 2, Math.min(1.5, open))));
    }

    /** El agua empuja una pared por un lado y se comba entera, sin aristas. */
    void bulge(double x, double y, double z, Direction toward, double radius, double depth) {
        if (off()) return;
        double[] t = toward.getAxis() == Direction.Axis.X ? new double[]{0, 0.01, 1} : new double[]{1, 0.01, 0};
        if (toward.getAxis() == Direction.Axis.Y) t = new double[]{1, 0, 0.01};
        keep(List.of(new Strain.Dent(Strain.DISH, ship.level().random.nextInt(1 << 20), x, y, z, toward.getStepX(), toward.getStepY(), toward.getStepZ(), t[0], t[1], t[2], radius, radius, 1.6, depth)));
    }

    /** Un golpe de frente en la proa o en la popa: los costados se arrugan por detras como un acordeon. */
    void accordion(Vector3d at, Vector3d in, double radius, double force) {
        HullGrid g = ship.grid();
        if (off() || g == null || ship.sim() == null) return;
        boolean alongX = ship.sim().alongX;
        double end = Math.abs(alongX ? in.x : in.z) / in.length();
        if (end < 0.8) return;
        RandomSource r = ship.level().random;
        int sense = (alongX ? in.x : in.z) > 0 ? 1 : -1, wide = alongX ? g.nz : g.nx;
        List<Strain.Entry> all = new ArrayList<>();
        for (int side = -1; side <= 1; side += 2) for (int k = 0; k < 2; k++) {
            double back = 2.5 + 5 * k + 2 * r.nextDouble(), y = at.y + (r.nextDouble() - 0.4) * radius;
            // La piel del costado a esa altura, entrando desde fuera.
            double skin = Double.NaN;
            for (int c = 0; c < wide / 2 + 1 && Double.isNaN(skin); c++) {
                int across = side > 0 ? wide - 1 - c : c;
                int i = g.indexOfBlock((int) Math.floor(alongX ? at.x + sense * back : g.ox + across), (int) Math.floor(y), (int) Math.floor(alongX ? g.oz + across : at.z + sense * back));
                if (i >= 0 && g.solid[i] != 0) skin = (alongX ? g.oz : g.ox) + across + (side > 0 ? 1 : 0);
            }
            if (Double.isNaN(skin)) continue;
            all.add(new Strain.Dent(Strain.WRINKLE, r.nextInt(1 << 20), alongX ? at.x + sense * back : skin, y, alongX ? skin : at.z + sense * back, alongX ? 0 : side, 0, alongX ? side : 0,
                    alongX ? 1 : 0, 0.3 * (r.nextDouble() - 0.5), alongX ? 0 : 1, 4 + 2 * r.nextDouble(), Math.max(3, radius), 2.4, Math.min(0.95, 0.75 * force) * (k == 0 ? 1 : 0.6)));
        }
        keep(all);
    }

    /** El borde de un hueco recien abierto: ver Edges. way, hacia donde iba lo que lo ha abierto. */
    void edges(List<BlockPos> gone, Vector3d way, double depth) {
        if (off() || gone.isEmpty()) return;
        List<int[]> cells = new ArrayList<>(gone.size());
        for (BlockPos p : gone) cells.add(new int[]{p.getX(), p.getY(), p.getZ()});
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Strain.Cast made = com.leorivdia.hundimiento.core.Edges.around((x, y, z) -> {
            var s = ship.level().getBlockState(at.set(x, y, z));
            return s.isAir() ? 0 : s.getBlock() instanceof com.leorivdia.hundimiento.plate.ShapedPlate ? 2 : ship.isWall(at) ? 1 : 0;
        }, cells, new double[]{way.x, way.y, way.z}, Math.min(1.6, depth), ship.level().random.nextInt());
        if (made != null) keep(List.of(made.press()));
        Hundimiento.LOG.info("Borde de un agujero en {}: {} bloques fuera, {} doblados hacia {} {} {}, {} deformaciones", ship.body.getUniqueId(), gone.size(), made == null ? 0 : made.count(), way.x, way.y, way.z, entries.size());
    }

    /** Un hueco con los bordes doblados hacia way: hacia fuera si ha reventado, hacia dentro si algo lo ha atravesado. */
    void hole(double x, double y, double z, Vector3d way, double long_, double tall, double depth) {
        if (off() || way.lengthSquared() < 1e-6) return;
        // Dos bordes levantados en el mismo sitio se suman y la chapa acaba volando.
        BlockPos c = ship.body.getPlot().getCenterBlock();
        for (Strain.Entry e : entries)
            if (e instanceof Strain.Dent d && d.kind == Strain.CURL && Math.hypot(Math.hypot(x - c.getX() - d.cx, y - c.getY() - d.cy), z - c.getZ() - d.cz) < 0.8 * (d.a + Math.max(1, long_))) return;
        RandomSource r = ship.level().random;
        double[] t = along(way);
        List<Strain.Entry> all = new ArrayList<>();
        all.add(new Strain.Dent(Strain.CURL, r.nextInt(1 << 20), x, y, z, way.x, way.y, way.z, t[0], t[1], t[2], Math.max(1, long_), Math.max(1, tall), 2, Math.min(1.5, depth)));
        // De las esquinas de un hueco sale a veces una grieta.
        if (r.nextInt(3) == 0) {
            double side = r.nextBoolean() ? 1 : -1, reach = 2 + 3 * r.nextDouble();
            all.add(new Strain.Dent(Strain.CRACK, r.nextInt(1 << 20), x + side * t[0] * (long_ + reach), y + side * t[1] * (long_ + reach) + tall * 0.5, z + side * t[2] * (long_ + reach), way.x, way.y, way.z, side * t[0], side * t[1] + 0.5 * (r.nextDouble() - 0.5), side * t[2], reach, 3.5, 2.2, 0.6 + 0.6 * r.nextDouble()));
        }
        keep(all);
    }

    /**
     * En el corte, las cubiertas se quedan sin el mamparo que las aguantaba por ese lado: ceden en rampa hacia fuera, mas cuanto mas cerca del borde, unas sobre otras, con todo lo que
     * tienen encima. Los costados, que son mucho mas altos que gruesos, siguen de pie. Asi esta la proa del Titanic. amount, lo que baja el mismo borde, en bloques.
     */
    void slump(double amount) {
        Vector3d[] end = ship.torn();
        HullGrid g = ship.grid();
        if (off() || end == null || g == null || ship.sim() == null || amount < 0.05 || ship.upright() < 0.5) return;
        boolean alongX = ship.sim().alongX;
        var s = ship.sim().layout.solids;
        Vector3d cut = ship.body.logicalPose().transformPositionInverse(new Vector3d(end[0])), way = ship.body.logicalPose().orientation().transformInverse(new Vector3d(end[1]));
        double at = alongX ? cut.x : cut.z, tall = Math.max(4, s.maxY - s.minY + 1);
        int out = (alongX ? way.x : way.z) > 0 ? 1 : -1, reach = (int) Math.min(14, Math.max(4, 0.45 * tall)), low = g.oy + s.minY;
        int cross = alongX ? g.nz : g.nx, c0 = alongX ? g.oz : g.ox, seed = ship.level().random.nextInt() | 1, count = 0;
        // El borde de verdad, que puede estar unos bloques mas alla o mas aca de donde se partio.
        int edge = (int) Math.floor(at) + out * 8, first = alongX ? g.ox : g.oz, span = alongX ? g.nx : g.nz;
        int[] cells = new int[3 * 4096];
        byte[] step = new byte[3 * 4096], by = new byte[24 * 4096];
        for (int k = 0; k < reach + 16; k++) {
            int a = edge - out * k;
            if (a < first + 1 || a >= first + span - 1) continue;
            for (int y = g.oy + 1; y < g.oy + g.ny - 1; y++) {
                int left = -1, right = -2;
                for (int c = 1; c < cross - 1; c++) if (g.solid[g.index(alongX ? a - g.ox : c, y - g.oy, alongX ? c : a - g.oz)] != 0) {
                    if (left < 0) left = c;
                    right = c;
                }
                for (int c = left + 2; c <= right - 2; c++) {
                    int i = g.index(alongX ? a - g.ox : c, y - g.oy, alongX ? c : a - g.oz);
                    if (g.solid[i] == 0 && (g.mask[i] & HullGrid.OPEN) == HullGrid.OPEN) continue;
                    if (3 * count == cells.length) {
                        cells = java.util.Arrays.copyOf(cells, 2 * cells.length);
                        step = java.util.Arrays.copyOf(step, 2 * step.length);
                        by = java.util.Arrays.copyOf(by, 2 * by.length);
                    }
                    int x = alongX ? a : c + c0, z = alongX ? c + c0 : a;
                    double most = 0;
                    double[] drop = new double[8];
                    for (int q = 0; q < 8; q++) {
                        double u = (alongX ? x + (q & 1) : z + (q >> 2)) - at, v = (alongX ? z + (q >> 2) : x + (q & 1)) - c0, h = (y + (q >> 1 & 1) - low) / tall;
                        double near = Math.max(0, Math.min(1, 1 + out * u / reach)), high = Math.max(0, Math.min(1, (h - 0.22) / 0.3)), side = Math.min(1, Math.min(v - left, right + 1 - v) / 4.0);
                        // Cada pano cede a su manera.
                        double own = 0.8 + 0.25 * Math.sin(0.55 * v + 0.9 * (seed & 7)) + 0.15 * Math.sin(0.21 * v - 0.6 * (seed >> 3 & 7));
                        drop[q] = amount * near * near * high * high * (3 - 2 * high) * (0.45 + 0.55 * Math.max(0, side)) * own;
                        most = Math.max(most, drop[q]);
                    }
                    if (most < 0.02) continue;
                    int whole = (int) Math.min(6, Math.floor(most));
                    cells[3 * count] = x;
                    cells[3 * count + 1] = y;
                    cells[3 * count + 2] = z;
                    step[3 * count + 1] = (byte) -whole;
                    for (int q = 0; q < 8; q++) by[24 * count + 3 * q + 1] = (byte) Math.max(-127, Math.min(127, Math.round(Strain.Cast.PARTS * (whole - drop[q]))));
                    count++;
                }
            }
        }
        Strain.Cast made = Strain.Cast.of(seed, cells, step, by, count, true);
        if (made != null) keep(List.of(made.press()));
    }

    /** Una grieta y unas arrugas bien marcadas, para las pruebas. */
    void sample(double x, double y, double z) {
        List<Strain.Entry> all = new ArrayList<>();
        all.add(new Strain.Dent(Strain.CRACK, 3, x, y - 1, z, 1, 0, 0, 0, 1, 0, 8, 8, 2.5, 1.9));
        all.add(new Strain.Dent(Strain.WRINKLE, 1, x, y - 2, z - 11, 1, 0, 0, 0, 0.5, 1, 9, 6, 2.5, 0.7));
        keep(all);
    }

    void hole(BlockPos at, Direction way, double long_, double tall, double depth) {
        hole(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, new Vector3d(way.getStepX(), way.getStepY(), way.getStepZ()), long_, tall, depth);
    }

    void push(BlockPos at, Direction toward, double radius, double depth) {
        push(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, new Vector3d(toward.getStepX(), toward.getStepY(), toward.getStepZ()), radius, depth);
    }

    /** El lado largo de una abolladura en esa chapa: a lo largo del barco, o de lado a lado si la chapa mira a la proa. */
    private double[] along(Vector3d n) {
        boolean alongX = ship.sim() == null || ship.sim().alongX;
        double end = Math.abs(alongX ? n.x : n.z) / n.length();
        if (end > 0.8) return new double[]{alongX ? 0 : 1, 0.01, alongX ? 1 : 0};
        return new double[]{alongX ? 1 : 0, 0.01, alongX ? 0 : 1};
    }

    // ---------------------------------------------------------------- quien lo ve

    void sync() {
        settle();
        if (entries.isEmpty()) return;
        sent.keySet().retainAll(ship.body.getTrackingPlayers());
        for (UUID id : ship.body.getTrackingPlayers()) {
            ServerPlayer player = ship.level().getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            // Todos los moldes de un golpe van seguidos, para que el barco cambie de forma de una vez.
            for (int packets = 0, from; packets < 12 && (from = sent.getOrDefault(id, 0)) < entries.size(); packets++) {
                // Un pliegue grande ocupa lo suyo: no mas de tres por paquete, y de moldes, dos.
                int to = from, big = 0;
                while (to < entries.size() && big < 3) {
                    Strain.Entry e = entries.get(to++);
                    if (e instanceof Strain.Cast) big += 2;
                    else if (e instanceof Strain.Fold) big++;
                }
                PacketDistributor.sendToPlayer(player, new StrainPayload(ship.body.getUniqueId(), from, pack(entries.subList(from, to))));
                sent.put(id, to);
                if (!(entries.get(to - 1) instanceof Strain.Cast)) break;
            }
        }
    }

    // ---------------------------------------------------------------- los anos

    /** Lo que ha envejecido en el fondo, de 0 a 1, y cuando se conto por ultima vez, o -1 si ahora no envejece. */
    private double aged;
    private long counted = -1;
    private double toldAge;
    private int turn = 1;
    private final Map<UUID, Integer> told = new HashMap<>();

    /** Un pecio envejece desde que toca fondo, tambien con el mundo lejos o cerrado; si se reflota, se queda como estaba. */
    void weather(long now) {
        double hours = Config.VEJEZ.get();
        // Una chimenea caida sobre la cubierta envejece con el pecio en el que descansa.
        boolean down = hours > 0 && (ship.landings() > 0 && ship.sunk() || ship.perched());
        if (down) {
            if (counted < 0) turn++;
            else aged = Math.min(1, aged + Math.max(0, now - counted) / (hours * 72000));
            counted = now;
            // Con el tiempo acelerado, o si se cambia lo que tarda, se vuelve a contar a menudo; si no, cada cinco minutos.
            if (now % 6000 == 0 || now % 20 == 0 && aged - toldAge > 0.01) {
                turn++;
                toldAge = aged;
            }
        } else if (counted >= 0) {
            counted = -1;
            turn++;
        }
        if (aged <= 0 && !down || now % 20 != 0) return;
        told.keySet().retainAll(ship.body.getTrackingPlayers());
        for (UUID id : ship.body.getTrackingPlayers()) {
            if (told.getOrDefault(id, 0) == turn) continue;
            ServerPlayer player = ship.level().getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
            PacketDistributor.sendToPlayer(player, new PatinaPayload(ship.body.getUniqueId(), (float) aged, down ? (float) (1 / (hours * 72000)) : 0, (byte) Direction.getNearest(up.x, up.y, up.z).get3DDataValue()));
            told.put(id, turn);
        }
    }

    /** Lo viejo que es el pecio, de 0 a 1. */
    double aged() {
        return aged;
    }

    /** Para las pruebas: lo envejece de golpe. */
    void age(double to) {
        aged = to;
        turn++;
    }

    void saveAge(CompoundTag data) {
        if (aged <= 0 && counted < 0) return;
        data.putDouble("edad", aged);
        data.putLong("contado", counted);
    }

    void loadAge(CompoundTag data) {
        if (!data.contains("edad")) return;
        aged = data.getDouble("edad");
        counted = data.getLong("contado");
    }

    // ---------------------------------------------------------------- guardado

    private static byte[] pack(List<Strain.Entry> list) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            Strain.writeAll(list, new DataOutputStream(out));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    byte[] save() {
        return pack(entries);
    }

    /** Lo mismo contado desde otro bloque, para la mitad que se va. */
    byte[] save(BlockPos anchor) {
        BlockPos c = ship.body.getPlot().getCenterBlock().subtract(anchor);
        return pack(entries.stream().map(e -> e.moved(c.getX(), c.getY(), c.getZ())).toList());
    }

    void load(byte[] data) {
        if (data.length == 0) return;
        try {
            entries.addAll(Strain.readAll(new DataInputStream(new ByteArrayInputStream(data))));
        } catch (IOException e) {
            Hundimiento.LOG.warn("Deformacion ilegible en {}", ship.body.getUniqueId(), e);
        }
        for (Strain.Entry e : entries) if (e instanceof Strain.Fold) folds++;
    }
}
