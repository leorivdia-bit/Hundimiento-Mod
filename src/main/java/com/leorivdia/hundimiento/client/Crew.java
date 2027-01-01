package com.leorivdia.hundimiento.client;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Los hilos que trabajan mientras el juego dibuja. Cada uno hace una sola cosa: asi nada se pisa ni se adelanta. */
final class Crew {
    /** Mueve el agua de las salas. */
    static final ExecutorService WATER = hand("agua");
    /** Prepara la malla del agua. */
    static final ExecutorService MESH = hand("malla");

    /** Mira que cofres tapa una pared. */
    static final ExecutorService EYES = hand("vista");

    private Crew() {
    }

    private static ExecutorService hand(String name) {
        return Executors.newSingleThreadExecutor(work -> {
            Thread t = new Thread(work, "Hundimiento " + name);
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }
}
