package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El casco visto como una viga: masa y resistencia de cada rebanada a lo largo de sus dos ejes horizontales.
 * Con ella se calcula el momento flector, como se hace al proyectar un barco, y donde se partiria.
 */
public final class Girder {
    /** Por rebanada: masa, resistencia, resistencia por altura y por altura al cuadrado, y bloques. */
    private static final int MASS = 0, STRENGTH = 1, HEIGHT = 2, SQUARE = 3, BLOCKS = 4;

    private final int ox, oz;
    private final double[][] x, z;

    public Girder(int ox, int oz, int nx, int nz) {
        this.ox = ox;
        this.oz = oz;
        x = new double[5][nx];
        z = new double[5][nz];
    }

    /** Suma (o resta, con sign -1) un bloque en coordenadas de bloque. Resistencia en kPa. */
    public void add(int bx, int by, int bz, double mass, double strength, int sign) {
        add(x, bx - ox, by + 0.5, mass, strength, sign);
        add(z, bz - oz, by + 0.5, mass, strength, sign);
    }

    private static void add(double[][] a, int i, double y, double mass, double strength, int sign) {
        if (i < 0 || i >= a[0].length) return;
        a[MASS][i] += sign * mass;
        a[STRENGTH][i] += sign * strength;
        a[HEIGHT][i] += sign * strength * y;
        a[SQUARE][i] += sign * strength * y * y;
        a[BLOCKS][i] += sign;
    }

    /** La misma viga en una rejilla mayor. */
    public Girder grown(int ox2, int oz2, int nx2, int nz2) {
        Girder g = new Girder(ox2, oz2, nx2, nz2);
        for (int k = 0; k < 5; k++) {
            System.arraycopy(x[k], 0, g.x[k], ox - ox2, x[k].length);
            System.arraycopy(z[k], 0, g.z[k], oz - oz2, z[k].length);
        }
        return g;
    }

    /** Resultado del calculo: rebanada mas cargada, fraccion de su resistencia y si se arquea hacia arriba (cede antes la cubierta). */
    public record Bending(int slice, double ratio, boolean hogging) {
    }

    /**
     * Momento flector maximo comparado con el que aguanta cada seccion.
     *
     * @param stations fuerza vertical del agua en cada tramo de FloodSim.STATION bloques
     * @param extra    fuerza vertical de los choques en cada rebanada, o null
     * @param gravity  gravedad
     * @param upright  coseno del cabeceo: la parte del peso que dobla el casco
     */
    public Bending bend(boolean alongX, double[] stations, double[] extra, double gravity, double upright) {
        double[][] a = alongX ? x : z;
        int n = a[0].length, first = 0, last = n - 1;
        while (first < n && a[BLOCKS][first] < 0.5) first++;
        while (last > first && a[BLOCKS][last] < 0.5) last--;
        int length = last - first + 1;
        if (length < 40) return new Bending(0, 0, false);
        double[] load = new double[n];
        double mass = 0, force = 0, sm = 0, sf = 0, smm = 0;
        for (int i = first; i <= last; i++) {
            int station = Math.min(stations.length - 1, i / FloodSim.STATION);
            int from = Math.max(first, station * FloodSim.STATION), to = Math.min(last + 1, (station + 1) * FloodSim.STATION);
            load[i] = stations[station] / Math.max(1, to - from) - gravity * a[MASS][i] + (extra == null ? 0 : extra[i]);
            double t = i - first, m = a[MASS][i];
            mass += m;
            force += load[i];
            sm += m * t;
            smm += m * t * t;
            sf += load[i] * t;
        }
        // El casco esta en movimiento: se descuenta la inercia para que las cargas queden en equilibrio.
        double center = sm / mass, inertia = smm - sm * center;
        double linear = force / mass, angular = inertia > 1e-6 ? (sf - force * center) / inertia : 0;
        double shear = 0, moment = 0, worst = 0;
        int at = first;
        boolean hogging = false;
        for (int i = first; i <= last; i++) {
            double t = i - first;
            shear += load[i] - a[MASS][i] * (linear + angular * (t - center));
            moment += shear;
            if (t < length * 0.12 || t > length * 0.88) continue;
            double limit = capacity(a, i);
            double ratio = Math.abs(moment) * upright / Math.max(limit, 1);
            if (ratio > worst) {
                worst = ratio;
                at = i;
                // Momento positivo: el empuje esta en los extremos y el centro cuelga.
                hogging = moment < 0;
            }
        }
        return new Bending(at, worst, hogging);
    }

    /** Momento que aguanta una rebanada: resistencia por el modulo de la seccion. */
    private static double capacity(double[][] a, int i) {
        double s = a[STRENGTH][i];
        if (s < 1) return 0;
        double mean = a[HEIGHT][i] / s, spread = Math.sqrt(Math.max(1.0 / 12, a[SQUARE][i] / s - mean * mean + 1.0 / 12));
        return s * spread / 1.35;
    }

    public double mass() {
        return Arrays.stream(x[MASS]).sum();
    }
}
