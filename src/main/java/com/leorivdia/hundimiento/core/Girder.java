package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El casco visto como una viga: masa y resistencia de cada rebanada a lo largo de sus dos ejes horizontales. Con ella se
 * calcula el momento flector, como se hace al proyectar un barco, y donde se partiria.
 * <p>
 * No hay una eslora minima para partirse: lo que cuenta es la carga frente a lo que queda de la seccion. Un barco pequeno y
 * sano va muy sobrado, pero con el centro destrozado cede igual que uno grande (el Arvin media 114 m y el Cheonan 88 m).
 */
public final class Girder {
    /** Por rebanada: masa, bloques, resistencia, y sus momentos en altura (Y) y a lo ancho (C). */
    private static final int MASS = 0, BLOCKS = 1, STRENGTH = 2, Y = 3, YY = 4, C = 5, CC = 6, FIELDS = 7;
    /** Por debajo de esta eslora ya no hay viga que valga. */
    private static final int MIN_LENGTH = 24;
    /** Cuanta resistencia pierde un bloque muy agrietado sin llegar a soltarse. */
    private static final double WOUND_LOSS = 0.85;

    private final int ox, oz;
    private final double[][] x, z;

    public Girder(int ox, int oz, int nx, int nz) {
        this.ox = ox;
        this.oz = oz;
        x = new double[FIELDS][nx];
        z = new double[FIELDS][nz];
    }

    /** Suma (o resta, con sign -1) un bloque en coordenadas de bloque. Resistencia en kPa. */
    public void add(int bx, int by, int bz, double mass, double strength, int sign) {
        add(x, bx - ox, by + 0.5, bz - oz + 0.5, sign * mass, sign * strength, sign);
        add(z, bz - oz, by + 0.5, bx - ox + 0.5, sign * mass, sign * strength, sign);
    }

    /** Un bloque agrietado sigue pesando lo mismo pero aguanta menos; change es cuanto ha crecido su dano, de 0 a 1. */
    public void weaken(int bx, int by, int bz, double strength, double change) {
        double loss = -WOUND_LOSS * strength * change;
        add(x, bx - ox, by + 0.5, bz - oz + 0.5, 0, loss, 0);
        add(z, bz - oz, by + 0.5, bx - ox + 0.5, 0, loss, 0);
    }

    private static void add(double[][] a, int i, double y, double across, double mass, double strength, int blocks) {
        if (i < 0 || i >= a[0].length) return;
        a[MASS][i] += mass;
        a[BLOCKS][i] += blocks;
        a[STRENGTH][i] += strength;
        a[Y][i] += strength * y;
        a[YY][i] += strength * y * y;
        a[C][i] += strength * across;
        a[CC][i] += strength * across * across;
    }

    /** La misma viga en una rejilla mayor. */
    public Girder grown(int ox2, int oz2, int nx2, int nz2) {
        Girder g = new Girder(ox2, oz2, nx2, nz2);
        copy(x, g.x, ox - ox2, oz - oz2);
        copy(z, g.z, oz - oz2, ox - ox2);
        return g;
    }

    private static void copy(double[][] from, double[][] to, int shift, int side) {
        for (int k = 0; k < FIELDS; k++) System.arraycopy(from[k], 0, to[k], shift, from[k].length);
        // Al mover el origen cambian los brazos medidos a lo ancho.
        for (int i = 0; i < from[0].length; i++) {
            double s = from[STRENGTH][i], c = from[C][i];
            to[C][i + shift] = c + s * side;
            to[CC][i + shift] = from[CC][i] + 2 * side * c + (double) side * side * s;
        }
    }

    /** Fuerzas que doblan el casco: las del agua por tramos y, si hay un golpe, las suyas por rebanadas (hacia arriba y de lado). */
    public static final class Load {
        public double[] stations;
        public double[] up, side;
        public double gravity = 11;
        /** Coseno del cabeceo: la parte del peso que dobla el casco. */
        public double upright = 1;
        /** Momento maximo de las olas en el centro, en kN m. */
        public double waves;
    }

    /** Rebanada mas cargada, fraccion de su resistencia y si cede antes la cubierta (se arquea) que la quilla. */
    public record Bending(int slice, double ratio, boolean fromTop) {
    }

    public Bending bend(boolean alongX, Load load) {
        double[][] a = alongX ? x : z;
        int n = a[0].length, first = 0, last = n - 1;
        while (first < n && a[BLOCKS][first] < 0.5) first++;
        while (last > first && a[BLOCKS][last] < 0.5) last--;
        int length = last - first + 1;
        if (length < MIN_LENGTH) return new Bending(0, 0, false);

        double[] vertical = new double[n];
        for (int i = first; i <= last; i++) {
            int station = Math.min(load.stations.length - 1, i / FloodSim.STATION);
            int from = Math.max(first, station * FloodSim.STATION), to = Math.min(last + 1, (station + 1) * FloodSim.STATION);
            vertical[i] = load.stations[station] / Math.max(1, to - from) - load.gravity * a[MASS][i] + (load.up == null ? 0 : load.up[i]);
        }
        double[] moment = moments(a, vertical, first, last);
        double[] lateral = load.side == null ? null : moments(a, load.side, first, last);

        // Cuanto da de si una seccion normal de este barco, para reconocer las que estan rotas.
        double typical = median(a, first + length / 5, last - length / 5);
        double worst = 0;
        int at = first;
        boolean fromTop = false;
        for (int i = first; i <= last; i++) {
            double t = (i - first + 0.5) / length;
            if (t < 0.1 || t > 0.9) continue;
            // Momento negativo: el centro queda alto, el casco se arquea y la cubierta trabaja a traccion.
            boolean hogging = moment[i] < 0;
            double wave = load.waves * Math.min(1, Math.min(t / 0.4, (1 - t) / 0.35));
            double inertia = inertia(a, i, Y, YY);
            // En el borde de una rotura la tension se concentra, como en las esquinas de las escotillas de los Liberty, y lo poco que queda
            // de una seccion casi cortada se dobla y se rasga enseguida.
            double lost = Math.max(0, 1 - inertia / Math.max(typical, 1e-9)), notch = 1 + 0.4 * lost + 1.2 * lost * lost * lost;
            double ratio = (Math.abs(moment[i]) * load.upright + wave) * notch / Math.max(inertia / reach(a, i, Y, YY), 1);
            if (lateral != null) ratio += Math.abs(lateral[i]) * notch / Math.max(inertia(a, i, C, CC) / reach(a, i, C, CC), 1);
            if (ratio > worst) {
                worst = ratio;
                at = i;
                fromTop = hogging;
            }
        }
        return new Bending(at, worst, fromTop);
    }

    /** Momento flector en cada rebanada. El casco esta en movimiento: se descuenta la inercia para que las cargas se equilibren. */
    private static double[] moments(double[][] a, double[] load, int first, int last) {
        double mass = 0, force = 0, sm = 0, sf = 0, smm = 0;
        for (int i = first; i <= last; i++) {
            double t = i - first, m = a[MASS][i];
            mass += m;
            force += load[i];
            sm += m * t;
            smm += m * t * t;
            sf += load[i] * t;
        }
        double center = sm / mass, inertia = smm - sm * center;
        double linear = force / mass, angular = inertia > 1e-6 ? (sf - force * center) / inertia : 0;
        double[] moment = new double[load.length];
        double shear = 0, sum = 0;
        for (int i = first; i <= last; i++) {
            shear += load[i] - a[MASS][i] * (linear + angular * (i - first - center));
            sum += shear;
            moment[i] = sum;
        }
        return moment;
    }

    /** Resistencia de la seccion alrededor de su eje neutro, que se desplaza cuando faltan planchas. */
    private static double inertia(double[][] a, int i, int first, int second) {
        double s = a[STRENGTH][i];
        return s < 1 ? 0 : Math.max(0, a[second][i] - a[first][i] * a[first][i] / s) + s / 12;
    }

    /** Distancia del eje neutro a la fibra que mas sufre, estimada por la dispersion del material. */
    private static double reach(double[][] a, int i, int first, int second) {
        double s = a[STRENGTH][i];
        if (s < 1) return 1;
        double spread = Math.sqrt(inertia(a, i, first, second) / s);
        return Math.max(0.5, 1.35 * spread);
    }

    private static double median(double[][] a, int from, int to) {
        if (to < from) return 0;
        double[] v = new double[to - from + 1];
        for (int i = from; i <= to; i++) v[i - from] = inertia(a, i, Y, YY);
        Arrays.sort(v);
        return v[v.length / 2];
    }

    /**
     * Momento de las olas en el centro segun la norma de las sociedades de clasificacion (IACS UR S11), en kN m.
     *
     * @param sea estado del mar: 1 es el peor temporal previsto en la norma
     */
    public static double waveMoment(double length, double beam, double sea) {
        double l = Math.max(40, Math.min(500, length));
        double c = l > 350 ? 10.75 - Math.pow((l - 350) / 150, 1.5) : l >= 300 ? 10.75 : 10.75 - Math.pow((300 - l) / 100, 1.5);
        return 0.19 * Math.max(1, c) * length * length * beam * 0.8 * sea;
    }

    /** Parte de su resistencia con la que una proa empieza a plegarse: a partir de ahi se arruga en lugar de empujar mas. */
    static double crush = 0.25;

    /**
     * Empujon mas fuerte del fondo contra lo que lo toca, en kN. moving es todo lo que hay que frenar, con el agua de dentro y la que arrastra, y
     * depth lo que se clava. Una proa en cuna encuentra cada vez mas resistencia: el mayor empujon es el triple del medio. Pero nunca pasa de lo que
     * aguanta la chapa antes de plegarse, y por eso un barco el doble de grande no se rompe el doble.
     */
    public double thrust(boolean alongX, double[] slices, double moving, double speed, double depth) {
        double[][] a = alongX ? x : z;
        double hold = 0;
        for (int i = 0; i < Math.min(slices.length, a[0].length); i++) hold += slices[i] * a[STRENGTH][i];
        return Math.min(1.5 * moving * speed * speed / Math.max(0.6, depth), crush * hold);
    }

    public double mass() {
        return Arrays.stream(x[MASS]).sum();
    }
}
