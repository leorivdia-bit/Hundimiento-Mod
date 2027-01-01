package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Mide lo que tarda cada tick del servidor entero mientras un barco da contra el fondo, que es cuando mas trabajo hay. Al final lo apunta en el registro. */
public final class Meter {
    private static long from, until = -1, physics, own;
    private static int ticks, slow;
    private static long worst, worstPhysics, worstOwn, sum;
    private static int tick;

    private Meter() {
    }

    /** Quien sabe decir en que se ha ido el tick; solo en las pruebas. */
    public static java.util.function.@org.jetbrains.annotations.Nullable Supplier<String> spy;

    public static boolean watching() {
        return until >= 0;
    }

    /** Hay un golpe en marcha. */
    static void watch() {
        until = tick + 60;
    }

    /** Lo que acaba de gastar el motor de fisicas. */
    public static void physics(long nanos) {
        physics += nanos;
    }

    /** Milisegundos que puede gastar ahora una tarea que admite esperar: lo que quede de un tick de 50 despues de lo que ya ha hecho el juego, entre least y most. */
    static long room(double least, double most) {
        return (long) (1e6 * Math.max(least, Math.min(most, 35 - (System.nanoTime() - from) / 1e6)));
    }

    static void own(long nanos) {
        own += nanos;
    }

    private static long trash;

    /** Milisegundos que lleva Java parado limpiando memoria. */
    private static long trash() {
        long sum = 0;
        for (var g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) sum += Math.max(0, g.getCollectionTime());
        return sum;
    }

    private static final java.util.Map<String, Long> laps = new java.util.HashMap<>();
    private static long mark;

    /** Empieza a contar por partes. */
    static void begin() {
        mark = System.nanoTime();
    }

    /** Lo que ha tardado lo hecho desde la marca anterior. */
    static void lap(String what) {
        if (until < 0) return;
        long now = System.nanoTime();
        laps.merge(what, now - mark, Long::sum);
        mark = now;
    }

    private static String parts() {
        StringBuilder s = new StringBuilder();
        laps.entrySet().stream().filter(e -> e.getValue() > 1_000_000).sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(6).forEach(e -> s.append(s.isEmpty() ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue() / 1_000_000));
        return s.toString();
    }

    public static void onStart(ServerTickEvent.Pre event) {
        from = System.nanoTime();
        physics = own = 0;
        laps.clear();
        trash = trash();
        tick++;
    }

    public static void onEnd(ServerTickEvent.Post event) {
        if (until < 0) return;
        long took = System.nanoTime() - from, swept = until < 0 ? 0 : trash() - trash;
        if (tick > until) {
            if (ticks > 0) Hundimiento.LOG.info("Durante el golpe: {} ticks, {} ms de media, {} de mas de 50 ms; el peor, {} ms ({} del mod y {} del motor de fisicas)", ticks, Math.round(sum / 1e5 / ticks) / 10.0, slow, worst / 1_000_000, worstOwn / 1_000_000, worstPhysics / 1_000_000);
            until = -1;
            ticks = slow = 0;
            worst = worstOwn = worstPhysics = sum = 0;
            return;
        }
        ticks++;
        sum += took;
        if (took > 50_000_000) {
            slow++;
            if (slow <= 60) Hundimiento.LOG.info("Tick de {} ms: {} del mod y {} del motor de fisicas; por partes: {}; limpiando memoria {}; visto: {}", took / 1_000_000, own / 1_000_000, physics / 1_000_000, parts(), swept, spy == null ? "" : spy.get());
        }
        if (took > worst) {
            worst = took;
            worstOwn = own;
            worstPhysics = physics;
        }
    }
}
