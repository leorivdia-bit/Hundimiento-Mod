package com.leorivdia.hundimiento.prueba;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Perfilador minimo: mira cada pocos milisegundos que esta haciendo el hilo del servidor. */
final class Perfil {
    private final Thread target;
    private final Map<String, Integer> self = new HashMap<>(), inside = new HashMap<>();
    private volatile boolean running = true;
    private int samples;
    private final Thread sampler;

    Perfil(Thread target) {
        this.target = target;
        sampler = new Thread(this::loop, "Perfil");
        sampler.setDaemon(true);
        sampler.start();
    }

    private void loop() {
        while (running) {
            StackTraceElement[] stack = target.getStackTrace();
            if (stack.length > 0) {
                samples++;
                self.merge(name(stack[0]), 1, Integer::sum);
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (StackTraceElement e : stack) {
                    if ((e.getClassName().contains("sable") || e.getClassName().contains("hundimiento") || e.getClassName().contains("minecraft")) && seen.add(name(e))) {
                        inside.merge(name(e), 1, Integer::sum);
                    }
                }
            }
            try {
                Thread.sleep(3);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static String name(StackTraceElement e) {
        String c = e.getClassName();
        return c.substring(c.lastIndexOf('.') + 1) + "." + e.getMethodName();
    }

    List<String> stop() {
        running = false;
        try {
            sampler.join();
        } catch (InterruptedException ignored) {
        }
        List<String> out = new ArrayList<>();
        out.add("perfil propio: " + top(self, 8));
        out.add("perfil total: " + top(inside, 34));
        return out;
    }

    private String top(Map<String, Integer> map, int n) {
        StringBuilder b = new StringBuilder();
        map.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(n)
                .forEach(e -> b.append(e.getKey()).append(' ').append(100 * e.getValue() / Math.max(1, samples)).append("%, "));
        return b.toString();
    }
}
