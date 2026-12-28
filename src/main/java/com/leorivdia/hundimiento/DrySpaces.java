package com.leorivdia.hundimiento;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Pregunta comun a cliente y servidor: si un punto del mar esta en realidad dentro de una sala sin agua. */
public final class DrySpaces {
    @FunctionalInterface
    public interface Test {
        boolean isDry(Level level, Vec3 point);
    }

    public static Test server = (level, point) -> false;
    public static Test client = (level, point) -> false;

    private DrySpaces() {
    }

    public static boolean isDry(Level level, Vec3 point) {
        return (level.isClientSide ? client : server).isDry(level, point);
    }
}
