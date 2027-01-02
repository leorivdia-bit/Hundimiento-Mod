package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * El molde de un golpe: coge un barco de bloques, lo monta como armazon, lo deja caer contra el fondo y dice donde ha acabado cada bloque. Se calcula aparte, en otro hilo, y no
 * sabe nada del juego.
 */
public final class Mould {
    /** Lo que hay en cada celda: nada, algo que solo acompana a lo que tiene al lado (una antorcha, un cofre), chapa, madera o cristal. */
    public static final byte AIR = 0, LOOSE = 1, STEEL = 2, WOOD = 3, GLASS = 4;
    /** Los bloques de casco del mod dicen de que son: a partir de aqui, en el orden de Hulls.Role. */
    public static final byte OWN = 10;
    public static final int RIVETED = 0, WELDED = 1, BULKHEAD = 2, DOUBLE_BOTTOM = 3, STEEL_DECK = 4, ALUMINIUM = 5, GRP = 6, CARBON = 7, TIMBER = 8, COPPERED = 9, SAIL = 10, CONTAINER = 11;

    /**
     * El barco, tal como esta en su parcela. ox, oy y oz son la celda del indice cero; built, la eslora con la que se construyo, o cero si es la que tiene. rides, o null, dice que
     * celdas van unidas a otra como una sola pieza, un palo ya tumbado: el indice de esa otra mas uno. En what tienen que estar como cosas sueltas.
     */
    public record Hull(int ox, int oy, int oz, int nx, int ny, int nz, byte[] what, double built, int[] rides, int[][] feet, float[] spent) {
        public Hull(int ox, int oy, int oz, int nx, int ny, int nz, byte[] what, double built, int[] rides, int[][] feet) {
            this(ox, oy, oz, nx, ny, nz, what, built, rides, feet, null);
        }

        public Hull(int ox, int oy, int oz, int nx, int ny, int nz, byte[] what, double built, int[] rides) {
            this(ox, oy, oz, nx, ny, nz, what, built, rides, null);
        }

        public Hull(int ox, int oy, int oz, int nx, int ny, int nz, byte[] what, double built) {
            this(ox, oy, oz, nx, ny, nz, what, built, null);
        }

        public Hull(int ox, int oy, int oz, int nx, int ny, int nz, byte[] what) {
            this(ox, oy, oz, nx, ny, nz, what, 0);
        }

        int index(int x, int y, int z) {
            return x + nx * (z + nz * y);
        }

        byte at(int x, int y, int z) {
            return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? AIR : what[index(x, y, z)];
        }

        boolean solid(int x, int y, int z) {
            return at(x, y, z) > LOOSE;
        }
    }

    /**
     * Como llega al fondo, todo en los ejes del barco: hacia donde queda arriba, a que velocidad viene, como gira (alrededor del centro de la caja) y lo que frena y pesa.
     * moving son las toneladas que hay que parar, con el agua de dentro; net, lo que pesa bajo el agua, en kN; terminal, la velocidad a la que ya no acelera.
     */
    public record Fall(double[] sky, double[] speed, double[] spin, double moving, double net, double terminal, Frame.Ground ground) {
    }

    /** Lo que ha pasado con un bloque que estaba en esa celda y ahora esta en otra; si no cabe en ningun sitio, lost. */
    public record Move(int from, int to) {
    }

    /** El resultado: los bloques que cambian de celda, los que se pierden, el dibujo, y lo castigado que ha quedado cada uno (indice de su celda nueva y de 0 a 1). */
    public static final class Result {
        public final java.util.List<Move> moves = new java.util.ArrayList<>();
        public int[] lost = {};
        public final java.util.List<Strain.Cast> casts = new java.util.ArrayList<>();
        public int[] hurtAt = {};
        public float[] hurt = {};
        public double seconds, work;
        /** Segundos desde que toco el fondo, y si ya no hay mas. */
        public double since;
        public boolean last = true;
        public int cuts, bonds, nodes, pieces;
        /** Los trozos que han quedado sin tocar el resto del casco, con las celdas en las que estan. */
        public final java.util.List<int[]> islands = new java.util.ArrayList<>();
        /** Bloques de palos tumbados que iban con su pie, y cuantos de ellos no han encontrado sitio. */
        public int riders, unseated, apart;
        public double lean;
        /** Si se ha partido: de que mitad es cada celda de la ventana, 1 la de coordenadas bajas y 2 la otra. */
        public byte[] sides;
        /** Lo que se habia doblado al soltarse, en grados, y si ha llegado a soltarse solo. */
        public double angle;
        public boolean severed;
    }

    final Hull hull;
    public final Frame frame;
    final int[] cells, node;
    /** Bloques de lado que agrupa cada nudo: uno en un barco corriente y dos en uno enorme. Lo que aguanta cada union ya cuenta con ello. */
    private final int grain, ax, ay, az, low, deck, axis;
    /** De cada bloque macizo: su celda. */
    final int[] solid;
    private final Fall fall;
    private final double[] base;

    /** A partir de cuantos bloques se agrupan de tres en tres, y de cuatro en cuatro. Asi cada segundo de golpe tarda en calcularse menos de un segundo. */
    static final int HUGE = 14_000, GIANT = 45_000;

    /** De cuantos en cuantos. Cuando solo se calcula un tramo es porque el barco se esta partiendo en ese momento, y no puede esperar. */
    static int grainOf(int count, boolean part) {
        return count > 110_000 ? 5 : count > GIANT ? 4 : count > HUGE ? 3 : 1;
    }

    public Mould(Hull hull, Fall fall) {
        this(hull, fall, 0);
    }

    Mould(Hull hull, Fall fall, int want) {
        this(hull, fall, want, 0, 0, Integer.MAX_VALUE);
    }

    /** Lo mismo, con pasos mas cortos: haste vale 1 en la cuenta normal. */
    public Mould(Hull hull, Fall fall, double haste) {
        this(hull, fall, 0);
        frame.hurry(haste);
    }

    /** Si la cuenta se ha desbocado: entre lo que se mueve y lo que se ha doblado hay mas energia de la que traia el barco. Eso no es un golpe, es un error, y no vale nada de lo calculado. */
    public boolean wild;

    private boolean wild(double first) {
        double all = frame.kinetic() + frame.spentAll(), weight = 0;
        for (double b : base) weight += b;
        return !(all < 1.5 * first + 25 * weight);
    }

    /** Solo las rebanadas de from a to por ese eje: el resto del barco no se dobla y sigue donde esta. */
    public Mould(Hull hull, Fall fall, int want, int axis, int from, int to) {
        this.axis = axis;
        this.hull = hull;
        this.fall = fall;
        int count = 0;
        int floor = hull.nx * hull.nz;
        for (int i = 0; i < hull.what.length; i++) if (hull.what[i] > LOOSE && within(i, floor, from, to)) count++;
        solid = new int[count];
        grain = want > 0 ? want : grainOf(count, to != Integer.MAX_VALUE);
        // Las tracas van de dos en dos: agrupando desde la misma altura, la costura cae siempre entre un nudo y otro.
        ax = 0;
        ay = -Math.floorMod(hull.oy + 2048, grain);
        az = 0;
        node = new int[hull.what.length];
        int n = 0, low = hull.ny, high = 0, left = Integer.MAX_VALUE, right = 0, front = Integer.MAX_VALUE, back = 0, k = 0;
        java.util.HashMap<Long, Integer> groups = new java.util.HashMap<>();
        java.util.ArrayList<int[]> where = new java.util.ArrayList<>();
        for (int y = 0; y < hull.ny; y++) for (int z = 0; z < hull.nz; z++) for (int x = 0; x < hull.nx; x++) {
            int i = hull.index(x, y, z);
            if (hull.what[i] <= LOOSE || !within(i, floor, from, to)) continue;
            solid[k++] = i;
            int gx = (x - ax) / grain, gy = (y - ay) / grain, gz = (z - az) / grain;
            Integer g = grain == 1 ? null : groups.get(Frame.key(gx, gy, gz));
            if (g == null) {
                where.add(new int[]{gx, gy, gz});
                g = ++n;
                if (grain > 1) groups.put(Frame.key(gx, gy, gz), g);
            }
            node[i] = g;
            low = Math.min(low, y);
            high = Math.max(high, y);
            left = Math.min(left, x);
            right = Math.max(right, x);
            front = Math.min(front, z);
            back = Math.max(back, z);
        }
        cells = new int[3 * n];
        for (int i = 0; i < n; i++) System.arraycopy(where.get(i), 0, cells, 3 * i, 3);
        boolean[] sea = outside(hull);
        double long_ = Math.max(right - left, back - front) + 1;
        deck = deck(low, high);
        this.low = low;
        double[] heft = new double[n];
        base = new double[n];
        load(sea, heft);
        Plates plates = new Plates(hull.built > 0 ? hull.built : long_);
        frame = Frame.of(cells, new Frame.Source() {
            private int turn;

            @Override
            public Frame.Plate plate(int x, int y, int z) {
                return grain == 1 ? worn(plates.of(Mould.this, sea, deck, x + ax, y + ay, z + az), x + ax, z + az) : plates.side;
            }

            @Override
            public double mass(int x, int y, int z) {
                // Se piden por orden.
                return heft[turn++ % heft.length];
            }

            @Override
            public boolean seam(int x, int y, int z, int axis) {
                return riveted(sea, deck, x + ax, y + ay, z + az, axis);
            }

            @Override
            public boolean join(int gx, int gy, int gz, int axis, Frame.Joint out) {
                if (grain == 1) return false;
                int p = (axis + 1) % 3, q = (axis + 2) % 3;
                int[] c = {ax + gx * grain, ay + gy * grain, az + gz * grain}, a = new int[3], b = new int[3];
                for (int u = 0; u < grain; u++) for (int v = 0; v < grain; v++) {
                    a[axis] = c[axis] + grain - 1;
                    a[p] = c[p] + u;
                    a[q] = c[q] + v;
                    System.arraycopy(a, 0, b, 0, 3);
                    b[axis]++;
                    if (!hull.solid(a[0], a[1], a[2]) || !hull.solid(b[0], b[1], b[2])) continue;
                    double sp = spread(a, b, p), sq = spread(a, b, q);
                    if (sq == 0 && sp > 0) sp = 1;
                    if (sp == 0 && sq > 0) sq = 1;
                    Frame.Plate one = worn(plates.of(Mould.this, sea, deck, a[0], a[1], a[2]), a[0], a[2]), two = worn(plates.of(Mould.this, sea, deck, b[0], b[1], b[2]), b[0], b[2]);
                    out.add(one.thick() * one.steel().yield <= two.thick() * two.steel().yield ? one : two, 1, sp, sq, u - (grain - 1) / 2.0, v - (grain - 1) / 2.0, riveted(sea, deck, a[0], a[1], a[2], axis));
                }
                return true;
            }

            private double spread(int[] a, int[] b, int k) {
                int count = 0;
                for (int side = -1; side <= 1; side += 2) {
                    a[k] += side;
                    b[k] += side;
                    if (hull.solid(a[0], a[1], a[2]) && hull.solid(b[0], b[1], b[2])) count++;
                    a[k] -= side;
                    b[k] -= side;
                }
                return count / 2.0;
            }
        }, grain);
        if (to != Integer.MAX_VALUE) frame.ballast = 0.2;
        frame.brisk = !Boolean.getBoolean("despacio");
        frame.pace();
        frame.mix(hull.ox * 31 + hull.oz * 17 + count);
        props(deck);
        System.arraycopy(fall.sky, 0, frame.sky, 0, 3);
        double[] c = {hull.nx / 2.0 - ax, hull.ny / 2.0 - ay, hull.nz / 2.0 - az};
        for (int i = 0; i < n; i++) {
            frame.weight[i] = base[i];
            double x = frame.x[3 * i] - c[0], y = frame.x[3 * i + 1] - c[1], z = frame.x[3 * i + 2] - c[2];
            frame.v[3 * i] = fall.speed[0] + fall.spin[1] * z - fall.spin[2] * y;
            frame.v[3 * i + 1] = fall.speed[1] + fall.spin[2] * x - fall.spin[0] * z;
            frame.v[3 * i + 2] = fall.speed[2] + fall.spin[0] * y - fall.spin[1] * x;
            for (int d = 0; d < 3; d++) frame.w[3 * i + d] = fall.spin[d];
        }
        Frame.Ground g = fall.ground;
        frame.ground = new Frame.Ground() {
            @Override
            public double deep(double x, double y, double z) {
                return g.deep(x + ax, y + ay, z + az);
            }

            @Override
            public double push(double deep) {
                return g.push(deep);
            }

            @Override
            public double grip() {
                return g.grip();
            }
        };
    }

    /** Las chapas ya castigadas, una por cada clase y cada grado de dano. */
    private final java.util.Map<Frame.Plate, Frame.Plate[]> tired = new java.util.IdentityHashMap<>();

    /** La misma chapa con lo que le ha quedado despues de reventar las salas de ese tramo: remaches saltados y cuadernas dobladas. */
    private Frame.Plate worn(Frame.Plate p, int x, int z) {
        if (hull.spent == null) return p;
        int at = hull.nx >= hull.nz ? x : z, k = at < 0 || at >= hull.spent.length ? 0 : Math.round(16 * Math.max(0, Math.min(1, hull.spent[at])));
        if (k == 0) return p;
        Frame.Plate[] all = tired.computeIfAbsent(p, q -> new Frame.Plate[17]);
        if (all[k] == null) {
            double f = 1 - 0.9 * k / 16;
            all[k] = new Frame.Plate(p.steel(), p.thick() * f, p.gap(), p.ribs() * f * f, p.hinge() * f * f);
        }
        return all[k];
    }

    private boolean within(int i, int layer, int from, int to) {
        int a = axis == 0 ? i % layer % hull.nx : axis == 1 ? i / layer : i % layer / hull.nx;
        return a >= from && a <= to;
    }

    // ---------------------------------------------------------------- partirse

    /** Los nudos de cada punta de la ventana, que siguen unidos al resto del barco. */
    private int[][] ends;
    private byte[] half;

    /**
     * Lo parte: las dos puntas de la ventana giran cada una hacia un lado, como giran las dos mitades de un barco que se dobla, y la chapa se estira, se abolla y se rasga por donde le
     * toca. Solo hasta turn grados, lo justo para que se abra: desde ahi lo que gira son las dos mitades enteras, cada una ya con su borde rasgado, sobre la chapa que queda. Si se
     * doblara aqui mas de lo que llega a doblarse el barco, cada mitad saldria curvada hacia el lado contrario. sense vale 1 si se abre por la cubierta y -1 si se abre por la quilla.
     */
    public Result rip(int sense, double turn) {
        return rip(sense, turn, null);
    }

    /** Lo mismo, ensenando a sink por el camino como se va abriendo: partirse no puede esperar a que acabe la cuenta. */
    public Result rip(int sense, double turn, java.util.function.Consumer<Result> sink) {
        // Un barco que se esta partiendo no puede esperar: aqui ayudan todos los que haya.
        try (Gang gang = new Gang(quiet ? 0 : Math.max(helpers, Math.min(5, Runtime.getRuntime().availableProcessors() / 2 - 1)))) {
            frame.gang = gang;
            return tear(sense, turn, sink);
        } finally {
            frame.gang = null;
        }
    }

    /** Si se calcula por si acaso, sin prisa y sin quitarle el procesador a nadie. */
    public boolean quiet;

    /** Lo deprisa que giran las puntas de la ventana, en radianes por segundo cada una. */
    static final double HASTE = 0.35;

    /** Cada cuanto se ensena, en nanosegundos de reloj. */
    private static final long PEEK = 250_000_000L;

    /** Como va la grieta ahora mismo, visto desde cada mitad, sin tocar nada de la cuenta. */
    private void peek(java.util.function.Consumer<Result> sink) {
        // Si el dibujo anterior todavia se esta haciendo, no se acumulan.
        if (!drawing.isDone()) return;
        boolean[] cut = frame.cut.clone();
        halves();
        System.arraycopy(cut, 0, frame.cut, 0, cut.length);
        show(frame.time, sink);
        half = null;
        frame.loosen();
    }

    private Result tear(int sense, double turn, java.util.function.Consumer<Result> sink) {
        long shown = System.nanoTime() - PEEK * 3 / 4;
        Frame f = frame;
        int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
        for (int i = 0; i < f.n; i++) {
            first = Math.min(first, cells[3 * i + axis]);
            last = Math.max(last, cells[3 * i + axis]);
        }
        ends = new int[2][];
        int lo = first + 1, hi = last - 1;
        ends[0] = IntStream.range(0, f.n).filter(i -> cells[3 * i + axis] <= lo).toArray();
        ends[1] = IntStream.range(0, f.n).filter(i -> cells[3 * i + axis] >= hi).toArray();
        f.ground = null;
        double[] one = new double[3], two = new double[3], still = new double[3];
        double angle = 0, loose = -1, full = Math.toRadians(turn);
        int steps = 0;
        while (angle < full) {
            double rate = Math.min(1, f.time * 0.48 / HASTE) * HASTE;
            // El eje va de banda a banda.
            int over = axis == 2 ? 0 : 2;
            double way = axis == 2 ? sense : -sense;
            one[over] = -way * rate;
            two[over] = way * rate;
            angle += 2 * rate * f.step;
            f.advance(() -> {
                f.clamp(ends[0], one, axis, Double.NaN, 1);
                f.clamp(ends[1], two, axis, Double.NaN, 1);
            });
            if (++steps % 20 == 0 && sink != null && angle > 0.002 && System.nanoTime() - shown > PEEK) {
                shown = System.nanoTime();
                peek(sink);
            }
            if (steps % 120 != 0) continue;
            f.group();
            if (f.groupOf(ends[0][0]) != f.groupOf(ends[1][0])) {
                loose = f.time;
                break;
            }
        }
        double at = f.time;
        Arrays.fill(f.weight, 0);
        double until = f.time + 0.3;
        double full_ = f.kinetic();
        for (int calm = 1; f.time < until; calm++) {
            // En cuanto deja de moverse no hay mas que esperar.
            if (calm % 60 == 0 && f.kinetic() < 0.004 * full_) break;
            f.advance(() -> {
                double k = 1 - 14 * f.step;
                for (int i = 0; i < f.v.length; i++) {
                    f.v[i] *= k;
                    f.w[i] *= k;
                }
                f.clamp(ends[0], still, axis, 0, 1);
                f.clamp(ends[1], still, axis, 0, 1);
            });
        }
        drawing.join();
        halves();
        Result r = collect();
        r.seconds = at;
        r.angle = Math.toDegrees(angle);
        r.severed = loose >= 0;
        return r;
    }

    /** Reparte los nudos entre las dos mitades. Si aun queda algo que las une, se suelta por donde esta mas rasgado. */
    private void halves() {
        Frame f = frame;
        int[] top = new int[f.n], flag = new int[f.n];
        for (int i = 0; i < f.n; i++) top[i] = i;
        for (int s = 0; s < 2; s++) for (int i : ends[s]) flag[i] = s + 1;
        Integer[] order = new Integer[f.m];
        for (int k = 0; k < f.m; k++) order[k] = k;
        Arrays.sort(order, (a, b) -> Double.compare(f.hurt[a], f.hurt[b]));
        for (int k : order) {
            if (f.cut[k]) continue;
            int a = root(top, f.a[k]), b = root(top, f.b[k]);
            if (a == b) continue;
            if (flag[a] != 0 && flag[b] != 0 && flag[a] != flag[b]) {
                f.cut[k] = true;
                continue;
            }
            top[a] = b;
            if (flag[b] == 0) flag[b] = flag[a];
        }
        // Lo que ha quedado suelto en medio se queda con el lado que tiene mas cerca.
        double[] edge = new double[3];
        int[] seen = new int[3];
        for (int i = 0; i < f.n; i++) {
            int g = flag[root(top, i)];
            edge[g] += cells[3 * i + axis];
            seen[g]++;
        }
        double middle = (edge[1] / Math.max(1, seen[1]) + edge[2] / Math.max(1, seen[2])) / 2;
        double[] sum = new double[f.n];
        int[] many = new int[f.n];
        for (int i = 0; i < f.n; i++) {
            sum[root(top, i)] += cells[3 * i + axis];
            many[root(top, i)]++;
        }
        half = new byte[f.n];
        for (int i = 0; i < f.n; i++) {
            int g = root(top, i);
            half[i] = (byte) (flag[g] != 0 ? flag[g] - 1 : sum[g] / many[g] > middle ? 1 : 0);
        }
        for (int k = 0; k < f.m; k++) if (half[f.a[k]] != half[f.b[k]]) f.cut[k] = true;
        boolean[] fixed = new boolean[f.n];
        for (int[] e : ends) for (int i : e) fixed[i] = true;
        f.settle(half, fixed);
    }

    private static int root(int[] top, int i) {
        while (top[i] != i) i = top[i] = top[top[i]];
        return i;
    }

    /** De que lado queda cada celda: la de los bloques, la suya; lo vacio, el del bloque que tiene mas cerca. */
    private byte[] sides(int[] to) {
        byte[] out = new byte[hull.what.length];
        int[] queue = new int[out.length];
        int head = 0, tail = 0, layer = hull.nx * hull.nz;
        for (int i : solid) if (to[i] > 0) {
            out[to[i] - 1] = (byte) (1 + half[node[i] - 1]);
            queue[tail++] = to[i] - 1;
        }
        int low = Integer.MAX_VALUE, high = 0;
        for (int i : solid) {
            int a = axis == 0 ? i % layer % hull.nx : i % layer / hull.nx;
            low = Math.min(low, a);
            high = Math.max(high, a);
        }
        while (head < tail) {
            int i = queue[head++], y = i / layer, z = i % layer / hull.nx, x = i % layer % hull.nx;
            for (int k = 0; k < 6; k++) {
                int a = x + (k == 0 ? 1 : k == 1 ? -1 : 0), b = y + (k == 2 ? 1 : k == 3 ? -1 : 0), c = z + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a < 0 || b < 0 || c < 0 || a >= hull.nx || b >= hull.ny || c >= hull.nz) continue;
                int along = axis == 0 ? a : c, j = hull.index(a, b, c);
                if (along < low || along > high || out[j] != 0) continue;
                out[j] = out[i];
                queue[tail++] = j;
            }
        }
        return out;
    }

    /**
     * Donde pesa el barco y donde lleva el agua. La chapa sola pesa poco, y menos la de las casetas; lo que falta hasta el peso de verdad son maquinas, calderas, carbon y
     * lastre, y va en el fondo. El agua de dentro empuja el suelo que tiene debajo, y la de fuera, el costado que la aparta.
     */
    private void load(boolean[] sea, double[] heft) {
        double third = low + 0.34 * (deck - low), own = 0, water = 0;
        int bottom = 0, skin = 0, layer = hull.nx * hull.nz;
        double[] mine = new double[solid.length];
        for (int k = 0; k < solid.length; k++) {
            int i = solid[k], y = i / layer, over = 0;
            while (over < 10 && y + over + 1 < hull.ny && hull.what[i + (over + 1) * layer] <= LOOSE) over++;
            // Con algo encima es una sala, llena de agua cuando llega al fondo; sin nada, es el mar.
            boolean room = over > 0 && over < 10 && y + over + 1 < hull.ny;
            // Una chapa que se mueve arrastra siempre algo de agua, este donde este.
            mine[k] = 1.3 + (room ? over : 0);
            water += mine[k];
            own += y > deck ? 0.2 : 0.3;
            if (y <= third) bottom++;
            if (y <= deck && skin(sea, i % layer % hull.nx, y, i % layer / hull.nx)) skin++;
        }
        own *= 9.81 * 0.87;
        double less = Math.min(1, fall.net / Math.max(1e-9, own)), ballast = bottom == 0 ? 0 : Math.max(0, fall.net - own) / bottom, outer = skin == 0 ? 0 : Math.max(0, fall.moving - water) / skin;
        for (int k = 0; k < solid.length; k++) {
            int i = solid[k], y = i / layer, g = node[i] - 1;
            heft[g] += 1000 * (mine[k] + (y <= deck && skin(sea, i % layer % hull.nx, y, i % layer / hull.nx) ? outer : 0));
            base[g] += 1000 * ((y > deck ? 0.2 : 0.3) * 9.81 * 0.87 * less + (y <= third ? ballast : 0));
        }
    }

    /** Lo que ocupa el casco, en metros cubicos: de la quilla a la cubierta, lleno, y lo que hay encima a la tercera parte. */
    public static double bulk(Hull h) {
        int layer = h.nx * h.nz;
        int[] rows = new int[h.ny];
        double sum = 0;
        int count = 0;
        for (int i = 0; i < h.what.length; i++) if (h.what[i] > LOOSE) {
            rows[i / layer]++;
            count++;
        }
        // Un palo o una chimenea no cuentan como altura del casco.
        int seen = 0, top = h.ny - 1;
        for (int y = h.ny - 1; y >= 0 && seen < 0.03 * count; y--) {
            seen += rows[y];
            top = y;
        }
        for (int c = 0; c < layer; c++) {
            int first = -1, last = -1;
            for (int y = 0; y <= top; y++) if (h.what[c + y * layer] > LOOSE) {
                if (first < 0) first = y;
                last = y;
            }
            if (first >= 0) sum += last - first + 1;
        }
        return sum;
    }

    /** Si entre ese bloque y el siguiente hay una costura de remaches: tracas de dos bloques de alto y planchas de nueve de largo, a rompejuntas, las mismas que se ven dibujadas (ver HullModel). */
    private boolean riveted(boolean[] sea, int deck, int x, int y, int z, int axis) {
        byte b = hull.at(x, y, z);
        if (b != STEEL && b != OWN + RIVETED || y > deck || !skin(sea, x, y, z)) return false;
        int along = hull.nx >= hull.nz ? 0 : 2, high = hull.oy + y + 2048, a = (along == 0 ? hull.ox + x : hull.oz + z) & 2047;
        return axis == 1 ? (high & 1) == 1 : axis == along && Math.floorMod(a + 4 * (high >> 1), 9) == 8;
    }

    /** Las chapas de un barco segun lo que mide: un carguero de 50 m lleva chapa de un centimetro, y un transatlantico, de dos y medio. Estimado: 6 mm mas 0,07 por metro. */
    private static final class Plates {
        final Frame.Plate side, bottom, deck, strong, wall, house, plank, pane, weld, weldDeck, twin, alu, aluDeck, grp, grpDeck, carbon, copper, sail, box;

        Plates(double long_) {
            Steel s = Steel.TITANIC;
            double t = Scantling.plate(long_), k = Math.sqrt(t / 0.025), gap = Scantling.gap(long_);
            side = Frame.Plate.stiff(s, t, gap, 0.25 * k, 0.005 * k * k);
            bottom = Frame.Plate.stiff(s, t, gap, 1.2 * k, 0.014 * k * k);
            deck = Frame.Plate.stiff(s, Scantling.INNER * t, gap, 0.22 * k, 0.0035 * k * k);
            // La cubierta resistente, la mas alta del casco, lleva la chapa del costado.
            strong = Frame.Plate.stiff(s, t, gap, 0.22 * k, 0.0035 * k * k);
            wall = Frame.Plate.stiff(s, 0.4 * t, Math.min(gap, 0.75), 0.16 * k, 0.0022 * k * k);
            house = Frame.Plate.stiff(s, 0.32 * t, 0.9, 0.1 * k, 0.0012 * k * k);
            plank = Frame.Plate.stiff(Steel.WOOD, 0.09, 0.6, 0.22, 0.05);
            pane = Frame.Plate.bare(Steel.WOOD, 0.012, 0.9);
            Steel now = Steel.MILD;
            weld = Frame.Plate.stiff(now, 0.8 * t, 0.8, 0.25 * k, 0.0045 * k * k);
            weldDeck = Frame.Plate.stiff(now, 0.55 * t, 0.8, 0.22 * k, 0.0035 * k * k);
            // Un doble fondo son dos chapas separadas un metro, con varengas entre las dos.
            twin = Frame.Plate.stiff(now, 1.6 * t, 0.9, 1.2, 0.02 * k * k);
            alu = Frame.Plate.stiff(Steel.ALUMINIUM, 0.9 * t, 0.4, 0.12 * k, 0.0014 * k * k);
            aluDeck = Frame.Plate.stiff(Steel.ALUMINIUM, 0.6 * t, 0.4, 0.1 * k, 0.001 * k * k);
            grp = Frame.Plate.stiff(Steel.GRP, 0.012 + 0.0002 * long_, 0.6, 0.12, 0.004);
            grpDeck = Frame.Plate.stiff(Steel.GRP, 0.008, 0.5, 0.08, 0.002);
            carbon = Frame.Plate.stiff(Steel.CARBON, 0.008, 0.6, 0.1, 0.002);
            // El cobre solo protege la madera: aguanta la tabla.
            copper = plank;
            sail = Frame.Plate.bare(Steel.WOOD, 0.002, 0.9);
            box = Frame.Plate.stiff(now, 0.0035, 0.28, 0.036, 0.00035);
        }

        Frame.Plate of(Mould m, boolean[] sea, int top, int x, int y, int z) {
            Hull h = m.hull;
            byte b = h.at(x, y, z);
            if (b == GLASS) return pane;
            // En un barco grande, una tabla de cubierta va encima de chapa: solo se cuenta como madera si todo el es de madera.
            if (b == WOOD && m.wooden()) return plank;
            boolean level = (h.solid(x - 1, y, z) || h.solid(x + 1, y, z)) && (h.solid(x, y, z - 1) || h.solid(x, y, z + 1)) && !(h.solid(x, y - 1, z) && h.solid(x, y + 1, z));
            if (b >= OWN) switch (b - OWN) {
                case WELDED -> {
                    return y > top ? house : level && m.skin(sea, x, y, z) && outer(h, sea, x, y - 1, z) ? bottom : level ? weldDeck : weld;
                }
                case BULKHEAD -> {
                    return wall;
                }
                case DOUBLE_BOTTOM -> {
                    return twin;
                }
                case STEEL_DECK -> {
                    return y > top ? house : y == top ? strong : deck;
                }
                case ALUMINIUM -> {
                    return level ? aluDeck : alu;
                }
                case GRP -> {
                    return level ? grpDeck : grp;
                }
                case CARBON -> {
                    return carbon;
                }
                case TIMBER -> {
                    return plank;
                }
                case COPPERED -> {
                    return copper;
                }
                case SAIL -> {
                    return sail;
                }
                case CONTAINER -> {
                    return box;
                }
                default -> {
                }
            }
            boolean flat = level;
            if (y > top) return house;
            if (m.skin(sea, x, y, z)) return flat && !h.solid(x, y - 1, z) && outer(h, sea, x, y - 1, z) ? bottom : side;
            return flat ? y == top ? strong : deck : wall;
        }

        private static boolean outer(Hull h, boolean[] sea, int x, int y, int z) {
            return x < 0 || y < 0 || z < 0 || x >= h.nx || y >= h.ny || z >= h.nz || sea[h.index(x, y, z)];
        }
    }

    private int woody = -1;

    private boolean wooden() {
        if (woody < 0) {
            int w = 0, s = 0;
            for (byte b : hull.what) if (b == WOOD || b == OWN + TIMBER || b == OWN + COPPERED) w++;
            else if (b == STEEL || b == OWN + RIVETED || b == OWN + WELDED) s++;
            woody = w > 1.5 * s ? 1 : 0;
        }
        return woody == 1;
    }

    /** Si es la chapa de fuera. */
    private boolean skin(boolean[] sea, int x, int y, int z) {
        for (int k = 0; k < 6; k++) {
            int a = x + (k == 0 ? 1 : k == 1 ? -1 : 0), b = y + (k == 2 ? 1 : k == 3 ? -1 : 0), c = z + (k == 4 ? 1 : k == 5 ? -1 : 0);
            // Por arriba no cuenta: la cubierta no es el costado.
            if (k == 2) continue;
            if (Plates.outer(hull, sea, a, b, c)) return true;
        }
        return false;
    }

    /** Lo que queda fuera del barco: todo lo vacio a lo que se llega desde el borde. */
    private static boolean[] outside(Hull h) {
        boolean[] out = new boolean[h.what.length];
        int[] todo = new int[h.what.length];
        int head = 0, tail = 0;
        for (int y = 0; y < h.ny; y++) for (int z = 0; z < h.nz; z++) for (int x = 0; x < h.nx; x++) {
            if (x > 0 && y > 0 && z > 0 && x < h.nx - 1 && y < h.ny - 1 && z < h.nz - 1) continue;
            int i = h.index(x, y, z);
            if (h.what[i] > LOOSE || out[i]) continue;
            out[i] = true;
            todo[tail++] = i;
        }
        while (head < tail) {
            int i = todo[head++], y = i / (h.nx * h.nz), r = i % (h.nx * h.nz), z = r / h.nx, x = r % h.nx;
            for (int k = 0; k < 6; k++) {
                int a = x + (k == 0 ? 1 : k == 1 ? -1 : 0), b = y + (k == 2 ? 1 : k == 3 ? -1 : 0), c = z + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a < 0 || b < 0 || c < 0 || a >= h.nx || b >= h.ny || c >= h.nz) continue;
                int j = h.index(a, b, c);
                if (out[j] || h.what[j] > LOOSE) continue;
                out[j] = true;
                todo[tail++] = j;
            }
        }
        return out;
    }

    /** Hasta que altura llega el casco: por encima solo hay casetas, que son de chapa fina. Lo mas alto que todavia ocupa casi todo el largo. */
    private int deck(int low, int high) {
        return deck(hull, low, high);
    }

    /**
     * Donde esta, a lo largo del barco, el centro de lo que pesa bajo el agua. En el juego cada bloque pesa lo suyo por su material, pero en un barco la chapa del casco es tres veces mas gruesa que
     * la de las casetas, la madera no pesa nada en el mar, y calderas y maquinas son macizas. Los repartos son estimados. Devuelve NaN si no hay nada que pese.
     */
    public static double heavy(Hull h, boolean alongX) {
        int low = h.ny, high = -1, layer = h.nx * h.nz;
        for (int i = 0; i < h.what.length; i++) if (h.what[i] > LOOSE) {
            low = Math.min(low, i / layer);
            high = i / layer;
        }
        if (high < 0) return Double.NaN;
        int deck = deck(h, low, high);
        double all = 0, sum = 0;
        for (int i = 0; i < h.what.length; i++) {
            int kind = h.what[i];
            if (kind <= LOOSE || kind == GLASS) continue;
            int role = kind - OWN;
            boolean wood = kind == WOOD || role == TIMBER;
            double w = wood ? 0.05 : i / layer > deck ? 0.35 : kind == STEEL ? 1 : role == RIVETED || role == WELDED ? 1.3 : role == DOUBLE_BOTTOM ? 1.2 : role == ALUMINIUM || role == GRP || role == CARBON ? 0.4 : role == SAIL || role == CONTAINER ? 0.2 : 0.8;
            all += w;
            sum += w * (0.5 + (alongX ? i % layer % h.nx : i % layer / h.nx));
        }
        return all > 0 ? sum / all : Double.NaN;
    }

    private static int deck(Hull hull, int low, int high) {
        int[] rows = new int[hull.ny];
        boolean alongX = hull.nx >= hull.nz;
        int n = alongX ? hull.nx : hull.nz, most = 0;
        for (int y = low; y <= high; y++) {
            for (int a = 0; a < n; a++) {
                boolean any = false;
                for (int c = 0; c < (alongX ? hull.nz : hull.nx) && !any; c++) any = alongX ? hull.solid(a, y, c) : hull.solid(c, y, a);
                if (any) rows[y]++;
            }
            most = Math.max(most, rows[y]);
        }
        int top = low;
        for (int y = low; y <= high; y++) if (rows[y] > 0.86 * most) top = y;
        return top;
    }

    /** Filas de puntales entre cubierta y cubierta, uno cada cuatro metros. El que construye el barco no los pone; el armador, siempre. */
    private void props(int deck) {
        if (wooden()) frame.postHold = 0.4e6;
        for (int z = 2; z < hull.nz; z += 4) for (int x = 2; x < hull.nx; x += 4) {
            int last = -1;
            for (int y = 0; y <= Math.min(deck + 1, hull.ny - 1); y++) {
                int i = node[hull.index(x, y, z)];
                if (i == 0) continue;
                int l = last < 0 ? 0 : node[hull.index(x, last, z)];
                if (last >= 0 && y - last > 1 && y - last <= 14 && l != i) frame.prop(l - 1, i - 1);
                last = y;
            }
        }
    }

    // ---------------------------------------------------------------- el golpe

    /** Lo calcula entero. most, los segundos de golpe que como mucho se miran. */
    public Result run(double most) {
        return run(most, null, new double[0]);
    }

    /** Lo mismo, contando por el camino como va quedando: a tantos segundos de tocar el fondo, a sink, que puede ser null. */
    public Result run(double most, java.util.function.Consumer<Result> sink, double[] stops) {
        try (Gang gang = new Gang(helpers)) {
            frame.gang = gang;
            return strike(most, sink, stops);
        } finally {
            frame.gang = null;
        }
    }

    /** Cuantos hilos ayudan al que calcula. */
    public int helpers = Math.max(0, Math.min(3, Runtime.getRuntime().availableProcessors() / 2 - 1));

    private Result strike(double most, java.util.function.Consumer<Result> sink, double[] stops) {
        Frame f = frame;
        double first = Math.max(1, f.kinetic()), top = first, touched = -1;
        int steps = 0, stage = 0;
        double noted = -1;
        int[] poles = f.poles();
        while (f.time < most && !stop) {
            if (f.time >= noted + 0.05) {
                noted = f.time;
                note();
            }
            f.advance();
            if (++steps % 16 != 0) continue;
            // Un palo de ocho decimetros de grueso bajando por el agua: es lo que tumbo el del Titanic hacia atras, contra el puente, porque se hundia de proa.
            f.stream(poles, 0.5 * 1025 * 1.1 * 0.8 * f.size);
            for (int i = 0; i < f.n; i++) {
                double v = -(f.v[3 * i] * f.sky[0] + f.v[3 * i + 1] * f.sky[1] + f.v[3 * i + 2] * f.sky[2]);
                f.weight[i] = base[i] * (1 - Math.max(-3, Math.min(3, v * Math.abs(v) / (fall.terminal * fall.terminal))));
            }
            if (touched >= 0 && sink != null && stage < stops.length && f.time >= touched + stops[stage]) {
                if (wild(first)) break;
                stage++;
                if (drawn) look(f.time - touched, sink);
                else {
                    Result r = collect();
                    r.since = r.seconds = f.time - touched;
                    r.last = false;
                    sink.accept(r);
                }
            }
            if (steps % 160 != 0) continue;
            double e = f.kinetic();
            if (wild(first)) break;
            top = Math.max(top, e);
            if (touched < 0 && f.spentAll() > 0) touchedAt = touched = f.time;
            if (touched >= 0 && f.time > touched + 1.2 && e < 0.01 * top) break;
        }
        // Lo que ya no sirve no se acaba: esos nucleos hacen falta para el que si.
        if (stop) return null;
        if (wild = wild(first)) {
            drawing.join();
            return null;
        }
        double at = f.time;
        // Se le quita el peso: vuelve lo que era solo elastico, y queda lo doblado para siempre.
        Arrays.fill(f.weight, 0);
        Arrays.fill(f.load, 0);
        f.ground = null;
        double until = f.time + 0.35;
        while (f.time < until) {
            if (stop) return null;
            f.advance(() -> {
                double k = 1 - 14 * f.step;
                for (int i = 0; i < f.v.length; i++) {
                    f.v[i] *= k;
                    f.w[i] *= k;
                }
            });
        }
        drawing.join();
        Result r = collect();
        note();
        if (touched < 0) touchedAt = 0;
        r.seconds = at;
        r.since = f.time - Math.max(0, touched);
        return r;
    }

    /**
     * Por donde va el barco en conjunto mientras dura el golpe: cada veinteavo de segundo, el instante, su giro y lo que se ha movido, respecto a como estaba al empezar.
     * La forma de cada etapa se cuenta desde aqui: quien coloque el barco en otro sitio dejara media popa en el aire.
     */
    private final java.util.List<double[]> track = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    /** Cuando toca el fondo, en segundos desde que empieza la cuenta; NaN mientras no ha tocado. */
    private volatile double touchedAt = Double.NaN;

    public double touchedAt() {
        return touchedAt;
    }

    /** Hasta que instante se sabe ya por donde va. */
    public double known() {
        synchronized (track) {
            return track.isEmpty() ? 0 : track.getLast()[0];
        }
    }

    private void note() {
        double[] w = frame.rigid();
        double bx = ax + w[12], by = ay + w[13], bz = az + w[14];
        track.add(new double[]{frame.time, w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7], w[8], w[9] + ax - w[0] * bx - w[1] * by - w[2] * bz, w[10] + ay - w[3] * bx - w[4] * by - w[5] * bz, w[11] + az - w[6] * bx - w[7] * by - w[8] * bz});
    }

    /** Los dos apuntes entre los que cae ese instante: tiempo, matriz por filas y lo que se mueve. Un punto x de la rejilla ha ido a matriz * x + eso. Null si aun no hay ninguno. */
    public double[][] around(double time) {
        synchronized (track) {
            if (track.isEmpty()) return null;
            int lo = 0, hi = track.size() - 1;
            while (lo < hi) {
                int m = (lo + hi) / 2;
                if (track.get(m)[0] < time) lo = m + 1;
                else hi = m;
            }
            return new double[][]{track.get(Math.max(0, lo - 1)), track.get(lo)};
        }
    }

    /** Para dejarlo a medias: ya no hace falta. */
    public volatile boolean stop;

    /** Donde quedo cada celda la ultima vez que se conto: indice mas uno, o -1 si se perdio. */
    private int[] told;

    /** Un trozo suelto de menos bloques que estos ya no es parte del pecio: es chatarra a su alrededor. */
    private static final int SCRAP = 30;
    /** Y al partirse, todo lo que no siga unido a una de las dos mitades se va al fondo, salvo que sea un pedazo de barco entero. */
    private static final int ADRIFT = 400;

    /** Lo que se han movido las esquinas de cada bloque macizo, para las pruebas. */
    float[] shape;

    /** Lo que se han movido las ocho esquinas de cada bloque macizo. */
    private float[] corners() {
        return spread(nodes());
    }

    /** Lo que se ha movido cada esquina de cada pieza del armazon. */
    private float[] nodes() {
        Frame f = frame;
        float[] all = new float[24 * f.n], one = new float[24];
        double[][] kept = f.straight();
        for (int i = 0; i < f.n; i++) {
            f.corners(i, one);
            System.arraycopy(one, 0, all, 24 * i, 24);
        }
        f.restore(kept);
        return all;
    }

    /** Y de ahi, lo que se ha movido cada esquina de cada bloque. */
    private float[] spread(float[] all) {
        int layer = hull.nx * hull.nz;
        float[] corners = new float[24 * solid.length];
        java.util.stream.IntStream.range(0, 64).parallel().forEach(part -> {
        for (int k = (int) ((long) solid.length * part / 64), until = (int) ((long) solid.length * (part + 1) / 64); k < until; k++) {
            int i = solid[k], g = node[i] - 1;
            if (grain == 1) System.arraycopy(all, 24 * g, corners, 24 * k, 24);
            else {
                // Un bloque dentro de su grupo: sus esquinas, entre las del grupo.
                int x = i % layer % hull.nx - ax, y = i / layer - ay, z = i % layer / hull.nx - az;
                double fx = x % grain, fy = y % grain, fz = z % grain;
                for (int c = 0; c < 8; c++) {
                    double u = (fx + (c & 1)) / grain, v = (fy + (c >> 1 & 1)) / grain, w = (fz + (c >> 2)) / grain;
                    for (int d = 0; d < 3; d++) {
                        double sum = 0;
                        for (int e = 0; e < 8; e++) sum += ((e & 1) == 0 ? 1 - u : u) * ((e & 2) == 0 ? 1 - v : v) * ((e & 4) == 0 ? 1 - w : w) * all[24 * g + 3 * e + d];
                        corners[24 * k + 3 * c + d] = (float) sum;
                    }
                }
            }
        }
        });
        return corners;
    }

    /** Si las etapas de por medio solo cambian el dibujo, y los bloques se mueven una vez, al final. */
    public boolean drawn;

    /** Como va quedando, sin mover ningun bloque de su celda. */
    private void look(double since, java.util.function.Consumer<Result> sink) {
        Frame f = frame;
        f.settle();
        show(since, sink);
    }

    private void show(double since, java.util.function.Consumer<Result> sink) {
        Frame f = frame;
        Result r = new Result();
        r.since = r.seconds = since;
        r.last = false;
        r.work = f.spentAll();
        r.bonds = f.m;
        r.nodes = f.n;
        for (boolean c : f.cut) if (c) r.cuts++;
        float[] all = nodes();
        // El golpe sigue mientras otro prepara el dibujo: parado cada vez, se iba en eso una cuarta parte del tiempo.
        Runnable rest = () -> {
            int[] to = new int[hull.what.length];
            boolean[] taken = new boolean[to.length];
            for (int i = 0; i < to.length; i++) if (hull.what[i] > LOOSE) {
                taken[i] = true;
                to[i] = i + 1;
            }
            float[] now = spread(all);
            double[][] stances = stances(now, orders());
            for (int i = 0; i < to.length; i++) if (whole(i) >= 0) {
                taken[i] = true;
                to[i] = i + 1;
            }
            follow(to, taken);
            cast(r, to, now, true, stances);
            r.casts.parallelStream().forEach(Strain.Cast::press);
            sink.accept(r);
        };
        // Lo que cuelga de otra pieza se mira en el armazon, y ese no puede moverse mientras.
        if (poles()) {
            drawing.join();
            rest.run();
        } else drawing = drawing.thenRunAsync(rest);
    }

    private java.util.concurrent.CompletableFuture<Void> drawing = java.util.concurrent.CompletableFuture.completedFuture(null);

    /** Reparte los bloques por celdas y saca el dibujo. */
    Result collect() {
        Frame f = frame;
        Result r = new Result();
        if (half == null) {
            double[] whole = f.settle();
            r.lean = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, whole[4]))));
        }
        r.work = f.spentAll();
        r.bonds = f.m;
        r.nodes = f.n;
        for (boolean c : f.cut) if (c) r.cuts++;
        int main = f.group();
        int[] size = new int[f.n + 2];
        for (int i : solid) size[f.groupOf(node[i] - 1)]++;
        if (ends != null) for (int[] e : ends) for (int i : e) size[f.groupOf(i)] = ADRIFT;
        for (int s : size) if (s > 0) r.pieces++;
        int total = hull.what.length, layer = hull.nx * hull.nz;
        // Donde acaba cada celda de antes: indice nuevo mas uno, o -1 si se pierde.
        int[] to = new int[total];
        boolean[] taken = new boolean[total];
        // Lo que no entra en la cuenta sigue en su sitio.
        for (int i = 0; i < total; i++) taken[i] = hull.what[i] > LOOSE && node[i] == 0;
        float[] corners = soothe(corners());
        shape = corners;
        for (int pass = 0; pass < 2; pass++) for (int k = 0; k < solid.length; k++) {
            int from = solid[k], g = node[from] - 1;
            if (told != null && told[from] < 0) to[from] = -1;
            if (to[from] != 0) continue;
            double dx = 0, dy = 0, dz = 0;
            for (int c = 0; c < 8; c++) {
                dx += corners[24 * k + 3 * c] / 8;
                dy += corners[24 * k + 3 * c + 1] / 8;
                dz += corners[24 * k + 3 * c + 2] / 8;
            }
            if (!(Math.abs(dx) + Math.abs(dy) + Math.abs(dz) < 300) || f.groupOf(g) != main && size[f.groupOf(g)] < (half != null ? ADRIFT : SCRAP)) {
                to[from] = -1;
                continue;
            }
            int sx = step(dx), sy = step(dy), sz = step(dz), x0 = from % layer % hull.nx, y0 = from / layer, z0 = from % layer / hull.nx;
            boolean still = sx == 0 && sy == 0 && sz == 0;
            // Primero se quedan con su sitio los que no se han movido.
            if (still != (pass == 0)) continue;
            int best = -1;
            double near = 9;
            for (int c = 0; c < 28; c++) {
                int vx = sx + (c == 0 ? 0 : (c - 1) % 3 - 1), vy = sy + (c == 0 ? 0 : (c - 1) / 3 % 3 - 1), vz = sz + (c == 0 ? 0 : (c - 1) / 9 - 1);
                int x = x0 + vx, y = y0 + vy, z = z0 + vz;
                // Una celda de margen: la rejilla del barco la necesita libre.
                if (x < 1 || y < 1 || z < 1 || x >= hull.nx - 1 || y >= hull.ny - 1 || z >= hull.nz - 1) continue;
                int j = hull.index(x, y, z);
                if (taken[j]) continue;
                double off = Math.max(Math.abs(dx - vx), Math.max(Math.abs(dy - vy), Math.abs(dz - vz)));
                if (off < near - 1e-9) {
                    near = off;
                    best = j;
                }
                if (c == 0) break;
            }
            // Los que no caben donde han caido, o quedarian dibujados demasiado lejos de su celda, se pierden: van al fondo como chatarra.
            if (best < 0 || near > 1.3) {
                to[from] = -1;
                continue;
            }
            to[from] = best + 1;
            taken[best] = true;
        }
        double[][] stances = stances(corners, orders());
        shift(to, taken, stances);
        follow(to, taken);
        if (half != null) r.sides = sides(to);
        cast(r, to, corners, false, stances);
        r.casts.parallelStream().forEach(Strain.Cast::press);
        // Lo rajado que ha quedado cada uno, para que se vean las grietas y entre el agua.
        float[] worst = new float[f.n];
        for (int k = 0; k < f.m; k++) {
            float h = f.cut[k] ? 1 : (float) f.hurt[k];
            worst[f.a[k]] = Math.max(worst[f.a[k]], h);
            worst[f.b[k]] = Math.max(worst[f.b[k]], h);
        }
        int[] at = new int[solid.length];
        float[] bad = new float[solid.length];
        int n = 0, gone = 0;
        for (int i : solid) if (to[i] > 0 && worst[node[i] - 1] >= 0.35f) {
            at[n] = to[i] - 1;
            bad[n++] = worst[node[i] - 1];
        }
        r.hurtAt = Arrays.copyOf(at, n);
        r.hurt = Arrays.copyOf(bad, n);
        int[] lost = new int[total];
        for (int i = 0; i < total; i++) {
            int was = told == null ? i + 1 : told[i];
            if (hull.what[i] == AIR || was < 0 || to[i] == 0) continue;
            if (to[i] < 0) lost[gone++] = was - 1;
            else if (to[i] != was) r.moves.add(new Move(was - 1, to[i] - 1));
        }
        r.lost = Arrays.copyOf(lost, gone);
        if (half == null) islands(r, to);
        told = to;
        return r;
    }

    private boolean rides(int i) {
        return hull.rides != null && hull.rides[i] > 0;
    }

    private boolean poles() {
        if (hull.rides == null) return false;
        for (int v : hull.rides) if (v > 0) return true;
        return false;
    }

    /** De que pieza entera es esa celda (una chimenea en pie), o -1. */
    private int whole(int i) {
        return hull.rides != null && hull.rides[i] < 0 ? -hull.rides[i] - 1 : -1;
    }

    /**
     * Como se mueve cada pieza entera: lo que se mueve su base, lo que se inclina en x y en z, y el centro de la base. Sale de la media de toda la cubierta que pisa, asi que un bloque que
     * salte por su cuenta no se la lleva. null si no pisa nada que se mueva.
     */
    private double[][] stances(float[] corners, int[] order) {
        if (hull.feet == null) return new double[0][];
        int layer = hull.nx * hull.nz;
        double[][] out = new double[hull.feet.length][];
        for (int g = 0; g < out.length; g++) {
            int[] feet = hull.feet[g];
            double cx = 0, cy = 0, cz = 0;
            for (int i : feet) {
                cx += (i % layer % hull.nx + 0.5) / feet.length;
                cy += (i / layer + 1.0) / feet.length;
                cz += (i % layer / hull.nx + 0.5) / feet.length;
            }
            double[] d = new double[3];
            double n = 0, xx = 0.5, zz = 0.5, xy = 0, zy = 0;
            boolean any = false;
            for (int i : feet) {
                double[] m = new double[3];
                if (order[i] > 0) {
                    for (int k = 0; k < 24; k++) m[k % 3] += corners[24 * (order[i] - 1) + k] / 8;
                    // Lo que ha salido volando no cuenta.
                    if (!(Math.abs(m[0]) + Math.abs(m[1]) + Math.abs(m[2]) < 4)) continue;
                    any = true;
                }
                double rx = i % layer % hull.nx + 0.5 - cx, rz = i % layer / hull.nx + 0.5 - cz;
                n++;
                for (int k = 0; k < 3; k++) d[k] += m[k];
                xx += rx * rx;
                zz += rz * rz;
                xy += rx * m[1];
                zy += rz * m[1];
            }
            if (!any) continue;
            out[g] = new double[]{d[0] / n, d[1] / n, d[2] / n, Math.max(-0.35, Math.min(0.35, xy / xx)), Math.max(-0.35, Math.min(0.35, zy / zz)), cx, cy, cz};
        }
        return out;
    }

    /** Las esquinas de una celda de una pieza entera. */
    private static void stand(double[] s, int x, int y, int z, float[] out) {
        for (int c = 0; c < 8; c++) {
            double rx = x + (c & 1) - s[5], ry = y + (c >> 1 & 1) - s[6], rz = z + (c >> 2) - s[7];
            out[3 * c] = (float) (s[0] - s[3] * ry);
            out[3 * c + 1] = (float) (s[1] + s[3] * rx + s[4] * rz);
            out[3 * c + 2] = (float) (s[2] - s[4] * ry);
        }
    }

    /** Las piezas enteras cambian de celda todas a una, los bloques justos: una chimenea no se corta en rodajas. */
    private void shift(int[] to, boolean[] taken, double[][] stances) {
        if (stances.length == 0) return;
        int layer = hull.nx * hull.nz;
        int[][] by = new int[stances.length][];
        int[] least = new int[stances.length];
        Arrays.fill(least, Integer.MAX_VALUE);
        for (int t = 0; t < 5; t++) {
            int[] bad = new int[stances.length];
            for (int i = 0; i < to.length; i++) {
                int g = whole(i);
                if (g < 0 || least[g] == 0) continue;
                int j = moved(i, way(stances[g], t), layer);
                if (j < 0 || taken[j]) bad[g]++;
            }
            for (int g = 0; g < bad.length; g++) if (bad[g] < least[g]) {
                least[g] = bad[g];
                by[g] = way(stances[g], t);
            }
        }
        for (int i = 0; i < to.length; i++) {
            int g = whole(i);
            if (g < 0) continue;
            if (told != null && told[i] < 0) {
                to[i] = -1;
                continue;
            }
            int j = moved(i, by[g], layer);
            to[i] = j < 0 || taken[j] ? -1 : j + 1;
            if (to[i] > 0) taken[j] = true;
        }
    }

    /** Lo que se prueba: lo que toca, y si no cabe, un poco mas arriba o mas abajo. */
    private static int[] way(double[] s, int t) {
        if (s == null) return new int[]{0, t == 0 ? 0 : t < 3 ? t : 2 - t, 0};
        return new int[]{step(s[0]), step(s[1]) + (t == 0 ? 0 : t < 3 ? t : 2 - t), step(s[2])};
    }

    private int moved(int i, int[] by, int layer) {
        int x = i % layer % hull.nx + by[0], y = i / layer + by[1], z = i % layer / hull.nx + by[2];
        return x < 1 || y < 1 || z < 1 || x >= hull.nx - 1 || y >= hull.ny - 1 || z >= hull.nz - 1 ? -1 : hull.index(x, y, z);
    }

    private int[] orders() {
        int[] order = new int[hull.what.length];
        for (int k = 0; k < solid.length; k++) order[solid[k]] = k + 1;
        return order;
    }

    /** Las esquinas de una celda que va unida a otra como una sola pieza. */
    private void carried(int i, float[] out) {
        int layer = hull.nx * hull.nz, x = i % layer % hull.nx - ax, y = i / layer - ay, z = i % layer / hull.nx - az, g = node[hull.rides[i] - 1] - 1;
        double[] p = new double[3];
        for (int c = 0; c < 8; c++) {
            frame.carry(g, (double) (x + (c & 1)) / grain - frame.cx[g], (double) (y + (c >> 1 & 1)) / grain - frame.cy[g], (double) (z + (c >> 2)) / grain - frame.cz[g], p);
            for (int d = 0; d < 3; d++) out[3 * c + d] = (float) p[d];
        }
    }

    /** Cuantos han quedado sin tocar a los suyos, o muy lejos de donde se ven. */
    private int apart;
    /** Donde han acabado ya las de este mismo reparto. */
    private boolean[] landed;

    private boolean beside(int x, int y, int z) {
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++)
            if (dx * dy * dz == 0 && x + dx >= 0 && y + dy >= 0 && z + dz >= 0 && x + dx < hull.nx && y + dy < hull.ny && z + dz < hull.nz && landed[hull.index(x + dx, y + dy, z + dz)]) return true;
        return false;
    }

    /** En que celda acaba una de esas: la libre mas cercana a donde ha caido, mejor si toca a otra de su palo, mas uno; o -1. */
    private int land(int i, boolean[] taken) {
        float[] mine = new float[24];
        carried(i, mine);
        double[] mean = new double[3];
        for (int k = 0; k < 24; k++) mean[k % 3] += mine[k] / 8;
        if (!(Math.abs(mean[0]) + Math.abs(mean[1]) + Math.abs(mean[2]) < 300)) return -1;
        int layer = hull.nx * hull.nz, x0 = i % layer % hull.nx, y0 = i / layer, z0 = i % layer / hull.nx, best = -1;
        double near = 2.6;
        for (int c = 0; c < 27; c++) {
            int vx = step(mean[0]) + c % 3 - 1, vy = step(mean[1]) + c / 3 % 3 - 1, vz = step(mean[2]) + c / 9 - 1, x = x0 + vx, y = y0 + vy, z = z0 + vz;
            if (x < 1 || y < 1 || z < 1 || x >= hull.nx - 1 || y >= hull.ny - 1 || z >= hull.nz - 1 || taken[hull.index(x, y, z)]) continue;
            double off = Math.max(Math.abs(mean[0] - vx), Math.max(Math.abs(mean[1] - vy), Math.abs(mean[2] - vz)));
            if (off > 1.7) continue;
            if (!beside(x, y, z)) off += 1;
            if (off >= near) continue;
            near = off;
            best = hull.index(x, y, z);
        }
        if (best >= 0) {
            if (near >= 1) apart++;
            taken[best] = landed[best] = true;
        }
        return best < 0 ? -1 : best + 1;
    }

    private static int leash(double d) {
        return !(Math.abs(d) < 1e6) ? 0 : (int) Math.round(Math.max(-Strain.Cast.LEASH, Math.min(Strain.Cast.LEASH, d)));
    }

    /** Que trozos del barco no se tocan con el grande, contando tambien las esquinas de canto, como hace el juego. */
    private void islands(Result r, int[] to) {
        int layer = hull.nx * hull.nz;
        boolean[] left = new boolean[to.length];
        for (int i = 0; i < to.length; i++) if (hull.what[i] != AIR) {
            if (to[i] > 0) left[to[i] - 1] = true;
            else if (to[i] == 0) left[i] = true;
        }
        for (int i = 0; i < to.length; i++) if (rides(i)) {
            r.riders++;
            if (to[i] <= 0) r.unseated++;
        }
        r.apart = apart;
        // Un palo tumbado va unido por su pie, aunque sus celdas no lleguen a tocarse.
        for (int i = 0; i < to.length; i++) if (to[i] > 0 && (rides(i) || whole(i) >= 0)) left[to[i] - 1] = false;
        int[] todo = new int[to.length];
        int big = -1, most = 0;
        for (int s = 0; s < left.length; s++) {
            if (!left[s]) continue;
            int head = 0, tail = 0;
            todo[tail++] = s;
            left[s] = false;
            while (head < tail) {
                int i = todo[head++], y = i / layer, z = i % layer / hull.nx, x = i % layer % hull.nx;
                for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    if (dx * dy * dz != 0 || x + dx < 0 || y + dy < 0 || z + dz < 0 || x + dx >= hull.nx || y + dy >= hull.ny || z + dz >= hull.nz) continue;
                    int j = hull.index(x + dx, y + dy, z + dz);
                    if (!left[j]) continue;
                    left[j] = false;
                    todo[tail++] = j;
                }
            }
            r.islands.add(Arrays.copyOf(todo, tail));
            if (tail > most) {
                most = tail;
                big = r.islands.size() - 1;
            }
        }
        if (big >= 0) r.islands.remove(big);
    }

    /** Un bloque no cambia de celda hasta que se ha movido claramente mas de media. */
    private static int step(double d) {
        return Math.abs(d) < 0.7 ? 0 : (int) Math.round(d);
    }

    /** De que bloque cuelga cada cosa suelta: el puesto de su bloque en la lista, mas uno. */
    private int[] host;

    /** Las antorchas, los cofres y las alfombras se van con el bloque en el que estaban. */
    private void follow(int[] to, boolean[] taken) {
        host = new int[to.length];
        int[] order = new int[to.length];
        for (int k = 0; k < solid.length; k++) order[solid[k]] = k + 1;
        landed = new boolean[to.length];
        if (hull.rides != null) for (int i = 0; i < to.length; i++) if (hull.rides[i] > 0 && hull.what[i] == LOOSE) host[i] = order[hull.rides[i] - 1];
        for (int turn = 0; turn < 2; turn++) for (int y = 0; y < hull.ny; y++) for (int z = 0; z < hull.nz; z++) for (int x = 0; x < hull.nx; x++) {
            int i = hull.index(x, y, z);
            if (hull.what[i] != LOOSE || host[i] != 0 || whole(i) >= 0) continue;
            for (int k = 0; k < 6 && host[i] == 0; k++) {
                int a = x + (k == 2 ? 1 : k == 3 ? -1 : 0), b = y + (k == 0 ? -1 : k == 1 ? 1 : 0), c = z + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a < 0 || b < 0 || c < 0 || a >= hull.nx || b >= hull.ny || c >= hull.nz) continue;
                int j = hull.index(a, b, c);
                if (order[j] > 0) host[i] = order[j];
                else if (turn == 1 && host[j] > 0) host[i] = host[j];
            }
        }
        seat(to, taken);
        for (int i = 0; i < to.length; i++) {
            if (hull.what[i] != LOOSE || whole(i) >= 0 || host[i] > 0 && rides(i)) continue;
            if (told != null && told[i] < 0) {
                to[i] = -1;
                continue;
            }
            if (host[i] == 0) {
                to[i] = taken[i] ? -1 : i + 1;
                taken[i] = true;
                continue;
            }
            int old = solid[host[i] - 1], t = to[old];
            if (t <= 0) {
                to[i] = -1;
                continue;
            }
            int layer = hull.nx * hull.nz, tx = (t - 1) % layer % hull.nx + i % layer % hull.nx - old % layer % hull.nx, ty = (t - 1) / layer + i / layer - old / layer, tz = (t - 1) % layer / hull.nx + i % layer / hull.nx - old % layer / hull.nx;
            if (tx < 1 || ty < 1 || tz < 1 || tx >= hull.nx - 1 || ty >= hull.ny - 1 || tz >= hull.nz - 1 || taken[hull.index(tx, ty, tz)]) {
                to[i] = -1;
                continue;
            }
            int j = hull.index(tx, ty, tz);
            to[i] = j + 1;
            taken[j] = true;
        }
    }

    /**
     * Los palos tumbados, desde el pie hasta la punta: cada bloque busca sitio pegado al anterior. Si quedara un hueco en medio, el juego creeria que son varias piezas sueltas y el palo
     * se desharia.
     */
    private void seat(int[] to, boolean[] taken) {
        if (hull.rides == null) return;
        apart = 0;
        int layer = hull.nx * hull.nz;
        java.util.List<Integer> all = new java.util.ArrayList<>();
        for (int i = 0; i < to.length; i++) if (hull.what[i] == LOOSE && host[i] > 0 && rides(i)) all.add(i);
        double[] far = new double[all.size()];
        Integer[] turn = new Integer[far.length];
        for (int k = 0; k < far.length; k++) {
            int i = all.get(k), f = hull.rides[i] - 1;
            turn[k] = k;
            far[k] = Math.sqrt(Math.pow(i % layer % hull.nx - f % layer % hull.nx, 2) + Math.pow(i / layer - f / layer, 2) + Math.pow(i % layer / hull.nx - f % layer / hull.nx, 2));
            if (to[f] > 0) landed[to[f] - 1] = true;
        }
        Arrays.sort(turn, java.util.Comparator.comparingDouble(k -> far[k]));
        for (int k : turn) {
            int i = all.get(k);
            to[i] = told != null && told[i] < 0 || to[hull.rides[i] - 1] <= 0 ? -1 : land(i, taken);
        }
    }

    /** Lo que queda de grueso en el mismo borde de un desgarro, en bloques, y a cuantos bloques de el ya esta entero. */
    private static final float EDGE = 0.10f;
    private static final int TAPER = 3;

    /**
     * Una chapa rasgada es una hoja, no una fila de ladrillos: cerca del desgarro cada bloque se afina hasta quedarse en casi nada, por dentro en el costado y por debajo en las
     * cubiertas, para que la cara que se ve siga entera; y el borde no queda recto, sino a dentelladas. Devuelve las esquinas ya afinadas.
     */
    private float[] sharpen(float[] corners, int[] to, int[] order) {
        int nx = hull.nx, ny = hull.ny, nz = hull.nz, layer = nx * nz, px = nx + 1, pz = nz + 1, floor = px * pz;
        int[] step = {1, layer, nx};
        byte[] normal = new byte[solid.length], torn = new byte[solid.length];
        // Lo lejos que queda cada esquina de la rejilla del desgarro mas cercano, contando por la chapa.
        byte[] off = new byte[floor * (ny + 1)];
        Arrays.fill(off, (byte) TAPER);
        boolean any = false;
        for (int k = 0; k < solid.length; k++) {
            int i = solid[k], best = 9, axis = 1;
            for (int a : new int[]{1, 0, 2}) {
                int near = 0;
                // Hasta dos mas alla: donde una cubierta se une al costado manda el costado, que por fuera se acaba.
                for (int w = -2; w <= 2; w++) {
                    if (w == 0) continue;
                    int j = i + w * step[a];
                    if (j >= 0 && j < hull.what.length && hull.what[j] > LOOSE) near++;
                }
                if (near < best) {
                    best = near;
                    axis = a;
                }
            }
            normal[k] = (byte) (best == 2 ? 3 : axis);
            for (int a = 0; a < 3; a++) for (int w = 0; w < 2; w++) {
                int j = i + (w == 0 ? -step[a] : step[a]);
                if (a == normal[k] || j < 0 || j >= hull.what.length || hull.what[j] <= LOOSE || node[j] == 0) continue;
                if (to[j] > 0 && !parted(node[i] - 1, node[j] - 1, a, w == 1)) continue;
                torn[k] |= (byte) (1 << 2 * a + w);
            }
            if (torn[k] == 0 || normal[k] == 3) continue;
            any = true;
            for (int c = 0; c < 8; c++) if (edge(torn[k], c)) off[knot(i, c, nx, layer, px, floor)] = 0;
        }
        if (!any) return corners;
        for (int turn = 1; turn < TAPER; turn++) for (int k = 0; k < solid.length; k++) {
            int i = solid[k];
            if (normal[k] == 3) continue;
            for (int c = 0; c < 8; c++) {
                int from = off[knot(i, c, nx, layer, px, floor)];
                if (from >= turn) continue;
                for (int a = 0; a < 3; a++) {
                    if (a == normal[k]) continue;
                    int there = knot(i, c ^ 1 << a, nx, layer, px, floor);
                    if (off[there] > from + 1) off[there] = (byte) (from + 1);
                }
            }
        }
        float[] out = corners.clone();
        double middle = nx / 2.0, half = nz / 2.0;
        for (int k = 0; k < solid.length; k++) {
            int a = normal[k], i = solid[k], x = i % layer % nx, z = i % layer / nx;
            if (a == 3) continue;
            // Que cara se queda donde esta: la de arriba en una cubierta, la de fuera en un costado.
            int keep = a == 1 || (a == 0 ? x >= middle : z >= half) ? 1 : 0;
            for (int c = 0; c < 8; c++) {
                int at = knot(i, c, nx, layer, px, floor), d = off[at];
                if (d >= TAPER) continue;
                int o = 24 * k + 3 * c;
                if ((c >> a & 1) != keep) {
                    float part = EDGE + (1 - EDGE) * d / TAPER;
                    int q = 24 * k + 3 * (c ^ 1 << a), sign = keep == 1 ? 1 : -1;
                    for (int e = 0; e < 3; e++) {
                        float across = corners[q + e] - corners[o + e] + (e == a ? sign : 0);
                        out[o + e] = corners[q + e] + (e == a ? sign : 0) - part * across;
                    }
                }
                if (d > 0) continue;
                // A dentelladas: cada esquina del borde se queda corta lo que le toque. La comparten los bloques de su mismo lado.
                for (int e = 0; e < 3; e++) {
                    int w = c >> e & 1;
                    if (e == a || (torn[k] >> 2 * e + w & 1) == 0) continue;
                    int h = (at - (c >> a & 1) * (a == 0 ? 1 : a == 1 ? floor : px)) * 0x9E3779B1 + 0x51ED27 * (2 * e + w);
                    float bite = 0.55f * ((h ^ h >>> 15) & 255) / 255f;
                    int q = 24 * k + 3 * (c ^ 1 << e);
                    for (int f = 0; f < 3; f++) out[o + f] += bite * (corners[q + f] - corners[24 * k + 3 * c + f] + (f == e ? w == 1 ? -1 : 1 : 0));
                }
            }
        }
        return out;
    }

    private static int knot(int i, int c, int nx, int layer, int px, int floor) {
        return i % layer % nx + (c & 1) + px * (i % layer / nx + (c >> 2)) + floor * (i / layer + (c >> 1 & 1));
    }

    /** Si esa esquina cae en alguna de las caras por las que se ha rasgado. */
    private static boolean edge(int torn, int c) {
        for (int a = 0; a < 3; a++) if ((torn >> 2 * a + (c >> a & 1) & 1) != 0) return true;
        return false;
    }

    /** Si la union entre esas dos piezas, que eran vecinas por ese eje, esta rota. */
    private boolean parted(int g, int h, int axis, boolean up) {
        if (g == h) return false;
        int bond = up ? frame.up[3 * g + axis] : frame.down[3 * g + axis];
        return bond < 0 || frame.cut[bond];
    }

    /**
     * Las cuentas dejan cada nudo un poco mas dentro o mas fuera que sus vecinos, y al sol eso se ve como un mosaico de cuadros claros y oscuros. Una chapa de verdad no puede: se
     * abomba o se pliega, pero seguida. Cada esquina se acerca a las que tiene al lado en su misma chapa; las de los dos labios de un desgarro no son la misma, y no se tocan.
     */
    private float[] soothe(float[] corners) {
        int layer = hull.nx * hull.nz, px = hull.nx + 1, floor = px * (hull.nz + 1), all = 8 * solid.length, groups = 0;
        int[] head = new int[floor * (hull.ny + 1)], next = new int[all], of = new int[all];
        float[] at = new float[3 * all], sum = new float[3 * all];
        int[] many = new int[all];
        for (int k = 0; k < solid.length; k++) for (int c = 0; c < 8; c++) {
            int o = 24 * k + 3 * c, q = knot(solid[k], c, hull.nx, layer, px, floor), g = head[q] - 1;
            while (g >= 0 && Math.abs(at[3 * g] - corners[o]) + Math.abs(at[3 * g + 1] - corners[o + 1]) + Math.abs(at[3 * g + 2] - corners[o + 2]) > 2e-3f) g = next[g] - 1;
            if (g < 0) {
                g = groups++;
                next[g] = head[q];
                head[q] = g + 1;
                for (int d = 0; d < 3; d++) at[3 * g + d] = corners[o + d];
            }
            of[8 * k + c] = g;
        }
        for (int turn = 0; turn < 3; turn++) {
            Arrays.fill(sum, 0, 3 * groups, 0);
            Arrays.fill(many, 0, groups, 0);
            for (int k = 0; k < solid.length; k++) for (int c = 0; c < 8; c++) for (int a = 0; a < 3; a++) {
                int g = of[8 * k + c], h = of[8 * k + (c ^ 1 << a)];
                many[g]++;
                for (int d = 0; d < 3; d++) sum[3 * g + d] += at[3 * h + d];
            }
            for (int g = 0; g < groups; g++) for (int d = 0; d < 3; d++) at[3 * g + d] += 0.55f * (sum[3 * g + d] / many[g] - at[3 * g + d]);
        }
        float[] out = new float[corners.length];
        for (int k = 0; k < all; k++) for (int d = 0; d < 3; d++) out[3 * k + d] = at[3 * of[k] + d];
        return out;
    }

    /** El dibujo, en trozos de unos miles de bloques para que quepan en un paquete. */
    private void cast(Result r, int[] to, float[] corners, boolean drawn, double[][] stances) {
        int layer = hull.nx * hull.nz, most = 9000, n = 0, blow = java.util.concurrent.ThreadLocalRandom.current().nextInt() | 1;
        int[] cells = new int[3 * most], order = new int[to.length];
        for (int k = 0; k < solid.length; k++) order[solid[k]] = k + 1;
        float[] sharp = sharpen(corners, to, order);
        byte[] step = new byte[3 * most], by = new byte[24 * most];
        float[] mine = new float[24];
        for (int i = 0; i < to.length; i++) {
            if (to[i] <= 0) continue;
            int x = i % layer % hull.nx, y = i / layer, z = i % layer / hull.nx, t = to[i] - 1, sx = t % layer % hull.nx - x, sy = t / layer - y, sz = t % layer / hull.nx - z;
            if (order[i] > 0) System.arraycopy(sharp, 24 * (order[i] - 1), mine, 0, 24);
            else if (whole(i) >= 0) {
                if (stances[whole(i)] == null) continue;
                stand(stances[whole(i)], x, y, z, mine);
            } else if (host[i] > 0 && rides(i)) carried(i, mine);
            else if (host[i] > 0) {
                int old = solid[host[i] - 1];
                hang(corners, 24 * (host[i] - 1), x - old % layer % hull.nx, y - old / layer, z - old % layer / hull.nx, mine);
            } else continue;
            if (drawn) {
                double[] mean = new double[3];
                for (int k = 0; k < 24; k++) mean[k % 3] += mine[k] / 8;
                // Lo que ha salido volando no se sigue: se queda donde llega la correa.
                sx = leash(mean[0]);
                sy = leash(mean[1]);
                sz = leash(mean[2]);
            }
            boolean any = sx != 0 || sy != 0 || sz != 0;
            for (int k = 0; k < 24; k++) {
                int s = k % 3 == 0 ? sx : k % 3 == 1 ? sy : sz;
                // Se redondea donde esta de verdad la esquina, y no lo que se aparta: asi dos bloques que la comparten apuntan lo mismo.
                long where = Math.round((double) mine[k] * Strain.Cast.PARTS) - (long) s * Strain.Cast.PARTS;
                by[24 * n + k] = (byte) Math.max(-127, Math.min(127, where));
                any |= by[24 * n + k] != 0;
            }
            if (!any) continue;
            cells[3 * n] = hull.ox + x + (drawn ? 0 : sx);
            cells[3 * n + 1] = hull.oy + y + (drawn ? 0 : sy);
            cells[3 * n + 2] = hull.oz + z + (drawn ? 0 : sz);
            step[3 * n] = (byte) sx;
            step[3 * n + 1] = (byte) sy;
            step[3 * n + 2] = (byte) sz;
            if (++n < most) continue;
            r.casts.add(Strain.Cast.of(blow, cells, step, by, n, drawn));
            n = 0;
        }
        if (n > 0) r.casts.add(Strain.Cast.of(blow, cells, step, by, n, drawn));
    }

    /** Las esquinas de algo que cuelga de un bloque, a esa distancia: siguen la forma de la cara en la que esta. */
    private static void hang(float[] corners, int at, int dx, int dy, int dz, float[] out) {
        for (int c = 0; c < 8; c++) for (int d = 0; d < 3; d++) {
            double x = dx + (c & 1), y = dy + (c >> 1 & 1), z = dz + (c >> 2), sum = 0;
            for (int e = 0; e < 8; e++) sum += ((e & 1) == 0 ? 1 - x : x) * ((e & 2) == 0 ? 1 - y : y) * ((e & 4) == 0 ? 1 - z : z) * corners[at + 3 * e + d];
            out[3 * c + d] = (float) sum;
        }
    }
}
