package com.leorivdia.hundimiento.core;

/** Cuanto dano hace falta para partir un barco segun su eslora. */
public final class Roturas {
    /** Con costuras de remaches y el acero de entonces. */
    private static final int IRON = Mould.STEEL;

    /** Esfuerzo maximo con el centro inundado y roto. cut es la parte de la seccion central que falta, empezando por el fondo. */
    static double strain(int length, double cut, boolean flooded, double sea, int what) {
        int beam = Math.max(7, length / 8) | 1, depth = Math.max(6, length / 11);
        Naufragios.Hull h = new Naufragios.Hull(length, beam, depth);
        int every = Math.max(8, length / 9), top = depth - 2;
        for (int x = every; x < length - 4; x += every) h.bulkhead(x, top);
        int mid = length / 2, half = Math.max(2, length / 30);
        Girder girder = new Girder(0, 0, h.g.nx, h.g.nz).of(what, length);
        double draft = depth * 0.5, volume = 0;
        for (int x = 0; x < length; x++) for (int z = -beam; z <= beam; z++) if (h.inside(x, z)) volume += draft;
        // Quita el fondo y los costados en el centro, hasta la altura que toque.
        for (int x = mid - half; x <= mid + half; x++) {
            int missing = 0, total = 0;
            for (int y = 0; y < depth; y++) for (int z = -beam; z <= beam; z++) if (h.inside(x, z) && h.g.mask[h.at(x, y, z)] == 0) total++;
            for (int y = 0; y < depth; y++) for (int z = -beam; z <= beam; z++) {
                if (!h.inside(x, z) || h.g.mask[h.at(x, y, z)] != 0 || missing >= cut * total) continue;
                h.set(x, y, z, false);
                h.g.breaches.set(h.at(x, y, z));
                missing++;
            }
        }
        HullLayout layout = HullAnalyzer.analyze(h.g);
        double solids = h.solids(), mass = volume * 10.5 / 11;
        for (int y = 0; y < h.g.ny; y++) for (int z = 0; z < h.g.nz; z++) for (int x = 0; x < h.g.nx; x++) {
            if (h.g.solid[h.g.index(x, y, z)] != 0) girder.add(x, y, z, mass / solids, Scantling.hold(what, length), Naufragios.flat(h.g, x, y, z), 1);
        }
        FloodSim sim = new FloodSim(layout);
        Forecast f = new Forecast(sim, new Forecast.Body(mass, length / 2.0 + 2, depth * 0.45 + 2, h.g.nz / 2 + 0.5, 11, 10.5, 10.5), 0, 1, 0, -draft - 2, 0);
        sim.alongX = true;
        sim.stations = new double[(h.g.nx + FloodSim.STATION - 1) / FloodSim.STATION];
        f.settle(40);
        double worst = 0;
        Girder.Load load = new Girder.Load();
        load.stations = sim.stations;
        load.waves = Girder.waveMoment(length, beam, sea);
        for (int k = 0; k < 40; k++) {
            if (flooded) f.advance(2);
            else f.settle(1);
            worst = Math.max(worst, girder.bend(true, load).ratio());
        }
        return worst;
    }

    public static void main(String[] args) {
        System.out.println("Esfuerzo del casco (1 = se parte), acero remachado, centro inundado");
        System.out.printf("%-8s%10s", "eslora", "intacto");
        double[] cuts = {0.3, 0.5, 0.7, 0.8, 0.9, 0.95};
        for (double c : cuts) System.out.printf("%9.0f%%", c * 100);
        System.out.printf("%16s%n", "intacto temporal");
        for (int length : new int[]{40, 60, 80, 100, 120, 150, 200, 269, 350}) {
            System.out.printf("%-8d%10.2f", length, strain(length, 0, false, 0, IRON));
            for (double c : cuts) System.out.printf("%10.2f", strain(length, c, true, 0, IRON));
            System.out.printf("%16.2f%n", strain(length, 0, false, 0.6, IRON));
        }
    }
}
