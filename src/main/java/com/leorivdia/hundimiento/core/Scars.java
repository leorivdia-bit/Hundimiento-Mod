package com.leorivdia.hundimiento.core;

import java.util.SplittableRandom;

/**
 * Donde salen las arrugas, las grietas y las abolladuras de un casco. No van al azar por todo el barco: la chapa se arruga encima de lo que
 * se ha aplastado, se raja donde la quilla cambia de golpe de altura, y se hunde hacia dentro entre costilla y costilla.
 */
public final class Scars {
    /** Ejes de la rejilla: a lo largo, hacia arriba y de lado a lado. */
    private final int along, up, across, sense;
    private final HullGrid g;
    private final int[] size, origin;
    private final SplittableRandom random;
    private final Strain out;
    private final java.util.function.IntPredicate solid;

    public Scars(Strain out, HullGrid g, int up, int sense, long seed, java.util.function.IntPredicate solid) {
        this.out = out;
        this.solid = solid;
        this.g = g;
        this.up = up;
        this.sense = sense;
        size = new int[]{g.nx, g.ny, g.nz};
        origin = new int[]{g.ox, g.oy, g.oz};
        int p = (up + 1) % 3, q = (up + 2) % 3;
        along = size[p] >= size[q] ? p : q;
        across = 3 - up - along;
        random = new SplittableRandom(seed);
    }

    private boolean solid(int a, int h, int c) {
        if (a < 0 || h < 0 || c < 0 || a >= size[along] || h >= size[up] || c >= size[across]) return false;
        int t = sense > 0 ? h : size[up] - 1 - h;
        int x = along == 0 ? a : up == 0 ? t : c, y = along == 1 ? a : up == 1 ? t : c, z = along == 2 ? a : up == 2 ? t : c;
        return solid.test(g.index(x, y, z));
    }

    /** Punto de la rejilla en coordenadas de la parcela: a lo largo, de alto contando desde abajo, y de lado a lado. */
    private double[] point(double a, double h, double c) {
        double[] p = new double[3];
        p[along] = origin[along] + a;
        p[up] = sense > 0 ? origin[up] + h : origin[up] + size[up] - h;
        p[across] = origin[across] + c;
        return p;
    }

    private double[] way(double a, double h, double c) {
        double[] p = new double[3];
        p[along] = a;
        p[up] = h * sense;
        p[across] = c;
        return p;
    }

    /** Lo primero que se encuentra entrando por un costado; NaN si no hay casco. */
    private double skin(int a, int h, int side) {
        for (int k = 0; k < size[across] / 2 + 1; k++) {
            int c = side > 0 ? size[across] - 1 - k : k;
            if (solid(a, h, c)) return side > 0 ? c + 1 : c;
        }
        return Double.NaN;
    }

    private void add(int kind, double a, double h, double c, double[] n, double[] t, double long_, double wide, double thick, double depth) {
        double[] p = point(a, h, c);
        out.entries.add(new Strain.Dent(kind, random.nextInt(1 << 20), p[0], p[1], p[2], n[0], n[1], n[2], t[0], t[1], t[2], long_, wide, thick, depth));
    }

    private double range(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    // ---------------------------------------------------------------- contra el fondo

    /** Lo que deja en los costados un golpe contra el fondo. rock, si donde pega es roca; sunk, lo que se ha clavado cada columna en un fondo blando, sin aplastar nada, o null. */
    public void landing(Crumple c, double speed, double strength, boolean rock, float[] sunk) {
        int n = size[along];
        double[] low = new double[n], high = new double[n], count = new double[n];
        for (int k = 0; k < c.first.length; k++) {
            if (c.first[k] < 0) continue;
            int u = k % c.nu, v = k / c.nu, a = (c.axis + 1) % 3 == along ? u : v;
            count[a]++;
            // En un fondo blando cede el barro, no el casco: lo que se nota en la chapa es una parte de lo que se clava.
            low[a] += sunk == null ? c.pressed(k) : Math.min(4, 0.3 * sunk[k]);
            high[a] = Math.max(high[a], sunk == null ? c.folded(k) : sunk[k] > 0 ? c.first[k] + 2.5 : 0);
        }
        double most = 0;
        int first = -1, last = -1;
        for (int a = 0; a < n; a++) if (count[a] > 0) {
            most = Math.max(most, low[a] /= count[a]);
            if (first < 0) first = a;
            last = a;
        }
        if (first < 0) return;
        double length = last - first + 1, force = Math.min(1.6, strength) * Math.min(1, speed / 7);
        // La zona del golpe: donde mas ha cedido. Fuera de ella el casco esta entero.
        int peak = first;
        for (int a = first; a <= last; a++) if (low[a] > low[peak]) peak = a;
        if (c.axis != 1) lying(first, last, force);
        if (most < 0.8) return;
        double reach = Math.max(4, 0.09 * length);
        for (int side = -1; side <= 1; side += 2) {
            if (rock) {
                // La roca empuja en un sitio y muy hondo: un hoyo, y la chapa de alrededor que se raja por la costura.
                double a = Math.max(first + 2, Math.min(last - 2, peak + range(-1.5, 1.5))), h = high[(int) a] + 1, skin = skin((int) a, (int) h, side);
                if (Double.isNaN(skin)) continue;
                add(Strain.DISH, a, h, skin, way(0, 0, -side), way(1, 0, 0), 2 + 0.5 * most, 1.5 + 0.4 * most, 2.5, Math.min(1.4, 0.4 + 0.25 * most) * Math.min(1, force + 0.3));
                for (int e = -1; e <= 1; e += 2) seam(a + e * (2 + 0.5 * most), h + 1, side, e, range(3, 5) + most, Math.min(1.1, 0.3 + 0.2 * most));
                continue;
            }
            // En blando la chapa se enrolla a lo largo de donde apoya, como en la proa del Britannic.
            double half = Math.min(reach * 1.3, 0.3 * length), a = Math.max(first + 0.7 * half, Math.min(last - 0.7 * half, peak)), h = Math.max(1.5, high[(int) a] - 0.5), skin = skin((int) a, (int) h, side);
            if (Double.isNaN(skin)) continue;
            add(Strain.ROLL, a, h, skin, way(0, 0, side), way(1, 0, 0), half, Math.min(3.2, 1.6 + 0.4 * most), 3, Math.min(1.35, 0.35 + 0.3 * most) * Math.min(1, force + 0.25));
        }
        // Y donde se acaba lo aplastado, la costura que se abre desde abajo.
        int edge = -1;
        for (int a = Math.max(first + 3, (int) (peak - 2 * reach)); a <= Math.min(last - 3, peak + 2 * reach); a++)
            if (count[a] > 0 && (edge < 0 || Math.abs(low[a + 3] - low[a - 3]) > Math.abs(low[edge + 3] - low[edge - 3]))) edge = a;
        if (edge < 0 || most < 1.6 || force < 0.35) return;
        for (int side = -1; side <= 1; side += 2) split(edge, side, Math.min(0.5 * c.height, 3 + 2 * most), Math.min(1.1, 0.35 + 0.2 * most) * range(0.8, 1.1), high[edge] - 2, true);
    }

    /** Altura a la que se ve la chapa mirando desde arriba; NaN si ahi no hay barco. */
    private double top(int a, int c) {
        for (int h = size[up] - 1; h >= 0; h--) if (solid(a, h, c)) return h + 1;
        return Double.NaN;
    }

    /**
     * Ha caido de costado. El costado que queda arriba se dobla en seco de quilla a cubierta por donde no hay mamparo que lo sujete, como el del Lusitania; cuantos
     * dobleces y como de hondos depende de lo largo que es y de lo fuerte que ha pegado.
     */
    void lying(int first, int last, double force) {
        double length = last - first + 1;
        int folds = (int) Math.round(Math.min(5, length / 42 * Math.min(1.2, 0.4 + force)));
        for (int k = 0; k < folds; k++) {
            int a = (int) (first + length * (k + 0.5 + range(-0.22, 0.22)) / folds), c0 = -1, c1 = -1;
            for (int c = 0; c < size[across]; c++) if (!Double.isNaN(top(a, c))) {
                if (c0 < 0) c0 = c;
                c1 = c;
            }
            if (c1 - c0 < 5) continue;
            int mid = (c0 + c1) / 2;
            double at = top(a, mid), lean = range(-0.2, 0.2);
            add(Strain.CREASE, a + 0.5, at, mid + 0.5, way(0, 1, 0), way(lean, 0, random.nextInt(2) == 0 ? 1 : -1), (c1 - c0) / 2.0 + 1.5, range(2.6, 4.6), 4, Math.min(1.9, 0.7 + 1.1 * force) * range(0.8, 1.1));
        }
    }

    /** Una costura de remaches que se abre a lo largo del costado: sale de a, hacia way, y se va cerrando. */
    private void seam(double a, double h, int side, int way, double long_, double open) {
        double skin = skin((int) a, (int) h, side);
        if (Double.isNaN(skin)) skin = skin((int) (a + 2 * way), (int) h, side);
        if (Double.isNaN(skin)) return;
        add(Strain.SEAM, a + way * long_ / 2, h, skin, way(0, 0, side), way(way, 0, 0), long_ / 2, 1.6, 2, open);
    }

    /** Una raja que sube desde h, o que baja desde h si no es desde abajo. */
    private void split(int a, int side, double tall, double open, double h, boolean rising) {
        double middle = rising ? h + tall / 2 : h - tall / 2, skin = skin(a, (int) middle, side);
        for (int k = 0; k < 6 && Double.isNaN(skin); k++) skin = skin(a, (int) (middle += rising ? 1 : -1), side);
        if (Double.isNaN(skin)) return;
        add(Strain.CRACK, a + 0.5, middle, skin, way(0, 0, side), way(range(-0.25, 0.25), rising ? 1 : -1, 0), tall / 2 + 1, Math.min(6, 3 + tall / 4), 2.5, open);
    }

    // ---------------------------------------------------------------- el pliegue

    /** Medidas del casco en una rebanada: alto del costado, sin contar las casetas, y alto de todo. */
    private int[] tall(int a) {
        int rows = size[up], hull = -1, all = -1;
        double wide = Double.NaN;
        for (int h = 0; h < rows; h++) {
            double l = skin(a, h, -1), r = skin(a, h, 1);
            if (Double.isNaN(l) || Double.isNaN(r)) continue;
            all = h;
            if (h < 0.6 * rows && (Double.isNaN(wide) || r - l > wide)) wide = r - l;
            if (r - l > 0.93 * wide) hull = h;
        }
        return new int[]{hull, all};
    }

    /**
     * Donde se dobla el casco: un pliegue seco, como el de la proa del Titanic. La borda se quiebra, el costado se hincha a los dos lados del doblez y la cubierta se parte en
     * panos. at es la rebanada de la bisagra y toward hacia que lado queda la punta.
     */
    public void kink(double at, int toward, double degrees, double strength) {
        int a = (int) Math.round(at), hull = tall(a)[0];
        if (hull < 4) return;
        double hard = Math.min(1.2, degrees / 9) * Math.min(1.4, strength);
        for (int side = -1; side <= 1; side += 2) {
            double middle = 0.5 * hull, skin = skin(a, (int) middle, side);
            if (Double.isNaN(skin)) continue;
            add(Strain.CREASE, a + 0.5, middle, skin, way(0, 0, side), way(0, 1, 0), 0.5 * hull + 1.5, 1.8 + 1.2 * hard, 3, 1.1 * hard);
            for (int e = -1; e <= 1; e += 2) {
                double long_ = 5 + 0.25 * hull, on = skin((int) (a + e * 3), (int) (0.35 * hull), side);
                if (!Double.isNaN(on)) add(Strain.BELLY, a + e * (1.5 + long_), 0.35 * hull, on, way(0, 0, side), way(e, 0, 0), long_, 0.38 * hull + 1, 3.5, 1.05 * hard * (e == toward ? 1 : 0.6));
            }
            if (degrees > 4) seam(a + 1.5 * toward, range(0.55, 0.8) * hull, side, toward, 4 + 5 * hard, 0.35 + 0.35 * hard);
        }
        slabs(a + 5 * toward, toward, hull, 13, Math.min(1.2, hard));
    }

    /** La cubierta principal se parte en panos planos. */
    private void slabs(double a, int toward, int hull, double long_, double drop) {
        int at = (int) Math.max(1, Math.min(size[along] - 2, a));
        double l = skin(at, Math.max(1, hull - 2), -1), r = skin(at, Math.max(1, hull - 2), 1);
        if (Double.isNaN(l) || Double.isNaN(r) || drop < 0.1) return;
        add(Strain.SLAB, a, hull - 0.5, (l + r) / 2, way(0, -1, 0), way(toward, 0, 0), long_, (r - l) / 2 + 1, 1.4, drop);
    }

    // ---------------------------------------------------------------- extremos rotos

    /**
     * El borde de una rotura: dientes y lenguas de chapa, costuras abiertas que se meten en el casco, el costado hinchado, las cubiertas en panos y el techo caido. end es la
     * rebanada del corte y into hacia donde sigue el barco.
     */
    public void torn(double end, int into, double strength) {
        int in = (int) Math.max(1, Math.min(size[along] - 2, end + 7 * into));
        int[] tall = tall(in);
        int hull = tall[0], all = tall[1];
        if (hull < 3) return;
        double wide = size[across] / 2.0, big = Math.min(1.2, 0.4 + hull / 22.0) * strength;
        add(Strain.TEAR, end, all / 2.0, wide, way(into, 0, 0), way(0, 1, 0), all / 2.0 + 3, wide + 1, 9, 0.8 + 0.9 * big);
        for (int side = -1; side <= 1; side += 2) {
            for (double h = 1.5 + 2 * random.nextDouble(); h < hull - 1; h += range(1.8, 3.4)) seam(end + 3 * into, Math.floor(h), side, into, range(4, 11) * Math.min(1, 0.5 + 0.5 * big), range(0.4, 0.95) * big);
            double long_ = Math.min(14, 0.12 * size[along] + 3), skin = skin(in, hull / 2, side);
            if (!Double.isNaN(skin)) add(Strain.BELLY, end + into * (3 + long_), 0.42 * hull, skin, way(0, 0, side), way(into, 0, 0), long_, 0.5 * hull, 3.5, 1.2 * big);
        }
        // Una costura larga, por debajo de la cubierta: asi empezo a abrirse el Wahine, a lo largo desde la popa.
        if (size[along] > 45) seam(end + 3 * into, hull - 2, random.nextInt(2) * 2 - 1, into, 0.22 * size[along], 0.8 * big);
        slabs(end + 12 * into, -into, hull, 13, 1.5 * big);
        if (all > hull + 2) {
            for (int h = hull + 3; h <= all; h += 3) {
                int at = in + 6 * into;
                double l = skin(at, h, -1), r = skin(at, h, 1);
                if (!Double.isNaN(l) && !Double.isNaN(r)) add(Strain.SLAB, end + 10 * into, h + 0.5, (l + r) / 2, way(0, -1, 0), way(-into, 0, 0), 11, (r - l) / 2 + 1, 1.3, 1.3 * big);
            }
            sheet(0.9 * strength);
        }
    }

    /** El techo de la caseta mas alta es chapa fina: cae como una sabana. */
    public void sheet(double strength) {
        int n = size[along], from = -1, to = -1, roof = -1;
        int[] tops = new int[n];
        for (int a = 0; a < n; a++) {
            tops[a] = tall(a)[1];
            roof = Math.max(roof, tops[a]);
        }
        // Lo mas alto que cubra un buen trozo: un mastil no es un techo.
        for (int h = roof; h > 0; h--) {
            int count = 0;
            for (int t : tops) if (t >= h) count++;
            if (count < 0.12 * n) continue;
            roof = h;
            break;
        }
        for (int a = 0; a < n; a++) if (tops[a] >= roof) {
            if (from < 0) from = a;
            to = a;
        }
        if (from < 0 || to - from < 6) return;
        int mid = (from + to) / 2;
        double l = skin(mid, roof, -1), r = skin(mid, roof, 1);
        if (Double.isNaN(l) || Double.isNaN(r) || r - l < 5) return;
        add(Strain.SHEET, mid + 0.5, roof + 0.5, (l + r) / 2, way(0, 1, 0), way(1, 0, 0), (to - from) / 2.0 + 1, (r - l) / 2 + 0.6, 1.2, -Math.min(2, 0.09 * (r - l) + 0.5) * strength);
    }

    /**
     * El boquete que se abre cuando la punta clavada se dobla mucho, como el del Britannic. at es la rebanada, toward hacia donde queda la punta, y (oh, oc) hacia donde mira el lado que se ha
     * abierto, en alto y de costado.
     */
    public void mouth(double at, int toward, double oh, double oc, double degrees, double strength) {
        int a = (int) Math.round(at), hull = Math.max(tall((int) Math.max(1, Math.min(size[along] - 2, a - 8 * toward)))[0], 4);
        double wide = size[across] / 2.0, big = Math.min(1.3, degrees / 17) * Math.min(1.3, strength), middle = middle(a - 8 * toward);
        add(Strain.TEAR, at, hull / 2.0, middle - 3 * oc, way(toward, 0, 0), way(0, 1, 0), size[up], wide + 6, 10, 1 + 0.8 * big);
        for (int e = -1; e <= 1; e += 2) {
            int way = e * toward;
            for (int side = -1; side <= 1; side += 2) {
                // Se rasga el lado que se abre; en el otro la chapa se aprieta.
                double open = 0.35 + 0.65 * Math.max(0, side * oc) + 0.3 * Math.max(0, oh);
                for (double h = 1.5 + 1.5 * random.nextDouble(); h < hull - 1; h += range(1.8, 3)) if (random.nextDouble() < open + 0.2) seam(at + 3.5 * way, Math.floor(h), side, way, range(4, 11) * Math.min(1, open + 0.2), range(0.5, 1) * open * big);
                double skin = skin((int) (at + 9 * way), hull / 2, side);
                if (!Double.isNaN(skin) && side * oc > -0.3) add(Strain.BELLY, at + way * 13, 0.4 * hull, skin, way(0, 0, side), way(way, 0, 0), 10, 0.45 * hull, 3.5, 0.9 * big * open);
                if (side * oc < -0.3) {
                    double on = skin((int) (at + 2 * way), hull / 2, side);
                    if (!Double.isNaN(on)) add(Strain.CREASE, at + 2.5 * way, hull / 2.0, on, way(0, 0, side), way(0, 1, 0), hull / 2.0 + 1, 2.4, 3, 1.1 * big);
                }
            }
        }
        slabs(at + 9 * toward, toward, hull, 13, Math.min(1.2, big));
    }

    private double middle(double a) {
        int at = (int) Math.max(1, Math.min(size[along] - 2, a));
        for (int h = size[up] / 3; h > 0; h--) {
            double l = skin(at, h, -1), r = skin(at, h, 1);
            if (!Double.isNaN(l) && !Double.isNaN(r)) return (l + r) / 2;
        }
        return size[across] / 2.0;
    }
}
