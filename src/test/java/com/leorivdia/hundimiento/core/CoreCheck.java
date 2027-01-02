package com.leorivdia.hundimiento.core;

import java.util.Random;

/** Comprobaciones del motor de inundacion; se ejecuta como programa normal y falla con una excepcion. */
public final class CoreCheck {
    static HullGrid box(int lx, int ly, int lz) {
        HullGrid g = new HullGrid(0, 0, 0, lx + 2, ly + 2, lz + 2);
        for (int y = 1; y <= ly; y++) for (int z = 1; z <= lz; z++) for (int x = 1; x <= lx; x++) {
            if (x == 1 || x == lx || y == 1 || y == ly || z == 1 || z == lz) g.mask[g.index(x, y, z)] = 0;
        }
        return g;
    }

    static void solid(HullGrid g, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) g.mask[g.index(x, y, z)] = 0;
    }

    static void open(HullGrid g, int x, int y, int z) {
        g.mask[g.index(x, y, z)] = HullGrid.OPEN;
    }

    static void breach(HullGrid g, int x, int y, int z) {
        open(g, x, y, z);
        g.breaches.set(g.index(x, y, z));
    }

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  ok  " : " FALLO ") + what);
        if (!ok) throw new AssertionError(what);
    }

    static void check2(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static FloodSim sim(HullGrid g, double sea) {
        FloodSim s = new FloodSim(HullAnalyzer.analyze(g));
        s.setAllSea(sea);
        s.airLeakTime = 0;
        return s;
    }

    static void run(FloodSim s, double seconds) {
        for (int i = 0; i < seconds * 20; i++) s.step(0.05);
        s.solveLevels();
    }

    private static int half(int z) {
        return z < 0 || z > 99 ? -1 : Math.min(7, Math.min(1 + (99 - z) * 2 / 5, 3 + z));
    }

    /** Segundos que tarda en irse a pique un barco de cien metros con seis bodegas abiertas, volviendo a estudiar o no el casco cuatro veces por segundo. */
    private static double sinking(boolean again) {
        HullGrid g = new HullGrid(0, 0, 0, 19, 29, 104);
        for (int x = 0; x < 15; x++) for (int y = 0; y < 13; y++) for (int z = 0; z < 100; z++) {
            int w = half(z), off = Math.abs(x - 7);
            if (off > w) continue;
            boolean side = off == w || off > half(z - 1) || off > half(z + 1), hole = y == 0 && off < 2 && z % 14 == 8 && z < 88;
            if (hole) g.breaches.set(g.index(x + 2, y + 2, z + 2));
            if (hole || !(side || y == 0 || y == 1 && off < 5 && !(off < 2 && z % 14 == 8) || y == 11 || y < 8 && z % 14 == 0)) continue;
            g.mask[g.index(x + 2, y + 2, z + 2)] = 0;
            g.solid[g.index(x + 2, y + 2, z + 2)] = HullGrid.packVolume(1);
        }
        HullLayout l = HullAnalyzer.analyze(g);
        FloodSim s = new FloodSim(l);
        s.airLeakTime = 10;
        FloodSim.Transfer same = new FloodSim.Transfer(l, l);
        Forecast f = new Forecast(s, new Forecast.Body(8147, 9.5, 4.3, 50, 11, 10.5, 10.5), 0, 1, 0, -8, 0);
        for (int i = 1; i < 6000; i++) {
            f.advance(0.05);
            if (f.high(9.5, 8.5, 52) < -40) return i / 10.0;
            if (!again || i % 3 != 0) continue;
            FloodSim next = new FloodSim(l);
            next.inherit(s, same);
            System.arraycopy(next.water, 0, s.water, 0, next.water.length);
            System.arraycopy(next.air, 0, s.air, 0, next.air.length);
        }
        return 600;
    }

    public static void main(String[] a) {
        HullGrid g = box(12, 8, 10);
        HullLayout l = HullAnalyzer.analyze(g);
        check(l.roomCount == 1 && l.roomCells[1] == 10 * 6 * 8 && l.openingCount == 0, "caja cerrada: una sala, sin huecos");

        double[] gone = {sinking(false), sinking(true)};
        check(gone[0] < 250 && Math.abs(gone[1] - gone[0]) < 15, "un barco que cruje se hunde igual de deprisa aunque se vuelva a estudiar a cada momento: " + Math.round(gone[0]) + " y " + Math.round(gone[1]) + " s");

        // Torricelli: hueco lateral con respiradero arriba.
        g = box(12, 12, 10);
        breach(g, 1, 3, 5);
        breach(g, 6, 12, 5);
        FloodSim s = sim(g, 8.5);
        check(s.layout.roomCount == 1 && s.layout.openingCount == 2, "un hueco lateral y otro en el techo: " + s.layout.openingCount);
        s.step(0.05);
        double expected = 0.6 * Math.sqrt(2 * 9.81 * (8.5 - 3.5)) * 0.05;
        check(Math.abs(s.water[1] - expected) < 0.05 * expected, "caudal inicial de Torricelli: " + s.water[1] + " frente a " + expected);
        run(s, 600);
        check(Math.abs(s.level[1] - 8.5) < 0.05, "con el tiempo se iguala al nivel del mar: " + s.level[1]);

        // Campana: hueco en el fondo, sin salida de aire.
        g = box(12, 12, 10);
        breach(g, 6, 1, 5);
        s = sim(g, 20);
        run(s, 600);
        double p = 20 - s.level[1];
        double boyle = FloodSim.ATM * 800 / (800 - s.water[1]) - FloodSim.ATM;
        check(s.fill(1) > 0.3 && s.fill(1) < 0.7 && Math.abs(p - boyle) < 0.15, "campana: el aire atrapado aguanta la presion, lleno al " + s.fill(1));

        // Hueco lateral sin salida: el aire sale en burbujas y el agua llega hasta el borde superior del hueco.
        g = box(12, 12, 10);
        breach(g, 1, 6, 5);
        s = sim(g, 20);
        run(s, 900);
        check(s.level[1] > 6 && s.level[1] < 10.5 && s.fill(1) < 0.95, "hueco lateral: queda una bolsa de aire, nivel " + s.level[1]);

        // Hueco en cubierta: entra a golpes hasta llenarse.
        g = box(8, 8, 8);
        breach(g, 4, 8, 4);
        s = sim(g, 20);
        run(s, 900);
        check(s.fill(1) > 0.98, "hueco en cubierta: se llena entera, " + s.fill(1));

        // Mamparos que no llegan al techo (Titanic).
        g = box(32, 14, 10);
        for (int x = 9; x <= 25; x += 8) solid(g, x, 2, 2, x, 9, 9);
        l = HullAnalyzer.analyze(g);
        check(l.roomCount == 5, "cuatro bodegas y el espacio de arriba: " + l.roomCount);
        breach(g, 1, 4, 5);
        breach(g, 16, 14, 5);
        s = sim(g, 11.5);
        double[] first = new double[6];
        for (int t = 1; t < 4000; t++) {
            run(s, 1);
            for (int r = 1; r <= 5; r++) if (first[r] == 0 && s.water[r] > 5) first[r] = t;
        }
        int r1 = s.layout.roomAtBlock(4, 3, 5), r2 = s.layout.roomAtBlock(12, 3, 5), r3 = s.layout.roomAtBlock(20, 3, 5), r4 = s.layout.roomAtBlock(28, 3, 5);
        check(first[r1] < first[r2] && first[r2] <= first[r3] && first[r3] <= first[r4], "el agua rebosa de bodega en bodega: "
                + first[r1] + " " + first[r2] + " " + first[r3] + " " + first[r4] + " s");

        // Puerta cerrada y abierta.
        g = box(20, 6, 8);
        solid(g, 10, 2, 2, 10, 5, 7);
        g.mask[g.index(10, 2, 4)] = (byte) (HullGrid.DOOR | HullGrid.OPEN & ~1);
        g.mask[g.index(10, 3, 4)] = (byte) (HullGrid.DOOR | HullGrid.OPEN & ~1);
        breach(g, 1, 3, 4);
        s = sim(g, 20);
        run(s, 300);
        int left = s.layout.roomAtBlock(4, 3, 4), right = s.layout.roomAtBlock(15, 3, 4);
        check(left != right && s.water[left] > 5 && s.water[right] == 0, "la puerta cerrada contiene el agua");
        g.mask[g.index(10, 2, 4)] = HullGrid.DOOR | HullGrid.OPEN;
        g.mask[g.index(10, 3, 4)] = HullGrid.DOOR | HullGrid.OPEN;
        FloodSim s2 = new FloodSim(HullAnalyzer.analyze(g));
        s2.setAllSea(20);
        s2.inherit(s, new FloodSim.Transfer(s.layout, s2.layout));
        check(Math.abs(s2.totalWater() - s.totalWater()) < 1, "al reanalizar se conserva el agua: " + s.totalWater() + " -> " + s2.totalWater());
        run(s2, 60);
        check(s2.water[s2.layout.roomAtBlock(15, 3, 4)] > 5, "la puerta abierta deja pasar el agua");

        HullLayout d = HullLayout.decode(s2.layout.encode());
        check(java.util.Arrays.equals(d.labels, s2.layout.labels) && java.util.Arrays.equals(d.roomCells, s2.layout.roomCells)
                && java.util.Arrays.equals(d.bn, s2.layout.bn), "la forma de las salas llega igual al cliente");

        // Casco abierto: flota hasta que el mar supera la borda.
        g = box(16, 6, 9);
        for (int z = 2; z <= 8; z++) for (int x = 2; x <= 15; x++) open(g, x, 6, z);
        s = sim(g, 5);
        run(s, 60);
        check(s.layout.roomCount >= 1 && s.totalWater() == 0, "casco abierto seco con el mar por debajo de la borda");
        s.setPose(0, 1, 0, 0);
        s.computeForces(1);
        double dry = 14 * 7 * 3;
        check(Math.abs(s.lift - dry) < 1e-3 * dry, "empuje de Arquimedes: " + s.lift + " de " + dry);
        s.setAllSea(7.5);
        run(s, 30);
        check(s.fill(1) > 0.99, "el mar entra por encima de la borda");

        // Material macizo: una balsa de un bloque de alto medio sumergida, comparada con sumar celda a celda.
        g = new HullGrid(0, 0, 0, 13, 6, 9);
        for (int z = 1; z < 8; z++) for (int x = 1; x < 12; x++) for (int y = 1; y < 3; y++) {
            g.mask[g.index(x, y, z)] = 0;
            g.solid[g.index(x, y, z)] = HullGrid.packVolume(1);
        }
        s = new FloodSim(HullAnalyzer.analyze(g));
        double tilt = Math.toRadians(8), sx = Math.sin(tilt), cy0 = Math.cos(tilt);
        s.setPose(sx, cy0, 0, 0);
        java.util.Arrays.fill(s.solidTop, 2.6);
        s.computeForces(10.5);
        s.addSolids(10.5, 1.7, 0.5, -1, 0.2, 0.1, 0.05, -0.2, 6, 2, 4);
        double exact = 0, exactMoment = 0, exactDrag = 0;
        int sub = 6;
        for (int z = 1; z < 8; z++) for (int x = 1; x < 12; x++) for (int y = 1; y < 3; y++)
            for (int i = 0; i < sub * sub; i++) {
                double px = x + (i % sub + 0.5) / sub, py = y + (i / sub + 0.5) / sub, v = 1.0 / (sub * sub);
                if (px * sx + py * cy0 > 2.6) continue;
                exact += 10.5 * v;
                exactMoment += 10.5 * v * px;
                exactDrag -= 1.7 * v * (0.5 + 0.05 * (z + 0.5 - 4) + 0.2 * (py - 2));
            }
        check(Math.abs(s.lift - exact) < 0.03 * exact && Math.abs(s.momentX - exactMoment) < 0.04 * exactMoment && Math.abs(s.dragX - exactDrag) < 0.06 * Math.abs(exactDrag),
                "la flotacion por grupos equivale a la de bloque a bloque: " + s.lift + " / " + exact + ", " + s.momentX + " / " + exactMoment + ", " + s.dragX + " / " + exactDrag);

        // Superficie libre: al escorar, el agua embarcada tira hacia la banda baja.
        g = box(12, 10, 12);
        s = sim(g, -100);
        s.water[1] = 300;
        double ang = Math.toRadians(10);
        s.setPose(Math.sin(ang), Math.cos(ang), 0, 0);
        s.computeForces(1);
        check(s.momentX / s.lift < 6.9, "el centro del agua se va a la banda baja: x=" + s.momentX / s.lift + " (centro 7.0)");

        // Vaiven: al escorar de golpe el agua tarda en llegar a la banda baja, se pasa de largo y al final se queda en su sitio.
        double calm = s.momentX / s.lift;
        s.setPose(0, 1, 0, 0);
        s.solveLevels();
        s.slosh(0.05, 0, 0, 0);
        s.setPose(Math.sin(ang), Math.cos(ang), 0, 0);
        double early = 0, lowest = 99, crossed = 0;
        for (int t = 0; t < 2400; t++) {
            s.slosh(0.05, 0, 0, 0);
            s.computeForces(1);
            double x = s.momentX / s.lift;
            if (t == 2) early = x;
            if (x < calm && crossed == 0) crossed = t / 20.0;
            lowest = Math.min(lowest, x);
        }
        check(early > 7 - 0.2 * (7 - calm) && 7 - lowest > 1.3 * (7 - calm) && Math.abs(s.momentX / s.lift - calm) < 0.02 && crossed > 0.4 && crossed < 4,
                "el agua suelta llega tarde y se pasa de largo: centro " + early + " al escorar, " + lowest + " en el vaiven a partir de " + crossed + " s, y al final " + s.momentX / s.lift + " (en calma " + calm + ")");
        s.setPose(0, 1, 0, 0);
        for (int t = 0; t < 600; t++) s.slosh(0.05, 0, 0, 0);
        for (int t = 0; t < 1200; t++) s.slosh(0.05, 2, 0, 0);
        s.computeForces(1);
        check(s.momentX / s.lift < 6.6, "al acelerar hacia una banda el agua se va a la otra: x=" + s.momentX / s.lift);
        double before = s.water[1];
        for (int i = 0; i < 200; i++) s.step(0.05);
        check(s.water[1] == before, "sin huecos no cambia el agua");

        // Conservacion del agua entre salas.
        g = box(24, 12, 10);
        solid(g, 12, 2, 2, 12, 11, 9);
        breach(g, 12, 2, 5);
        s = sim(g, -100);
        s.water[1] = 500;
        run(s, 600);
        check(Math.abs(s.totalWater() - 500) < 1e-6 && Math.abs(s.level[1] - s.level[2]) < 0.6, "vasos comunicantes: niveles "
                + s.level[1] + " y " + s.level[2]);

        balance();
        sealedHulls();
        bench(Integer.getInteger("largo", 500));
    }

    /** Un casco con mas peso a un lado: con lastre flota derecho si la diferencia es normal, y escora si es enorme. */
    static void balance() {
        for (double side : new double[]{0.6, 1.2, 4}) {
            HullGrid g = box(13, 10, 50);
            for (int i = 0; i < g.mask.length; i++) if (g.mask[i] == 0) g.solid[i] = HullGrid.packVolume(1);
            HullLayout l = HullAnalyzer.analyze(g);
            double mass = 1500, cx = 7.5 + side, cy = 5.5, cz = 26.5;
            double[] b = Balance.of(l, mass, cx, cy, cz, 11, 10.5);
            double[] lists = new double[2];
            for (int k = 0; k < 2; k++) {
                FloodSim s = new FloodSim(l);
                Forecast f = new Forecast(s, new Forecast.Body(mass, cx + b[0] * k, cy + b[1] * k, cz + b[2] * k, 11, 10.5, 10.5), 0, 1, 0, -4, 0);
                f.settle(400);
                lists[k] = Math.toDegrees(Math.acos(Math.min(1, f.upright())));
            }
            check(side < 2 ? lists[1] < 1 && lists[0] > 2 : lists[1] > 3, "peso a " + side + " bloques del centro: escora " + lists[0] + " sin lastre y " + lists[1] + " con lastre");
        }
        // Puerta que filtra antes de ceder.
        HullGrid g = box(20, 6, 8);
        solid(g, 10, 2, 2, 10, 5, 7);
        for (int y = 2; y <= 3; y++) {
            g.mask[g.index(10, y, 4)] = (byte) (HullGrid.DOOR | HullGrid.OPEN & ~1);
            g.cracks.put(g.index(10, y, 4), 0.03f);
        }
        breach(g, 1, 3, 4);
        FloodSim s = sim(g, 20);
        run(s, 60);
        double beyond = s.water[s.layout.roomAtBlock(15, 3, 4)];
        check(beyond > 1 && s.layout.openingCount > 1, "la puerta que cede filtra: " + beyond + " m3 en un minuto");
        HullLayout d = HullLayout.decode(s.layout.encode());
        check(d.openingCount == s.layout.openingCount && java.util.Arrays.equals(d.px, s.layout.px), "los huecos llegan igual al cliente");
    }

    /** Barcos cerrados con interiores al azar: si no hay camino por el que pase el agua, ninguna sala puede dar al mar. */
    static void sealedHulls() {
        Random rnd = new Random(5);
        int leaks = 0, wrong = 0;
        for (int n = 0; n < 3000; n++) {
            int lx = 6 + rnd.nextInt(14), ly = 5 + rnd.nextInt(8), lz = 6 + rnd.nextInt(14);
            HullGrid g = box(lx, ly, lz);
            int walls = rnd.nextInt(8);
            for (int k = 0; k < walls; k++) {
                int axis = rnd.nextInt(3), at = 2 + rnd.nextInt((axis == 0 ? lx : axis == 1 ? ly : lz) - 2);
                double gaps = rnd.nextDouble() * 0.3;
                for (int y = 2; y < ly; y++) for (int z = 2; z < lz; z++) for (int x = 2; x < lx; x++) {
                    if ((axis == 0 ? x : axis == 1 ? y : z) == at && rnd.nextDouble() > gaps) g.mask[g.index(x, y, z)] = 0;
                }
            }
            for (int k = rnd.nextInt(40); k > 0; k--) {
                int i = g.index(2 + rnd.nextInt(lx - 2), 2 + rnd.nextInt(ly - 2), 2 + rnd.nextInt(lz - 2));
                g.mask[i] = rnd.nextInt(4) == 0 ? (byte) (HullGrid.DOOR | rnd.nextInt(64)) : (byte) (rnd.nextBoolean() ? 0 : rnd.nextInt(64));
                if (rnd.nextInt(3) == 0 && g.mask[i] != 0) g.breaches.set(i);
            }
            // La mitad de los barcos lleva algun hueco de verdad.
            if (n % 2 == 1) for (int k = 0; k < 2; k++) open(g, 1, 2 + rnd.nextInt(ly - 2), 2 + rnd.nextInt(lz - 2));
            boolean[] reach = reachable(g);
            FloodSim s = sim(g, 100);
            s.airLeakTime = 1;
            run(s, 60);
            HullLayout l = s.layout;
            for (int i = 0; i < l.labels.length; i++) {
                int r = l.labels[i] & 0xFFFF;
                if (r != 0 && !reach[i] && s.water[r] > 0.5) {
                    if (n % 2 == 0) leaks++;
                    else wrong++;
                    break;
                }
            }
        }
        check(leaks == 0 && wrong == 0, "sin huecos no entra agua en 3000 barcos al azar: fallan " + leaks + " cerrados y " + wrong + " con huecos en otro sitio");
    }

    static boolean[] reachable(HullGrid g) {
        boolean[] seen = new boolean[g.mask.length];
        int layer = g.nx * g.nz, top = 0;
        int[] stack = new int[g.mask.length * 6], off = {-1, 1, -layer, layer, -g.nx, g.nx};
        stack[top++] = 0;
        seen[0] = true;
        while (top > 0) {
            int i = stack[--top], y = i / layer, rest = i % layer, z = rest / g.nx, x = rest % g.nx;
            for (int d = 0; d < 6; d++) {
                if (d == 0 && x == 0 || d == 1 && x == g.nx - 1 || d == 2 && y == 0 || d == 3 && y == g.ny - 1 || d == 4 && z == 0 || d == 5 && z == g.nz - 1) continue;
                int j = i + off[d];
                if (seen[j] || (g.mask[i] >> d & 1) == 0 || (g.mask[j] >> (d ^ 1) & 1) == 0) continue;
                seen[j] = true;
                stack[top++] = j;
            }
        }
        return seen;
    }

    static void bench(int length) {
        int beam = Math.max(12, length / 8), depth = Math.max(10, length / 10);
        long t0 = System.nanoTime();
        HullGrid g = new HullGrid(0, 0, 0, length + 2, depth + 2, beam + 2);
        java.util.Random rnd = new Random(1);
        for (int y = 1; y <= depth; y++) for (int z = 1; z <= beam; z++) for (int x = 1; x <= length; x++) {
            double w = beam / 2.0 * Math.min(1, Math.min(x, length - x + 1) / (length * 0.15) + 0.05) * Math.min(1, 0.35 + y / (depth * 0.6));
            double off = Math.abs(z - (beam + 1) / 2.0);
            if (off > w) continue;
            boolean shell = off > w - 1.6 || y == 1;
            boolean deck = y % 5 == 0;
            boolean bulk = x % 25 == 0 && y < depth * 0.8;
            boolean hatch = deck && x % 25 > 10 && x % 25 < 14 && off < 2;
            if (shell || (deck || bulk) && !hatch) g.mask[g.index(x, y, z)] = 0;
        }
        long blocks = 0;
        for (byte m : g.mask) if (m == 0) blocks++;
        long t1 = System.nanoTime();
        HullLayout l = HullAnalyzer.analyze(g);
        long t2 = System.nanoTime();
        l = HullAnalyzer.analyze(g);
        long t3 = System.nanoTime();
        System.out.printf("barco de %d: %,d celdas, %,d bloques, %d salas, %,d m3 interiores, %d grupos, %d huecos%n", length,
                g.mask.length, blocks, l.roomCount, l.totalRoomCells(), l.brickCount, l.openingCount);
        long e0 = System.nanoTime();
        byte[] packed = l.encode();
        System.out.printf("  envio al cliente: %,d bytes, %d ms%n", packed.length, (System.nanoTime() - e0) / 1000000);
        System.out.printf("  analisis: %d ms la primera vez, %d ms despues (segundo plano)%n", (t2 - t1) / 1000000, (t3 - t2) / 1000000);
        for (int x = 60; x < 75; x++) for (int y = 5; y < 9; y++) for (int z = 1; z < beam / 2; z++) {
            if (g.mask[g.index(x, y, z)] == 0 && y % 5 != 0) {
                breach(g, x, y, z);
                breach(g, x, y, z + 1);
                break;
            }
        }
        l = HullAnalyzer.analyze(g);
        FloodSim s = new FloodSim(l);
        s.setAllSea(depth * 0.55);
        for (int i = 0; i < 400; i++) {
            s.step(0.05);
            s.computeForces(1);
        }
        long t4 = System.nanoTime();
        int ticks = 1000;
        for (int i = 0; i < ticks; i++) {
            double ang = Math.sin(i * 0.01) * 0.1;
            s.setPose(0, Math.cos(ang), Math.sin(ang), 0);
            s.step(0.05);
            s.computeForces(1);
            s.computeForces(1);
        }
        long t5 = System.nanoTime();
        System.out.printf("  simulacion: %.2f ms por tick de 50; agua a bordo %,.0f m3%n", (t5 - t4) / 1e6 / ticks, s.totalWater());
        for (double w : s.water) if (!(w >= 0)) throw new AssertionError("agua no valida");
    }
}
