package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.FoulPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Los cascos que llevan tiempo a flote: por debajo de la flotacion se llenan de algas y percebes, y por encima les bajan chorretones de oxido. Solo guarda cuanto; lo dibuja Warp. */
final class Foul {
    /** Lo de una parcela. No cambia nunca: los hilos que preparan el dibujo lo leen sin mas. */
    static final class Hull {
        final long plot;
        final float amount, nx, ny, nz;
        /** Distancia del plano de la flotacion, en coordenadas de parcela. */
        final double level;
        final @Nullable HullLayout layout;

        Hull(long plot, FoulPayload p, BlockPos center, @Nullable HullLayout layout) {
            this.plot = plot;
            amount = p.amount();
            nx = p.nx();
            ny = p.ny();
            nz = p.nz();
            level = p.level() + (double) nx * (center.getX() + 0.5) + (double) ny * (center.getY() + 0.5) + (double) nz * (center.getZ() + 0.5);
            this.layout = layout;
        }

        /** Metros que queda un punto por debajo del agua. */
        double depth(double x, double y, double z) {
            return level - nx * x - ny * y - nz * z;
        }

        /** Si a esa celda le da el mar y no una sala. */
        boolean outside(int x, int y, int z) {
            return layout == null || layout.roomAtBlock(x, y, z) == 0;
        }
    }

    private static final Map<UUID, FoulPayload> KNOWN = new HashMap<>();
    private static final Map<UUID, Hull> HULLS = new HashMap<>();
    private static volatile Hull[] all = {};

    private Foul() {
    }

    static void receive(FoulPayload p) {
        KNOWN.put(p.ship(), p);
        tick();
    }

    static void tick() {
        if (KNOWN.isEmpty()) return;
        boolean changed = false;
        for (FoulPayload p : KNOWN.values()) {
            ClientShip ship = ClientShips.byId(p.ship());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null || body.getPlot().getBoundingBox() == null || ship.layout == null) continue;
            Hull old = HULLS.get(p.ship());
            if (old != null && old.amount == p.amount() && old.ny == p.ny() && old.layout == ship.layout) continue;
            BlockPos center = body.getPlot().getCenterBlock();
            Hull fresh = new Hull((long) (center.getX() >> 11) << 32 | center.getZ() >> 11 & 0xFFFFFFFFL, p, center, ship.layout);
            HULLS.put(p.ship(), fresh);
            changed = true;
            // Si solo ha cambiado la forma de las salas no hace falta volver a dibujar el barco entero.
            if (old != null && Math.round(old.amount * 24) == Math.round(fresh.amount * 24) && Math.abs(old.level - fresh.level) < 0.5) continue;
            BoundingBox3ic box = body.getPlot().getBoundingBox();
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) Wounds.redraw(x, y, z);
        }
        if (changed) all = HULLS.values().toArray(new Hull[0]);
    }

    static @Nullable Hull at(int x, int z) {
        Hull[] list = all;
        if (list.length == 0) return null;
        long key = (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
        for (Hull h : list) if (h.plot == key) return h.amount < 0.03f ? null : h;
        return null;
    }

    static void clear() {
        KNOWN.clear();
        HULLS.clear();
        all = new Hull[0];
    }
}
