package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.net.StrainPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** La chapa deformada de cada casco, repartida por trozos de 16 bloques. La leen los hilos que preparan el dibujo. */
public final class Strains {
    /** Lo que hay en una parcela: por cada trozo, las deformaciones que lo tocan, ya en coordenadas del mundo de las parcelas. */
    private record Shape(long plot, Long2ObjectOpenHashMap<Strain.Entry[]> sections) {
    }

    private static final Map<UUID, List<Strain.Entry>> KNOWN = new HashMap<>();
    private static final Map<UUID, Shape> READY = new HashMap<>();
    private static final Map<UUID, Integer> WAITING = new HashMap<>();
    private static volatile Shape[] all = {};

    private Strains() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    public static boolean any() {
        return all.length > 0;
    }

    /** Lo que deforma el trozo en el que esta ese bloque, o null. */
    public static Strain.Entry[] near(BlockPos pos) {
        Shape[] list = all;
        if (list.length == 0) return null;
        long key = key(pos.getX(), pos.getZ());
        for (Shape s : list) if (s.plot == key) return s.sections.get(SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
        return null;
    }

    /** Todas las de un barco, en coordenadas de su parcela. */
    static List<Strain.Entry> every(BlockPos center) {
        List<Strain.Entry> out = new ArrayList<>();
        KNOWN.forEach((id, list) -> {
            ClientShip ship = ClientShips.byId(id);
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || !body.getPlot().getCenterBlock().equals(center)) return;
            for (Strain.Entry e : list) out.add(e.moved(center.getX(), center.getY(), center.getZ()));
        });
        return out;
    }

    /** Si algun bloque de ese barco ya no esta donde lo pusieron. */
    static boolean stirred(UUID ship) {
        List<Strain.Entry> list = KNOWN.get(ship);
        if (list != null) for (Strain.Entry e : list) if (e.shift() > 0) return true;
        return false;
    }

    static void receive(StrainPayload p) {
        List<Strain.Entry> fresh;
        try {
            fresh = Strain.readAll(new DataInputStream(new ByteArrayInputStream(p.data())));
        } catch (IOException e) {
            Hundimiento.LOG.warn("Deformacion ilegible de {}", p.ship(), e);
            return;
        }
        List<Strain.Entry> list = KNOWN.computeIfAbsent(p.ship(), k -> new ArrayList<>());
        while (list.size() > p.from()) list.removeLast();
        // Si falta algo por el medio, llegara entero mas tarde.
        if (list.size() < p.from()) return;
        list.addAll(fresh);
        WAITING.merge(p.ship(), p.from(), Math::min);
        tick();
    }

    static void tick() {
        if (WAITING.isEmpty()) return;
        for (var it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            it.remove();
            build(e.getKey(), body, e.getValue());
        }
    }

    private static void build(UUID id, ClientSubLevel body, int from) {
        BlockPos center = body.getPlot().getCenterBlock();
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        List<Strain.Entry> list = KNOWN.get(id);
        Strain.Entry[] entries = new Strain.Entry[list.size()];
        for (int i = 0; i < entries.length; i++) entries[i] = list.get(i).moved(center.getX(), center.getY(), center.getZ());
        Long2ObjectOpenHashMap<Strain.Entry[]> sections = new Long2ObjectOpenHashMap<>();
        LongOpenHashSet dirty = new LongOpenHashSet();
        // Lo antiguo esta medido antes de lo que han movido los pliegues de despues: se busca con ese margen.
        double[][] boxes = new double[entries.length][];
        int later = 0;
        for (int i = entries.length - 1; i >= 0; i--) {
            double[] b = entries[i].box().clone();
            for (int k = 0; k < 3; k++) {
                b[k] -= 1 + later;
                b[k + 3] += 1 + later;
            }
            boxes[i] = b;
            later += entries[i].shift();
        }
        List<Strain.Entry> here = new ArrayList<>();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
            here.clear();
            boolean changed = false;
            for (int i = 0; i < entries.length; i++) {
                double[] b = boxes[i];
                if (b[0] > (x << 4) + 16 || b[3] < x << 4 || b[1] > (y << 4) + 16 || b[4] < y << 4 || b[2] > (z << 4) + 16 || b[5] < z << 4) continue;
                here.add(entries[i]);
                changed |= i >= from;
            }
            if (here.isEmpty()) continue;
            long key = SectionPos.asLong(x, y, z);
            sections.put(key, here.toArray(new Strain.Entry[0]));
            if (changed) dirty.add(key);
        }
        READY.put(id, new Shape(key(center.getX(), center.getZ()), sections));
        all = READY.values().toArray(new Shape[0]);
        Loft.stirred();
        // La curva del casco mira cuatro bloques a la redonda: los trozos de al lado de lo que se ha metido hacia dentro tambien cambian.
        for (int i = from; i < entries.length; i++) if (entries[i] instanceof Strain.Shove) {
            double[] b = entries[i].box();
            for (int x = (int) b[0] - 5 >> 4; x <= (int) b[3] + 5 >> 4; x++) for (int y = (int) b[1] - 5 >> 4; y <= (int) b[4] + 5 >> 4; y++) for (int z = (int) b[2] - 5 >> 4; z <= (int) b[5] + 5 >> 4; z++) dirty.add(SectionPos.asLong(x, y, z));
        }
        dirty.forEach((long s) -> Minecraft.getInstance().levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s)));
    }

    static void clear() {
        KNOWN.clear();
        READY.clear();
        WAITING.clear();
        all = new Shape[0];
    }
}
