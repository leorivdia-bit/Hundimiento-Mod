package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Las cuentas de un golpe contra el fondo. Un barco no llega entero a la misma velocidad: si viene girando, la punta puede pegar mucho mas fuerte que el resto, asi que
 * cada sitio que toca se calcula por separado con la velocidad que lleva ese punto. Lo que tiene que frenar tampoco es todo el barco: dado en una punta, el casco
 * gira y se quita de en medio (masa efectiva, como en las formulas de Pedersen y Zhang para choques de barcos).
 * <p>
 * Todo va en ejes del barco: x a lo largo, y hacia arriba de su cubierta y z de lado; en metros, toneladas y kilonewtons.
 */
public final class Blow {
    /** Agua que arrastra el casco, como parte de su masa: casi nada a lo largo, la mitad de costado y otro tanto en vertical, que es de plano; y al girar. */
    public static final double SURGE = 0.05, SWAY = 0.5, HEAVE = 0.9, SPIN = 0.25;

    public enum Kind {ROCE, PUNTA_ALTA, PUNTA_BAJA, COSTADO, QUILLA, DIAGONAL, ARRASTRE}

    /** Un sitio que toca: donde esta respecto al centro de masas, hacia donde empuja el fondo, metros cuadrados que apoyan, lo que cuesta hundir un metro (kN/m) y rozamiento. */
    public record Patch(double x, double y, double z, double nx, double ny, double nz, double area, double stiff, double grip, boolean rock) {
    }

    /**
     * Lo que sale de cada sitio. closing y slide, velocidad de frente y de lado, en m/s; mass, masa efectiva; impulse, en kN s; push y drag, fuerza normal y de roce en kN;
     * energy, la que se gasta en deformar, y rub, la que se va en el roce, en kJ; time, lo que dura, en segundos; deep, lo que se hunde.
     */
    public record Hit(Patch at, Kind kind, double closing, double slide, double sx, double sy, double sz, double mass, double impulse, double push, double drag, double energy, double rub, double time, double deep) {
    }

    public final List<Hit> hits = new ArrayList<>();
    /** El que mas energia se lleva. */
    public Hit main;
    public final double length, wide, tall;
    /** Energia que traia, en kJ. */
    public final double kinetic;

    /** mass, con el agua que lleva dentro; v y w, velocidad del centro de masas y giro, en ejes del barco. */
    public Blow(double mass, double length, double wide, double tall, double[] v, double[] w, List<Patch> patches) {
        this.length = length;
        this.wide = wide;
        this.tall = tall;
        double[] m = {mass * (1 + SURGE), mass * (1 + HEAVE), mass * (1 + SWAY)};
        double[] in = {mass / 12 * (wide * wide + tall * tall) * (1 + SPIN), mass / 12 * (length * length + wide * wide) * (1 + SPIN), mass / 12 * (length * length + tall * tall) * (1 + SPIN)};
        double all = 0;
        for (int i = 0; i < 3; i++) all += 0.5 * m[i] * v[i] * v[i] + 0.5 * in[i] * w[i] * w[i];
        kinetic = all;
        List<Hit> raw = new ArrayList<>();
        double spent = 0;
        for (Patch p : patches) {
            double[] at = {p.x, p.y, p.z}, n = {p.nx, p.ny, p.nz}, speed = cross(w, at);
            for (int i = 0; i < 3; i++) speed[i] += v[i];
            double closing = -(speed[0] * n[0] + speed[1] * n[1] + speed[2] * n[2]);
            if (closing <= 0.01) continue;
            double[] side = {speed[0] + closing * n[0], speed[1] + closing * n[1], speed[2] + closing * n[2]};
            double slide = Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2]), heavy = 1 / soft(m, in, at, n);
            double impulse = heavy * closing, stiff = Math.max(1, p.stiff), push = closing * Math.sqrt(heavy * stiff), time = Math.PI / 2 * Math.sqrt(heavy / stiff), energy = 0.5 * heavy * closing * closing;
            double drag = 0, rub = 0;
            if (slide > 0.01) {
                double[] t = {side[0] / slide, side[1] / slide, side[2] / slide};
                double free = 1 / soft(m, in, at, t), stop = free * slide, most = p.grip * impulse, given = Math.min(stop, most);
                drag = given / Math.max(1e-3, time);
                rub = given * (slide - 0.5 * given / free);
            }
            raw.add(new Hit(p, kind(p, closing, slide), closing, slide, side[0], side[1], side[2], heavy, impulse, push, drag, energy, rub, time, closing * Math.sqrt(heavy / stiff)));
            spent += energy + rub;
        }
        // Varios sitios a la vez se reparten el golpe: entre todos no pueden gastar mas de lo que traia.
        double k = spent > all && spent > 0 ? all / spent : 1;
        for (Hit h : raw) {
            Hit out = k == 1 ? h : new Hit(h.at, h.kind, h.closing, h.slide, h.sx, h.sy, h.sz, h.mass, h.impulse * Math.sqrt(k), h.push * Math.sqrt(k), h.drag * Math.sqrt(k), h.energy * k, h.rub * k, h.time, h.deep * Math.sqrt(k));
            hits.add(out);
            if (main == null || out.energy > main.energy) main = out;
        }
    }

    /** Energia que se gasta en deformar casco y fondo, en kJ. */
    public double energy() {
        double sum = 0;
        for (Hit h : hits) sum += h.energy;
        return sum;
    }

    /** Lo que se mueve un punto por cada unidad de impulso en esa direccion: la inversa de su masa efectiva. */
    private static double soft(double[] m, double[] in, double[] at, double[] n) {
        double[] r = cross(at, n);
        double out = 0;
        for (int i = 0; i < 3; i++) out += n[i] * n[i] / m[i] + r[i] * r[i] / in[i];
        return out;
    }

    private Kind kind(Patch p, double closing, double slide) {
        if (closing < 0.4 && slide < 0.6) return Kind.ROCE;
        if (slide > 2.2 * closing) return Kind.ARRASTRE;
        double along = p.x / (length / 2), end = Math.abs(p.nx), up = Math.abs(p.ny), side = Math.abs(p.nz);
        if (Math.abs(along) > 0.55 || end > 0.75) {
            // De punta y ademas ladeado: ni una cosa ni la otra.
            if (side > 0.5 && up > 0.5) return Kind.DIAGONAL;
            return along > 0 ? Kind.PUNTA_ALTA : Kind.PUNTA_BAJA;
        }
        if (side > 0.8) return Kind.COSTADO;
        return side > 0.45 ? Kind.DIAGONAL : Kind.QUILLA;
    }

    /** Si toca a la vez en sitios separados del casco. */
    public boolean several() {
        return hits.size() > 1;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** Rozamiento del casco con cada fondo, a la mitad de lo que dan las tablas de salvamento de la marina de Estados Unidos: fango 0,2-0,3; arena 0,3-0,4; coral 0,5-0,8; roca 0,8-1,5. */
    public static final double MUD = 0.25, SAND = 0.35, CORAL = 0.65, ROCK = 1.1;

    @Override
    public String toString() {
        StringBuilder s = new StringBuilder();
        for (Hit h : hits) {
            if (!s.isEmpty()) s.append("; ");
            s.append(h.kind).append(h.at.rock ? " en roca" : " en blando").append(String.format(java.util.Locale.ROOT, " a %.0f m del centro: %.1f m/s de frente y %.1f de lado, %.0f t de masa efectiva, %.0f kN, %.0f kJ en %.0f m2 y %.2f s",
                    h.at.x, h.closing, h.slide, h.mass, h.push, h.energy, h.at.area, h.time));
        }
        return s.isEmpty() ? "sin golpe" : s.toString();
    }
}
