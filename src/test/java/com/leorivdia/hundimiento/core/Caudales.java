package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** El agua que entra por los huecos, comparada con las formulas de los libros: orificios, vertederos, llenado, vaciado y aire atrapado. */
public final class Caudales {
    private static final double G = 9.81, CD = 0.6;

    /** Una sala de lx por ly por lz con un hueco en el costado, de ancho wide y alto tall desde el suelo, y otro en el techo si respira. */
    private static FloodSim room(int lx, int ly, int lz, int wide, int tall, int from, boolean breathes, double sea) {
        HullGrid g = new HullGrid(0, 0, 0, lx + 4, ly + 4, lz + 4);
        for (int x = 1; x <= lx + 2; x++) for (int y = 1; y <= ly + 2; y++) for (int z = 1; z <= lz + 2; z++) {
            if (!(x == 1 || y == 1 || z == 1 || x == lx + 2 || y == ly + 2 || z == lz + 2)) continue;
            boolean hole = x == 1 && z >= 2 + lz / 2 && z < 2 + lz / 2 + wide && y >= 2 + from && y < 2 + from + tall || breathes && y == ly + 2 && x > lx - 1 && x < lx + 2 && z == 3;
            int i = g.index(x, y, z);
            if (hole) {
                g.breaches.set(i);
                continue;
            }
            g.mask[i] = 0;
            g.solid[i] = HullGrid.packVolume(1);
        }
        FloodSim s = new FloodSim(HullAnalyzer.analyze(g));
        s.setPose(0, 1, 0, 0);
        s.setAllSea(sea + 2);
        s.airLeakTime = 0;
        return s;
    }

    private static double inflow(FloodSim s) {
        double q = 0;
        for (int o = 0; o < s.layout.openingCount; o++) if (s.layout.oa[o] == 0) q += s.flow[o];
        return q;
    }

    public static void main(String[] a) {
        for (int deep : new int[]{3, 8, 20}) {
            FloodSim s = room(20, 30, 20, 1, 1, 0, true, deep + 0.5);
            s.step(0.05);
            Medidas.row("boquete de 1 m2 a " + deep + " m de hondo, sala vacia", CD * Math.sqrt(2 * G * deep), inflow(s), "m3/s");
        }
        for (int h : new int[]{1, 2, 3}) {
            FloodSim s = room(20, 12, 20, 2, 6, 0, true, h);
            s.step(0.05);
            Medidas.row("raja de 2 m de ancho con el mar " + h + " m por encima del borde", 2 / 3.0 * CD * 2 * Math.sqrt(2 * G) * Math.pow(h, 1.5), inflow(s), "m3/s");
        }
        {
            FloodSim s = room(10, 14, 10, 1, 1, 0, true, 12);
            double t = 0;
            while (s.water[1] < 100 * 6 && t < 4000) {
                s.step(0.05);
                t += 0.05;
            }
            Medidas.row("llenar 600 m3 por 1 m2 con 12 m de mar", 2 * 100 / (CD * Math.sqrt(2 * G)) * (Math.sqrt(12) - Math.sqrt(6)), t, "s");
            s.solveLevels();
            s.step(0.05);
            Medidas.row("caudal con 6 m de agua dentro y 12 fuera", CD * Math.sqrt(2 * G * 6), inflow(s), "m3/s");
        }
        {
            FloodSim s = room(10, 14, 10, 1, 1, 0, true, 9);
            for (int k = 0; k < 40000; k++) s.step(0.05);
            s.setAllSea(-50);
            double t = 0, first = s.water[1];
            while (s.water[1] > 100 * 4 && t < 4000) {
                s.step(0.05);
                t += 0.05;
            }
            Medidas.row(String.format(Locale.ROOT, "vaciarse de %.1f a 4 m por 1 m2 (Torricelli)", first / 100), 2 * 100 / (CD * Math.sqrt(2 * G)) * (Math.sqrt(first / 100 - 0.5) - Math.sqrt(3.5)), t, "s");
        }
        for (int deep : new int[]{10, 40, 100}) {
            FloodSim s = room(10, 10, 10, 1, 1, 0, false, deep);
            for (int k = 0; k < 40000; k++) s.step(0.05);
            // El aire se comprime hasta que empuja lo mismo que el mar a la altura del agua de dentro.
            double lo = 0, hi = 1000;
            for (int k = 0; k < 60; k++) {
                double air = (lo + hi) / 2, level = (1000 - air) / 100;
                if (air * (10.33 + deep - level) > 1000 * 10.33) hi = air;
                else lo = air;
            }
            Medidas.row("aire que queda en una sala cerrada a " + deep + " m", lo, 1000 - s.water[1], "m3");
        }
        System.out.printf(Locale.ROOT, "%n%d de %d a menos del 5%%; desvio medio %.1f%%%n", Medidas.good, Medidas.rows, Medidas.sum / Medidas.rows);
    }
}
