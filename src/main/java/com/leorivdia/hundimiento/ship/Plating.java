package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Crumple;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Scars;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.net.FoulPayload;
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

    private void keep(List<Strain.Entry> fresh) {
        BlockPos c = ship.body.getPlot().getCenterBlock();
        for (Strain.Entry e : fresh) {
            boolean fold = e instanceof Strain.Fold;
            if (fold ? folds >= FOLDS : entries.size() >= MOST) continue;
            if (fold) folds++;
            entries.add(e.moved(-c.getX(), -c.getY(), -c.getZ()));
        }
    }

    // ---------------------------------------------------------------- lo que le pasa

    /** El casco se ha aplastado contra el fondo, y ya estan movidos todos sus bloques. */
    void landing(Crumple c, HullGrid g, double speed) {
        if (off()) return;
        Strain all = new Strain();
        Strain.Fold below = c.fold(false, g), above = c.fold(true, g);
        if (below != null) all.entries.add(below);
        if (above != null) all.entries.add(above);
        new Scars(all, g, c.axis, c.sense, ship.level().random.nextLong(), c::occupied).landing(c, speed * ship.ruin().frail(), Config.DEFORMACION.get());
        keep(all.entries);
        Hundimiento.LOG.info("La chapa de {} queda con {} deformaciones, {} nuevas", ship.body.getUniqueId(), entries.size(), all.entries.size());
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
        double[] t = along(toward);
        List<Strain.Entry> all = new ArrayList<>();
        Vector3d down = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, -1, 0));
        if (toward.dot(down) > 0.7 * toward.length()) {
            // Un techo o una cubierta no se abolla: ceden los baos y se hunde en dos planos.
            all.add(new Strain.Dent(Strain.SAG, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1], t[2], radius * (0.9 + 0.5 * r.nextDouble()), radius, 2.5, 1.7 * depth));
            keep(all);
            return;
        }
        all.add(new Strain.Dent(Strain.DISH, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1], t[2], radius * (1 + 0.4 * r.nextDouble()), radius, 2.5, depth));
        // La chapa que se hunde tira de la de alrededor, que se arruga.
        if (radius > 2.4) all.add(new Strain.Dent(Strain.WRINKLE, r.nextInt(1 << 20), x, y, z, toward.x, toward.y, toward.z, t[0], t[1] + 0.6 * (r.nextDouble() - 0.5), t[2], 1.7 * radius, 1.2 * radius, 2.2, 0.45 * depth));
        keep(all);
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

    /** Un hueco con los bordes doblados hacia way: hacia fuera si ha reventado, hacia dentro si algo lo ha atravesado. */
    void hole(double x, double y, double z, Vector3d way, double long_, double tall, double depth) {
        if (off() || way.lengthSquared() < 1e-6) return;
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
        if (entries.isEmpty()) return;
        sent.keySet().retainAll(ship.body.getTrackingPlayers());
        for (UUID id : ship.body.getTrackingPlayers()) {
            int from = sent.getOrDefault(id, 0);
            if (from >= entries.size()) continue;
            ServerPlayer player = ship.level().getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            // Un pliegue grande ocupa lo suyo: no mas de tres por paquete.
            int to = from, big = 0;
            while (to < entries.size() && big < 3) if (entries.get(to++) instanceof Strain.Fold) big++;
            PacketDistributor.sendToPlayer(player, new StrainPayload(ship.body.getUniqueId(), from, pack(entries.subList(from, to))));
            sent.put(id, to);
        }
    }

    // ---------------------------------------------------------------- los anos

    /** Lo que ha envejecido en el fondo, de 0 a 1, y cuando se conto por ultima vez, o -1 si ahora no envejece. */
    private double aged;
    private long counted = -1;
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
            if (now % 6000 == 0) turn++;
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

    // ---------------------------------------------------------------- a flote

    /** Lo sucio que tiene el casco por debajo del agua, de 0 a 1. */
    private double foul;
    private float sentFoul = -1, sentLevel, sentUp;
    private int foulTurn;
    private final Map<UUID, Integer> toldFoul = new HashMap<>();

    double foul() {
        return foul;
    }

    void scrub(double part) {
        foul = Math.max(0, foul - part);
    }

    void dirty(double to) {
        foul = to;
    }

    /** Un segundo en el agua. Parado se ensucia; navegando deprisa, casi nada. up y level son el plano del mar visto desde el centro de la parcela. */
    void soak(double speed, Vector3d up, double level) {
        double hours = 0.6 * Config.VEJEZ.get();
        if (hours > 0) foul = Math.min(1, foul + 20 / (hours * 72000) * (speed > 4 ? 0.15 : speed > 1 ? 0.6 : 1));
        // Solo se vuelve a contar cuando se nota: cada vez hay que dibujar el barco de nuevo.
        if (Math.round(foul * 24) != Math.round(sentFoul * 24) || foul > 0.02 && (Math.abs(level - sentLevel) > 0.9 || Math.abs(up.y - sentUp) > 0.03)) {
            sentFoul = (float) foul;
            sentLevel = (float) level;
            sentUp = (float) up.y;
            foulTurn++;
        }
        if (sentFoul < 0.02 && toldFoul.isEmpty()) return;
        toldFoul.keySet().retainAll(ship.body.getTrackingPlayers());
        for (UUID id : ship.body.getTrackingPlayers()) {
            if (toldFoul.getOrDefault(id, 0) == foulTurn) continue;
            ServerPlayer player = ship.level().getServer().getPlayerList().getPlayer(id);
            if (player == null) continue;
            PacketDistributor.sendToPlayer(player, new FoulPayload(ship.body.getUniqueId(), sentFoul, (float) up.x, (float) up.y, (float) up.z, sentLevel));
            toldFoul.put(id, foulTurn);
        }
    }

    /** Para las pruebas: lo envejece de golpe. */
    void age(double to) {
        aged = to;
        turn++;
    }

    void saveAge(CompoundTag data) {
        if (foul > 0) data.putDouble("suciedad", foul);
        if (aged <= 0 && counted < 0) return;
        data.putDouble("edad", aged);
        data.putLong("contado", counted);
    }

    void loadAge(CompoundTag data) {
        foul = data.getDouble("suciedad");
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
