package com.leorivdia.hundimiento.core;

/**
 * Pronostico del hundimiento: repite la inundacion en una copia del barco, mucho mas deprisa que en el juego, y mide cuanto
 * aguanta. Es lo mismo que calculo el ingeniero del Titanic, y lo que hacen hoy los programas de estabilidad en averia.
 */
public final class Forecast {
    /** Que le espera al barco y en cuantos segundos; list y trim son la escora y el cabeceo maximos, en grados. */
    public record Result(Outcome outcome, double seconds, double water, double list, double trim) {
    }

    public enum Outcome {
        FLOTA, SE_HUNDE, SIN_FINAL
    }

    /** Peso y centro de masas del barco en ejes de la rejilla, y lo que pesan el agua del mar y la embarcada. */
    public record Body(double mass, double cx, double cy, double cz, double gravity, double seaWeight, double floodWeight) {
    }

    private final FloodSim sim;
    private final Body body;
    private double ux, uy, uz, h, v, wx, wy, wz;
    private Girder girder;
    private double breaking = Double.NaN, strain;
    private final double ix, iy, iz;
    /** Lo que tiene ya de naufragio, de 0 a 1, y volumen macizo del casco. */
    private double fall, volume;

    /** up es la vertical vista desde el barco y height la altura del origen de la rejilla; el mar queda a la altura sea. */
    public Forecast(FloodSim sim, Body body, double upX, double upY, double upZ, double height, double sea) {
        this.sim = sim;
        this.body = body;
        ux = upX;
        uy = upY;
        uz = upZ;
        h = height;
        sim.setAllSea(sea);
        java.util.Arrays.fill(sim.solidTop, sea);
        java.util.Arrays.fill(sim.solidFloor, -1e9);
        SolidBricks s = sim.layout.solids;
        for (float x : s.volume) volume += x;
        double lx = s.maxX - s.minX + 1, ly = s.maxY - s.minY + 1, lz = s.maxZ - s.minZ + 1;
        ix = body.mass * (ly * ly + lz * lz) / 9;
        iy = body.mass * (lx * lx + lz * lz) / 9;
        iz = body.mass * (lx * lx + ly * ly) / 9;
    }

    /** Vigila tambien si el casco se partiria, y cuando. */
    public void watch(Girder girder) {
        this.girder = girder;
        SolidBricks s = sim.layout.solids;
        sim.alongX = s.maxX - s.minX >= s.maxZ - s.minZ;
        sim.stations = new double[((sim.alongX ? sim.layout.nx : sim.layout.nz) + FloodSim.STATION - 1) / FloodSim.STATION];
    }

    /** Segundo en el que el casco se partiria, o NaN. */
    public double breaking() {
        return breaking;
    }

    /** Mayor esfuerzo alcanzado, comparado con el que aguanta el casco. */
    public double strain() {
        return strain;
    }

    /** Deja que el barco encuentre su calado antes de contar. */
    public void settle(double seconds) {
        for (double t = 0; t < seconds; t += 0.1) move(0.1);
    }

    /** Avanza inundacion y movimiento unos segundos. */
    public void advance(double seconds) {
        for (double t = 0; t < seconds; t += 0.1) {
            sim.setPose(ux, uy, uz, h);
            sim.step(0.1);
            move(0.1);
        }
    }

    /** Baja o sube el centro de masas segun la vertical y gira el barco hacia el equilibrio, con mucho amortiguamiento. */
    private void move(double dt) {
        double before = h + ux * body.cx + uy * body.cy + uz * body.cz;
        sim.setPose(ux, uy, uz, h);
        sim.computeForces(body.seaWeight, body.floodWeight);
        sim.addSolids(body.seaWeight, 0, 0, 0, 0, 0, 0, 0, body.cx, body.cy, body.cz);
        // Con todo el casco bajo el agua y mas peso que empuje deja de comportarse como un barco y cae cada vez mas deprisa, igual que en el juego.
        fall = Math.max(0, Math.min(0.97, fall + (sim.wetSolids > 0.97 * volume && sim.lift < body.mass * body.gravity ? dt / 2 : -dt)));
        double keep = Math.exp(-1.2 * dt);
        v = (v + (sim.lift / body.mass - body.gravity) * (0.6 + 0.4 * fall) * dt) * Math.exp(-1.2 * (1 - 0.8 * fall) * dt);
        double mx = sim.momentX - sim.lift * body.cx, my = sim.momentY - sim.lift * body.cy, mz = sim.momentZ - sim.lift * body.cz;
        wx = (wx + (my * uz - mz * uy) / ix * dt) * keep;
        wy = (wy + (mz * ux - mx * uz) / iy * dt) * keep;
        wz = (wz + (mx * uy - my * ux) / iz * dt) * keep;
        // La vertical gira al reves que el barco cuando se mira desde el.
        double nx = ux + (uy * wz - uz * wy) * dt, ny = uy + (uz * wx - ux * wz) * dt, nz = uz + (ux * wy - uy * wx) * dt;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        ux = nx / length;
        uy = ny / length;
        uz = nz / length;
        h = before + v * dt - (ux * body.cx + uy * body.cy + uz * body.cz);
    }

    /** Fraccion del volumen macizo que esta bajo el agua. */
    private double sunk(double total) {
        return sim.wetSolids / total;
    }

    /**
     * @param limit segundos simulados como mucho
     * @param nanos tiempo real como mucho
     */
    public Result run(double limit, long nanos) {
        SolidBricks s = sim.layout.solids;
        double total = 0;
        for (float x : s.volume) total += x;
        boolean alongX = s.maxX - s.minX >= s.maxZ - s.minZ;
        long end = System.nanoTime() + nanos;
        double dt = 0.1, t = 0, list = 0, trim = 0, last = sim.totalWater(), quiet = 0;
        sim.longestStep = 0.1;
        while (t < limit) {
            sim.setPose(ux, uy, uz, h);
            sim.step(dt);
            move(dt);
            t += dt;
            double along = alongX ? ux : uz, across = alongX ? uz : ux;
            list = Math.max(list, Math.toDegrees(Math.atan2(Math.abs(across), uy)));
            trim = Math.max(trim, Math.toDegrees(Math.asin(Math.min(1, Math.abs(along)))));
            if (sunk(total) > 0.995 && v < 0) return new Result(Outcome.SE_HUNDE, t, sim.totalWater(), list, trim);
            if (girder != null && Math.floor(t) != Math.floor(t - dt)) {
                Girder.Load load = new Girder.Load();
                load.stations = sim.stations;
                load.gravity = body.gravity;
                load.upright = Math.sqrt(Math.max(0, 1 - along * along));
                double ratio = girder.bend(sim.alongX, load).ratio();
                strain = Math.max(strain, ratio);
                if (ratio > 1 && Double.isNaN(breaking)) breaking = t;
            }
            double water = sim.totalWater();
            // Sin cambios apreciables durante dos minutos: se queda como esta.
            if (Math.abs(water - last) > 1e-5 * sim.layout.totalRoomCells() + 0.01) {
                last = water;
                quiet = 0;
            } else if ((quiet += dt) > 120) {
                return new Result(Outcome.FLOTA, t, water, list, trim);
            }
            if (System.nanoTime() > end) break;
        }
        return new Result(Outcome.SIN_FINAL, t, sim.totalWater(), list, trim);
    }

    /** Coseno de la inclinacion: 1 si esta derecho. */
    public double upright() {
        return uy;
    }

    /** Altura de un punto de la rejilla. */
    double high(double x, double y, double z) {
        return h + ux * x + uy * y + uz * z;
    }

    public double draft(double sea) {
        return sea - h;
    }
}
