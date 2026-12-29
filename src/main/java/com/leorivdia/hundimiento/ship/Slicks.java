package com.leorivdia.hundimiento.ship;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** El aceite que arde encima del mar quema a quien este nadando en el. Por debajo se puede pasar buceando. */
final class Slicks {
    private record Slick(ServerLevel level, double x, double y, double z, double radius, long until) {
    }

    private static final List<Slick> LIT = new ArrayList<>();

    private Slicks() {
    }

    static void light(ServerLevel level, double x, double y, double z, double radius, int ticks) {
        if (LIT.size() < 16) LIT.add(new Slick(level, x, y, z, radius, level.getGameTime() + ticks));
    }

    static void clear() {
        LIT.clear();
    }

    static void tick(ServerLevel level) {
        if (LIT.isEmpty() || level.getGameTime() % 10 != 0) return;
        LIT.removeIf(s -> s.level == level && level.getGameTime() > s.until);
        for (Slick s : LIT) {
            if (s.level != level) continue;
            double r = s.radius * 0.7;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(s.x - r, s.y - 1, s.z - r, s.x + r, s.y + 1.2, s.z + r))) {
                double dx = e.getX() - s.x, dz = e.getZ() - s.z;
                // Solo le alcanza a quien saca la cabeza.
                if (dx * dx + dz * dz < r * r && e.getEyeY() > s.y - 0.1 && !e.fireImmune()) e.hurt(level.damageSources().inFire(), 2);
            }
        }
    }
}
