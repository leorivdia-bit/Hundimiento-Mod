package com.leorivdia.hundimiento.core;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/**
 * Cada cuanto se parte en dos un barco: cientos de barcos al azar, como los que se construyen en Minecraft, con averias al azar. Usa las mismas
 * cuentas que el juego. Uso: java ... Frecuencias [barcos por caso] [viejo]
 */
public final class Frecuencias {
    /** Material del casco: masa de Sable, energia de rotura (kJ) y tension que aguanta (kPa), como en Toughness. */
    record Material(String name, double mass, double energy, int what) {
    }

    static final Material[] MATERIALS = {new Material("lana", 0.25, 57, Mould.STEEL), new Material("madera", 0.5, 316, Mould.WOOD), new Material("hormigon", 1, 193, Mould.STEEL), new Material("madera y hierro", 1.0, 420, Mould.STEEL)};

    enum Kind {
        AGUJEROS("agujeros en el casco"), ICEBERG("raja larga, tipo iceberg"), TNT("1 TNT bajo el agua"), TNT4("4 TNT bajo el agua"), QUILLA("16 TNT juntos bajo la quilla"), DENTRO("1 TNT dentro del casco"), PANOL("panol de polvora lleno");
        final String title;

        Kind(String title) {
            this.title = title;
        }
    }

    /** Para probar otros latigazos. */
    static final double FACTOR = Double.parseDouble(System.getProperty("factor", "1"));

    static final class Case {
        final Naufragios.Hull h;
        final Material m;
        final double[] wound;
        final Random r;
        final int length, beam, depth;
        Girder girder;
        boolean valid, broke, sank, quick;
        String how = "";

        Case(long seed, int from, int to) {
            r = new Random(seed);
            length = from + r.nextInt(to - from + 1);
            beam = Math.max(5, (int) Math.round(length / (5.0 + 3 * r.nextDouble()))) | 1;
            depth = Math.max(4, (int) Math.round(beam * (0.6 + 0.35 * r.nextDouble())));
            m = MATERIALS[r.nextInt(MATERIALS.length)];
            h = new Naufragios.Hull(length, beam, depth);
            int walls = r.nextInt(7);
            for (int k = 1; k <= walls; k++) h.bulkhead(length * k / (walls + 1), depth - 1);
            if (depth > 7 && r.nextInt(3) > 0) h.deck(depth / 2, Math.max(6, length / 8));
            wound = new double[h.g.solid.length];
        }

        double lost(int i) {
            return Scantling.hold(m.what, length) * (1 - 0.85 * wound[i]);
        }

        /** Una explosion como las de Blasts: arranca lo cercano y agrieta lo de alrededor. Devuelve las rebanadas y la fuerza del latigazo. */
        double blast(double px, double py, double pz, double power, double[] slices, boolean old) {
            HullGrid g = h.g;
            double crater = Blast.crater(power, m.energy);
            int reach = old ? (int) Math.ceil(2.2 * power) : (int) Math.ceil(Blast.reach(power, m.energy));
            int hit = 0;
            for (int y = (int) py - reach; y <= py + reach; y++) for (int z = (int) pz - reach; z <= pz + reach; z++) for (int x = (int) px - reach; x <= px + reach; x++) {
                if (x < 0 || y < 0 || z < 0 || x >= g.nx || y >= g.ny || z >= g.nz) continue;
                int i = g.index(x, y, z);
                if (g.solid[i] == 0) continue;
                double d = Math.sqrt((x + 0.5 - px) * (x + 0.5 - px) + (y + 0.5 - py) * (y + 0.5 - py) + (z + 0.5 - pz) * (z + 0.5 - pz));
                if (d > reach) continue;
                hit++;
                slices[x]++;
                double dose = old ? 260 * power * power / (d * d + 1) * (0.7 + 0.6 * r.nextDouble()) / m.energy : Blast.dose(d, crater) * (0.7 + 0.6 * r.nextDouble());
                if (wound[i] + dose < 1) {
                    if (dose > 0.1) {
                        wound[i] += dose;
                        if (wound[i] >= 0.25) g.cracks.put(i, (float) (0.02 + 0.10 * (wound[i] - 0.25) / 0.75));
                    }
                } else remove(i);
            }
            if (hit > 0) for (int k = 0; k < slices.length; k++) slices[k] /= hit;
            return hit == 0 ? 0 : old ? 9000 * power * power : FACTOR * Blast.whip(power);
        }

        void remove(int i) {
            h.g.mask[i] = HullGrid.OPEN;
            h.g.solid[i] = 0;
            h.g.breaches.set(i);
            h.g.cracks.remove(i);
        }

        void build(double each) {
            girder = new Girder(0, 0, h.g.nx, h.g.nz).of(m.what, length);
            for (int y = 0; y < h.g.ny; y++) for (int z = 0; z < h.g.nz; z++) for (int x = 0; x < h.g.nx; x++) {
                int i = h.g.index(x, y, z);
                if (h.g.solid[i] != 0) girder.add(x, y, z, each * weight(x), lost(i), Naufragios.flat(h.g, x, y, z), 1);
            }
        }

        double engineAt, engine;

        /** Maquinas y carga: mas peso en un tramo. */
        double weight(int x) {
            return 1 + engine * Math.exp(-Math.pow((x - engineAt) / (0.12 * length), 2));
        }

        void run(Kind kind, boolean old, double sea) {
            engineAt = length * (0.25 + 0.5 * r.nextDouble());
            engine = 1.5 * r.nextDouble();
            double solids = 0, moment = 0, high = 0;
            HullGrid g = h.g;
            for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) if (g.solid[g.index(x, y, z)] != 0) {
                double w = m.mass * weight(x);
                solids += w;
                moment += w * (x + 0.5);
                high += w * (y + 0.5);
            }
            double cx = moment / solids, area = 0;
            for (int x = 0; x < length; x++) for (int z = -beam; z <= beam; z++) if (h.inside(x, z)) area++;
            double draft = solids * 11 / 10.5 / area;
            if (draft > 0.8 * depth) return;
            valid = true;
            build(m.mass);
            FloodSim sim = new FloodSim(HullAnalyzer.analyze(g));
            sim.alongX = true;
            sim.stations = new double[(g.nx + FloodSim.STATION - 1) / FloodSim.STATION];
            Forecast.Body body = new Forecast.Body(solids, cx, Math.min(high / solids, 2 + 0.4 * depth), g.nz / 2 + 0.5, 11, 10.5, 10.5);
            Forecast f = new Forecast(sim, body, 0, 1, 0, -draft - 2, 0);
            f.settle(30);
            Girder.Load load = new Girder.Load();
            load.waves = Girder.waveMoment(length, beam, sea);
            int blasts = kind == Kind.TNT || kind == Kind.DENTRO || kind == Kind.PANOL ? 1 : kind == Kind.TNT4 ? 4 : kind == Kind.QUILLA ? 16 : 0;
            double at = 2 + length * (0.12 + 0.76 * r.nextDouble()), strain = 0, push = 0;
            for (int b = 0; b < blasts && !broke; b++) {
                double[] slices = new double[g.nx];
                double bx = kind == Kind.QUILLA ? at + r.nextInt(4) - 2 : 2 + length * (0.12 + 0.76 * r.nextDouble()), by, bz;
                boolean within = kind == Kind.DENTRO || kind == Kind.PANOL;
                double power = kind == Kind.PANOL ? 7.5 : 4;
                if (within) {
                    by = 2 + 1.5 + r.nextInt(Math.max(1, depth - 3));
                    bz = g.nz / 2 + 0.5;
                } else if (kind == Kind.QUILLA || r.nextInt(3) == 0) {
                    by = 2 - 1.3;
                    bz = g.nz / 2 + r.nextInt(3) - 1;
                } else {
                    by = 2 + Math.max(0.5, draft * r.nextDouble());
                    bz = g.nz / 2 + h.side((int) Math.max(0, Math.min(length - 1, bx - 2)), 1) + 2.2;
                }
                double whip = blast(bx, by, bz, power, slices, old) * (within && !old ? Blast.confined(power) : 1);
                // Las que explotan juntas empujan juntas.
                push = old || kind != Kind.QUILLA ? whip : Blast.together(push, whip);
                build(m.mass);
                load.stations = sim.stations;
                load.up = new double[g.nx];
                for (int k = 0; k < g.nx; k++) load.up[k] = slices[k] * push;
                double ratio = girder.bend(true, load).ratio();
                strain += Math.max(0, ratio - 0.5) * 0.05;
                if (ratio > 2.5 || strain > 1.5) {
                    broke = true;
                    how = "golpe";
                }
                load.up = null;
            }
            if (kind == Kind.AGUJEROS) for (int k = 0; k <= r.nextInt(3); k++) {
                int x = (int) (length * (0.05 + 0.85 * r.nextDouble())), wide = 1 + r.nextInt(Math.max(2, length / 10)), tall = 1 + r.nextInt(Math.max(2, depth / 2));
                h.hole(x, Math.min(length - 1, x + wide), 1, Math.min(depth - 2, 1 + tall), r.nextBoolean() ? 1 : -1);
            }
            if (kind == Kind.ICEBERG) for (int x = (int) (0.06 * length); x < 0.36 * length; x++) if (r.nextInt(3) > 0) h.crack(x, Math.max(1, (int) (draft * 0.5)), 1, 0.12);
            if (broke || quick) return;
            build(m.mass);
            FloodSim wet = new FloodSim(HullAnalyzer.analyze(g));
            wet.alongX = true;
            wet.stations = new double[(g.nx + FloodSim.STATION - 1) / FloodSim.STATION];
            Forecast w = new Forecast(wet, body, 0, 1, 0, -draft - 2, 0);
            double total = 0;
            for (float v : wet.layout.solids.volume) total += v;
            strain = 0;
            for (int t = 0; t < 1200; t++) {
                w.advance(0.5);
                load.stations = wet.stations;
                double up = w.upright();
                load.upright = Math.max(0, up);
                double ratio = girder.bend(true, load).ratio();
                strain = ratio < 1 ? Math.max(0, strain - 0.15) : strain + (ratio - 0.5) * 0.5;
                if (strain > 1.5) {
                    broke = true;
                    how = "inundado";
                    return;
                }
                if (wet.wetSolids > 0.97 * total) {
                    sank = true;
                    return;
                }
            }
        }
    }

    public static void main(String[] args) {
        int n = args.length > 0 ? Integer.parseInt(args[0]) : 100;
        boolean old = args.length > 1 && args[1].equals("viejo");
        int[][] sizes = {{24, 40}, {41, 70}, {71, 110}, {111, 160}};
        System.out.println("Barcos que se parten en dos de cada " + n + (old ? ", con las cuentas de antes" : ""));
        System.out.printf("%-34s", "averia");
        for (int[] s : sizes) System.out.printf("%16s", s[0] + "-" + s[1] + " bloques");
        System.out.println();
        String only = System.getProperty("solo", "");
        for (Kind kind : Kind.values()) {
            if (!only.isEmpty() && !only.contains(kind.name())) continue;
            System.out.printf("%-34s", kind.title);
            for (int[] s : sizes) {
                AtomicInteger broke = new AtomicInteger(), hit = new AtomicInteger(), sank = new AtomicInteger(), valid = new AtomicInteger();
                // Los que no flotarian ni enteros no cuentan.
                IntStream.range(0, 4 * n).parallel().forEach(k -> {
                    if (valid.get() >= n) return;
                    Case c = new Case(k * 7919L + s[0] * 31L + kind.ordinal(), s[0], s[1]);
                    c.run(kind, old, 0.02);
                    if (!c.valid || valid.incrementAndGet() > n) return;
                    if (c.broke) broke.incrementAndGet();
                    if (c.how.equals("golpe")) hit.incrementAndGet();
                    if (c.sank) sank.incrementAndGet();
                });
                System.out.printf("%16s", broke.get() + " (" + hit.get() + ") h" + sank.get());
            }
            System.out.println();
        }
        System.out.println("entre parentesis, los que se parten en el mismo golpe; h, los que se hunden enteros en 10 minutos");
    }
}
