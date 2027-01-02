package com.leorivdia.hundimiento.core;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

/**
 * Unos pocos hilos que se reparten tareas de milesimas de segundo, miles de veces seguidas. Los repartos normales de Java tardan mas en despertar a cada hilo que lo que dura el
 * trabajo: el golpe de un barco enorme iba igual de lento con seis nucleos que con uno. Estos no se duermen entre una tarea y la siguiente. Cada uno coge el trozo que toque, asi que
 * si el sistema le quita el nucleo a alguno, los demas hacen lo suyo.
 */
public final class Gang implements AutoCloseable {
    /** Vuelta, cuantos trozos tiene y el siguiente por coger, todo en un numero para que nadie pueda mezclar dos vueltas. */
    private final AtomicLong ticket = new AtomicLong();
    private final AtomicInteger done = new AtomicInteger();
    private IntConsumer work;
    private long round;
    private volatile boolean closed;
    private volatile Throwable broken;
    private final Thread[] hands;

    /** helpers, los hilos que ayudan al que llama. */
    public Gang(int helpers) {
        hands = new Thread[Math.max(0, helpers)];
        for (int i = 0; i < hands.length; i++) {
            hands[i] = new Thread(this::live, "Hundimiento, golpe " + (i + 1));
            hands[i].setDaemon(true);
            hands[i].setPriority(Thread.NORM_PRIORITY);
            hands[i].start();
        }
    }

    private void live() {
        int idle = 0;
        while (!closed) {
            long t = ticket.get();
            if ((int) (t & 0xFFFFF) < (int) (t >>> 20 & 0xFFFFF)) {
                idle = 0;
                take();
            } else if (++idle < 20_000) Thread.onSpinWait();
            else LockSupport.parkNanos(200_000);
        }
    }

    /** Coge trozos mientras queden. */
    private void take() {
        while (true) {
            long t = ticket.getAndIncrement();
            int k = (int) (t & 0xFFFFF);
            if (k >= (int) (t >>> 20 & 0xFFFFF)) return;
            try {
                work.accept(k);
            } catch (Throwable e) {
                broken = e;
            }
            done.incrementAndGet();
        }
    }

    /** Hace los trozos de 0 a parts entre todos, y vuelve cuando han acabado. */
    public void all(int parts, IntConsumer what) {
        if (hands.length == 0 || parts < 2) {
            for (int k = 0; k < parts; k++) what.accept(k);
            return;
        }
        work = what;
        done.set(0);
        round = round + 1 & 0xFFFFFF;
        ticket.set(round << 40 | (long) parts << 20);
        take();
        while (done.get() < parts) Thread.onSpinWait();
        Throwable e = broken;
        if (e != null) {
            broken = null;
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        closed = true;
    }
}
