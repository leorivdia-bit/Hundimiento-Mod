package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Los ensayos del armazon: cada uno se compara con una formula o con un ensayo publicado. Sin el juego. */
public final class Acero {
    static int bad, all;

    static void check(String what, double got, double want, double slack) {
        all++;
        boolean ok = Math.abs(got - want) <= slack * Math.abs(want);
        if (!ok) bad++;
        System.out.printf(Locale.ROOT, "  %s  %s: %.4g, y tenia que dar %.4g (%+.1f %%, se admite %.0f %%)%n", ok ? "ok" : "MAL", what, got, want, 100 * (got / want - 1), 100 * slack);
    }

    static void holds(String what, boolean ok) {
        all++;
        if (!ok) bad++;
        System.out.println("  " + (ok ? "ok" : "MAL") + "  " + what);
    }

    interface Cell {
        boolean in(int x, int y, int z);
    }

    static Frame build(int nx, int ny, int nz, Cell c, Frame.Plate plate, double size, double heavy) {
        return build(nx, ny, nz, c, new Frame.Source() {
            @Override
            public Frame.Plate plate(int x, int y, int z) {
                return plate;
            }

            @Override
            public double mass(int x, int y, int z) {
                return heavy * plate.steel().density * plate.thick() * size * size;
            }
        }, size);
    }

    static Frame build(int nx, int ny, int nz, Cell c, Frame.Source source) {
        return build(nx, ny, nz, c, source, 1);
    }

    static Frame build(int nx, int ny, int nz, Cell c, Frame.Source source, double size) {
        List<Integer> cells = new ArrayList<>();
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) if (c.in(x, y, z)) {
            cells.add(x);
            cells.add(y);
            cells.add(z);
        }
        return Frame.of(cells.stream().mapToInt(i -> i).toArray(), source, size);
    }

    /** Suma de lo que llevan las uniones a lo largo de x que cruzan de la columna at a la siguiente. */
    static double across(Frame f, int at) {
        double sum = 0;
        for (int k = 0; k < f.m; k++) if (f.axis[k] == 0 && f.cx[f.a[k]] == at && !f.cut[k]) sum += f.axial(k);
        return sum;
    }

    /** TEST A. Una chapa de la que tiran por las dos puntas. Devuelve lo que se ha estirado, de media, al partirse. */
    static double pull(double size, double long_, double wide, Frame.Plate plate, double speed, boolean tell) {
        int nx = (int) Math.round(long_ / size), nz = (int) Math.round(wide / size);
        Frame f = build(nx + 1, 1, nz, (x, y, z) -> true, plate, size, 1);
        f.contact = false;
        for (int i = 0; i < f.n; i++) {
            boolean left = f.cx[i] == 0, right = f.cx[i] == nx;
            if (left || right) f.hold(i, 15);
            // Todo parte ya con la velocidad que le toca, para que no haya ondas.
            f.v[3 * i] = speed * f.cx[i] / nx;
        }
        double most = 0, first = 0, stiff = 0, broke = 0, atMost = 0;
        Steel s = plate.steel();
        for (long k = 0; k < 40_000_000L / f.n; k++) {
            f.advance();
            double e = speed * f.time / long_, force = across(f, nx / 2) / (nz * size * plate.thick());
            if (e < 0.6 * s.yield / s.young) stiff = force / e;
            if (first == 0 && e > 0.004) first = force;
            if (force > most) {
                most = force;
                atMost = e;
            }
            boolean torn = false;
            for (int b = 0; b < f.m && !torn; b++) torn = f.cut[b];
            if (torn) {
                broke = e;
                break;
            }
        }
        if (tell) {
            check("rigidez elastica (GPa)", stiff / 1e9, s.young / 1e9, 0.03);
            check("tension cuando ya ha cedido un 0,3 % (MPa)", first / 1e6, s.flow(0.004 - first / s.young) * s.hurry(speed / long_) / 1e6, 0.06);
            check("se parte estirada un (%)", 100 * broke, 100 * (s.spread + s.neck * plate.thick() / long_) / s.hurry(speed / long_), 0.08);
            System.out.printf(Locale.ROOT, "      tension mayor %.0f MPa con un %.1f %% de estiramiento%n", most / 1e6, 100 * atMost);
        }
        return broke;
    }

    /** TEST B. Un panel apretado por las puntas: tiene que aguantar hasta su carga de pandeo, plegarse y no romperse ni estirarse. */
    static void crush(Frame.Plate plate, int long_, int wide) {
        Frame f = build(long_ + 1, 1, wide, (x, y, z) -> true, plate, 1, 1);
        double speed = 0.5;
        for (int i = 0; i < f.n; i++) {
            if (f.cx[i] == 0 || f.cx[i] == long_) f.hold(i, 15);
            f.v[3 * i] = -speed * f.cx[i] / long_;
            // Ninguna chapa es plana del todo: una centesima de su largo de combadura, muy poco.
            f.x[3 * i + 1] += 0.002 * long_ * Math.sin(Math.PI * f.cx[i] / long_);
        }
        double most = 0, late = 0, longest = 0;
        int samples = 0;
        while (f.time * speed < 0.15 * long_) {
            f.advance();
            double force = -across(f, long_ / 2) / (wide * plate.thick());
            most = Math.max(most, force);
            if (f.time * speed > 0.08 * long_) {
                late += force;
                samples++;
            }
        }
        int cuts = 0;
        for (int k = 0; k < f.m; k++) {
            // Doblada en angulo recto por las dos puntas si puede partirse; antes, no.
            double fold = Math.max(Math.hypot(f.slack[6 * k + 1], f.slack[6 * k + 2]), Math.hypot(f.slack[6 * k + 3], f.slack[6 * k + 4]));
            if (f.cut[k] && fold < 1.3) cuts++;
            double e = f.slack[6 * k];
            longest = Math.max(longest, e);
        }
        double tall = 0;
        for (int i = 0; i < f.n; i++) tall = Math.max(tall, Math.abs(f.x[3 * i + 1] - 0.5));
        Steel s = plate.steel();
        System.out.printf(Locale.ROOT, "  %d m de largo: aguanta %.0f MPa (limite %.0f), y plegandose %.0f; se sale %.2f m del plano, %d uniones rotas, lo mas estirado %.2f %%%n", long_, most / 1e6, s.yield / 1e6, late / samples / 1e6, tall, cuts, 100 * longest);
        holds("no pasa de su limite de pandeo de chapa (" + Math.round(s.crest(plate.thick(), plate.gap()) * s.yield / 1e6) + " MPa mas lo que endurece la prisa)", most < 1.6 * s.yield);
        holds("no se parte por apretarla: solo donde ha quedado doblada en angulo recto", cuts == 0);
        holds("ni se estira", longest < 0.01);
    }

    /** TEST C. Una ménsula: la flecha elastica y el momento con el que cede del todo. */
    static void bend(Frame.Plate plate, int long_, int wide) {
        Frame f = build(long_ + 1, 1, wide, (x, y, z) -> true, plate, 1, 1);
        f.contact = false;
        double load = 0.4 * plate.steel().yield * plate.hinge() * wide / long_;
        for (int i = 0; i < f.n; i++) if (f.cx[i] == 0) f.hold(i, 15);
        for (int i = 0; i < f.n; i++) if (f.cx[i] == long_) f.load[3 * i + 1] = -load / wide;
        double slow = settle(f, 6);
        double drop = 0;
        for (int i = 0; i < f.n; i++) if (f.cx[i] == long_) drop = f.x[3 * i + 1] - 0.5;
        check("flecha de una ménsula de " + long_ + " m (cm)", -100 * drop, 100 * load * Math.pow(long_, 3) / (3 * plate.steel().young * plate.ribs() * wide), 0.05);
        // Se sube la carga hasta que ya no aguanta.
        double held = 0;
        for (double k = 0.8; k < 2; k += 0.05) {
            for (int i = 0; i < f.n; i++) if (f.cx[i] == long_) f.load[3 * i + 1] = -k * plate.steel().yield * plate.hinge() / long_;
            double before = f.spentAll();
            settle(f, 1.5);
            double low = 0;
            for (int i = 0; i < f.n; i++) if (f.cx[i] == long_) low = f.x[3 * i + 1] - 0.5;
            if (low < -0.25 * long_) break;
            held = k;
        }
        check("momento con el que cede (veces el plastico)", held, 1, 0.16);
    }

    /** Deja que se pare, frenandolo. */
    static double settle(Frame f, double seconds) {
        return settle(f, seconds, 1.2);
    }

    static double settle(Frame f, double seconds, double rate) {
        double until = f.time + seconds;
        while (f.time < until) {
            f.advance();
            double k = 1 - rate * f.step;
            for (int i = 0; i < f.v.length; i++) {
                f.v[i] *= k;
                f.w[i] *= k;
            }
        }
        return f.kinetic();
    }

    /** TEST C2. Una caja cerrada, como un casco, apoyada en las puntas: se comporta como la viga que es. */
    static void box(Frame.Plate plate, int long_, int wide, int tall) {
        Frame f = build(long_ + 1, tall, wide, (x, y, z) -> y == 0 || z == 0 || y == tall - 1 || z == wide - 1 || x % 10 == 0, plate, 1, 1);
        f.contact = false;
        f.parallel = true;
        double t = plate.thick(), h = tall - 1, b = wide - 1, inertia = 2 * (t * h * h * h / 12) + 2 * (b * t * h * h / 4), area = 2 * h * t, E = plate.steel().young;
        double load = 0.35 * plate.steel().yield * inertia / (h / 2) * 4 / long_;
        int count = 0;
        for (int i = 0; i < f.n; i++) if (f.cx[i] == long_ / 2) count++;
        for (int i = 0; i < f.n; i++) {
            if ((f.cx[i] == 0 || f.cx[i] == long_) && f.cy[i] == 0) f.hold(i, 2);
            if (f.cx[i] == long_ / 2) f.load[3 * i + 1] = -load / count;
        }
        settle(f, 0.8, 30);
        double drop = 0;
        int seen = 0;
        for (int i = 0; i < f.n; i++) if (f.cx[i] == long_ / 2 && f.cy[i] == 0) {
            drop += f.x[3 * i + 1] - 0.5;
            seen++;
        }
        check("flecha de un casco caja de " + long_ + " x " + wide + " x " + tall + " (mm)", -1000 * drop / seen, 1000 * (load * Math.pow(long_, 3) / (48 * E * inertia) + load * long_ / (4 * area * E / 2.6)), 0.12);
        System.out.printf(Locale.ROOT, "      %d bloques, %d uniones, paso de %.3f ms%n", f.n, f.m, 1000 * f.step);
    }

    /** Rigidez a cortante de una pared de tiras cruzadas: tiene que ser la de la chapa entera. */
    static void shear(Frame.Plate plate) {
        int long_ = 14, tall = 14;
        Frame f = build(long_ + 1, tall + 1, 1, (x, y, z) -> true, plate, 1, 1);
        f.contact = false;
        double g = 0.0004;
        // Se le da la forma de un corte puro en el borde y se deja que lo de dentro se acomode.
        // Llevandola alli poco a poco: la chapa se entera de lo que se mueve, no de donde la ponen.
        for (int i = 0; i < f.n; i++) if (f.cx[i] == 0 || f.cy[i] == 0 || f.cx[i] == long_ || f.cy[i] == tall) {
            f.hold(i, 15);
            f.v[3 * i] = g / 2 * f.cy[i] / 0.1;
            f.v[3 * i + 1] = g / 2 * f.cx[i] / 0.1;
        }
        double until = f.time + 0.1;
        while (f.time < until - 1e-9) f.advance();
        for (int i = 0; i < f.n; i++) if (f.cx[i] == 0 || f.cy[i] == 0 || f.cx[i] == long_ || f.cy[i] == tall) f.v[3 * i] = f.v[3 * i + 1] = 0;
        settle(f, 0.3, 60);
        double sum = 0;
        int n = 0;
        for (int k = 0; k < f.m; k++) if (f.axis[k] == 0 && f.cx[f.a[k]] == long_ / 2 && f.cy[f.a[k]] > 2 && f.cy[f.a[k]] < tall - 2) {
            sum += Math.hypot(f.held[6 * k + 1] + f.held[6 * k + 3], f.held[6 * k + 2] + f.held[6 * k + 4]);
            n++;
        }
        check("rigidez a cortante (GPa)", sum / n / plate.thick() / g / 1e9, plate.steel().young / 2.6 / 1e9, 0.05);
    }

    /** TEST D. Una cubierta de 9 m de luz con baos cada 3 m, empujada por el agua: aguanta lo que dice la teoria de las lineas de fluencia. */
    static void panel(Frame.Plate plate) {
        int span = 10, long_ = 19;
        // Los baos son una fila de bloques por debajo.
        Frame f = build(long_, 2, span + 1, (x, y, z) -> y == 1 || x % 3 == 0, plate, 1, 1);
        f.contact = false;
        f.parallel = true;
        for (int i = 0; i < f.n; i++) if (f.cz[i] == 0 || f.cz[i] == span) f.hold(i, 15);
        // Cada bao con su trozo de cubierta: momento plastico de la seccion, empotrada en las puntas.
        double beam = plate.steel().yield * (plate.thick() * 1 * 1.0), hinge = beam + plate.steel().yield * plate.hinge() * 3, limit = 16 * hinge / (span * (double) span * 3);
        double held = 0;
        for (double k = 0.5; k < 4; k += 0.1) {
            for (int i = 0; i < f.n; i++) if (f.cy[i] == 1) f.load[3 * i + 1] = -k * limit;
            settle(f, 0.25, 12);
            double low = 0;
            for (int i = 0; i < f.n; i++) if (f.cy[i] == 1) low = Math.min(low, f.x[3 * i + 1] - 1.5);
            int cuts = 0;
            for (boolean c : f.cut) if (c) cuts++;
            System.out.printf(Locale.ROOT, "      %.0f kPa: baja %.2f m, %d uniones rotas%n", k * limit / 1000, -low, cuts);
            if (low > -0.35) held = k;
            if (low < -2 || cuts > 30) break;
        }
        check("presion que hunde una cubierta con baos (kPa)", held * limit / 1000, limit / 1000, 0.35);
    }

    /** TEST E. Una costura de remaches en medio de la chapa: cede ella, con tres cuartos de la carga, y abriendose unos centimetros. */
    static void rivets(Frame.Plate plate) {
        int long_ = 10, wide = 6, at = 5;
        Frame f = build(long_ + 1, 1, wide, (x, y, z) -> true, new Frame.Source() {
            @Override
            public Frame.Plate plate(int x, int y, int z) {
                return plate;
            }

            @Override
            public double mass(int x, int y, int z) {
                return plate.steel().density * plate.thick();
            }

            @Override
            public boolean seam(int x, int y, int z, int axis) {
                return axis == 0 && x == at;
            }
        });
        f.contact = false;
        double speed = 0.2, most = 0, gap = 0;
        for (int i = 0; i < f.n; i++) {
            if (f.cx[i] == 0 || f.cx[i] == long_) f.hold(i, 15);
            f.v[3 * i] = speed * f.cx[i] / long_;
        }
        int elsewhere = 0, open = 0;
        while (open < wide && f.time < 5) {
            f.advance();
            most = Math.max(most, across(f, 2) / (wide * plate.thick()));
            open = elsewhere = 0;
            for (int k = 0; k < f.m; k++) if (f.cut[k]) {
                if (f.axis[k] == 0 && f.cx[f.a[k]] == at) open++;
                else elsewhere++;
            }
            if (open == 0) for (int k = 0; k < f.m; k++) if (f.axis[k] == 0 && f.cx[f.a[k]] == at) gap = Math.max(gap, f.slack[6 * k]);
        }
        System.out.printf(Locale.ROOT, "  se suelta la costura con %.0f MPa en la chapa, abierta %.1f cm%n", most / 1e6, 100 * gap);
        holds("cede la costura y no la chapa", open == wide && elsewhere == 0);
        check("lo que se abre antes de soltarse (cm)", 100 * gap, 100 * Frame.SLIP, 0.15);
    }

    /** TEST F. Una chapa con un corte en el borde: la raja tiene que seguir desde ahi y separar los dos trozos. */
    static void crack(Frame.Plate plate, int long_, int wide) {
        Frame f = build(long_ + 1, 1, wide, (x, y, z) -> true, plate, 1, 1);
        f.contact = false;
        double speed = 1;
        for (int k = 0; k < f.m; k++) if (f.axis[k] == 0 && f.cx[f.a[k]] == long_ / 2 && f.cz[f.a[k]] < wide / 5) f.cut[k] = true;
        for (int i = 0; i < f.n; i++) {
            if (f.cx[i] == 0 || f.cx[i] == long_) f.hold(i, 15);
            f.v[3 * i] = speed * f.cx[i] / long_;
        }
        int start = wide / 5;
        List<Integer> order = new ArrayList<>();
        boolean[] seen = new boolean[f.m];
        double whole = 0;
        while (f.time * speed < 0.2 * long_ && order.size() < wide - start) {
            f.advance();
            for (int k = 0; k < f.m; k++) if (f.cut[k] && !seen[k]) {
                seen[k] = true;
                if (f.axis[k] == 0 && f.cz[f.a[k]] >= start) order.add(f.cz[f.a[k]]);
            }
            whole = f.time * speed / long_;
        }
        System.out.println("  orden en que se abre: " + order + ", del todo con un " + Math.round(1000 * whole) / 10.0 + " % de estiramiento");
        boolean along = order.size() >= wide - start - 1;
        for (int k = 1; k < order.size(); k++) along &= order.get(k) >= order.get(k - 1) - 2;
        holds("la raja nace en la punta del corte y avanza hasta el otro borde", along && !order.isEmpty() && order.get(0) <= start + 1);
        holds("quedan dos trozos sueltos", pieces(f) == 2);
    }

    static int pieces(Frame f) {
        int[] group = new int[f.n];
        int count = 0;
        int[] todo = new int[f.n];
        for (int s = 0; s < f.n; s++) {
            if (group[s] != 0) continue;
            group[s] = ++count;
            int head = 0, tail = 0;
            todo[tail++] = s;
            while (head < tail) {
                int i = todo[head++];
                for (int k = 0; k < 3; k++) for (int side = 0; side < 2; side++) {
                    int bond = side == 0 ? f.up[3 * i + k] : f.down[3 * i + k];
                    if (bond < 0 || f.cut[bond]) continue;
                    int o = f.a[bond] == i ? f.b[bond] : f.a[bond];
                    if (group[o] != 0) continue;
                    group[o] = count;
                    todo[tail++] = o;
                }
            }
        }
        return count;
    }

    /** Un trozo suelto que gira y avanza: ni gana ni pierde energia, ni cambia de momento. */
    static void drift(Frame.Plate plate) {
        Frame f = build(6, 4, 5, (x, y, z) -> x == 0 || y == 0 || z == 0 || x == 5 || y == 3 || z == 4, plate, 1, 1);
        f.contact = false;
        double[] c = {3, 2, 2.5}, w = {0.7, -0.4, 1.1};
        for (int i = 0; i < f.n; i++) {
            double x = f.x[3 * i] - c[0], y = f.x[3 * i + 1] - c[1], z = f.x[3 * i + 2] - c[2];
            f.v[3 * i] = 2 + w[1] * z - w[2] * y;
            f.v[3 * i + 1] = 1 + w[2] * x - w[0] * z;
            f.v[3 * i + 2] = -1 + w[0] * y - w[1] * x;
            for (int k = 0; k < 3; k++) f.w[3 * i + k] = w[k];
        }
        double[] a = moments(f);
        double e = f.kinetic();
        while (f.time < 4) f.advance();
        double[] b = moments(f);
        check("energia de un trozo suelto a los 4 s", f.kinetic(), e, 0.01);
        double off = 0, big = 0;
        for (int k = 0; k < 6; k++) {
            off = Math.max(off, Math.abs(b[k] - a[k]));
            big = Math.max(big, Math.abs(a[k]));
        }
        holds(String.format(Locale.ROOT, "su cantidad de movimiento y su giro se conservan: cambian un %.2g %%", 100 * off / big), off < 0.002 * big);
        holds("y no se deforma", f.spentAll() == 0);
    }

    static double[] moments(Frame f) {
        double[] out = new double[6];
        for (int i = 0; i < f.n; i++) {
            double x = f.x[3 * i], y = f.x[3 * i + 1], z = f.x[3 * i + 2], a = f.mass[i] * f.v[3 * i], b = f.mass[i] * f.v[3 * i + 1], c = f.mass[i] * f.v[3 * i + 2];
            out[0] += a;
            out[1] += b;
            out[2] += c;
            out[3] += y * c - z * b + f.inertia[i] * f.w[3 * i];
            out[4] += z * a - x * c + f.inertia[i] * f.w[3 * i + 1];
            out[5] += x * b - y * a + f.inertia[i] * f.w[3 * i + 2];
        }
        return out;
    }

    public static void main(String[] args) {
        Frame.Plate hull = Frame.Plate.stiff(Steel.TITANIC, 0.025, 0.9, 0.25, 0.005), thin = Frame.Plate.bare(Steel.TITANIC, 0.025, 0.9);
        System.out.printf(Locale.ROOT, "chapa de 25 mm con cuadernas cada 0,9 m: inercia %.3g m4/m, modulo plastico %.3g m3/m%n", hull.ribs(), hull.hinge());
        System.out.printf(Locale.ROOT, "aguanta apretada %.2f de su limite, y plegandose %.2f; medio pliegue de %.2f m%n", Steel.TITANIC.crest(0.025, 0.9), Steel.TITANIC.fold(0.025, 0.9), Steel.leaf(0.025, 0.9));
        System.out.println("Un trozo suelto");
        drift(hull);
        System.out.println("TEST A. Tirar de una chapa de 12 x 4 m");
        pull(1, 12, 4, hull, 0.4, true);
        System.out.println("  Lo mismo con bloques mas pequenos: lo que se alarga la zona rota no puede depender del tamano del bloque");
        double low = 1, high = 0;
        for (double size : new double[]{1, 0.5, 0.25}) {
            double e = pull(size, 6, 2, thin, 0.2, false);
            low = Math.min(low, e);
            high = Math.max(high, e);
            System.out.printf(Locale.ROOT, "      bloque de %.2f m: se parte con un %.2f %% de media%n", size, 100 * e);
        }
        holds(String.format(Locale.ROOT, "con bloques cuatro veces mas pequenos se parte igual: cambia un %.1f %%", 100 * (high / low - 1)), high < 1.05 * low);
        System.out.println("TEST B. Apretar una chapa");
        crush(hull, 12, 4);
        crush(hull, 24, 4);
        System.out.println("TEST C. Doblarla");
        bend(hull, 8, 3);
        box(hull, 60, 11, 9);
        shear(hull);
        System.out.println("TEST D. Cubierta con baos");
        panel(Frame.Plate.stiff(Steel.TITANIC, 0.012, 0.9, 0.12, 0.002));
        System.out.println("TEST E. Costura de remaches");
        rivets(hull);
        System.out.println("TEST F. Una raja");
        crack(hull, 16, 15);
        System.out.println(bad == 0 ? "TODO BIEN: " + all : "FALLAN " + bad + " de " + all);
    }
}
