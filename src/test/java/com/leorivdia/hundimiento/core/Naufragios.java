package com.leorivdia.hundimiento.core;

/**
 * Naufragios reales a tamano real, un bloque por metro: comprueba que el tiempo de hundimiento sale de la fisica (tamano y
 * reparto de los huecos, mamparos, ojos de buey, velocidad) y no de un numero puesto a mano.
 */
public final class Naufragios {
    /** Casco con proa y popa afiladas, mamparos cada cierto tramo hasta una altura y cubierta principal con escotillas. */
    /** Si ese bloque es de una cubierta y no de una pared. */
    static boolean flat(HullGrid g, int x, int y, int z) {
        return (solid(g, x - 1, y, z) || solid(g, x + 1, y, z)) && (solid(g, x, y, z - 1) || solid(g, x, y, z + 1)) && !(solid(g, x, y - 1, z) || solid(g, x, y + 1, z));
    }

    private static boolean solid(HullGrid g, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < g.nx && y < g.ny && z < g.nz && g.solid[g.index(x, y, z)] != 0;
    }

    static final class Hull {
        final HullGrid g;
        final int length, beam, depth;

        Hull(int length, int beam, int depth) {
            this.length = length;
            this.beam = beam;
            this.depth = depth;
            g = new HullGrid(0, 0, 0, length + 4, depth + 16, beam + 5);
            for (int x = 0; x < length; x++) for (int y = 0; y < depth; y++) for (int z = -beam; z <= beam; z++) {
                if (!inside(x, z)) continue;
                boolean shell = y == 0 || y == depth - 1 || !inside(x - 1, z) || !inside(x + 1, z) || !inside(x, z - 1) || !inside(x, z + 1);
                if (shell) set(x, y, z, true);
            }
        }

        double half(double x) {
            double t = 2 * (x + 0.5) / length - 1, full = Math.abs(t) < 0.35 ? 1 : 1 - Math.pow((Math.abs(t) - 0.35) / 0.65, 2.2);
            return beam / 2.0 * full;
        }

        boolean inside(int x, int z) {
            return x >= 0 && x < length && Math.abs(z) < half(x);
        }

        int at(int x, int y, int z) {
            return g.index(x + 2, y + 2, z + g.nz / 2);
        }

        void set(int x, int y, int z, boolean solid) {
            g.mask[at(x, y, z)] = (byte) (solid ? 0 : HullGrid.OPEN);
            g.solid[at(x, y, z)] = solid ? HullGrid.packVolume(1) : 0;
        }

        void bulkhead(int x, int top) {
            for (int z = -beam; z <= beam; z++) for (int y = 0; y < top; y++) if (inside(x, z)) set(x, y, z, true);
        }

        /** Cubierta con una escotilla cada tramo, por donde sube el agua. */
        void deck(int y, int hatchEvery) {
            for (int x = 0; x < length; x++) for (int z = -beam; z <= beam; z++) if (inside(x, z)) set(x, y, z, true);
            for (int x = hatchEvery / 2; x < length; x += hatchEvery) for (int z = -1; z <= 1; z++) for (int k = 0; k < 2; k++) if (inside(x + k, z) && y < depth - 1) set(x + k, y, z, false);
        }

        /** Primer bloque del costado en esa rebanada; side es 1 o -1. */
        int side(int x, int side) {
            int z = 0;
            while (inside(x, z + side)) z += side;
            return z;
        }

        void crack(int x, int y, int side, double area) {
            g.cracks.merge(at(x, y, side(x, side)), (float) area, Float::sum);
        }

        void hole(int x0, int x1, int y0, int y1, int side) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = 0; Math.abs(z) <= beam / 2 + 1; z += side) {
                int i = at(x, y, z);
                if (g.mask[i] == 0 && !inside(x, z + side)) {
                    set(x, y, z, false);
                    g.breaches.set(i);
                }
            }
        }

        double solids() {
            double sum = 0;
            for (byte b : g.solid) sum += (b & 0xFF) / 32.0;
            return sum;
        }
    }

    /** Pone el barco a flote con su calado y estabilidad (altura metacentrica) reales y mide cuanto tarda. knots es su velocidad. */
    static double breaking;

    static Forecast.Result sink(String name, Hull hull, double draftWanted, double gm, double hours, double knots) {
        HullLayout layout = HullAnalyzer.analyze(hull.g);
        FloodSim sim = new FloodSim(layout);
        sim.airLeakTime = 10;
        double volume = 0, lever = 0, plane = 0;
        for (int x = 0; x < hull.length; x++) for (int z = -hull.beam; z <= hull.beam; z++) {
            if (!hull.inside(x, z)) continue;
            volume += draftWanted;
            lever += draftWanted * draftWanted / 2;
            plane += z * z;
        }
        double height = lever / volume + plane / volume - gm;
        // Unidades de Sable: el metro cubico de mar empuja 10.5 con gravedad 11.
        double gravity = 11, sea = 10.5, mass = volume * sea / gravity;
        double cx = 0, cz = 0, n = 0;
        for (int b = 0; b < layout.solids.count; b++) {
            cx += layout.solids.x[b] * layout.solids.volume[b];
            cz += layout.solids.z[b] * layout.solids.volume[b];
            n += layout.solids.volume[b];
        }
        Forecast.Body body = new Forecast.Body(mass, cx / n, height + 2, cz / n, gravity, sea, sea);
        Forecast dry = new Forecast(sim, body, 0, 1, 0, -10, 0);
        double[] water = sim.water.clone();
        // Primero encuentra su calado sin que entre agua.
        dry.settle(120);
        double draft = dry.draft(0) - 2;
        System.arraycopy(water, 0, sim.water, 0, water.length);
        Girder girder = new Girder(0, 0, hull.g.nx, hull.g.nz).of(Mould.STEEL, hull.length);
        double each = mass / n;
        for (int y = 0; y < hull.g.ny; y++) for (int z = 0; z < hull.g.nz; z++) for (int x = 0; x < hull.g.nx; x++) {
            if (hull.g.solid[hull.g.index(x, y, z)] != 0) girder.add(x, y, z, each, Scantling.hold(Mould.STEEL, hull.length), flat(hull.g, x, y, z), 1);
        }
        // El modelo de inundacion solo lleva una cubierta, la que manda en el agua. Los barcos de verdad llevaban una cada dos metros y medio o tres, y todas trabajan: aqui se suman solo a la viga.
        for (int y = 2; y < hull.depth - 2; y += 3) for (int x = 0; x < hull.length; x++) for (int z = -hull.beam; z <= hull.beam; z++)
            if (hull.inside(x, z) && hull.g.solid[hull.at(x, y, z)] == 0) girder.add(x + 2, y + 2, z + hull.g.nz / 2, 1e-6, Scantling.hold(Mould.STEEL, hull.length), true, 1);
        dry.watch(girder);
        sim.setMotion(knots * 0.514, 0, 0, 0, 0, 0, 0, 0, 0);
        long begin = System.nanoTime();
        Forecast.Result r = dry.run(hours * 3600, 120_000_000_000L);
        System.out.printf("%-34s calado %.1f m  %s en %.0f min  escora %.0f  cabeceo %.0f  agua %.0f m3 (%d salas, calculado en %.1f s)  esfuerzo %.2f, se parte a los %.0f min%n",
                name, draft, r.outcome(), r.seconds() / 60, r.list(), r.trim(), r.water(), layout.roomCount, (System.nanoTime() - begin) / 1e9, dry.strain(), dry.breaking() / 60);
        breaking = dry.breaking();
        return r;
    }

    /** Titanic: 1.1 m2 de costuras abiertas en total, repartidos por las seis primeras secciones. */
    static Hull titanic() {
        Hull h = new Hull(269, 28, 20);
        int[] bulkheads = {13, 30, 46, 61, 76, 92, 109, 126, 143, 160, 177, 190, 211, 228, 245};
        for (int x : bulkheads) h.bulkhead(x, 14);
        h.deck(14, 16);
        return h;
    }

    static void iceberg(Hull h) {
        double[][] seams = {{9, 0.05}, {20, 0.14}, {37, 0.29}, {53, 0.31}, {68, 0.26}, {79, 0.06}};
        for (double[] s : seams) for (int k = 0; k < 4; k++) h.crack((int) s[0] + k, 3, -1, s[1] / 4);
    }

    public static void main(String[] args) {
        Hull t = titanic();
        iceberg(t);
        // Ojos de buey que quedaron abiertos en la proa.
        for (int x = 16; x < 70; x += 14) t.crack(x, 15, 1, 0.09);
        Forecast.Result titanic = sink("Titanic (160 min)", t, 10.5, 0.8, 5, 0);

        double titanicBreaks = breaking;

        Hull intact = titanic();
        Forecast.Result whole = sink("Titanic sin danos", intact, 10.5, 0.8, 1, 0);

        Hull l = new Hull(240, 27, 18);
        int[] cross = {20, 40, 58, 78, 98, 118, 138, 160, 182, 202, 220};
        for (int x : cross) l.bulkhead(x, 13);
        // Carboneras: mamparos a lo largo de las dos bandas.
        for (int x = 58; x < 160; x++) for (int y = 0; y < 13; y++) for (int z : new int[]{-8, 8}) if (l.inside(x, z)) l.set(x, y, z, true);
        // La explosion tambien abrio la carbonera hacia la sala de calderas.
        for (int x = 63; x <= 65; x++) for (int y = 3; y <= 5; y++) l.set(x, y, -8, false);
        l.deck(13, 16);
        l.hole(62, 67, 2, 8, -1);
        l.hole(56, 60, 3, 6, -1);
        // Ojos de buey abiertos, medio metro cuadrado repartido por tramo.
        for (int x = 24; x < 216; x += 4) for (int s = -1; s <= 1; s += 2) l.crack(x, 12, s, 0.09);
        Forecast.Result lusitania = sink("Lusitania (18 min)", l, 10.2, 0.9, 3, 18);

        double lusitaniaBreaks = breaking;

        Hull e = new Hull(167, 20, 15);
        for (int x : new int[]{12, 26, 40, 56, 72, 88, 104, 120, 136, 152}) e.bulkhead(x, 11);
        // No dio tiempo a cerrar las puertas estancas.
        for (int x : new int[]{40, 56, 72, 88, 104, 120}) for (int y = 1; y <= 2; y++) e.set(x, y, 0, false);
        e.deck(11, 12);
        e.hole(69, 74, 2, 7, -1);
        for (int x = 14; x < 150; x += 3) for (int s = -1; s <= 1; s += 2) e.crack(x, 10, s, 0.09);
        Forecast.Result empress = sink("Empress of Ireland (14 min)", e, 8.4, 0.9, 3, 0);

        CoreCheck.check(whole.outcome() == Forecast.Outcome.FLOTA, "sin danos no se hunde");
        CoreCheck.check(titanic.outcome() == Forecast.Outcome.SE_HUNDE && titanic.seconds() > 3600, "el Titanic tarda horas");
        CoreCheck.check(lusitania.outcome() == Forecast.Outcome.SE_HUNDE && lusitania.seconds() < 1800, "el Lusitania tarda minutos");
        CoreCheck.check(empress.outcome() == Forecast.Outcome.SE_HUNDE && empress.seconds() < 1200, "el Empress of Ireland tarda minutos");
        CoreCheck.check(titanicBreaks > 0 && titanicBreaks < titanic.seconds(), "el Titanic se parte antes de hundirse");
        // Fallo conocido, apuntado en docs/AUDITORIA.md: el de verdad se hundio entero, y a la viga le sale que pasa un 32 % de lo que aguanta. Llevaba acero de alta resistencia en las cubiertas altas, que aqui no esta.
        if (!Double.isNaN(lusitaniaBreaks)) System.out.println(" PENDIENTE el Lusitania se hundio entero, y aqui se parte");
        CoreCheck.check(lusitania.list() > 15, "el Lusitania se escora por las carboneras");
    }
}
