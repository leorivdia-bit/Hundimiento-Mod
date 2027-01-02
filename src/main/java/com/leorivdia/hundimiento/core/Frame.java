package com.leorivdia.hundimiento.core;

import java.util.Arrays;

/**
 * El armazon del barco. Cada bloque es una pieza con su masa, su sitio y su giro, y cada par de bloques que se tocan esta unido por la tira de chapa que hay entre los dos:
 * se estira, se dobla, se retuerce y se corta como una viga de Timoshenko, cede cuando llega a su limite, se endurece, se pliega si la aprietan y, si la siguen
 * estirando, hace estriccion y se parte. Nadie decide la forma: se ponen las cargas y los apoyos, y la forma es lo que sale de las cuentas.
 *
 * Se resuelve paso a paso con la segunda ley de Newton. Todo en metros, kilos y segundos. No sabe nada del juego.
 */
public final class Frame {
    /** Poisson: lo que se estrecha un metal al estirarlo. Una chapa doblada no puede estrecharse, y por eso es 1 / (1 - NU2) veces mas rigida que una tira suelta. */
    static final double NU = 0.3;

    /** Chapa con sus refuerzos: de que es, su espesor, lo separados que estan los refuerzos y lo que aportan a flexion, por metro de ancho. */
    public record Plate(Steel steel, double thick, double gap, double ribs, double hinge) {
        /** Solo la chapa, sin refuerzos. */
        public static Plate bare(Steel steel, double thick, double gap) {
            return new Plate(steel, thick, gap, thick * thick * thick / 12 / (1 - NU * NU), thick * thick / 4);
        }

        /** Chapa con una cuaderna de ese canto cada gap metros. area es la de cada cuaderna. */
        public static Plate stiff(Steel steel, double thick, double gap, double depth, double area) {
            // Centro de gravedad de la chapa con su cuaderna, y lo que da alrededor de el.
            double skin = thick, rib = area / gap, z = rib * (depth / 2 + thick / 2) / (skin + rib);
            double i = thick * thick * thick / 12 / (1 - NU * NU) + skin * z * z + rib * (depth * depth / 12 + Math.pow(depth / 2 + thick / 2 - z, 2));
            // Momento plastico: la mitad del material tirando y la otra mitad apretada. Con mas chapa que cuaderna el eje cae dentro de la chapa.
            double half = (skin + rib) / 2, y = Math.min(half, skin), hinge = y * y / 2 + (skin - y) * (skin - y) / 2 + rib * (depth / 2 + thick - y);
            return new Plate(steel, thick, gap, i, hinge);
        }
    }

    /** Las tiras de chapa que cruzan de un bloque al siguiente. Con bloques agrupados de dos en dos pueden ser varias, cada una en su sitio. */
    public static final class Joint {
        private final java.util.List<Object[]> strips = new java.util.ArrayList<>();
        private final StringBuilder key = new StringBuilder();

        /** p y q, cuanta chapa se extiende hacia cada lado, de 0 a 1; offP y offQ, donde esta la tira contando desde el centro, en metros; wide, lo que mide. */
        public void add(Plate plate, double wide, double p, double q, double offP, double offQ, boolean seam) {
            if (p + q < 0.25) p = q = 0.5;
            strips.add(new Object[]{plate, wide, p, q, offP, offQ, seam});
            key.append(System.identityHashCode(plate)).append(' ').append((int) (2 * p)).append((int) (2 * q)).append((int) (4 * offP)).append(',').append((int) (4 * offQ)).append(seam ? 's' : '.').append(' ');
        }

        public boolean isEmpty() {
            return strips.isEmpty();
        }

        void clear() {
            strips.clear();
            key.setLength(0);
        }
    }

    /** Una union: la seccion de la tira de chapa y lo que aguanta. Muchas uniones comparten la misma. */
    static final class Section {
        final Plate plate;
        final double area, axial, twist, bendP, bendQ, softP, softQ, maxN, maxP, maxQ, maxVP, maxVQ, maxT, partP, partQ, reach, onset, crest, fold, wideP, wideQ;
        /** Si es una costura: lo que se abre un agujero de remache no depende de la prisa. */
        final boolean riveted;

        Section(Joint joint, double size) {
            double sum = 0, cp = 0, cq = 0, ea = 0, ip = 0, iq = 0, sip = 0, siq = 0, gj = 0, n = 0, mp = 0, mq = 0, smp = 0, smq = 0, vp = 0, vq = 0, mt = 0, wp = 0, wq = 0, sewn = 0, best = 0;
            Plate main = null;
            for (Object[] o : joint.strips) {
                Plate pl = (Plate) o[0];
                double a = pl.thick * (double) o[1] * ((double) o[2] + (double) o[3]) * pl.steel.young;
                cp += a * (double) o[4];
                cq += a * (double) o[5];
                sum += a;
            }
            cp /= sum;
            cq /= sum;
            for (Object[] o : joint.strips) {
                Plate pl = (Plate) o[0];
                Steel s = pl.steel;
                double wide = (double) o[1], p = (double) o[2], q = (double) o[3], dp = (double) o[4] - cp, dq = (double) o[5] - cq, t = pl.thick, young = s.young, a = t * wide * (p + q), seam = (boolean) o[6] ? SEAM : 1;
                double strong = t * wide * wide * wide / 12, weak = pl.ribs * wide, cube = t * wide * wide / 4, soft = pl.hinge * wide, cut = s.yield / Math.sqrt(3) * seam;
                // Girar alrededor de Q mueve hacia P: ahi trabaja de canto la chapa que se extiende hacia P, y la que esta lejos del centro hacia ese lado.
                double sq = strong * p * p * p + a * dp * dp, sp = strong * q * q * q + a * dq * dq;
                iq += young * (sq + weak * q);
                ip += young * (sp + weak * p);
                siq += young * sq;
                sip += young * sp;
                ea += young * a;
                // En una placa, doblarse por un lado, por el otro y torcerse gastan lo mismo (D, 2D y D en la ecuacion de Lagrange). Aqui la torsion la llevan dos familias de tiras que se cruzan, y a cada
                // una le toca D. Los refuerzos no cuentan: son perfiles abiertos, que casi no resisten torsion.
                gj += young * t * t * t / 12 / (1 - NU * NU) * wide * (p + q);
                n += s.yield * a * seam;
                double zq = cube * p * p + a * Math.abs(dp), zp = cube * q * q + a * Math.abs(dq);
                mq += s.yield * (zq + soft * q) * seam;
                mp += s.yield * (zp + soft * p) * seam;
                smq += s.yield * zq * seam;
                smp += s.yield * zp * seam;
                vp += cut * t * wide * (p + 0.2 * q);
                vq += cut * t * wide * (q + 0.2 * p);
                mt += cut * soft * (p + q);
                wp += p * a;
                wq += q * a;
                if ((boolean) o[6]) sewn += a;
                if (a * s.yield > best) {
                    best = a * s.yield;
                    main = pl;
                }
            }
            plate = main;
            Steel s = plate.steel;
            double t = plate.thick;
            area = n / s.yield;
            axial = ea / size;
            bendP = ip / size;
            bendQ = iq / size;
            twist = gj / size;
            // Lo que cede a cortante. Con 0,3 una pared de tiras cruzadas tiene la misma rigidez a cortante que la chapa entera.
            softQ = 0.3 * siq / iq;
            softP = 0.3 * sip / ip;
            maxN = n;
            maxP = mp;
            maxQ = mq;
            maxVP = vp;
            maxVQ = vq;
            maxT = mt;
            partP = smp / mp;
            partQ = smq / mq;
            double real = 0;
            for (Object[] o : joint.strips) real += ((Plate) o[0]).thick * (double) o[1] * ((double) o[2] + (double) o[3]);
            wideP = wp / real;
            wideQ = wq / real;
            riveted = sewn > 0.5 * real;
            reach = riveted ? SLIP / size : s.reach(t, size);
            onset = riveted ? 0.5 : s.onset(t, size);
            crest = s.crest(t, plate.gap);
            fold = s.fold(t, plate.gap);
        }
    }

    /** El suelo, en los ejes del barco: lo hundido que esta en el un punto, cuanto empuja segun eso, y cuanto roza. */
    public interface Ground {
        /** Metros por debajo de la superficie; negativo si esta por encima. */
        double deep(double x, double y, double z);

        /** Fuerza, en newton, sobre un bloque hundido deep metros. */
        double push(double deep);

        double grip();
    }

    /** Lo que mide un bloque. */
    public final double size;
    public final int n;
    public final int[] cx, cy, cz;
    public final double[] x, v, w, mass, load;
    /** Giro de cada bloque: las tres columnas de su matriz, y el cuaternion del que sale. */
    final double[] turn, spin, inertia;
    public int m;
    int[] a, b;
    byte[] axis;
    Section[] of;
    /** Lo cedido para siempre de cada union: estiramiento, giros en sus dos puntas y torsion. Y las fuerzas que lleva. */
    double[] slack, held;
    double[] push;
    /** Por union: estiramiento plastico equivalente, acortamiento por plegado, dano de 0 a 1, energia gastada y rapidez. */
    public double[] drawn, folded, hurt, spent, speed;
    /** Lo que cede ahora cada union, en veces lo de nueva, sin contar lo deprisa que va. */
    private double[] flowing;
    public boolean[] cut;
    /** Union hacia +x, +y y +z de cada bloque, y hacia los lados contrarios; -1 si no hay. */
    final int[] up, down;
    /** Tension media de la chapa en cada bloque, por ejes. */
    private final double[] stress;
    private final java.util.HashMap<Long, Integer> at = new java.util.HashMap<>();
    final int[] fixed;
    /** Hacia donde queda arriba, en los ejes del barco. */
    public final double[] sky = {0, 1, 0};
    /** Lo que pesa cada bloque, ya descontado el empuje del agua, en newton; y la parte de el que apoya en el suelo, de 0 a 1. */
    public final double[] weight, bearing;
    public Ground ground;
    public boolean contact = true;
    /** Quienes ayudan a calcular, o null si va solo. */
    public Gang gang;
    /** Lo que aguanta y lo que se estira cada union, comparada con lo que tendria que dar su acero. */
    float[] strong, tough;
    public double step, time, calm = 0.05;
    /** Balance de energia, en julios. */
    public double plastic, broken, rubbed, damped, given;

    static final double TURN = Double.parseDouble(System.getProperty("giro", "0.16666667"));

    private Frame(int n, double size) {
        this.n = n;
        this.size = size;
        cx = new int[n];
        cy = new int[n];
        cz = new int[n];
        x = new double[3 * n];
        v = new double[3 * n];
        w = new double[3 * n];
        load = new double[3 * n];
        weight = new double[n];
        bearing = new double[n];
        Arrays.fill(bearing, 1);
        mass = new double[n];
        inertia = new double[n];
        turn = new double[9 * n];
        spin = new double[4 * n];
        stress = new double[3 * n];
        up = new int[3 * n];
        down = new int[3 * n];
        fixed = new int[n];
        touch = new double[3 * n];
        twist = new double[3 * n];
        old = new double[3 * n];
        was = new double[3 * n];
    }

    public static long key(int x, int y, int z) {
        return (long) (x & 0x1FFFFF) << 42 | (long) (y & 0x1FFFFF) << 21 | z & 0x1FFFFF;
    }

    /** Lo que se necesita saber de un bloque para montarlo. */
    public interface Source {
        /** La chapa de la que esta hecho, o null si ahi no hay nada que aguante. */
        Plate plate(int x, int y, int z);

        /** Kilos, contando lo que lleva encima. */
        double mass(int x, int y, int z);

        /** Si entre ese bloque y el siguiente por ese eje hay una costura de remaches. */
        default boolean seam(int x, int y, int z, int axis) {
            return false;
        }

        /** Las tiras que cruzan de ese bloque al siguiente por ese eje. Devuelve false si las calcula el armazon por su cuenta. */
        default boolean join(int x, int y, int z, int axis, Joint out) {
            return false;
        }
    }

    /** Una costura remachada: aguanta tres cuartos de la chapa entera y cede unos dos centimetros antes de soltarse. Estimado a partir de juntas remachadas dobles. */
    static final double SEAM = 0.75, SLIP = 0.02;

    /** Monta el armazon de los bloques de una lista de celdas: x, y, z seguidas. */
    public static Frame of(int[] cells, Source source, double size) {
        int n = cells.length / 3;
        Frame f = new Frame(n, size);
        Plate[] plate = new Plate[n];
        for (int i = 0; i < n; i++) {
            int x = f.cx[i] = cells[3 * i], y = f.cy[i] = cells[3 * i + 1], z = f.cz[i] = cells[3 * i + 2];
            f.at.put(key(x, y, z), i);
            plate[i] = source.plate(x, y, z);
            f.x[3 * i] = (x + 0.5) * size;
            f.x[3 * i + 1] = (y + 0.5) * size;
            f.x[3 * i + 2] = (z + 0.5) * size;
            f.spin[4 * i + 3] = 1;
            f.turn[9 * i] = f.turn[9 * i + 4] = f.turn[9 * i + 8] = 1;
            f.mass[i] = Math.max(1e-3, source.mass(x, y, z));
            // La inercia de verdad de una chapa fina obligaria a pasos diminutos; una algo mayor no cambia donde acaba.
            f.inertia[i] = f.mass[i] * size * size * TURN;
        }
        Arrays.fill(f.up, -1);
        Arrays.fill(f.down, -1);
        int[] a = new int[3 * n], b = new int[3 * n];
        byte[] axis = new byte[3 * n];
        Section[] of = new Section[3 * n];
        java.util.HashMap<String, Section> known = new java.util.HashMap<>();
        Joint joint = new Joint();
        int m = 0;
        for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) {
            int[] c = {f.cx[i], f.cy[i], f.cz[i]};
            c[k]++;
            int j = f.find(c[0], c[1], c[2]);
            if (j < 0) continue;
            joint.clear();
            if (!source.join(f.cx[i], f.cy[i], f.cz[i], k, joint)) {
                // Manda la chapa mas fina de las dos.
                Plate one = plate[i].thick * plate[i].steel.yield <= plate[j].thick * plate[j].steel.yield ? plate[i] : plate[j];
                double p = f.spread(i, j, (k + 1) % 3), q = f.spread(i, j, (k + 2) % 3);
                // En el borde de una chapa la tira sigue siendo de un bloque entero; en una esquina, medio bloque hacia cada lado.
                if (q == 0 && p > 0) p = 1;
                if (p == 0 && q > 0) q = 1;
                joint.add(one, size, p, q, 0, 0, source.seam(f.cx[i], f.cy[i], f.cz[i], k));
            }
            if (joint.isEmpty()) continue;
            Section s = known.get(joint.key.toString());
            if (s == null) known.put(joint.key.toString(), s = new Section(joint, size));
            a[m] = i;
            b[m] = j;
            axis[m] = (byte) k;
            of[m] = s;
            f.up[3 * i + k] = m;
            f.down[3 * j + k] = m;
            m++;
        }
        f.m = m;
        f.a = Arrays.copyOf(a, m);
        f.b = Arrays.copyOf(b, m);
        f.axis = Arrays.copyOf(axis, m);
        f.of = Arrays.copyOf(of, m);
        f.slack = new double[6 * m];
        f.held = new double[6 * m];
        f.push = new double[9 * m];
        f.drawn = new double[m];
        f.flowing = new double[m];
        for (int k = 0; k < m; k++) f.flowing[k] = f.of[k].plate.steel.flow(0) / f.of[k].plate.steel.yield;
        f.folded = new double[m];
        f.hurt = new double[m];
        f.strong = new float[m];
        f.tough = new float[m];
        for (int i = 0; i < m; i++) {
            // Ninguna plancha sale igual que la de al lado: un uno y medio por ciento arriba o abajo. Es lo que hace que la estriccion empiece en un sitio y no en todos a la vez.
            f.strong[i] = (float) (0.985 + 0.03 * Strain.hash(f.cx[f.a[i]], f.cy[f.a[i]] * 31 + f.cz[f.a[i]], 7 + f.axis[i]));
            f.tough[i] = 1;
        }
        f.spent = new double[m];
        f.lossy = new double[m];
        f.guide = new double[3 * m];
        for (int i = 0; i < m; i++) f.guide[3 * i + (f.axis[i] + 1) % 3] = 1;
        f.speed = new double[m];
        f.lone = new boolean[m];
        for (int i = 0; i < m; i++) f.lone[i] = f.alone(f.a[i], f.axis[i]) || f.alone(f.b[i], f.axis[i]);
        f.cut = new boolean[m];
        f.pace();
        return f;
    }

    // ---------------------------------------------------------------- puntales

    private int[] post = new int[0];
    private double[] postLong = new double[0], postWear = new double[0];
    private int posts;
    /** Lo que aguanta un puntal apretado antes de doblarse, en newton. */
    public double postHold = 2.9e6;

    /** Pone un puntal entre dos bloques: solo aguanta apretado. Los barcos de verdad llevan filas de ellos entre cubierta y cubierta. */
    public void prop(int i, int j) {
        if (2 * posts + 2 > post.length) {
            post = Arrays.copyOf(post, Math.max(256, 2 * post.length));
            postLong = Arrays.copyOf(postLong, post.length / 2);
            postWear = Arrays.copyOf(postWear, post.length / 2);
        }
        post[2 * posts] = i;
        post[2 * posts + 1] = j;
        double dx = x[3 * j] - x[3 * i], dy = x[3 * j + 1] - x[3 * i + 1], dz = x[3 * j + 2] - x[3 * i + 2];
        postLong[posts++] = Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void props() {
        for (int p = 0; p < posts; p++) {
            if (postWear[p] >= 1) continue;
            int i = 3 * post[2 * p], j = 3 * post[2 * p + 1];
            double dx = x[j] - x[i], dy = x[j + 1] - x[i + 1], dz = x[j + 2] - x[i + 2], d = Math.sqrt(dx * dx + dy * dy + dz * dz), short_ = postLong[p] - d;
            // Se suelta si se separan, o si la cubierta se va de lado.
            if (short_ < -0.15 || d < 0.3) postWear[p] = 1;
            if (short_ <= 0 || d < 1e-6) continue;
            double stiff = 0.1 * Math.min(mass[i / 3], mass[j / 3]) / (step * step), hold = postHold * (1 - 0.75 * Math.min(1, postWear[p] / 0.2)), f = stiff * short_;
            if (f > hold) {
                // Se dobla: lo que cede ya no lo recupera, y cada vez aguanta menos.
                double give = (f - hold) / stiff;
                postLong[p] -= give;
                postWear[p] = Math.min(0.99, postWear[p] + give / Math.max(1, postLong[p]));
                f = hold;
            }
            f /= d;
            touch[i] -= f * dx;
            touch[i + 1] -= f * dy;
            touch[i + 2] -= f * dz;
            touch[j] += f * dx;
            touch[j + 1] += f * dy;
            touch[j + 2] += f * dz;
        }
    }

    public int find(int x, int y, int z) {
        Integer i = at.get(key(x, y, z));
        return i == null ? -1 : i;
    }

    /** Cuanta chapa se extiende hacia ese eje a los lados de una union, de 0 a 1. */
    private double spread(int i, int j, int k) {
        int count = 0;
        for (int side = -1; side <= 1; side += 2) {
            int[] c = {cx[i], cy[i], cz[i]}, d = {cx[j], cy[j], cz[j]};
            c[k] += side;
            d[k] += side;
            if (find(c[0], c[1], c[2]) >= 0 && find(d[0], d[1], d[2]) >= 0) count++;
        }
        return count / 2.0;
    }

    /** Si se prefiere acabar antes a que cada bloque gire con su inercia exacta. */
    public boolean brisk;
    /** Cuanta masa de mas se puede repartir para ir mas deprisa, en partes de la del barco. Con los golpes, un uno por ciento; al partirse, que va despacio y la inercia no manda, mas. */
    double ballast = 0.01;

    /** El paso mas largo que no hace saltar las cuentas. */
    /** Pasos mas cortos, o mas largos, que los que salen de la cuenta. Lo que se amortigua va por paso. */
    void hurry(double haste) {
        step *= haste;
        calm *= haste;
    }

    public void pace() {
        double worst = 0;
        double[] line = new double[n], round = new double[n];
        for (int k = 0; k < m; k++) {
            Section s = of[k];
            double side = 12 * Math.max(s.bendP / (1 + s.softP), s.bendQ / (1 + s.softQ)) / (size * size), most = Math.max(s.axial, side), r = 6 * Math.max(s.bendP / (1 + s.softP), s.bendQ / (1 + s.softQ)) + s.twist;
            line[a[k]] += most;
            line[b[k]] += most;
            round[a[k]] += r;
            round[b[k]] += r;
        }
        for (int i = 0; i < n; i++) worst = Math.max(worst, Math.max(line[i] / mass[i], round[i] / inertia[i]));
        step = worst == 0 ? 1e-3 : 0.75 * 2 / Math.sqrt(2 * worst);
        if (!brisk || worst == 0) return;
        // El paso lo marcan unos pocos bloques, los mas rigidos y ligeros, y sobre todo su giro, cuya inercia ya es de mentira. Dandoles algo mas de inercia, y de masa hasta sumar un uno por
        // ciento del barco, se puede ir el doble de deprisa y el barco acaba igual.
        double all = 0;
        for (double k : mass) all += k;
        double lo = step, hi = 6 * step;
        for (int k = 0; k < 30; k++) {
            double t = (lo + hi) / 2, need = 1.125 / (t * t), more = 0;
            for (int i = 0; i < n; i++) more += Math.max(0, line[i] / need - mass[i]);
            if (more > ballast * all) hi = t;
            else lo = t;
        }
        // Lo que se amortigua va por paso: con pasos mas largos, mas en cada uno.
        calm *= lo / step;
        step = lo;
        double need = 1.125 / (lo * lo);
        for (int i = 0; i < n; i++) {
            mass[i] = Math.max(mass[i], line[i] / need);
            inertia[i] = Math.max(inertia[i], round[i] / need);
        }
    }

    /** Sujeta un bloque: bits 1, 2 y 4 para que no se mueva por x, y o z, y 8 para que no gire. Se le puede dar velocidad y la conserva. */
    public void hold(int i, int how) {
        fixed[i] = how;
    }

    // ---------------------------------------------------------------- un paso

    /** Avanza un paso. */
    public void advance() {
        advance(null);
    }

    /**
     * Avanza un paso. Primero las fuerzas cambian las velocidades; despues, between puede corregirlas, que es donde va todo lo rigido que empuja o sujeta; y con lo que quede se mueve
     * cada bloque. En ese orden la chapa se deforma justo lo que se ha movido, y la cuenta de la energia cuadra.
     */
    public void advance(Runnable between) {
        double dt = step;
        Gang g = gang;
        if (g != null && n > 200) {
            // Los choques no miran nada de lo que cambian las uniones, salvo al buscar parejas: van a la vez que ellas.
            boolean apart = contact && next > 0;
            if (contact && !apart) touch();
            int parts = Math.max(1, Math.min(64, m / 150)), first = apart ? 1 : 0;
            g.all(parts + first, c -> {
                if (c < first) {
                    touch();
                    return;
                }
                for (int k = (int) ((long) m * (c - first) / parts), to = (int) ((long) m * (c - first + 1) / parts); k < to; k++) pull(k, dt);
            });
            int pieces = Math.max(1, Math.min(32, n / 200));
            g.all(pieces, c -> kick((int) ((long) n * c / pieces), (int) ((long) n * (c + 1) / pieces), dt));
        } else {
            boolean apart = contact && next > 0;
            if (contact && !apart) touch();
            for (int k = 0; k < m; k++) pull(k, dt);
            if (apart) touch();
            kick(0, n, dt);
        }
        if (between != null) between.run();
        // Lo que dan o quitan los choques y el suelo: fuerza por lo que se mueve cada bloque de media en el paso, contando ya lo que lo ha frenado quien empuja.
        if (contact) for (int i = 0; i < 3 * n; i++) {
            if (touch[i] != 0) given += touch[i] * (old[i] + v[i]) / 2 * dt;
            if (twist[i] != 0) given += twist[i] * (was[i] + w[i]) / 2 * dt;
        }
        if (g != null && n > 200) {
            int pieces = Math.max(1, Math.min(32, n / 200));
            g.all(pieces, c -> drift((int) ((long) n * c / pieces), (int) ((long) n * (c + 1) / pieces), dt));
        } else drift(0, n, dt);
        time += dt;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** El angulo entre su seno, a partir de seno y coseno. */
    private static double arc(double s, double c) {
        if (c > 0 && s < 0.35) {
            double q = s * s;
            return 1 + q * (1 / 6.0 + q * (3 / 40.0 + q * (15 / 336.0 + q * 105 / 3456.0)));
        }
        return Math.atan2(s, c) / Math.max(1e-12, s);
    }

    /** Lo que tira una union de sus dos bloques. */
    /** Lo que crece un doblez: desdoblarlo no cuenta. now ya lleva sumado add. */
    private static double more(double now, double add) {
        return Math.max(0, Math.abs(now) - Math.abs(now - add));
    }

    private void pull(int k, double dt) {
        int o = 9 * k;
        if (cut[k]) return;
        Section s = of[k];
        int i = a[k], j = b[k], i3 = 3 * i, j3 = 3 * j, ax = axis[k], ip = (ax + 1) % 3, iq = (ax + 2) % 3;
        double dx = x[j3] - x[i3], dy = x[j3 + 1] - x[i3 + 1], dz = x[j3 + 2] - x[i3 + 2], len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ex = dx / len, ey = dy / len, ez = dz / len;
        int ri = 9 * i, rj = 9 * j;
        // Ejes de la tira: a lo largo, y otro que gira con ella, sin saltos por mucho que se doble. Lo que lleva guardado va contado en esos ejes.
        int g3 = 3 * k;
        double spin = 0.5 * dt * ((w[i3] + w[j3]) * ex + (w[i3 + 1] + w[j3 + 1]) * ey + (w[i3 + 2] + w[j3 + 2]) * ez), p0 = guide[g3], p1_ = guide[g3 + 1], p2_ = guide[g3 + 2];
        double px = p0 + spin * (ey * p2_ - ez * p1_), py = p1_ + spin * (ez * p0 - ex * p2_), pz = p2_ + spin * (ex * p1_ - ey * p0), along = px * ex + py * ey + pz * ez;
        px -= along * ex;
        py -= along * ey;
        pz -= along * ez;
        double pl = Math.sqrt(px * px + py * py + pz * pz);
        px /= pl;
        py /= pl;
        pz /= pl;
        guide[g3] = px;
        guide[g3 + 1] = py;
        guide[g3 + 2] = pz;
        double qx = ey * pz - ez * py, qy = ez * px - ex * pz, qz = ex * py - ey * px;
        // Lo que se ha deformado en este paso: lo que se alejan las puntas, y lo que gira cada una respecto a la recta que las une. Sumando pasos, el trabajo de las fuerzas es
        // exactamente la energia que se queda en la tira, por mucho que se doble.
        double ax0 = v[j3] - v[i3], ay0 = v[j3 + 1] - v[i3 + 1], az0 = v[j3 + 2] - v[i3 + 2];
        // La recta a mitad de paso.
        double hx = dx - 0.5 * dt * ax0, hy = dy - 0.5 * dt * ay0, hz = dz - 0.5 * dt * az0, hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
        hx /= hl;
        hy /= hl;
        hz /= hl;
        double cx0 = (hy * az0 - hz * ay0) / hl, cy0 = (hz * ax0 - hx * az0) / hl, cz0 = (hx * ay0 - hy * ax0) / hl;
        double ox1 = w[i3] - cx0, oy1 = w[i3 + 1] - cy0, oz1 = w[i3 + 2] - cz0, ox2 = w[j3] - cx0, oy2 = w[j3 + 1] - cy0, oz2 = w[j3 + 2] - cz0;
        double e0 = dt * (ax0 * hx + ay0 * hy + az0 * hz), e1 = dt * (ox1 * px + oy1 * py + oz1 * pz), e2 = dt * (ox1 * qx + oy1 * qy + oz1 * qz), e3 = dt * (ox2 * px + oy2 * py + oz2 * pz), e4 = dt * (ox2 * qx + oy2 * qy + oz2 * qz), e5 = dt * ((ox2 - ox1) * ex + (oy2 - oy1) * ey + (oz2 - oz1) * ez);
        int h = 6 * k;
        double kp4 = s.bendP * (4 + s.softP) / (1 + s.softP), kp2 = s.bendP * (2 - s.softP) / (1 + s.softP), kq4 = s.bendQ * (4 + s.softQ) / (1 + s.softQ), kq2 = s.bendQ * (2 - s.softQ) / (1 + s.softQ);
        double N = held[h] + s.axial * e0, P1 = held[h + 1] + kp4 * e1 + kp2 * e3, Q1 = held[h + 2] + kq4 * e2 + kq2 * e4, P2 = held[h + 3] + kp2 * e1 + kp4 * e3, Q2 = held[h + 4] + kq2 * e2 + kq4 * e4, T = held[h + 5] + s.twist * e5;
        // ---- hasta donde aguanta ahora
        Steel st = s.plate.steel;
        double cold = flowing[k], fast = 1, D = hurt[k], soft = D <= s.onset ? 1 : Math.max(0, (1 - D) / (1 - s.onset));
        double f0 = folded[k], comp = s.fold + (s.crest - s.fold) * (f0 <= 0 ? 1 : f0 > 0.4 ? 0 : Math.exp(-f0 / 0.01));
        // Con dos tercios plegados ya se tocan las arrugas y no hay mas que apretar.
        if (f0 > 0.65) comp += 25 * (f0 - 0.65);
        // Un palo o un tubo se aplasta por donde empieza a doblarse, y ahi se queda la bisagra: los de al lado ya no ceden. Una chapa con vecinas a los lados no puede hacerlo.
        if (lone[k]) soft *= kink(Math.abs(slack[h + 1]) + Math.abs(slack[h + 2]) + Math.abs(slack[h + 3]) + Math.abs(slack[h + 4]));
        double lim = cold * soft * strong[k], maxN = s.maxN * (N < 0 ? Math.min(comp, 12) : 1), iN = 1 / (maxN * maxN), iP = 1 / (s.maxP * s.maxP), iQ = 1 / (s.maxQ * s.maxQ), iVq = 1 / (s.maxVQ * s.maxVQ * size * size), iVp = 1 / (s.maxVP * s.maxVP * size * size), iT = 1 / (s.maxT * s.maxT);
        double y0 = 0, y1 = 0, y2 = 0, y3 = 0, y4 = 0, y5 = 0;
        // Ir deprisa solo endurece: si ya aguanta sin contarlo, que es lo que pasa casi siempre, no hace falta calcularlo.
        double shear = N * N * iN + (P1 + P2) * (P1 + P2) * iVq + (Q1 + Q2) * (Q1 + Q2) * iVp + T * T * iT, easy = lim * lim;
        boolean still = shear + P1 * P1 * iP + Q1 * Q1 * iQ <= easy && shear + P2 * P2 * iP + Q2 * Q2 * iQ <= easy;
        if (!still) {
            fast = lone[k] ? 1 : st.hurry(speed[k]);
            lim *= fast;
        }
        for (int turnAt = still ? 6 : 0; turnAt < 6; turnAt++) {
            boolean first = (turnAt & 1) == 0;
            double Mp = first ? P1 : P2, Mq = first ? Q1 : Q2, Vp = P1 + P2, Vq = Q1 + Q2;
            double f2 = N * N * iN + Mp * Mp * iP + Mq * Mq * iQ + Vp * Vp * iVq + Vq * Vq * iVp + T * T * iT;
            if (f2 <= lim * lim * 1.0004 + 1e-18) {
                if (turnAt == 0) {
                    double Mb = P2, Mc = Q2;
                    if (N * N * iN + Mb * Mb * iP + Mc * Mc * iQ + Vp * Vp * iVq + Vq * Vq * iVp + T * T * iT <= lim * lim * 1.0004 + 1e-18) break;
                }
                continue;
            }
            double f = Math.sqrt(f2), n0 = N * iN / f, a1 = (first ? Mp * iP : 0) / f + Vp * iVq / f, a3 = (first ? 0 : Mp * iP) / f + Vp * iVq / f, a2 = (first ? Mq * iQ : 0) / f + Vq * iVp / f, a4 = (first ? 0 : Mq * iQ) / f + Vq * iVp / f, a5 = T * iT / f;
            double r0 = s.axial * n0, r1 = kp4 * a1 + kp2 * a3, r3 = kp2 * a1 + kp4 * a3, r2 = kq4 * a2 + kq2 * a4, r4 = kq2 * a2 + kq4 * a4, r5 = s.twist * a5;
            double l = (f - lim) / (n0 * r0 + a1 * r1 + a2 * r2 + a3 * r3 + a4 * r4 + a5 * r5);
            N -= l * r0;
            P1 -= l * r1;
            Q1 -= l * r2;
            P2 -= l * r3;
            Q2 -= l * r4;
            T -= l * r5;
            y0 += l * n0;
            y1 += l * a1;
            y2 += l * a2;
            y3 += l * a3;
            y4 += l * a4;
            y5 += l * a5;
        }
        if (y0 != 0 || y1 != 0 || y2 != 0 || y3 != 0 || y4 != 0 || y5 != 0) {
            slack[h] += y0;
            slack[h + 1] += y1;
            slack[h + 2] += y2;
            slack[h + 3] += y3;
            slack[h + 4] += y4;
            slack[h + 5] += y5;
            double partP = s.partP, partQ = s.partQ, axial = N * y0, bendP = P1 * y1 + P2 * y3, bendQ = Q1 * y2 + Q2 * y4, all = axial + bendP + bendQ + T * y5;
            spent[k] += all;
            double volume = s.area * size, flow = st.yield * Math.max(1e-4, lim);
            // Lo que se estira la chapa en su plano: tirando de ella o cortandola de canto.
            double flat = Math.max(0, (N > 0 ? axial : 0) + partP * bendP + partQ * bendQ) / (volume * flow);
            if (N < 0) folded[k] = f0 + Math.max(0, -y0) / size;
            else if (f0 > 0 && y0 > 0) folded[k] = Math.max(0, f0 - y0 / size);
            drawn[k] += flat;
            flowing[k] = st.flow(drawn[k]) / st.yield;
            double now = flat / dt;
            speed[k] += Math.min(1, dt / 0.02) * (now - speed[k]);
            // Estado de tension de la chapa: a lo largo, atravesada y a cortante.
            double sx = N / s.area, sy = 0.5 * (across(i, ip, s.wideP) + across(j, ip, s.wideP) + across(i, iq, s.wideQ) + across(j, iq, s.wideQ)) / Math.max(0.5, s.wideP + s.wideQ), tau = Math.sqrt((P1 + P2) * (P1 + P2) + (Q1 + Q2) * (Q1 + Q2)) / size / s.area;
            double mises = Math.sqrt(Math.max(1, sx * sx - sx * sy + sy * sy + 3 * tau * tau)), mean = (sx + sy) / 3 / mises, most = ((sx + sy) / 2 + Math.sqrt((sx - sy) * (sx - sy) / 4 + tau * tau)) / mises;
            double harm = flat <= 0 ? 0 : Steel.hurt(mean, most) * flat / (s.riveted ? s.reach : s.reach / fast) / tough[k];
            // Doblarla en seco estira la cara de fuera, y mas cuanto mas quebradizo es el acero. Sola casi nunca la parte: la deja lista para abrirse por ahi.
            if (D < 0.9) harm += Math.min(0.9 - D, st.crease() * ((1 - partP) * (more(slack[h + 1], y1) + more(slack[h + 3], y3)) + (1 - partQ) * (more(slack[h + 2], y2) + more(slack[h + 4], y4))));
            if (harm > 0) {
                hurt[k] = Math.min(1, D + harm);
                if (hurt[k] >= 0.995) {
                    hurt[k] = 1;
                    cut[k] = true;
                    why[mean >= 1 / 3.0 ? 0 : mean > -1 / 3.0 ? 1 : 2]++;
                    for (int c = 0; c < 9; c++) push[o + c] = 0;
                    for (int c = 0; c < 6; c++) held[h + c] = 0;
                    return;
                }
            }
        } else speed[k] *= 1 - Math.min(1, dt / 0.02);
        held[h] = N;
        held[h + 1] = P1;
        held[h + 2] = Q1;
        held[h + 3] = P2;
        held[h + 4] = Q2;
        held[h + 5] = T;
        // ---- fuerzas sobre los bloques
        double mx = (P1 + P2) * px + (Q1 + Q2) * qx, my = (P1 + P2) * py + (Q1 + Q2) * qy, mz = (P1 + P2) * pz + (Q1 + Q2) * qz;
        // La fuerza de lado que hace falta para que la tira no gire sola.
        double Fx = -N * ex + (my * ez - mz * ey) / len, Fy = -N * ey + (mz * ex - mx * ez) / len, Fz = -N * ez + (mx * ey - my * ex) / len;
        // Amortiguacion: solo frena lo que un bloque se mueve respecto al otro, sin contar el giro de los dos juntos.
        double wx = 0.5 * (w[i3] + w[j3]), wy = 0.5 * (w[i3 + 1] + w[j3 + 1]), wz = 0.5 * (w[i3 + 2] + w[j3 + 2]);
        double ux = v[j3] - v[i3] - (wy * dz - wz * dy), uy = v[j3 + 1] - v[i3 + 1] - (wz * dx - wx * dz), uz = v[j3 + 2] - v[i3 + 2] - (wx * dy - wy * dx), c = calm * Math.min(mass[i], mass[j]) / dt * 0.25;
        double gx = c * ux, gy = c * uy, gz = c * uz;
        Fx -= gx;
        Fy -= gy;
        Fz -= gz;
        double tx = 0.5 * (dy * gz - dz * gy), ty = 0.5 * (dz * gx - dx * gz), tz = 0.5 * (dx * gy - dy * gx), cr = calm * Math.min(inertia[i], inertia[j]) / dt * 0.25;
        double zx = cr * (w[j3] - w[i3]), zy = cr * (w[j3 + 1] - w[i3 + 1]), zz = cr * (w[j3 + 2] - w[i3 + 2]);
        // Lo que se lleva la amortiguacion, para que cuadre la cuenta de la energia.
        lossy[k] += (gx * ux + gy * uy + gz * uz + zx * (w[j3] - w[i3]) + zy * (w[j3 + 1] - w[i3 + 1]) + zz * (w[j3 + 2] - w[i3 + 2])) * dt;
        push[o] = Fx;
        push[o + 1] = Fy;
        push[o + 2] = Fz;
        // Sobre cada bloque, lo contrario de lo que lo ha girado; la torsion, repartida.
        push[o + 3] = -(P1 * px + Q1 * qx) + T * ex + zx + tx;
        push[o + 4] = -(P1 * py + Q1 * qy) + T * ey + zy + ty;
        push[o + 5] = -(P1 * pz + Q1 * qz) + T * ez + zz + tz;
        push[o + 6] = -(P2 * px + Q2 * qx) - T * ex - zx + tx;
        push[o + 7] = -(P2 * py + Q2 * qy) - T * ey - zy + ty;
        push[o + 8] = -(P2 * pz + Q2 * qz) - T * ez - zz + tz;
    }

    /** Por union: si es un palo suelto, sin nada a los lados. */
    boolean[] lone;

    /** Lo que aguanta un tubo despues de girar tanto por el mismo sitio: la bisagra pierde la mitad en grado y medio y se queda en la sexta parte. */
    private static double kink(double turn) {
        return Math.max(0.15, 1 / (1 + turn / 0.025));
    }

    private boolean alone(int i, int ax) {
        for (int k = 0; k < 3; k++) if (k != ax && (up[3 * i + k] >= 0 || down[3 * i + k] >= 0)) return false;
        return true;
    }

    private double across(int i, int k, double wide) {
        return wide <= 0 ? 0 : wide * stress[3 * i + k];
    }

    private void kick(int from, int to, double dt) {
        for (int i = from; i < to; i++) {
            int i3 = 3 * i;
            double fx = load[i3] + touch[i3] - weight[i] * sky[0], fy = load[i3 + 1] + touch[i3 + 1] - weight[i] * sky[1], fz = load[i3 + 2] + touch[i3 + 2] - weight[i] * sky[2], tx = twist[i3], ty = twist[i3 + 1], tz = twist[i3 + 2];
            for (int k = 0; k < 3; k++) {
                double sum = 0;
                int count = 0, u = up[i3 + k], d = down[i3 + k];
                if (u >= 0 && !cut[u]) {
                    int o = 9 * u;
                    fx -= push[o];
                    fy -= push[o + 1];
                    fz -= push[o + 2];
                    tx += push[o + 3];
                    ty += push[o + 4];
                    tz += push[o + 5];
                    sum += held[6 * u] / of[u].area;
                    count++;
                }
                if (d >= 0 && !cut[d]) {
                    int o = 9 * d;
                    fx += push[o];
                    fy += push[o + 1];
                    fz += push[o + 2];
                    tx += push[o + 6];
                    ty += push[o + 7];
                    tz += push[o + 8];
                    sum += held[6 * d] / of[d].area;
                    count++;
                }
                stress[i3 + k] = count == 0 ? 0 : sum / count;
            }
            int hold = fixed[i];
            double q = dt / mass[i];
            for (int k = 0; k < 3; k++) {
                old[i3 + k] = v[i3 + k];
                was[i3 + k] = w[i3 + k];
            }
            if ((hold & 1) == 0) v[i3] += fx * q;
            if ((hold & 2) == 0) v[i3 + 1] += fy * q;
            if ((hold & 4) == 0) v[i3 + 2] += fz * q;
            if ((hold & 8) != 0) continue;
            double r = dt / inertia[i];
            w[i3] += tx * r;
            w[i3 + 1] += ty * r;
            w[i3 + 2] += tz * r;
        }
    }

    private void drift(int from, int to, double dt) {
        for (int i = from; i < to; i++) {
            int i3 = 3 * i;
            for (int k = 0; k < 3; k++) x[i3 + k] += v[i3 + k] * dt;
            if (w[i3] != 0 || w[i3 + 1] != 0 || w[i3 + 2] != 0) spin(i, 0.5 * dt * w[i3], 0.5 * dt * w[i3 + 1], 0.5 * dt * w[i3 + 2]);
        }
    }

    /** Gira un bloque un poco: el medio angulo viene como vector. */
    private void spin(int i, double hx, double hy, double hz) {
        int s = 4 * i, r = 9 * i;
        double x = spin[s], y = spin[s + 1], z = spin[s + 2], w = spin[s + 3];
        double nx = x + hx * w + hy * z - hz * y, ny = y + hy * w + hz * x - hx * z, nz = z + hz * w + hx * y - hy * x, nw = w - hx * x - hy * y - hz * z, l = 1 / Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
        spin[s] = x = nx * l;
        spin[s + 1] = y = ny * l;
        spin[s + 2] = z = nz * l;
        spin[s + 3] = w = nw * l;
        turn[r] = 1 - 2 * (y * y + z * z);
        turn[r + 1] = 2 * (x * y - z * w);
        turn[r + 2] = 2 * (x * z + y * w);
        turn[r + 3] = 2 * (x * y + z * w);
        turn[r + 4] = 1 - 2 * (x * x + z * z);
        turn[r + 5] = 2 * (y * z - x * w);
        turn[r + 6] = 2 * (x * z - y * w);
        turn[r + 7] = 2 * (y * z + x * w);
        turn[r + 8] = 1 - 2 * (x * x + y * y);
    }

    // ---------------------------------------------------------------- lo que se toca

    private final double[] touch;
    private int[] pairs = new int[0];
    private int count, next, turnOf;
    /** Pares de bloques que se han metido uno dentro de otro mas de un quinto: es un fallo de las cuentas, no una rotura, y se cuenta aparte. */
    public int clashes;

    /** Bloques que no estan unidos y se tocan, y los que tocan el suelo. */
    private void touch() {
        Arrays.fill(touch, 0);
        Arrays.fill(twist, 0);
        if (next-- <= 0) {
            next = 24;
            pairs();
            if (ground != null && turnOf++ % 4 == 0) footing();
        }
        clashes = 0;
        for (int p = 0; p < count; p++) {
            int i = pairs[2 * p], j = pairs[2 * p + 1];
            // Cada chapa es una baldosa fina: el otro bloque no puede pasar al otro lado. Se mira la de los dos y manda la que lo tenga mas de frente.
            if (press(i, j, links[p], 0) | press(j, i, links[p], 2)) continue;
            // De canto contra canto.
            int i3 = 3 * i, j3 = 3 * j;
            double dx = x[j3] - x[i3], dy = x[j3 + 1] - x[i3 + 1], dz = x[j3 + 2] - x[i3 + 2], d = dx * dx + dy * dy + dz * dz, reach = 0.35 * size;
            if (d >= reach * reach || d < 1e-9) continue;
            d = Math.sqrt(d);
            shove(i, j, dx / d, dy / d, dz / d, reach - d, 1);
        }
        props();
        if (ground == null) return;
        double sx = sky[0], sy = sky[1], sz = sky[2];
        for (int i = 0; i < n; i++) {
            if (bearing[i] <= 0) continue;
            int i3 = 3 * i;
            double deep = ground.deep(x[i3] - 0.5 * size * sx, x[i3 + 1] - 0.5 * size * sy, x[i3 + 2] - 0.5 * size * sz);
            if (deep <= 0) continue;
            double f = Math.min(ground.push(deep) * bearing[i] * size * size, 0.2 * mass[i] / (step * step) * deep), rise = v[i3] * sx + v[i3 + 1] * sy + v[i3 + 2] * sz;
            // El suelo empuja, pero no devuelve el golpe.
            if (rise > 0) f *= Math.max(0, 1 - 4 * rise);
            double rx = v[i3] - rise * sx, ry = v[i3 + 1] - rise * sy, rz = v[i3 + 2] - rise * sz, run = Math.sqrt(rx * rx + ry * ry + rz * rz), rub = run < 1e-6 ? 0 : Math.min(ground.grip() * f, mass[i] * run / step * 0.5) / run;
            touch[i3] += f * sx - rub * rx;
            touch[i3 + 1] += f * sy - rub * ry;
            touch[i3 + 2] += f * sz - rub * rz;
        }
    }

    private int[] group, queue;

    /**
     * Que bloques apoyan en el suelo: de cada columna, el mas bajo que siga unido al barco, y todos los que se han soltado. El suelo no entra dentro de un casco cerrado, pero si
     * se le cae el fondo, apoya lo siguiente.
     */
    private void footing() {
        int main = group();
        int k = Math.abs(sky[0]) > Math.abs(sky[1]) ? Math.abs(sky[0]) > Math.abs(sky[2]) ? 0 : 2 : Math.abs(sky[1]) > Math.abs(sky[2]) ? 1 : 2, way = sky[k] > 0 ? 1 : -1;
        int[] c = k == 0 ? cx : k == 1 ? cy : cz, d = k == 0 ? cy : cx, e = k == 2 ? cy : cz;
        java.util.HashMap<Long, Integer> low = new java.util.HashMap<>();
        for (int i = 0; i < n; i++) {
            bearing[i] = group[i] == main ? 0 : 1;
            if (group[i] == main) low.merge((long) d[i] << 32 | e[i] & 0xFFFFFFFFL, i, (p, q) -> c[p] * way < c[q] * way ? p : q);
        }
        for (int i : low.values()) bearing[i] = 1;
    }

    /** Pone a cada bloque el numero de su trozo y devuelve el del mayor. */
    public int group() {
        if (group == null) {
            group = new int[n];
            queue = new int[n];
        }
        Arrays.fill(group, 0);
        int count = 0, best = 0, most = 0;
        for (int s = 0; s < n; s++) {
            if (group[s] != 0) continue;
            group[s] = ++count;
            int head = 0, tail = 0;
            queue[tail++] = s;
            while (head < tail) {
                int i = queue[head++];
                for (int k = 0; k < 6; k++) {
                    int bond = k < 3 ? up[3 * i + k] : down[3 * i + k - 3];
                    if (bond < 0 || cut[bond]) continue;
                    int o = k < 3 ? b[bond] : a[bond];
                    if (group[o] != 0) continue;
                    group[o] = count;
                    queue[tail++] = o;
                }
            }
            if (tail > most) {
                most = tail;
                best = count;
            }
        }
        return best;
    }

    /** El trozo al que pertenece un bloque, segun la ultima cuenta. */
    public int groupOf(int i) {
        return group[i];
    }

    /** Grueso con el que se tocan dos chapas, en partes de lo que mide un bloque: algo mas que el de verdad, para que ninguna atraviese a otra en un paso. */
    private static final double SKIN = 0.1;

    /** El bloque i contra la chapa del bloque j: su centro y sus cuatro esquinas. side dice de que lado estaba. Devuelve true si le queda de frente, lo toque o no. */
    private boolean press(int i, int j, float[] link, int at) {
        float side = link[at], gap = link[at + 1];
        int i3 = 3 * i, j3 = 3 * j, r = 9 * j, ri = 9 * i, k = flat[j], p = (k + 1) % 3, q = (k + 2) % 3, ip = (flat[i] + 1) % 3, iq = (flat[i] + 2) % 3;
        double nx = side * turn[r + k], ny = side * turn[r + 3 + k], nz = side * turn[r + 6 + k], half = 0.46 * size;
        // Si ni la esquina que mas se acerca llega a tocarla, no hay nada mas que mirar.
        double cx = x[i3] - x[j3], cy = x[i3 + 1] - x[j3 + 1], cz = x[i3 + 2] - x[j3 + 2];
        double near = cx * nx + cy * ny + cz * nz - half * (Math.abs(turn[ri + ip] * nx + turn[ri + 3 + ip] * ny + turn[ri + 6 + ip] * nz) + Math.abs(turn[ri + iq] * nx + turn[ri + 3 + iq] * ny + turn[ri + 6 + iq] * nz));
        if (near >= gap) return cx * cx + cy * cy + cz * cz < 0.3 * size * size;
        boolean facing = false;
        for (int c = 0; c < 5; c++) {
            double a = c == 0 ? 0 : (c & 1) == 0 ? half : -half, b = c == 0 ? 0 : c <= 2 ? half : -half;
            double ax = turn[ri + ip] * a + turn[ri + iq] * b, ay = turn[ri + 3 + ip] * a + turn[ri + 3 + iq] * b, az = turn[ri + 6 + ip] * a + turn[ri + 6 + iq] * b;
            double dx = x[i3] + ax - x[j3], dy = x[i3 + 1] + ay - x[j3 + 1], dz = x[i3 + 2] + az - x[j3 + 2];
            double u = dx * turn[r + p] + dy * turn[r + 3 + p] + dz * turn[r + 6 + p], v = dx * turn[r + q] + dy * turn[r + 3 + q] + dz * turn[r + 6 + q];
            if (Math.abs(u) > 0.55 * size || Math.abs(v) > 0.55 * size) continue;
            facing |= c == 0;
            double deep = gap - (dx * nx + dy * ny + dz * nz);
            // Si ya estaba muy metido es que vienen de otro sitio: no se le pega un empujon.
            if (deep <= 0 || deep > 0.6 * size) continue;
            if (deep > gap) clashes++;
            facing = true;
            // Al llegar a lo que aguanta la chapa, el choque ya no guarda mas: se abolla. Por eso no devuelve el golpe.
            double most = press * Math.min(holds[i], holds[j]) / (0.12 * Math.min(mass[i], mass[j]) / (step * step));
            if (deep > most) {
                link[at + 1] = gap -= (float) (deep - most);
                deep = most;
            }
            double f = shove(j, i, nx, ny, nz, deep, c == 0 ? 1 : 0.4);
            if (f <= 0) continue;
            twist[j3] -= f * (dy * nz - dz * ny);
            twist[j3 + 1] -= f * (dz * nx - dx * nz);
            twist[j3 + 2] -= f * (dx * ny - dy * nx);
            if (c == 0) continue;
            twist[i3] += f * (ay * nz - az * ny);
            twist[i3 + 1] += f * (az * nx - ax * nz);
            twist[i3 + 2] += f * (ax * ny - ay * nx);
        }
        return facing;
    }

    /** Lo que giran a cada bloque los golpes en sus esquinas. */
    private final double[] twist;
    /** La velocidad de cada bloque antes de que las fuerzas de este paso la cambien. */
    final double[] old;
    /** El giro que llevaba cada bloque antes del paso. */
    private final double[] was;

    /** Empuja j para alla y i para aca. */
    private double shove(int i, int j, double nx, double ny, double nz, double deep, double part) {
        int i3 = 3 * i, j3 = 3 * j;
        double less = Math.min(mass[i], mass[j]), stiff = 0.12 * less / (step * step), in = nx * (v[j3] - v[i3]) + ny * (v[j3 + 1] - v[i3 + 1]) + nz * (v[j3 + 2] - v[i3 + 2]);
        // Dos chapas que chocan no rebotan: casi todo lo que traian se queda en abollarlas.
        // Y no puede empujar mas de lo que aguanta la mas floja: antes se abolla.
        double f = Math.max(0, Math.min(part * (stiff * deep - 0.3 * less / step * in), press * Math.min(holds[i], holds[j])));
        touch[i3] -= f * nx;
        touch[i3 + 1] -= f * ny;
        touch[i3 + 2] -= f * nz;
        touch[j3] += f * nx;
        touch[j3 + 1] += f * ny;
        touch[j3 + 2] += f * nz;
        return f;
    }

    /** Con que parte de lo que aguanta estirada cede una chapa al apretarla contra otra de punta. Estimado; casi no cambia el resultado: ver la prueba de sensibilidad en Tres. */
    public double press = 0.35;

    /** Lo que aguanta la chapa de cada bloque, en newton. */
    private double[] holds;
    /** Hacia donde mira la chapa de cada bloque: el eje por el que tiene menos vecinos. */
    private byte[] flat;
    /** Lo que pueden acercarse: el grueso de contacto, o menos si ya estaban mas juntos cuando se encontraron. Asi dos chapas recien separadas no salen despedidas. */
    private float[][] links = {};
    private java.util.HashMap<Long, float[]> sides = new java.util.HashMap<>();

    /** De que lado de la chapa de j esta i, con signo, y lo cerca que llega alguno de sus puntos. */
    private void meet(int i, int j, float[] out, int at) {
        int r = 9 * j, ri = 9 * i, k = flat[j], p = (k + 1) % 3, q = (k + 2) % 3, ip = (flat[i] + 1) % 3, iq = (flat[i] + 2) % 3;
        double w = (x[3 * i] - x[3 * j]) * turn[r + k] + (x[3 * i + 1] - x[3 * j + 1]) * turn[r + 3 + k] + (x[3 * i + 2] - x[3 * j + 2]) * turn[r + 6 + k], side = out[at] != 0 ? out[at] : w < 0 ? -1 : 1, least = 9 * size, half = 0.46 * size;
        for (int c = 0; c < 5; c++) {
            double a = c == 0 ? 0 : (c & 1) == 0 ? half : -half, b = c == 0 ? 0 : c <= 2 ? half : -half;
            double dx = x[3 * i] + turn[ri + ip] * a + turn[ri + iq] * b - x[3 * j], dy = x[3 * i + 1] + turn[ri + 3 + ip] * a + turn[ri + 3 + iq] * b - x[3 * j + 1], dz = x[3 * i + 2] + turn[ri + 6 + ip] * a + turn[ri + 6 + iq] * b - x[3 * j + 2];
            if (Math.abs(dx * turn[r + p] + dy * turn[r + 3 + p] + dz * turn[r + 6 + p]) > 0.6 * size || Math.abs(dx * turn[r + q] + dy * turn[r + 3 + q] + dz * turn[r + 6 + q]) > 0.6 * size) continue;
            least = Math.min(least, side * (dx * turn[r + k] + dy * turn[r + 3 + k] + dz * turn[r + 6 + k]));
        }
        // La primera vez vale lo cerca que esten; despues, lo mas que se hayan separado, hasta el grueso de contacto.
        out[at + 1] = (float) Math.min(SKIN * size, out[at] == 0 ? least : Math.max(out[at + 1], least));
        out[at] = (float) side;
    }

    /** De quien monta la estructura: hacia donde mira la chapa de cada bloque. */
    public void faces(byte[] normal) {
        flat = normal.clone();
        weigh();
    }

    private void weigh() {
        holds = new double[n];
        for (int k = 0; k < m; k++) {
            holds[a[k]] = Math.max(holds[a[k]], of[k].maxN);
            holds[b[k]] = Math.max(holds[b[k]], of[k].maxN);
        }
    }

    private void pairs() {
        double reach = 1.45 * size;
        // Cada casilla del espacio, una lista encadenada sobre los propios bloques: sin objetos que crear ni tirar.
        int size2 = Integer.highestOneBit(Math.max(16, 2 * n)) << 1, mask = size2 - 1;
        if (heads.length != size2) {
            heads = new int[size2];
            after = new int[n];
            gx = new int[n];
            gy = new int[n];
            gz = new int[n];
        }
        Arrays.fill(heads, -1);
        for (int i = n - 1; i >= 0; i--) {
            gx[i] = (int) Math.floor(x[3 * i] / reach);
            gy[i] = (int) Math.floor(x[3 * i + 1] / reach);
            gz[i] = (int) Math.floor(x[3 * i + 2] / reach);
            int h = bucket(gx[i], gy[i], gz[i]) & mask;
            after[i] = heads[h];
            heads[h] = i;
        }
        if (flat == null) {
            flat = new byte[n];
            weigh();
            for (int i = 0; i < n; i++) {
                int best = 9;
                for (int k = 0; k < 3; k++) {
                    int near = (up[3 * i + k] >= 0 ? 1 : 0) + (down[3 * i + k] >= 0 ? 1 : 0);
                    if (near < best || near == best && k == 1) {
                        best = near;
                        flat[i] = (byte) k;
                    }
                }
            }
        }
        java.util.HashMap<Long, float[]> now = new java.util.HashMap<>(Math.max(16, 2 * count));
        count = 0;
        double most = reach * reach;
        for (int i = 0; i < n; i++) {
            double x0 = x[3 * i], y0 = x[3 * i + 1], z0 = x[3 * i + 2];
            for (int c = 0; c < 27; c++) {
                int ax = gx[i] + c % 3 - 1, ay = gy[i] + c / 3 % 3 - 1, az = gz[i] + c / 9 - 1;
                for (int j = heads[bucket(ax, ay, az) & mask]; j >= 0; j = after[j]) {
                    if (j <= i || gx[j] != ax || gy[j] != ay || gz[j] != az) continue;
                    double dx = x[3 * j] - x0, dy = x[3 * j + 1] - y0, dz = x[3 * j + 2] - z0;
                    if (dx * dx + dy * dy + dz * dz > most || joined(i, j)) continue;
                    if (2 * count + 2 > pairs.length) pairs = Arrays.copyOf(pairs, Math.max(1024, 2 * pairs.length));
                    if (count >= links.length) links = Arrays.copyOf(links, Math.max(512, 2 * links.length));
                    // De que lado estaba cada uno la primera vez que se acercaron: no puede cambiar.
                    long who = (long) i << 32 | j;
                    float[] both = sides.get(who);
                    if (both == null) both = new float[4];
                    meet(i, j, both, 0);
                    meet(j, i, both, 2);
                    now.put(who, both);
                    links[count] = both;
                    pairs[2 * count] = i;
                    pairs[2 * count++ + 1] = j;
                }
            }
        }
        sides = now;
    }

    private int[] heads = {}, after = {}, gx = {}, gy = {}, gz = {};

    private static int bucket(int x, int y, int z) {
        int h = x * 0x27D4EB2D ^ y * 0x165667B1 ^ z * 0x9E3779B1;
        return h ^ h >>> 15;
    }

    /** Si dos bloques estan unidos, o eran vecinos en esquina y siguen unidos por otro. */
    private boolean joined(int i, int j) {
        int dx = cx[j] - cx[i], dy = cy[j] - cy[i], dz = cz[j] - cz[i], far = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
        if (far == 1) {
            int k = dx != 0 ? 0 : dy != 0 ? 1 : 2, bond = dx + dy + dz > 0 ? up[3 * i + k] : down[3 * i + k];
            return bond >= 0 && !cut[bond];
        }
        if (far > 3 || Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1) return false;
        // Por la esquina: vale si algun camino de uniones enteras lleva de uno a otro.
        for (int k = 0; k < 3; k++) {
            int d = k == 0 ? dx : k == 1 ? dy : dz;
            if (d == 0) continue;
            int bond = d > 0 ? up[3 * i + k] : down[3 * i + k];
            if (bond < 0 || cut[bond]) continue;
            int mid = d > 0 ? b[bond] : a[bond];
            if (joined(mid, j)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- lo que ha quedado

    /** El giro y el sitio del barco entero, para poder contar solo lo que se ha deformado: matriz, centro de ahora y centro de antes. */
    private double[][] whole;
    private byte[] side;

    /**
     * Busca como se ha movido el barco en conjunto, fijandose en los bloques que siguen sanos. Desde aqui las esquinas se cuentan respecto a eso. Devuelve la matriz por filas.
     */
    public double[] settle() {
        side = null;
        whole = new double[][]{rigid()};
        return whole[0];
    }

    /** Lo mismo, solo para mirarlo: las esquinas se siguen contando como antes. */
    public double[] rigid() {
        double[] sum = new double[4], now = new double[3], was = new double[3];
        double all = 0;
        for (int i = 0; i < n; i++) {
            double k = 1;
            for (int c = 0; c < 3; c++) for (int bond : new int[]{up[3 * i + c], down[3 * i + c]}) if (bond >= 0) k *= cut[bond] ? 0 : 1 / (1 + 40 * (Math.abs(slack[6 * bond]) + Math.abs(slack[6 * bond + 1]) + Math.abs(slack[6 * bond + 2]) + Math.abs(slack[6 * bond + 3]) + Math.abs(slack[6 * bond + 4])));
            all += gather(i, k, sum, now, was);
        }
        return fit(sum, now, was, all);
    }

    /** Lo mismo cuando se ha partido en dos: cada mitad se mide desde su propio extremo, que es lo que sigue unido al resto del barco. sides dice de que mitad es cada bloque, 0 o 1, y ends cuales cuentan. */
    public void loosen() {
        side = null;
        whole = null;
    }

    public void settle(byte[] sides, boolean[] ends) {
        double[][] all = new double[2][];
        for (int s = 0; s < 2; s++) {
            double[] sum = new double[4], now = new double[3], was = new double[3];
            double k = 0;
            for (int i = 0; i < n; i++) if (ends[i] && sides[i] == s) k += gather(i, 1, sum, now, was);
            all[s] = fit(sum, now, was, k);
        }
        side = sides;
        whole = all;
    }

    private double gather(int i, double k, double[] sum, double[] now, double[] was) {
        int s = 4 * i;
        double sign = spin[s] * sum[0] + spin[s + 1] * sum[1] + spin[s + 2] * sum[2] + spin[s + 3] * sum[3] < 0 ? -k : k;
        for (int c = 0; c < 4; c++) sum[c] += sign * spin[s + c];
        for (int c = 0; c < 3; c++) now[c] += k * x[3 * i + c];
        was[0] += k * (cx[i] + 0.5) * size;
        was[1] += k * (cy[i] + 0.5) * size;
        was[2] += k * (cz[i] + 0.5) * size;
        return k;
    }

    private static double[] fit(double[] sum, double[] now, double[] was, double all) {
        double l = Math.sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2] + sum[3] * sum[3]), qx = sum[0] / l, qy = sum[1] / l, qz = sum[2] / l, qw = sum[3] / l;
        return new double[]{1 - 2 * (qy * qy + qz * qz), 2 * (qx * qy - qz * qw), 2 * (qx * qz + qy * qw), 2 * (qx * qy + qz * qw), 1 - 2 * (qx * qx + qz * qz), 2 * (qy * qz - qx * qw), 2 * (qx * qz - qy * qw), 2 * (qy * qz + qx * qw), 1 - 2 * (qx * qx + qy * qy),
                now[0] / all, now[1] / all, now[2] / all, was[0] / all, was[1] / all, was[2] / all};
    }

    /** Unos bloques que se mueven como uno solo, girando a esa velocidad. along, si no es NaN, la velocidad que llevan por ese eje; por level no se mueven, y por lo demas llevan la que les deja el resto. */
    public void clamp(int[] who, double[] turning, int axis, double along, int level) {
        double m = 0;
        double[] c = new double[3], u = new double[3];
        for (int i : who) {
            m += mass[i];
            for (int k = 0; k < 3; k++) {
                c[k] += mass[i] * x[3 * i + k];
                u[k] += mass[i] * v[3 * i + k];
            }
        }
        for (int k = 0; k < 3; k++) {
            c[k] /= m;
            u[k] /= m;
        }
        if (!Double.isNaN(along)) u[axis] = along;
        u[level] = 0;
        for (int i : who) {
            double rx = x[3 * i] - c[0], ry = x[3 * i + 1] - c[1], rz = x[3 * i + 2] - c[2];
            v[3 * i] = u[0] + turning[1] * rz - turning[2] * ry;
            v[3 * i + 1] = u[1] + turning[2] * rx - turning[0] * rz;
            v[3 * i + 2] = u[2] + turning[0] * ry - turning[1] * rx;
            for (int k = 0; k < 3; k++) w[3 * i + k] = turning[k];
        }
    }

    /** Cuanto se ha movido un punto de un bloque: local, de 0 a 1 en cada eje. */
    private void shift(int i, double lx, double ly, double lz, double[] out) {
        int r = 9 * i;
        double ux = (lx - 0.5) * size, uy = (ly - 0.5) * size, uz = (lz - 0.5) * size;
        double px = x[3 * i] + turn[r] * ux + turn[r + 1] * uy + turn[r + 2] * uz, py = x[3 * i + 1] + turn[r + 3] * ux + turn[r + 4] * uy + turn[r + 5] * uz, pz = x[3 * i + 2] + turn[r + 6] * ux + turn[r + 7] * uy + turn[r + 8] * uz;
        if (this.whole != null) {
            double[] whole = this.whole[side == null ? 0 : side[i]];
            double ax = px - whole[9], ay = py - whole[10], az = pz - whole[11];
            px = whole[0] * ax + whole[3] * ay + whole[6] * az + whole[12];
            py = whole[1] * ax + whole[4] * ay + whole[7] * az + whole[13];
            pz = whole[2] * ax + whole[5] * ay + whole[8] * az + whole[14];
        }
        out[0] += px - (cx[i] + lx) * size;
        out[1] += py - (cy[i] + ly) * size;
        out[2] += pz - (cz[i] + lz) * size;
    }

    /**
     * El acero de un barco no es todo igual: de una colada a otra el limite cambia un siete por ciento arriba o abajo, y lo que se estira antes de romper, bastante mas. Cada plancha,
     * de unos cuatro metros, sale de una colada; y dentro de ella cada tira tiene lo suyo. Es lo que hace que una rotura vaya en zigzag buscando lo mas flojo.
     */
    public void mix(int seed) {
        for (int k = 0; k < m; k++) {
            int i = a[k], u = (int) Math.floor(cx[i] * size / 4), v = (int) Math.floor(cy[i] * size / 4), w = (int) Math.floor(cz[i] * size / 4), own = cy[i] * 31 + cz[i];
            strong[k] = (float) (1 + 0.14 * (Strain.hash(u, v * 31 + w, seed + 3 * axis[k]) - 0.5) + 0.04 * (Strain.hash(cx[i], own, seed + 7 + axis[k]) - 0.5));
            tough[k] = (float) ((0.75 + 0.5 * Strain.hash(u, v * 31 + w, seed + 11 + axis[k])) * (0.8 + 0.4 * Strain.hash(cx[i], own, seed + 17 + axis[k])));
        }
    }

    /** Para las pruebas: el acero, todo igual. */
    void even() {
        Arrays.fill(strong, 1);
        Arrays.fill(tough, 1);
    }

    /** De que ha muerto cada union rota: tirando de ella, cortada, o apretada y doblada. */
    public final int[] why = new int[3];

    /** Lo que se ha movido cada esquina de un bloque, en metros: ocho por tres. Los bloques que siguen unidos comparten esquina; si la union esta rota, cada uno tiene la suya y se ve el hueco. */
    public void corners(int i, float[] out) {
        double[] sum = new double[3];
        for (int c = 0; c < 8; c++) {
            int gx = c & 1, gy = c >> 1 & 1, gz = c >> 2;
            Arrays.fill(sum, 0);
            int seen = 1, count = 0;
            int[] todo = {i, -1, -1, -1, -1, -1, -1, -1};
            // De bloque en bloque alrededor de la esquina, solo por uniones enteras.
            for (int t = 0; t < 8 && todo[t] >= 0; t++) {
                int j = todo[t], ox = cx[j] - cx[i], oy = cy[j] - cy[i], oz = cz[j] - cz[i];
                shift(j, gx - ox, gy - oy, gz - oz, sum);
                count++;
                for (int k = 0; k < 3; k++) {
                    int g = k == 0 ? gx : k == 1 ? gy : gz, d = k == 0 ? ox : k == 1 ? oy : oz, way = g == 1 ? 1 : -1;
                    int bond = d == 0 ? way > 0 ? up[3 * j + k] : down[3 * j + k] : way > 0 ? down[3 * j + k] : up[3 * j + k];
                    if (bond < 0 || cut[bond]) continue;
                    int o = a[bond] == j ? b[bond] : a[bond], bit = 1 << (Math.abs(cx[o] - cx[i]) | Math.abs(cy[o] - cy[i]) << 1 | Math.abs(cz[o] - cz[i]) << 2);
                    if ((seen & bit) != 0) continue;
                    seen |= bit;
                    for (int s = 0; s < 8; s++) if (todo[s] < 0) {
                        todo[s] = o;
                        break;
                    }
                }
            }
            for (int k = 0; k < 3; k++) out[3 * c + k] = (float) (sum[k] / count);
        }
    }

    /**
     * Un palo que se ha doblado queda en tramos rectos unidos por uno o dos codos, que es como queda un tubo de verdad; el calculo, con un nudo cada varios metros, lo deja en curva. Se
     * buscan los codos que explican la curva y se pone recto lo de en medio. Devuelve como estaba, para poder seguir calculando desde ahi.
     */
    double[][] straight() {
        double[][] kept = {x.clone(), turn.clone()};
        boolean[] seen = new boolean[m];
        int[] line = new int[n + 1];
        for (int k = 0; k < m; k++) {
            if (!lone[k] || seen[k] || cut[k]) continue;
            int at = k, ax = axis[k];
            for (int d; (d = down[3 * a[at] + ax]) >= 0 && lone[d] && !cut[d] && alone(a[at], ax); ) at = d;
            int count = 0;
            line[count++] = a[at];
            for (int d = at; d >= 0 && lone[d] && !cut[d]; d = up[3 * b[d] + ax]) {
                seen[d] = true;
                line[count++] = b[d];
                if (!alone(b[d], ax)) break;
            }
            if (count < 3) continue;
            boolean[] bend = new boolean[count];
            bend[0] = bend[count - 1] = true;
            elbows(line, bend, 0, count - 1, 0.35 * size);
            for (int from = 0, to; from < count - 1; from = to) {
                to = from + 1;
                while (!bend[to]) to++;
                double[] way = new double[3];
                double l = 0;
                for (int c = 0; c < 3; c++) {
                    way[c] = kept[0][3 * line[to] + c] - kept[0][3 * line[from] + c];
                    l += way[c] * way[c];
                }
                l = Math.sqrt(l);
                if (l < 0.3 * size * (to - from)) continue;
                for (int c = 0; c < 3; c++) way[c] /= l;
                for (int i = from; i <= to; i++) {
                    int o = line[i];
                    if (i > from && i < to) for (int c = 0; c < 3; c++) x[3 * o + c] = kept[0][3 * line[from] + c] + way[c] * l * (i - from) / (to - from);
                    // En el codo, a medias entre un tramo y otro; donde nace de la cubierta manda la cubierta.
                    if (alone(o, ax)) aim(o, ax, way, i == to && to < count - 1 ? 1 : i == from && from > 0 ? 0.5 : 1);
                }
            }
        }
        return kept;
    }

    /** Los bloques que son un tramo de palo, y hacia que eje va cada uno: de dos en dos, bloque y eje. */
    int[] poles() {
        int[] out = new int[2 * n];
        int c = 0;
        for (int i = 0; i < n; i++) for (int ax = 0; ax < 3; ax++) if ((up[3 * i + ax] >= 0 || down[3 * i + ax] >= 0) && alone(i, ax)) {
            out[c++] = i;
            out[c++] = ax;
            break;
        }
        return Arrays.copyOf(out, c);
    }

    /** Lo que empuja de lado a esos tramos el agua quieta por la que pasan. drag, en newton por cada metro por segundo al cuadrado. */
    void stream(int[] poles, double drag) {
        for (int c = 0; c < poles.length; c += 2) {
            int i = 3 * poles[c], r = 3 * i + poles[c + 1];
            double ux = turn[r], uy = turn[r + 3], uz = turn[r + 6], along = v[i] * ux + v[i + 1] * uy + v[i + 2] * uz;
            double sx = v[i] - along * ux, sy = v[i + 1] - along * uy, sz = v[i + 2] - along * uz, k = -drag * Math.min(40, Math.sqrt(sx * sx + sy * sy + sz * sz));
            load[i] = k * sx;
            load[i + 1] = k * sy;
            load[i + 2] = k * sz;
        }
    }

    void restore(double[][] kept) {
        System.arraycopy(kept[0], 0, x, 0, x.length);
        System.arraycopy(kept[1], 0, turn, 0, turn.length);
    }

    private void elbows(int[] line, boolean[] bend, int from, int to, double off) {
        if (to - from < 2) return;
        int p = 3 * line[from], q = 3 * line[to], worst = -1;
        double dx = x[q] - x[p], dy = x[q + 1] - x[p + 1], dz = x[q + 2] - x[p + 2], l = Math.max(1e-9, dx * dx + dy * dy + dz * dz), most = off * off;
        for (int i = from + 1; i < to; i++) {
            int o = 3 * line[i];
            double ux = x[o] - x[p], uy = x[o + 1] - x[p + 1], uz = x[o + 2] - x[p + 2], t = Math.max(0, Math.min(1, (ux * dx + uy * dy + uz * dz) / l));
            double d = sq(ux - t * dx) + sq(uy - t * dy) + sq(uz - t * dz);
            if (d > most) {
                most = d;
                worst = i;
            }
        }
        if (worst < 0) return;
        bend[worst] = true;
        elbows(line, bend, from, worst, off);
        elbows(line, bend, worst, to, off);
    }

    /** Gira un bloque lo justo para que ese eje suyo mire hacia alli, o solo parte de lo que le falta. */
    private void aim(int i, int ax, double[] way, double share) {
        int r = 9 * i;
        double ux = turn[r + ax], uy = turn[r + 3 + ax], uz = turn[r + 6 + ax], kx = uy * way[2] - uz * way[1], ky = uz * way[0] - ux * way[2], kz = ux * way[1] - uy * way[0], s = Math.sqrt(kx * kx + ky * ky + kz * kz);
        if (s < 1e-6) return;
        double angle = share * Math.atan2(s, ux * way[0] + uy * way[1] + uz * way[2]), co = Math.cos(angle), si = Math.sin(angle);
        kx /= s;
        ky /= s;
        kz /= s;
        for (int c = 0; c < 3; c++) {
            double vx = turn[r + c], vy = turn[r + 3 + c], vz = turn[r + 6 + c], dot = (kx * vx + ky * vy + kz * vz) * (1 - co);
            turn[r + c] = vx * co + (ky * vz - kz * vy) * si + kx * dot;
            turn[r + 3 + c] = vy * co + (kz * vx - kx * vz) * si + ky * dot;
            turn[r + 6 + c] = vz * co + (kx * vy - ky * vx) * si + kz * dot;
        }
    }

    /** Lo que se mueve un punto que va unido a ese bloque como si fueran una sola pieza, contado desde su esquina y en bloques de estos. */
    void carry(int i, double lx, double ly, double lz, double[] out) {
        Arrays.fill(out, 0);
        shift(i, lx, ly, lz, out);
    }

    /** Las esquinas de algo que cuelga de ese bloque, a esa distancia de el: se mueve y gira con el, entero. */
    public void corners(int i, int dx, int dy, int dz, float[] out) {
        double[] sum = new double[3];
        for (int c = 0; c < 8; c++) {
            Arrays.fill(sum, 0);
            shift(i, dx + (c & 1), dy + (c >> 1 & 1), dz + (c >> 2), sum);
            for (int k = 0; k < 3; k++) out[3 * c + k] = (float) sum[k];
        }
    }

    public double kinetic() {
        double e = 0;
        for (int i = 0; i < n; i++) e += 0.5 * mass[i] * (v[3 * i] * v[3 * i] + v[3 * i + 1] * v[3 * i + 1] + v[3 * i + 2] * v[3 * i + 2]) + 0.5 * inertia[i] * (w[3 * i] * w[3 * i] + w[3 * i + 1] * w[3 * i + 1] + w[3 * i + 2] * w[3 * i + 2]);
        return e;
    }

    public double spentAll() {
        double e = 0;
        for (double d : spent) e += d;
        return e;
    }

    /** Fuerza a lo largo que lleva una union. */
    public double axial(int k) {
        return held[6 * k];
    }

    /** Julios que se ha llevado la amortiguacion interna. */
    public double lossy() {
        double sum = 0;
        for (double v : lossy) sum += v;
        return sum;
    }

    /** Energia elastica que guardaban las uniones al partirse: se va en vibracion y en la propia grieta. */
    public double snapped;
    double[] lossy;
    /** El segundo eje de cada tira, en el espacio. */
    private double[] guide;

    /** Energia elastica que guarda una union. */
    double stored(int k) {
        Section s = of[k];
        int h = 6 * k;
        double p1 = held[h + 1], q1 = held[h + 2], p2 = held[h + 3], q2 = held[h + 4];
        return 0.5 * (sq(held[h]) / s.axial + bent(p1, p2, s.bendP, s.softP) + bent(q1, q2, s.bendQ, s.softQ) + sq(held[h + 5]) / s.twist);
    }

    /** De los momentos de las dos puntas a su energia: la inversa de la rigidez de una viga con cortante. */
    private static double bent(double m1, double m2, double bend, double soft) {
        double a = bend * (4 + soft) / (1 + soft), b = bend * (2 - soft) / (1 + soft), det = a * a - b * b;
        return (a * m1 * m1 - 2 * b * m1 * m2 + a * m2 * m2) / det;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** Lo que se estira el acero en la estriccion de una union al partirse; cero si es una costura o es quebradizo. */
    double neck(int k) {
        Section s = of[k];
        return s.riveted || s.plate.steel.brittle ? 0 : s.plate.steel.neck;
    }

    public Section section(int k) {
        return of[k];
    }
}
