package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Si el servidor deja de avanzar, apunta en el registro que estaba haciendo. */
final class Vigia {
    private static volatile long last;
    private static volatile Thread thread;
    private static volatile MinecraftServer server;

    private Vigia() {
    }

    static void start() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e) -> {
            last = System.nanoTime();
            thread = Thread.currentThread();
            server = e.getServer();
        });
        Thread watch = new Thread(() -> {
            int reports = 0;
            while (reports < 6) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
                Thread t = thread;
                if (t == null || !t.isAlive() || System.nanoTime() - last < 20_000_000_000L) continue;
                reports++;
                StringBuilder text = new StringBuilder("[vigia] el servidor lleva parado " + (System.nanoTime() - last) / 1_000_000_000 + " s en:");
                for (StackTraceElement line : t.getStackTrace()) text.append("\n    ").append(line);
                if (server != null) for (ServerLevel level : server.getAllLevels()) text.append(pending(level));
                Hundimiento.LOG.error(text.toString());
            }
        }, "Vigia");
        watch.setDaemon(true);
        watch.start();
    }

    /** Trozos de terreno que impiden cerrar el mundo: los que siguen a medias. */
    private static String pending(ServerLevel level) {
        StringBuilder out = new StringBuilder("\n    " + level.dimension().location() + ": luz pendiente " + level.getChunkSource().getLightEngine().hasLightWork());
        for (String name : new String[]{"updatingChunkMap", "pendingUnloads"}) {
            try {
                Field field = ChunkMap.class.getDeclaredField(name);
                field.setAccessible(true);
                List<Object> all = new ArrayList<>(((Map<?, ?>) field.get(level.getChunkSource().chunkMap)).values());
                int half = 0;
                StringBuilder which = new StringBuilder();
                for (Object holder : all) if (!Integer.valueOf(0).equals(ask(holder, "getGenerationRefCount")) && half++ < 6) which.append(' ').append(ask(holder, "getPos")).append(' ').append(ask(holder, "getLatestStatus")).append(" x").append(ask(holder, "getGenerationRefCount"));
                out.append(", ").append(name).append(' ').append(all.size()).append(" (a medias ").append(half).append(which).append(')');
            } catch (ReflectiveOperationException | RuntimeException e) {
                out.append(", ").append(name).append(": ").append(e);
            }
        }
        return out.toString();
    }

    private static Object ask(Object holder, String method) {
        for (Class<?> c = holder.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(method);
                m.setAccessible(true);
                return m.invoke(holder);
            } catch (NoSuchMethodException e) {
                // Estara en la clase de la que hereda.
            } catch (ReflectiveOperationException | RuntimeException e) {
                return e;
            }
        }
        return "?";
    }
}
