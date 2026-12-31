package com.leorivdia.hundimiento.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Un banco de pruebas para trozos de barco: se montan chapas, perfiles y cubiertas con sus espesores de verdad, se cargan, y se mira que les pasa. Los refuerzos no son pletinas:
 * llevan su ala, calculada como una chapa mas, que es lo que les impide tumbarse.
 */
public final class Banco {
    public static final int SHELL = 0, FRAME = 1, WEB = 2, STRINGER = 3, DECK = 4, BEAM = 5, PILLAR = 6;

    private record Cell(int x, int y, int z, int part, int normal, double thick) {
    }

    private final LinkedHashMap<Long, Cell> cells = new LinkedHashMap<>();
    public final double size;
    public final Steel steel;
    public Frame f;
    public int[] part;
    byte[] normal;
    public double[] thick;

    public Banco(double size, Steel steel) {
        this.size = size;
        this.steel = steel;
    }

    /** Una chapa: el eje al que mira, y desde donde hasta donde llega por cada eje, en nudos, las dos puntas incluidas. Lo que ya hay se respeta: asi se cruzan dos chapas. */
    public Banco sheet(int part, int normal, double thick, int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) cells.putIfAbsent(Frame.key(x, y, z), new Cell(x, y, z, part, normal, thick));
        return this;
    }

    /** heavy, cuantas veces mas masa que la de verdad: permite pasos mas largos en una prueba lenta. */
    public Banco build(double heavy, int seed) {
        int n = cells.size(), i = 0;
        int[] at = new int[3 * n];
        part = new int[n];
        normal = new byte[n];
        thick = new double[n];
        for (Cell c : cells.values()) {
            at[3 * i] = c.x;
            at[3 * i + 1] = c.y;
            at[3 * i + 2] = c.z;
            part[i] = c.part;
            normal[i] = (byte) c.normal;
            thick[i++] = c.thick;
        }
        java.util.HashMap<Double, Frame.Plate> known = new java.util.HashMap<>();
        f = Frame.of(at, new Frame.Source() {
            @Override
            public Frame.Plate plate(int x, int y, int z) {
                return known.computeIfAbsent(cells.get(Frame.key(x, y, z)).thick, t -> Frame.Plate.bare(steel, t, 4 * t));
            }

            @Override
            public double mass(int x, int y, int z) {
                return heavy * steel.density * size * size * cells.get(Frame.key(x, y, z)).thick;
            }

            @Override
            public boolean seam(int x, int y, int z, int axis) {
                if (!SEWN) return false;
                Cell one = cells.get(Frame.key(x, y, z)), two = cells.get(Frame.key(x + (axis == 0 ? 1 : 0), y + (axis == 1 ? 1 : 0), z + (axis == 2 ? 1 : 0)));
                return two != null && one.part != two.part;
            }
        }, size);
        f.parallel = true;
        f.faces(normal);
        f.mix(seed);
        this.heavy = heavy;
        return this;
    }

    private double heavy;
    /** Solo para probar: las uniones entre dos piezas distintas, como una costura remachada, con tres cuartos de lo que aguanta la chapa. */
    private static final boolean SEWN = Boolean.getBoolean("cosido");
    /** Julios que se ha llevado el freno general de advance. */
    public double damped;

    /** Kilos de verdad de un nudo. */
    public double kilos(int i) {
        return f.mass[i] / heavy;
    }

    public int at(int i, int axis) {
        return axis == 0 ? f.cx[i] : axis == 1 ? f.cy[i] : f.cz[i];
    }

    public Sheets sheets(int fine) {
        return new Sheets(f, new Sheets.Looks() {
            @Override
            public int normal(int i) {
                return normal[i];
            }

            @Override
            public double thick(int i) {
                return thick[i];
            }
        }, fine);
    }

    /** Algo rigido que empuja: devuelve lo metido que esta un punto y deja en out hacia donde lo saca. */
    public interface Ram {
        double deep(double x, double y, double z, double[] out);
    }

    /**
     * Algo rigido que se mueve a esa velocidad. Se llama desde advance, antes de mover nada. Cada nudo choca sin rebote: el que se le esta metiendo pasa a llevar su misma velocidad, y la fuerza es lo que ha
     * hecho falta para eso. Asi nadie recibe mas energia de la que pone quien empuja; el rebote de verdad, el de la estructura entera, sale de lo elastico que guarda la chapa. Devuelve la fuerza por cada eje, y lo que gastan el rozamiento y el choque, en vatios.
     */
    public double[] press(Ram ram, double vx, double vy, double vz, double grip) {
        double[] sum = new double[5], n = new double[3];
        for (int i = 0; i < f.n; i++) {
            int k = 3 * i;
            double d = ram.deep(f.x[k], f.x[k + 1], f.x[k + 2], n);
            if (d <= 0) continue;
            double ux = f.v[k] - vx, uy = f.v[k + 1] - vy, uz = f.v[k + 2] - vz, q = ux * n[0] + uy * n[1] + uz * n[2], out = Math.min(d / (40 * f.step), 0.25), add = out - q;
            if (add <= 0) continue;
            ux -= q * n[0];
            uy -= q * n[1];
            uz -= q * n[2];
            double go = Math.sqrt(ux * ux + uy * uy + uz * uz), rub = go < 1e-9 ? 0 : Math.min(grip * add, go) / go, m = f.mass[i] / f.step;
            double[] by = {add * n[0] - rub * ux, add * n[1] - rub * uy, add * n[2] - rub * uz};
            for (int a = 0; a < 3; a++) {
                f.v[k + a] += by[a];
                sum[a] += m * by[a];
            }
            // Lo que se pierde es el empujon por lo que se mueve el nudo de media en el paso respecto a quien empuja: lo que iba a escuadra es choque, y lo demas, rozamiento.
            double wx = (f.v[k] + f.old[k]) / 2 - vx, wy = (f.v[k + 1] + f.old[k + 1]) / 2 - vy, wz = (f.v[k + 2] + f.old[k + 2]) / 2 - vz;
            sum[4] -= m * add * (wx * n[0] + wy * n[1] + wz * n[2]);
            sum[3] += m * rub * (ux * wx + uy * wy + uz * wz);
        }
        return sum;
    }

    /** Un paso. calm, lo que se frena todo por segundo; between, lo que empuja: ver press. */
    public void advance(double calm, Runnable between) {
        f.advance(() -> {
            double k = 1 - calm * f.step;
            if (calm > 0) for (int i = 0; i < f.n; i++) for (int a = 0; a < 3; a++) {
                damped += 0.5 * f.mass[i] * f.v[3 * i + a] * f.v[3 * i + a] * (1 - k * k);
                f.v[3 * i + a] *= k;
            }
            if (between != null) between.run();
        });
    }

    /** Un paso empujando con algo rigido: lo mismo que devuelve press. */
    public double[] advance(double calm, Ram ram, double vx, double vy, double vz, double grip) {
        double[][] out = new double[1][];
        advance(calm, () -> out[0] = press(ram, vx, vy, vz, grip));
        return out[0];
    }

    /** Peso, y un suelo a esa altura. */
    public void ground(double level) {
        for (int i = 0; i < f.n; i++) f.weight[i] = 9.81 * f.mass[i];
        f.ground = new Frame.Ground() {
            @Override
            public double deep(double x, double y, double z) {
                return level - y;
            }

            @Override
            public double push(double deep) {
                return 4e7 * Math.min(1, deep / 0.05);
            }

            @Override
            public double grip() {
                return 0.5;
            }
        };
    }

    /** Un trozo suelto: sus nudos, sus kilos, su centro, su velocidad, su giro, los tres momentos de inercia y lo que mide por su lado mas estrecho. */
    public record Shard(List<Integer> nodes, double kilos, double[] at, double[] speed, double[] spin, double[] inertia, double narrow) {
    }

    /** Todo lo que ya no esta unido a la estructura. */
    public List<Shard> shards() {
        int main = f.group();
        java.util.TreeMap<Integer, List<Integer>> all = new java.util.TreeMap<>();
        for (int i = 0; i < f.n; i++) if (f.groupOf(i) != main) all.computeIfAbsent(f.groupOf(i), g -> new ArrayList<>()).add(i);
        List<Shard> out = new ArrayList<>();
        for (List<Integer> list : all.values()) {
            double m = 0;
            double[] c = new double[3], v = new double[3], turn = new double[3], j = new double[3];
            for (int i : list) {
                m += kilos(i);
                for (int k = 0; k < 3; k++) {
                    c[k] += kilos(i) * f.x[3 * i + k];
                    v[k] += kilos(i) * f.v[3 * i + k];
                }
            }
            for (int k = 0; k < 3; k++) {
                c[k] /= m;
                v[k] /= m;
            }
            for (int i : list) {
                double dx = f.x[3 * i] - c[0], dy = f.x[3 * i + 1] - c[1], dz = f.x[3 * i + 2] - c[2], own = kilos(i) * size * size / 12;
                j[0] += kilos(i) * (dy * dy + dz * dz) + own;
                j[1] += kilos(i) * (dx * dx + dz * dz) + own;
                j[2] += kilos(i) * (dx * dx + dy * dy) + own;
                double ux = f.v[3 * i] - v[0], uy = f.v[3 * i + 1] - v[1], uz = f.v[3 * i + 2] - v[2];
                turn[0] += kilos(i) * (dy * uz - dz * uy) + own * f.w[3 * i];
                turn[1] += kilos(i) * (dz * ux - dx * uz) + own * f.w[3 * i + 1];
                turn[2] += kilos(i) * (dx * uy - dy * ux) + own * f.w[3 * i + 2];
            }
            for (int k = 0; k < 3; k++) turn[k] /= Math.max(1e-9, j[k]);
            // Cuantos nudos de ancho tiene por donde menos: una tira de uno mide lo que un nudo.
            int narrow = 99;
            for (int i : list) {
                int p = (normal[i] + 1) % 3, q = (normal[i] + 2) % 3;
                narrow = Math.min(narrow, Math.min(1 + run(i, p), 1 + run(i, q)));
            }
            out.add(new Shard(list, m, c, v, turn, j, narrow * size));
        }
        return out;
    }

    private int run(int i, int axis) {
        int count = 0;
        for (int way = -1; way <= 1; way += 2) for (int j = i; ; count++) {
            int bond = way > 0 ? f.up[3 * j + axis] : f.down[3 * j + axis];
            if (bond < 0 || f.cut[bond]) break;
            j = way > 0 ? f.b[bond] : f.a[bond];
        }
        return count;
    }

    public int cuts() {
        int out = 0;
        for (boolean c : f.cut) if (c) out++;
        return out;
    }

    public int cuts(int part) {
        int out = 0;
        for (int k = 0; k < f.m; k++) if (f.cut[k] && Math.max(this.part[f.a[k]], this.part[f.b[k]]) == part) out++;
        return out;
    }

    /** Energia en julios: la que se ha quedado en doblar y rasgar, la elastica que devolveria al soltarla, y la de movimiento con la masa de verdad. */
    public double[] energy() {
        double elastic = 0;
        for (int k = 0; k < f.m; k++) if (!f.cut[k]) elastic += f.stored(k);
        return new double[]{f.spentAll(), elastic, f.kinetic() / heavy};
    }

    /** Lo que se ha estirado de forma permanente la union que mas, sin partirse. */
    public double longest() {
        double out = 0;
        for (int k = 0; k < f.m; k++) if (!f.cut[k]) out = Math.max(out, f.slack[6 * k] / size);
        return out;
    }

    // ---------------------------------------------------------------- las tres pruebas

    /** Un costado de 7,2 x 4,8 m: chapa de 12 mm, cuadernas en L cada 60 cm, un bularcama en T, dos palmejares y media cubierta. z crece hacia dentro. */
    public static Banco side(Steel steel, int seed) {
        return side(steel, seed, 1);
    }

    /** r, cuantas veces mas fina la malla: la estructura es la misma. */
    public static Banco side(Steel steel, int seed, int r) {
        Banco b = new Banco(0.15 / r, steel);
        int nx = 48 * r, ny = 32 * r, o = r - 1;
        b.sheet(SHELL, 2, 0.012, 0, nx - 1, 0, ny - 1, 0, 0);
        b.sheet(WEB, 0, 0.012, 24 * r, 24 * r, 0, ny - 1, 1, 4 * r + o).sheet(WEB, 2, 0.016, 23 * r, 25 * r + o, 0, ny - 1, 5 * r, 5 * r);
        b.sheet(DECK, 1, 0.010, 0, nx - 1, 24 * r, 24 * r, 1, 9 * r);
        for (int y : new int[]{8 * r, 16 * r}) b.sheet(STRINGER, 1, 0.010, 0, nx - 1, y, y, 1, 3 * r).sheet(STRINGER, 2, 0.014, 0, nx - 1, y - r, y - 1, 3 * r, 3 * r);
        for (int x = 4 * r; x < nx; x += 4 * r) if (x != 24 * r) b.sheet(FRAME, 0, 0.010, x, x, 0, ny - 1, 1, 2 * r).sheet(FRAME, 2, 0.012, x + 1, x + r, 0, ny - 1, 2 * r, 2 * r);
        b.build(Double.parseDouble(System.getProperty("masa", "1")), seed);
        for (int i = 0; i < b.f.n; i++) if (b.f.cx[i] == 0 || b.f.cx[i] == nx - 1 || b.f.cy[i] == 0 || b.f.cy[i] == ny - 1 || b.part[i] == DECK && b.f.cz[i] == 9 * r) b.f.hold(i, 15);
        return b;
    }

    /** Un costado mas pequeno, de 3,6 x 2,4 m, para repetirlo con muchas mallas: chapa de 12 mm, cinco cuadernas en L cada 60 cm y un palmejar. */
    public static Banco patch(Steel steel, int seed, int r) {
        Banco b = new Banco(0.15 / r, steel);
        int nx = 24 * r, ny = 16 * r;
        b.sheet(SHELL, 2, 0.012, 0, nx - 1, 0, ny - 1, 0, 0);
        b.sheet(STRINGER, 1, 0.010, 0, nx - 1, 5 * r, 5 * r, 1, 3 * r).sheet(STRINGER, 2, 0.014, 0, nx - 1, 4 * r, 5 * r - 1, 3 * r, 3 * r);
        for (int x = 4 * r; x < nx; x += 4 * r) b.sheet(FRAME, 0, 0.010, x, x, 0, ny - 1, 1, 2 * r).sheet(FRAME, 2, 0.012, x + 1, x + r, 0, ny - 1, 2 * r, 2 * r);
        b.build(Double.parseDouble(System.getProperty("masa", "1")), seed);
        for (int i = 0; i < b.f.n; i++) if (b.f.cx[i] == 0 || b.f.cx[i] == nx - 1 || b.f.cy[i] == 0 || b.f.cy[i] == ny - 1) b.f.hold(i, 15);
        return b;
    }

    /**
     * Un trozo de casco entero de 3,3 m de eslora por 5,4 de manga y 5,1 de alto: dos costados, doble fondo, dos cubiertas con sus baos, cuadernas en L cada 60 cm y una fila de puntales. y
     * es hacia arriba.
     */
    public static Banco hold(Steel steel, int seed) {
        Banco b = new Banco(0.15, steel);
        int nx = 22, nz = 36, ny = 34;
        b.sheet(SHELL, 1, 0.014, 0, nx - 1, 0, 0, 0, nz - 1);
        for (int z : new int[]{0, nz - 1}) b.sheet(SHELL, 2, 0.012, 0, nx - 1, 1, ny - 1, z, z);
        for (int y : new int[]{16, 32}) b.sheet(DECK, 1, 0.010, 0, nx - 1, y, y, 1, nz - 2);
        for (int x = 2; x < nx; x += 4) {
            b.sheet(FRAME, 0, 0.010, x, x, 1, ny - 1, 1, 2).sheet(FRAME, 2, 0.012, x + 1, x + 1, 1, ny - 1, 2, 2);
            b.sheet(FRAME, 0, 0.010, x, x, 1, ny - 1, nz - 3, nz - 2).sheet(FRAME, 2, 0.012, x + 1, x + 1, 1, ny - 1, nz - 3, nz - 3);
            for (int y : new int[]{16, 32}) b.sheet(BEAM, 0, 0.010, x, x, y - 2, y - 1, 3, nz - 4).sheet(BEAM, 1, 0.012, x + 1, x + 1, y - 2, y - 2, 3, nz - 4);
            b.sheet(BEAM, 0, 0.012, x, x, 1, 5, 3, nz - 4);
        }
        // Los puntales, tubos cuadrados de 30 centimetros.
        for (int x : new int[]{9}) for (int s = 0; s < 2; s++) {
            int y0 = s == 0 ? 1 : 17, y1 = s == 0 ? 15 : 31;
            b.sheet(PILLAR, 0, 0.010, x, x, y0, y1, 17, 19).sheet(PILLAR, 0, 0.010, x + 2, x + 2, y0, y1, 17, 19).sheet(PILLAR, 2, 0.010, x + 1, x + 1, y0, y1, 17, 17).sheet(PILLAR, 2, 0.010, x + 1, x + 1, y0, y1, 19, 19);
        }
        b.build(Double.parseDouble(System.getProperty("masa", "1")), seed);
        return b;
    }
}
