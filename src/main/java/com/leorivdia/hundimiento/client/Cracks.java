package com.leorivdia.hundimiento.client;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Dibuja las grietas del casco con la textura de bloque a medio picar del propio juego. */
final class Cracks {
    private static final int MAX_MARKS = 400;
    private static final double RANGE = 40;
    private static int nextId = 0x5A000000;

    private Cracks() {
    }

    static void tick(Minecraft mc, ClientShip ship, ClientSubLevel body, Vec3 eye) {
        // El juego borra las marcas a los 20 segundos: se renuevan antes.
        if (!ship.woundsFresh && mc.level.getGameTime() % 40 != 0 || ship.wounds.length == 0 && ship.marks.isEmpty()) return;
        ship.woundsFresh = false;
        Pose3dc pose = body.logicalPose();
        Vector3d local = pose.transformPositionInverse(new Vector3d(eye.x, eye.y, eye.z));
        LongOpenHashSet shown = new LongOpenHashSet();
        for (int i = 0; i < ship.wounds.length && shown.size() < MAX_MARKS; i++) {
            long key = ship.wounds[i];
            double dx = BlockPos.getX(key) + 0.5 - local.x, dy = BlockPos.getY(key) + 0.5 - local.y, dz = BlockPos.getZ(key) + 0.5 - local.z;
            if (ship.woundLevels[i] < 10 || dx * dx + dy * dy + dz * dz > RANGE * RANGE) continue;
            shown.add(key);
            int id = ship.marks.computeIfAbsent(key, k -> nextId++);
            mc.levelRenderer.destroyBlockProgress(id, BlockPos.of(key), Math.min(9, ship.woundLevels[i] / 11));
        }
        ship.marks.long2IntEntrySet().removeIf(e -> {
            if (shown.contains(e.getLongKey())) return false;
            mc.levelRenderer.destroyBlockProgress(e.getIntValue(), BlockPos.of(e.getLongKey()), -1);
            return true;
        });
    }
}
