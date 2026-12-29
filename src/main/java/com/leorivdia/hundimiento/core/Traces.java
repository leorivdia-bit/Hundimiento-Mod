package com.leorivdia.hundimiento.core;

/**
 * La huella que deja un golpe en un bloque, en un numero: hacia donde lo empujo, por que eje paso el roce, lo marcado que esta, el hollin y cuando fue. Con la
 * fecha se sabe lo oxidado que esta ya el metal que quedo al aire.
 */
public final class Traces {
    /** Hacia donde lo han empujado, si no se sabe. */
    public static final int UNKNOWN = 7;
    private static final int CLOCK = 0x1FFFFF;
    /** Cuantas veces trece segundos tarda en pasar por cada tono: del metal limpio al pardo, algo mas de una hora. */
    private static final int[] RUST = {5, 15, 35, 70, 120, 200, 330};

    private Traces() {
    }

    public static int pack(int way, int axis, int scrape, int soot, long time) {
        return way & 7 | (axis & 3) << 3 | (scrape & 7) << 5 | (soot & 7) << 8 | (int) (time >> 8 & CLOCK) << 11;
    }

    public static int way(int t) {
        return t & 7;
    }

    public static int axis(int t) {
        return t >> 3 & 3;
    }

    public static int scrape(int t) {
        return t >> 5 & 7;
    }

    public static int soot(int t) {
        return t >> 8 & 7;
    }

    /** De 0, recien hecho, a 7, del todo oxidado. */
    public static int age(int t, long time) {
        int gone = (int) (time >> 8 & CLOCK) - (t >>> 11) & CLOCK, step = 0;
        if (gone > CLOCK / 2) return 0;
        while (step < RUST.length && gone >= RUST[step]) step++;
        return step;
    }

    /** Junta una huella nueva con la que ya habia: del roce se queda la mas marcada, y la fecha es la del ultimo golpe que ha descubierto metal. */
    public static int merge(int old, int fresh) {
        if (old == 0) return fresh;
        boolean deeper = scrape(fresh) > scrape(old), hit = way(fresh) != UNKNOWN && way(old) == UNKNOWN;
        int way = way(fresh) != UNKNOWN && (way(old) == UNKNOWN || deeper) ? way(fresh) : way(old), axis = deeper ? axis(fresh) : axis(old), clock = deeper || hit ? fresh >>> 11 : old >>> 11;
        return way | axis << 3 | Math.max(scrape(old), scrape(fresh)) << 5 | Math.max(soot(old), soot(fresh)) << 8 | clock << 11;
    }
}
