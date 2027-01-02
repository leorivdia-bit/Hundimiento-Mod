package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerLevel;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Consulta si el baston de fisicas de Create Aeronautics tiene parado un barco. Sin ese mod, nunca lo esta. */
final class PhysicsStaff {
    private static MethodHandle get, isLocked;

    static {
        try {
            Class<?> handler = Class.forName("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            get = lookup.findStatic(handler, "get", MethodType.methodType(handler, ServerLevel.class));
            isLocked = lookup.findVirtual(handler, "isLocked", MethodType.methodType(boolean.class, SubLevel.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            get = null;
            Hundimiento.LOG.info("No se encuentra el baston de fisicas; los barcos se consideran siempre sueltos");
        }
    }

    private static java.lang.reflect.Field sessions, hauled;

    static {
        try {
            Class<?> handler = Class.forName("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler");
            sessions = handler.getDeclaredField("draggingSessions");
            hauled = Class.forName(handler.getName() + "$DragSession").getDeclaredField("subLevel");
            sessions.setAccessible(true);
            hauled.setAccessible(true);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            sessions = null;
        }
    }

    /** Solo para las pruebas: el que se hace como que se llevan. */
    static SubLevel pretend;

    /** Si alguien lo esta llevando ahora mismo con el baston. */
    static boolean hauls(ServerLevel level, SubLevel ship) {
        if (ship == pretend) return true;
        if (get == null || sessions == null) return false;
        try {
            java.util.Map<?, ?> all = (java.util.Map<?, ?>) sessions.get(get.invoke(level));
            if (all.isEmpty()) return false;
            for (Object session : all.values()) if (hauled.get(session) == ship) return true;
            return false;
        } catch (Throwable t) {
            Hundimiento.LOG.warn("No se puede saber que barco lleva el baston de fisicas", t);
            sessions = null;
            return false;
        }
    }

    private PhysicsStaff() {
    }

    static boolean isLocked(ServerLevel level, SubLevel ship) {
        if (get == null) return false;
        try {
            return (boolean) isLocked.invoke(get.invoke(level), ship);
        } catch (Throwable t) {
            Hundimiento.LOG.warn("No se puede consultar el baston de fisicas", t);
            get = null;
            return false;
        }
    }
}
