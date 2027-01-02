package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Mira cada pocos milisegundos por donde va el hilo que dibuja, y cuenta cuanto de cada fotograma se lleva cada parte del mod. Solo en las pruebas. */
final class PruebaGasto {
    private static final Map<String, Integer> HEAD = new ConcurrentHashMap<>(), LEAF = new ConcurrentHashMap<>();
    private static volatile int samples, own, frames;
    private static boolean on;
    private static long from;

    private PruebaGasto() {
    }

    static void start() {
        if (on) return;
        on = true;
        from = System.nanoTime();
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> frames++);
        Thread render = Thread.currentThread();
        Thread spy = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    return;
                }
                StackTraceElement[] trace = render.getStackTrace();
                samples++;
                String leaf = null, head = null;
                for (StackTraceElement f : trace) {
                    if (!f.getClassName().startsWith("com.leorivdia.hundimiento.") || f.getClassName().contains("HundimientoClient") || f.getClassName().contains("Prueba")) continue;
                    String name = f.getClassName().substring(26) + "." + f.getMethodName();
                    if (leaf == null) leaf = name;
                    head = name;
                }
                if (leaf == null) continue;
                own++;
                HEAD.merge(head, 1, Integer::sum);
                LEAF.merge(leaf + " < " + head, 1, Integer::sum);
            }
        }, "Gasto");
        spy.setDaemon(true);
        spy.start();
    }

    static void report(String name) {
        long now = System.nanoTime();
        double seconds = (now - from) / 1e9, each = seconds * 1000 / Math.max(1, samples), n = Math.max(1, frames);
        Hundimiento.LOG.info("[prueba] GASTO {}: {} fotogramas en {} s, {} ms cada uno; del mod {} ms ({} %)", name, frames, Math.round(10 * seconds) / 10.0, Math.round(10 * seconds * 1000 / n) / 10.0, Math.round(100 * own * each / n) / 100.0, Math.round(100.0 * own / Math.max(1, samples)));
        for (Map<String, Integer> map : new Map[]{new HashMap<>(HEAD), new HashMap<>(LEAF)})
            map.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(map.size() > 0 ? 16 : 0).forEach(e -> Hundimiento.LOG.info("[prueba]    {} ms  {}", Math.round(100 * e.getValue() * each / n) / 100.0, e.getKey()));
        Hundimiento.LOG.info("[prueba]    cofres y demas: {} dibujados y {} tapados por fotograma", Math.round(Hidden.drawn / n), Math.round(Hidden.skipped / n));
        Hidden.drawn = Hidden.skipped = 0;
        HEAD.clear();
        LEAF.clear();
        samples = own = frames = 0;
        from = now;
    }
}
