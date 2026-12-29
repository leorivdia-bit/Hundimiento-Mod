package com.leorivdia.hundimiento.core;

/**
 * Reparto del lastre. Un barco de verdad nunca sale torcido del astillero: se colocan el lastre, el combustible y la carga hasta
 * que queda adrizado. Aqui se calcula cuanto habria que mover el centro de masas para que flote derecho y estable, con un tope:
 * si el desequilibrio es enorme, no hay lastre que lo arregle y el barco escora.
 * <p>
 * No basta con que aguante derecho en calma: un casco alto y ligero que apenas cala se endereza hasta los veinte grados y, pasados los
 * treinta, vuelca aunque sea simetrico. Por eso se mira el brazo que lo endereza en todo el recorrido, como en la curva de estabilidad que
 * se exige a los barcos de verdad, y se baja el peso lo justo para que vuelva solo desde cualquier escora.
 */
public final class Balance {
    /** Tope del lastre a lo ancho, a lo largo y hacia la quilla, en partes de la manga, la eslora y el puntal. */
    private static final double ACROSS = 0.15, ALONG = 0.10;
    /** Lo mas bajo que puede quedar el centro de masas, en partes del puntal. */
    private static final double LOWEST = 0.10;
    /** Escoras a las que se comprueba, y brazo que hace falta en cada una por el seno del angulo, en partes de la manga. */
    private static final double[] HEEL = {4, 10, 20, 32, 45, 60, 75}, NEED = {0.07, 0.07, 0.06, 0.05, 0.05, 0.05, 0.05};

    private Balance() {
    }

    /** Desplazamiento del centro de masas en ejes de la rejilla. El centro de masas tambien va en esos ejes. */
    public static double[] of(HullLayout l, double mass, double cx, double cy, double cz, double gravity, double waterWeight) {
        double[] none = {0, 0, 0};
        SolidBricks s = l.solids;
        if (s == null || s.count == 0 || !(mass > 0)) return none;
        FloodSim sim = new FloodSim(l);
        sim.setAllSea(0);
        java.util.Arrays.fill(sim.solidTop, 0);
        double weight = mass * gravity;
        if (!floats(sim, 0, 1, 0, weight, waterWeight)) return none;
        double lx = s.maxX - s.minX + 1, ly = s.maxY - s.minY + 1, lz = s.maxZ - s.minZ + 1;
        boolean alongX = lx >= lz;
        double beam = Math.min(lx, lz), length = Math.max(lx, lz);
        double dx = clamp(sim.momentX / sim.lift - cx, alongX ? ALONG * length : ACROSS * beam);
        double dz = clamp(sim.momentZ / sim.lift - cz, alongX ? ACROSS * beam : ALONG * length);
        double lower = 0;
        for (int k = 0; k < HEEL.length; k++) for (int side = -1; side <= 1; side += 2) {
            double sin = side * Math.sin(Math.toRadians(HEEL[k])), cos = Math.cos(Math.toRadians(HEEL[k]));
            if (!floats(sim, alongX ? 0 : sin, cos, alongX ? sin : 0, weight, waterWeight)) continue;
            double across = alongX ? sim.momentZ / sim.lift - cz - dz : sim.momentX / sim.lift - cx - dx, up = sim.momentY / sim.lift - cy;
            lower = Math.max(lower, Math.max(k == 0 ? 0.25 : 0, NEED[k] * beam) - (up - across * cos / sin));
        }
        return new double[]{dx, -Math.max(0, Math.min(cy - s.minY - LOWEST * ly, lower)), dz};
    }

    /** Busca el calado con el que el empuje iguala al peso. Devuelve false si ni sumergido del todo flota. */
    private static boolean floats(FloodSim sim, double ux, double uy, double uz, double weight, double waterWeight) {
        HullLayout l = sim.layout;
        double reach = Math.abs(ux) * l.nx + Math.abs(uy) * l.ny + Math.abs(uz) * l.nz + 2, low = -reach, high = reach;
        if (lift(sim, ux, uy, uz, low, waterWeight) < weight * 1.001) return false;
        for (int k = 0; k < 24; k++) {
            double h = (low + high) / 2;
            if (lift(sim, ux, uy, uz, h, waterWeight) > weight) low = h;
            else high = h;
        }
        return lift(sim, ux, uy, uz, low, waterWeight) > 0;
    }

    private static double lift(FloodSim sim, double ux, double uy, double uz, double height, double waterWeight) {
        sim.setPose(ux, uy, uz, height);
        sim.computeForces(waterWeight);
        sim.addSolids(waterWeight, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        return sim.lift;
    }

    private static double clamp(double v, double most) {
        return Math.max(-most, Math.min(most, v));
    }
}
