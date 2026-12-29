package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Que le pasa a la proa cuando toca el fondo con la popa todavia fuera del agua, como al Britannic: cientos de barcos al azar en mares de todas las
 * profundidades. Usa las mismas cuentas que el juego. Uso: java ... Fondo [barcos por caso]
 */
public final class Fondo {
    private static final String[] HOW = {"agujeros por la proa", "mina en la proa", "raja larga, tipo iceberg"};

    private Fondo() {
    }

    /** Devuelve el esfuerzo del golpe, o -1 si no toca con la popa fuera, o -2 si no flotaba o no se hunde. */
    static double[] one(long seed, int from, int to, int how) {
        Frecuencias.Case c = new Frecuencias.Case(seed, from, to);
        Random r = c.r;
        Naufragios.Hull h = c.h;
        HullGrid g = h.g;
        int length = c.length, beam = c.beam, depth = c.depth;
        double floor = 12 + 48 * r.nextDouble();
        c.engineAt = length * (0.25 + 0.5 * r.nextDouble());
        c.engine = 1.5 * r.nextDouble();
        double solids = 0, moment = 0, high = 0, area = 0;
        for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) if (g.solid[g.index(x, y, z)] != 0) {
            double w = c.m.mass() * c.weight(x);
            solids += w;
            moment += w * (x + 0.5);
            high += w * (y + 0.5);
        }
        for (int x = 0; x < length; x++) for (int z = -beam; z <= beam; z++) if (h.inside(x, z)) area++;
        double draft = solids * 11 / 10.5 / area;
        if (draft > 0.8 * depth || floor < draft + 3) return new double[]{-2, 0};
        // La proa esta en x = 0.
        if (how == 1) c.blast(2 + length * (0.12 + 0.18 * r.nextDouble()), 2 + Math.max(0.5, 0.6 * draft), g.nz / 2 + h.side(length / 5, 1) + 1.5, 6 + 3 * r.nextDouble(), new double[g.nx], false);
        for (int k = 0; k < (how == 0 ? 3 : 2); k++) {
            int x = (int) (length * (0.04 + 0.2 * r.nextDouble()));
            h.hole(x, x + 1 + r.nextInt(Math.max(2, length / 14)), 1, Math.min(depth - 2, 2 + r.nextInt(2)), r.nextBoolean() ? 1 : -1);
        }
        if (how == 2) for (int x = (int) (0.06 * length); x < 0.4 * length; x++) if (r.nextInt(3) > 0) h.crack(x, Math.max(1, (int) (draft * 0.5)), 1, 0.12);
        // Portillas y puertas abiertas en la mitad de proa: por ahi sigue entrando.
        for (int x = length / 3; x < 2 * length / 3; x += 5) h.hole(x, x, depth - 2, depth - 2, 1);
        c.build(c.m.mass());
        FloodSim sim = new FloodSim(HullAnalyzer.analyze(g));
        sim.alongX = true;
        sim.stations = new double[(g.nx + FloodSim.STATION - 1) / FloodSim.STATION];
        double cx = moment / solids, cy = Math.min(high / solids, 2 + 0.4 * depth), cz = g.nz / 2 + 0.5;
        Forecast f = new Forecast(sim, new Forecast.Body(solids, cx, cy, cz, 11, 10.5, 10.5), 0, 1, 0, -draft - 2, 0);
        f.settle(20);
        double total = 0;
        for (float v : sim.layout.solids.volume) total += v;
        for (int t = 0; t < 1800; t++) {
            f.advance(0.5);
            // Altura de la punta de proa y de la popa.
            double bow = f.high(2, 2, cz), stern = f.high(length + 2, 2 + depth, cz);
            if (sim.wetSolids > 0.97 * total) return new double[]{-1, 0};
            if (bow > -floor && f.high(length + 2, 2, cz) > -floor) continue;
            if (stern < 0 || bow > -floor) return new double[]{-1, 0};
            Girder.Load load = new Girder.Load();
            load.stations = sim.stations;
            load.upright = f.upright();
            double held = 0;
            for (double s : sim.stations) held += s;
            double[] slices = new double[g.nx];
            int wide = Math.max(3, length / 20);
            for (int k = 0; k < wide; k++) slices[2 + k] = 1.0 / wide;
            double moving = 2 * (solids + 0.95 * sim.totalWater()), rest = Math.max(0, solids * 11 - held), press = 2.5 * Math.max(0.5, Math.min(1.3, length / 110.0));
            double push = c.girder.thrust(true, slices, moving, 1.6, press) + rest;
            load.up = new double[g.nx];
            for (int k = 0; k < g.nx; k++) load.up[k] = slices[k] * push;
            Girder.Bending b = c.girder.bend(true, load);
            return new double[]{b.ratio() * (0.9 + 0.25 * r.nextDouble()), (b.slice() - 2.0) / length, Math.toDegrees(Math.acos(Math.min(1, f.upright())))};
        }
        return new double[]{-2, 0};
    }

    public static void main(String[] args) {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 100;
        Girder.crush = Double.parseDouble(System.getProperty("crush", "" + Girder.crush));
        int[][] sizes = {{30, 60}, {61, 90}, {91, 120}};
        System.out.println("La proa toca fondo con la popa fuera del agua: de cada 100, se rajan / se agrietan / apenas nada; en medio, esfuerzo mediano y rebanada");
        for (int how = 0; how < HOW.length; how++) {
            if (args.length > 1 && !args[1].contains("" + how)) continue;
            System.out.printf("%-28s", HOW[how]);
            for (int[] s : sizes) {
                int kind = how;
                double[][] all = IntStream.range(0, n).parallel().mapToObj(k -> one(k * 7919L + s[0] * 31L + kind, s[0], s[1], kind)).toArray(double[][]::new);
                double[] hit = Arrays.stream(all).filter(a -> a[0] >= 0).mapToDouble(a -> a[0]).sorted().toArray(), at = Arrays.stream(all).filter(a -> a[0] >= 0).mapToDouble(a -> a[1]).sorted().toArray();
                long tear = Arrays.stream(hit).filter(v -> v > 1).count(), crack = Arrays.stream(hit).filter(v -> v > 0.35 && v <= 1).count();
                int m = Math.max(1, hit.length);
                System.out.printf("  | %3d-%-3d %3d casos: %3d/%3d/%3d med %.2f en %.2f", s[0], s[1], hit.length, Math.round(100.0 * tear / m), Math.round(100.0 * crack / m), Math.round(100.0 * (hit.length - tear - crack) / m),
                        hit.length == 0 ? 0 : hit[hit.length / 2], at.length == 0 ? 0 : at[at.length / 2]);
            }
            System.out.println();
        }
    }
}
