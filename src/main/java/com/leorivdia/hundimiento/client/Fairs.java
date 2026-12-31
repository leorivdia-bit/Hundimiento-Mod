package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Fair;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Los cascos alisados: la proa y el pantoque de un pecio dejan de ser una escalera. Se mide una vez al posarse, y otra si despues cambia algo. Lo leen los hilos que preparan
 * los trozos.
 */
public final class Fairs {
    private record Known(long plot, Fair fair) {
    }

    private static final Map<UUID, Known> KNOWN = new HashMap<>();
    /** Cuando toca volver a medir cada barco. */
    private static final Map<UUID, Long> DUE = new HashMap<>();
    /** Que trozos de cada barco habian llegado cuando se midio. */
    private static final Map<UUID, Long> SEEN = new HashMap<>();
    private static volatile Known[] all = {};

    private Fairs() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    static Fair at(int x, int z) {
        Known[] list = all;
        if (list.length == 0) return null;
        long key = key(x, z);
        for (Known k : list) if (k.plot == key) return k.fair;
        return null;
    }

    /** Ese barco es un pecio, o ha cambiado de forma: se mide dentro de un momento, cuando ya han llegado todos sus bloques. */
    static void wreck(UUID ship, long now) {
        DUE.merge(ship, now + 15, Math::min);
    }

    static boolean knows(UUID ship) {
        return KNOWN.containsKey(ship) || DUE.containsKey(ship);
    }

    static void tick(long now) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        // Un barco enorme llega a trozos, primero el centro y al final la proa y la popa. Medido a medias, la punta queda hecha un laberinto de escalones: cada vez que llega algo, se repasa.
        if (now % 10 == 0) for (UUID id : KNOWN.keySet()) {
            ClientShip ship = ClientShips.byId(id);
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body != null && body.getPlot().getBoundingBox() != null && !DUE.containsKey(id) && arrived(body, level) != SEEN.getOrDefault(id, 0L)) DUE.put(id, now + 6);
        }
        if (DUE.isEmpty()) return;
        for (var it = DUE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue() > now) continue;
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null) continue;
            it.remove();
            SEEN.put(e.getKey(), arrived(body, level));
            measure(e.getKey(), body, level);
            return;
        }
    }

    /** Un numero que cambia cuando llega o se va algun trozo del barco. */
    private static long arrived(ClientSubLevel body, ClientLevel level) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        long sum = 1;
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
            var chunk = level.getChunkSource().getChunk(x, z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
            sum = 31 * sum + (chunk == null ? 7 : 1);
            if (chunk == null) continue;
            var sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) if (sections[i] != null && !sections[i].hasOnlyAir()) sum = 31 * sum + i;
        }
        return 31 * sum + box.minX() + 7L * box.maxX() + 13L * box.minZ() + 17L * box.maxZ() + 19L * box.minY() + 23L * box.maxY();
    }

    private static void measure(UUID id, ClientSubLevel body, ClientLevel level) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        int lx = box.maxX() - box.minX() + 1, lz = box.maxZ() - box.minZ() + 1;
        if (!Config.LISO.get() || Math.min(lx, lz) < 5 || Math.max(lx, lz) < 14) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockPos center = body.getPlot().getCenterBlock();
        Fair.Solid now = (x, y, z) -> {
            BlockState state = level.getBlockState(at.set(x, y, z));
            return !state.isAir() && !state.liquid() && state.isSolidRender(level, at);
        };
        int x0 = box.minX(), y0 = box.minY(), z0 = box.minZ(), x1 = box.maxX(), y1 = box.maxY(), z1 = box.maxZ();
        if (Strains.stirred(id)) {
            // Donde estaba cada bloque antes de los golpes: el golpe ya lo dibuja el molde, y aqui solo se quitan los escalones con los que se construyo.
            int grow = 14, wx = x1 - x0 + 1 + 2 * grow, wy = y1 - y0 + 1 + 2 * grow, wz = z1 - z0 + 1 + 2 * grow, bx = x0 - grow, by = y0 - grow, bz = z0 - grow;
            java.util.BitSet was = new java.util.BitSet(wx * wy * wz);
            com.leorivdia.hundimiento.core.Strain.Probe probe = new com.leorivdia.hundimiento.core.Strain.Probe();
            BlockPos.MutableBlockPos here = new BlockPos.MutableBlockPos();
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                if (!now.at(x, y, z)) continue;
                probe.at(x, y, z, x + 0.5, y + 0.5, z + 0.5);
                com.leorivdia.hundimiento.core.Strain.Entry[] near = Strains.near(here.set(x, y, z));
                if (near != null) com.leorivdia.hundimiento.core.Strain.apply(near, probe);
                int ax = probe.bx - bx, ay = probe.by - by, az = probe.bz - bz;
                if (ax >= 0 && ay >= 0 && az >= 0 && ax < wx && ay < wy && az < wz) was.set(ax + wx * (az + wz * ay));
            }
            now = (x, y, z) -> x >= bx && y >= by && z >= bz && x < bx + wx && y < by + wy && z < bz + wz && was.get(x - bx + wx * (z - bz + wz * (y - by)));
            x0 = bx;
            y0 = by;
            z0 = bz;
            x1 = bx + wx - 1;
            y1 = by + wy - 1;
            z1 = bz + wz - 1;
        }
        Fair fair = new Fair(now, Bends.at(center.getX(), center.getZ()), lx >= lz, x0, y0, z0, x1, y1, z1);
        Known old = KNOWN.put(id, new Known(key(center.getX(), center.getZ()), fair));
        all = KNOWN.values().toArray(new Known[0]);
        if (old != null && old.fair.same(fair)) return;
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++) {
            Minecraft.getInstance().levelRenderer.setSectionDirty(x, y, z);
        }
    }

    static void clear() {
        KNOWN.clear();
        DUE.clear();
        SEEN.clear();
        all = new Known[0];
    }
}
