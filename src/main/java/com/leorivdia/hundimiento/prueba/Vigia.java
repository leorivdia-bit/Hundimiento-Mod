package com.leorivdia.hundimiento.prueba;

import com.leorivdia.hundimiento.Hundimiento;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Si el servidor deja de avanzar, apunta en el registro que estaba haciendo. */
final class Vigia {
    private static volatile long last;
    private static volatile Thread server;

    private Vigia() {
    }

    static void start() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e) -> {
            last = System.nanoTime();
            server = Thread.currentThread();
        });
        Thread watch = new Thread(() -> {
            int reports = 0;
            while (reports < 6) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
                Thread t = server;
                if (t == null || !t.isAlive() || System.nanoTime() - last < 20_000_000_000L) continue;
                reports++;
                StringBuilder text = new StringBuilder("[vigia] el servidor lleva parado " + (System.nanoTime() - last) / 1_000_000_000 + " s en:");
                for (StackTraceElement line : t.getStackTrace()) text.append("\n    ").append(line);
                Hundimiento.LOG.error(text.toString());
            }
        }, "Vigia");
        watch.setDaemon(true);
        watch.start();
    }
}
