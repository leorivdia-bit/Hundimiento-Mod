package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El casco visto como una viga: masa y resistencia de cada rebanada a lo largo de sus dos ejes horizontales. Con ella se
 * calcula el momento flector, como se hace al proyectar un barco, y donde se partiria.
 * <p>
 * No hay una eslora minima para partirse: lo que cuenta es la carga frente a lo que queda de la seccion. Un barco pequeno y
 * sano va muy sobrado, pero con el centro destrozado cede igual que uno grande (el Arvin media 114 m y el Cheonan 88 m).
 */
public final class Girder {
    /** Por rebanada: masa, bloques, resistencia, y sus momentos a lo ancho (C). */
    private static final int MASS = 0, BLOCKS = 1, STRENGTH = 2, C = 3, CC = 4, FIELDS = 5;
    /** Por debajo de esta eslora ya no hay viga que valga. */
    private static final int MIN_LENGTH = 24;
    /** Cuanta resistencia pierde un bloque muy agrietado sin llegar a soltarse. */
    private static final double WOUND_LOSS = 0.85;

    private final int ox, oz;
    private final double[][] x, z;
    /** Por rebanada y altura: lo que aguanta la chapa de pie, la tumbada, y cuantos bloques de pie hay. */
    private float[][][] rowsX, rowsZ;
    private int bottom, tall;
    /** Eslora con la que se construyo: la que manda en sus espesores. */
    public double length;
    /** Parte de su limite que aguanta apretada su chapa antes de abollarse. */
    public double squeezed = 1;
    /**
     * Parte de su limite que aguanta estirada. Una chapa soldada, toda. Una remachada cede antes por sus costuras: en el Titanic, los remaches empezaban a fallar con 18 ksi en las costuras de dos
     * filas, 27 en las de tres y 35 en las de cuatro, y la chapa cede con 30 (Mengot y Woytowich, 2010). Las del costado alto y la cubierta iban mezcladas, de dos a cuatro.
     */
    public double seams = 1;
    private static final double SEAMS = 0.91;
    /** Parte de su limite que sigue aguantando mientras se pliega. */
    public double folding = 0.25;

    public Girder(int ox, int oz, int nx, int nz) {
        this.ox = ox;
        this.oz = oz;
        x = new double[FIELDS][nx];
        z = new double[FIELDS][nz];
        rowsX = new float[3][nx][0];
        rowsZ = new float[3][nz][0];
    }

    /** De que es sobre todo y lo que mide: de ahi salen su chapa y la separacion de sus cuadernas. */
    public Girder of(int what, double length) {
        this.length = length;
        squeezed = Scantling.squeezed(what, length);
        seams = what == Mould.OWN + Mould.RIVETED || what == Mould.STEEL ? SEAMS : 1;
        folding = Scantling.steel(what).fold(Math.max(0.002, Scantling.thick(what, length)), Scantling.gap(length));
        return this;
    }

    /** Suma (o resta, con sign -1) un bloque en coordenadas de bloque. hold, los kilonewtons que aguanta un metro de su chapa; flat, si esta tumbado, como una cubierta. */
    public void add(int bx, int by, int bz, double mass, double hold, boolean flat, int sign) {
        put(by, x, rowsX, bx - ox, bz - oz + 0.5, sign * mass, sign * hold, flat, sign);
        put(by, z, rowsZ, bz - oz, bx - ox + 0.5, sign * mass, sign * hold, flat, sign);
    }

    /** Un bloque agrietado sigue pesando lo mismo pero aguanta menos; change es cuanto ha crecido su dano, de 0 a 1. */
    public void weaken(int bx, int by, int bz, double hold, boolean flat, double change) {
        double loss = -WOUND_LOSS * hold * change;
        put(by, x, rowsX, bx - ox, bz - oz + 0.5, 0, loss, flat, 0);
        put(by, z, rowsZ, bz - oz, bx - ox + 0.5, 0, loss, flat, 0);
    }

    private void put(int by, double[][] a, float[][][] rows, int i, double across, double mass, double hold, boolean flat, int blocks) {
        if (i < 0 || i >= a[0].length) return;
        room(by);
        a[MASS][i] += mass;
        a[BLOCKS][i] += blocks;
        double part = flat ? Scantling.INNER * hold : hold;
        a[STRENGTH][i] += part;
        a[C][i] += part * across;
        a[CC][i] += part * across * across;
        rows[flat ? 1 : 0][i][by - bottom] += (float) hold;
        if (!flat) rows[2][i][by - bottom] += blocks;
    }

    /** Que quepa esa altura. */
    private void room(int by) {
        if (tall > 0 && by >= bottom && by < bottom + tall) return;
        int low = tall == 0 ? by : Math.min(bottom, by - 8), high = tall == 0 ? by + 16 : Math.max(bottom + tall, by + 9);
        for (float[][][] rows : new float[][][][]{rowsX, rowsZ}) for (float[][] kind : rows) for (int i = 0; i < kind.length; i++) {
            float[] more = new float[high - low];
            System.arraycopy(kind[i], 0, more, tall == 0 ? 0 : bottom - low, kind[i].length);
            kind[i] = more;
        }
        bottom = low;
        tall = high - low;
    }

    /** La misma viga en una rejilla mayor. */
    public Girder grown(int ox2, int oz2, int nx2, int nz2) {
        Girder g = new Girder(ox2, oz2, nx2, nz2);
        g.length = length;
        g.squeezed = squeezed;
        g.seams = seams;
        g.folding = folding;
        g.bottom = bottom;
        g.tall = tall;
        copy(x, g.x, ox - ox2, oz - oz2);
        copy(z, g.z, oz - oz2, ox - ox2);
        for (int k = 0; k < 3; k++) {
            for (int i = 0; i < nx2; i++) g.rowsX[k][i] = i >= ox - ox2 && i - (ox - ox2) < rowsX[k].length ? rowsX[k][i - (ox - ox2)] : new float[tall];
            for (int i = 0; i < nz2; i++) g.rowsZ[k][i] = i >= oz - oz2 && i - (oz - oz2) < rowsZ[k].length ? rowsZ[k][i - (oz - oz2)] : new float[tall];
        }
        return g;
    }

    private static void copy(double[][] from, double[][] to, int shift, int side) {
        for (int k = 0; k < FIELDS; k++) System.arraycopy(from[k], 0, to[k], shift, from[k].length);
        // Al mover el origen cambian los brazos medidos a lo ancho.
        for (int i = 0; i < from[0].length; i++) {
            double s = from[STRENGTH][i], c = from[C][i];
            to[C][i + shift] = c + s * side;
            to[CC][i + shift] = from[CC][i] + 2 * side * c + (double) side * side * s;
        }
    }

    /** Fuerzas que doblan el casco: las del agua por tramos y, si hay un golpe, las suyas por rebanadas (hacia arriba y de lado). */
    public static final class Load {
        public double[] stations;
        public double[] up, side;
        public double gravity = 11;
        /** Coseno del cabeceo: la parte del peso que dobla el casco. */
        public double upright = 1;
        /** Momento maximo de las olas en el centro, en kN m. */
        public double waves;
    }

    /** Rebanada mas cargada, fraccion de su resistencia y si cede antes la cubierta (se arquea) que la quilla. */
    public record Bending(int slice, double ratio, boolean fromTop) {
    }

    public Bending bend(boolean alongX, Load load) {
        double[][] a = alongX ? x : z;
        int n = a[0].length, first = 0, last = n - 1;
        while (first < n && a[BLOCKS][first] < 0.5) first++;
        while (last > first && a[BLOCKS][last] < 0.5) last--;
        int length = last - first + 1;
        if (length < MIN_LENGTH) return new Bending(0, 0, false);

        double[] vertical = new double[n];
        for (int i = first; i <= last; i++) {
            int station = Math.min(load.stations.length - 1, i / FloodSim.STATION);
            int from = Math.max(first, station * FloodSim.STATION), to = Math.min(last + 1, (station + 1) * FloodSim.STATION);
            vertical[i] = load.stations[station] / Math.max(1, to - from) - load.gravity * a[MASS][i] + (load.up == null ? 0 : load.up[i]);
        }
        double[] moment = moments(a, vertical, first, last);
        double[] lateral = load.side == null ? null : moments(a, load.side, first, last);

        int[] ends = ends(alongX, first, last);
        double worst = 0;
        int at = first;
        boolean fromTop = false;
        double[] sec = new double[4];
        for (int i = first; i <= last; i++) {
            double t = (i - first + 0.5) / length;
            if (t < 0.1 || t > 0.9) continue;
            // Momento negativo: el centro queda alto, el casco se arquea y la cubierta trabaja a traccion.
            boolean hogging = moment[i] < 0;
            double wave = load.waves * Math.min(1, Math.min(t / 0.4, (1 - t) / 0.35));
            section(alongX, i, ends, sec);
            double m = Math.abs(moment[i]) * load.upright + wave, stiff = Math.max(sec[1], 1);
            // Por un lado tira y por el otro aprieta: cede el que antes llegue a su limite, y la chapa apretada se abolla antes de ceder.
            double top = m * sec[2] / stiff / (hogging ? seams : squeezed), low = m * sec[3] / stiff / (hogging ? squeezed : seams), ratio = Math.max(top, low);
            if (lateral != null) ratio += Math.abs(lateral[i]) / Math.max(inertia(a, i) / reach(a, i), 1) / squeezed;
            if (ratio > worst) {
                worst = ratio;
                at = i;
                // Ceda antes la chapa que tira o la que aprieta, el casco se abre siempre por donde tira: arqueado, por la cubierta, y la quilla es lo ultimo que lo une.
                fromTop = hogging;
            }
        }
        return new Bending(at, worst, fromTop);
    }

    /**
     * La quilla y la cubierta resistente, en filas: lo mas bajo que hay, y lo mas alto que todavia ocupa casi todo el largo. Por encima solo hay casetas, que llevan juntas de dilatacion para no
     * trabajar con el casco: no cuentan.
     */
    private int[] ends(boolean alongX, int first, int last) {
        float[][][] rows = alongX ? rowsX : rowsZ;
        int[] count = new int[tall];
        int most = 0, low = -1, top = 0;
        for (int y = 0; y < tall; y++) {
            for (int i = first; i <= last; i++) if (rows[0][i][y] + rows[1][i][y] > 0) count[y]++;
            most = Math.max(most, count[y]);
        }
        for (int y = 0; y < tall; y++) {
            if (low < 0 && count[y] > 0.3 * most) low = y;
            if (count[y] > 0.86 * most) top = y;
        }
        // La cubierta resistente es la mas alta de las que van de costado a costado. Los costados suben algo mas, y no hay que confundir su ultima fila con ella.
        int deck = top;
        double wide = 0;
        for (int y = Math.max(0, top - 4); y <= top; y++) {
            double sum = 0;
            for (int i = first; i <= last; i++) sum += rows[1][i][y];
            if (sum > 1.2 * wide) {
                wide = sum;
                deck = y;
            }
        }
        return new int[]{Math.max(0, low), top, deck};
    }

    /**
     * Lo que van de mas en un barco grande la cubierta resistente, la traca de la regala y el fondo: chapa doble donde mas trabaja el casco. Con eso el Titanic tenia un modulo resistente de
     * 30,5 m3 arriba y 36,5 abajo (Marine Forensics Panel, SD-7), y sin ello se quedaria en la mitad. En uno pequeno la chapa es igual en todas partes.
     */
    private static final double TWICE = 0.8, KEEL = 0.5;

    /** De una rebanada: lo que aguanta en total, su inercia contada en lo que aguanta (kN m2), y lo que hay de su eje neutro a la fibra de arriba y a la de abajo. */
    private void section(boolean alongX, int i, int[] ends, double[] out) {
        float[][][] rows = alongX ? rowsX : rowsZ;
        double s = 0, sy = 0, syy = 0;
        double[] row = new double[tall];
        double big = Math.max(0, Math.min(1, (length - 120) / 100)), above = 1 + TWICE * big, below = 1 + KEEL * big;
        for (int y = 0; y <= Math.min(ends[1], tall - 1); y++) {
            double up = rows[0][i][y], many = rows[2][i][y];
            // De la chapa de pie, los dos costados van enteros, y lo de dentro son tabiques finos.
            if (many > 2.5) up *= (2 + INSIDE * (many - 2)) / many;
            // El fondo y la cubierta resistente llevan la chapa del costado; las de en medio, mucho menos.
            double hold = Math.max(0, up) * (y >= ends[2] - 1 ? above : y <= ends[0] + 2 ? below : 1)
                    + Math.max(0, rows[1][i][y]) * (y == ends[2] ? above : y <= ends[0] + 1 ? below : Scantling.INNER);
            row[y] = hold;
            s += hold;
            sy += hold * (y + 0.5);
            syy += hold * (y + 0.5) * (y + 0.5) + hold / 12;
        }
        out[0] = s;
        if (s < 1) {
            out[1] = 0;
            out[2] = out[3] = 1;
            return;
        }
        double axis = sy / s, sum = 0;
        out[1] = Math.max(0, syy - s * axis * axis);
        // Las fibras de fuera, sin contar un resto suelto.
        int top = ends[1], low = 0;
        for (sum = 0; top > 0 && (sum += row[top]) < 0.02 * s; ) top--;
        for (sum = 0; low < top && (sum += row[low]) < 0.02 * s; ) low++;
        out[2] = Math.max(0.5, top + 0.5 - axis);
        out[3] = Math.max(0.5, axis - low - 0.5);
    }

    /** Los tabiques de dentro, frente a la chapa del costado: en el Titanic, de 0,30 a 0,56 pulgadas. */
    private static final double INSIDE = 0.4;

    /** Lo que resiste una rebanada, en kN m: el momento con el que cede su primera fibra, y su modulo resistente en m3 si toda su chapa cede con esos kilopascales. */
    public double moment(boolean alongX, int slice, boolean hogging) {
        double[][] a = alongX ? x : z;
        int n = a[0].length, first = 0, last = n - 1;
        while (first < n && a[BLOCKS][first] < 0.5) first++;
        while (last > first && a[BLOCKS][last] < 0.5) last--;
        double[] sec = new double[4];
        section(alongX, slice, ends(alongX, first, last), sec);
        return sec[1] / Math.max(sec[2] / (hogging ? seams : squeezed), sec[3] / (hogging ? squeezed : seams));
    }

    /**
     * Lo que giran una mitad respecto a la otra durante un golpe que dura time segundos y dobla el casco ratio veces por encima de lo que aguanta, en radianes: las dos mitades aceleran con lo que
     * sobra de momento, y luego la seccion las frena. extra, cuantas veces su masa mueven, con el agua de dentro y la que arrastran.
     */
    public double turn(boolean alongX, int slice, double ratio, double time, double extra) {
        if (ratio <= 1) return 0;
        double[][] a = alongX ? x : z;
        double[] half = new double[2];
        for (int i = 0; i < a[0].length; i++) half[i < slice ? 0 : 1] += extra * a[MASS][i] * (i - slice) * (i - slice);
        if (half[0] <= 0 || half[1] <= 0) return 0;
        double inertia = half[0] * half[1] / (half[0] + half[1]);
        return ratio * (ratio - 1) * moment(alongX, slice, true) * time * time / (2 * inertia);
    }

    /** Lo que puede girar esa seccion antes de que se rasgue su chapa mas estirada: lo que se alarga una costura de remaches, o la chapa entre dos cuadernas, repartido en el alto del casco. */
    public double give(int what, boolean riveted) {
        double b = Scantling.gap(length), t = Math.max(0.004, Scantling.thick(what, length));
        return (riveted ? Frame.SLIP : Scantling.steel(what).reach(t, b) * b) / Math.max(2, height());
    }

    private double height() {
        int low = tall, high = 0;
        for (float[] r : rowsX[2]) for (int y = 0; y < r.length; y++) if (r[y] > 0) {
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        return high - low;
    }

    /** Momento flector en cada rebanada. El casco esta en movimiento: se descuenta la inercia para que las cargas se equilibren. */
    private static double[] moments(double[][] a, double[] load, int first, int last) {
        double mass = 0, force = 0, sm = 0, sf = 0, smm = 0;
        for (int i = first; i <= last; i++) {
            double t = i - first, m = a[MASS][i];
            mass += m;
            force += load[i];
            sm += m * t;
            smm += m * t * t;
            sf += load[i] * t;
        }
        double center = sm / mass, inertia = smm - sm * center;
        double linear = force / mass, angular = inertia > 1e-6 ? (sf - force * center) / inertia : 0;
        double[] moment = new double[load.length];
        double shear = 0, sum = 0;
        for (int i = first; i <= last; i++) {
            shear += load[i] - a[MASS][i] * (linear + angular * (i - first - center));
            sum += shear;
            moment[i] = sum;
        }
        return moment;
    }

    /** Lo mismo que section, pero de lado. */
    private static double inertia(double[][] a, int i) {
        double s = a[STRENGTH][i];
        return s < 1 ? 0 : Math.max(0, a[CC][i] - a[C][i] * a[C][i] / s) + s / 12;
    }

    /** Del eje a la banda, de lado: en una caja de chapa, 1,35 veces la dispersion del material. */
    private static double reach(double[][] a, int i) {
        double s = a[STRENGTH][i];
        return s < 1 ? 1 : Math.max(0.5, 1.35 * Math.sqrt(inertia(a, i) / s));
    }

    /**
     * Momento de las olas en el centro segun la norma de las sociedades de clasificacion (IACS UR S11), en kN m.
     *
     * @param sea estado del mar: 1 es el peor temporal previsto en la norma
     */
    public static double waveMoment(double length, double beam, double sea) {
        double l = Math.max(40, Math.min(500, length));
        double c = l > 350 ? 10.75 - Math.pow((l - 350) / 150, 1.5) : l >= 300 ? 10.75 : 10.75 - Math.pow((300 - l) / 100, 1.5);
        return 0.19 * Math.max(1, c) * length * length * beam * 0.8 * sea;
    }

    /**
     * Empujon mas fuerte del fondo contra lo que lo toca, en kN. moving es todo lo que hay que frenar, con el agua de dentro y la que arrastra, y
     * depth lo que se clava. Una proa en cuna encuentra cada vez mas resistencia: el mayor empujon es el triple del medio. Pero nunca pasa de lo que
     * aguanta la chapa antes de plegarse, y por eso un barco el doble de grande no se rompe el doble.
     */
    public double thrust(boolean alongX, double[] slices, double moving, double speed, double depth) {
        double[][] a = alongX ? x : z;
        double hold = 0;
        for (int i = 0; i < Math.min(slices.length, a[0].length); i++) hold += slices[i] * a[STRENGTH][i];
        return Math.min(1.5 * moving * speed * speed / Math.max(0.6, depth), folding * hold);
    }

    /**
     * Cuantas rebanadas hay desde un extremo hasta la mas debil, buscando entre least y most. end es la coordenada donde acaba el casco y step hacia donde se entra en el.
     * Devuelve -1 si ninguna destaca: entonces da igual por donde ceda.
     */
    public int weakest(boolean alongX, int end, int step, int least, int most) {
        double[][] a = alongX ? x : z;
        int origin = alongX ? ox : oz, best = -1, n = a[0].length, head = 0, tail = n - 1;
        double low = Double.MAX_VALUE;
        while (head < n && a[BLOCKS][head] < 0.5) head++;
        while (tail > head && a[BLOCKS][tail] < 0.5) tail--;
        int[] ends = ends(alongX, head, tail);
        double[] sec = new double[4];
        for (int k = least; k <= most; k++) {
            int i = (step > 0 ? end + k : end - 1 - k) - origin;
            if (i < 1 || i >= a[0].length - 1) continue;
            double firm = 0;
            for (int j = i - 1; j <= i + 1; j++) {
                section(alongX, j, ends, sec);
                firm += sec[1] / Math.max(sec[2], sec[3]) + inertia(a, j) / reach(a, j);
            }
            if (firm > 0 && firm < low) {
                low = firm;
                best = k;
            }
        }
        return best;
    }

    public double mass() {
        return Arrays.stream(x[MASS]).sum();
    }
}
