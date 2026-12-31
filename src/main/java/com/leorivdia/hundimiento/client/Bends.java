package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Curve;
import com.leorivdia.hundimiento.net.BendPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Los cascos doblados: cuanto hay que mover el dibujo de cada bloque para que la curva sea seguida. Lo leen los hilos que preparan los trozos. */
public final class Bends {
    private record Known(long plot, Curve curve) {
    }

    private static final Map<UUID, Curve> WAITING = new HashMap<>();
    private static final Map<UUID, Known> KNOWN = new HashMap<>();
    private static volatile Known[] all = {};

    private Bends() {
    }

    private static long key(int x, int z) {
        return (long) (x >> 11) << 32 | z >> 11 & 0xFFFFFFFFL;
    }

    public static boolean any() {
        return all.length > 0;
    }

    /** La curva del barco al que pertenece ese bloque, o null. */
    public static Curve at(int x, int z) {
        Known[] list = all;
        if (list.length == 0) return null;
        long key = key(x, z);
        for (Known k : list) if (k.plot == key) return k.curve;
        return null;
    }

    /** Lo que se mueve el dibujo de un bloque en su centro. */
    public static float middle(BlockPos pos) {
        Curve c = at(pos.getX(), pos.getZ());
        return c == null ? 0 : c.shift(c.alongX ? pos.getX() : pos.getZ(), 0.5);
    }

    static void receive(BendPayload payload) {
        WAITING.put(payload.ship(), payload.curve());
        tick();
    }

    static void tick() {
        if (WAITING.isEmpty()) return;
        for (var it = WAITING.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            if (body == null) continue;
            it.remove();
            BlockPos center = body.getPlot().getCenterBlock();
            KNOWN.put(e.getKey(), new Known(key(center.getX(), center.getZ()), e.getValue()));
            all = KNOWN.values().toArray(new Known[0]);
            redraw(body, e.getValue());
            if (Fairs.knows(e.getKey())) Fairs.wreck(e.getKey(), Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime());
        }
    }

    /** Vuelve a dibujar lo que se dobla. */
    private static void redraw(ClientSubLevel body, Curve c) {
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        int a = c.way > 0 ? c.hinge - 1 : c.hinge - c.moved.length - 1, b = c.way > 0 ? c.hinge + c.moved.length + 1 : c.hinge + 1;
        int x0 = c.alongX ? a : box.minX(), x1 = c.alongX ? b : box.maxX(), z0 = c.alongX ? box.minZ() : a, z1 = c.alongX ? box.maxZ() : b;
        for (int x = x0 >> 4; x <= x1 >> 4; x++) for (int z = z0 >> 4; z <= z1 >> 4; z++) for (int y = box.minY() - 1 >> 4; y <= box.maxY() + 1 >> 4; y++) {
            Minecraft.getInstance().levelRenderer.setSectionDirty(x, y, z);
        }
    }

    static void clear() {
        WAITING.clear();
        KNOWN.clear();
        all = new Known[0];
    }
}
