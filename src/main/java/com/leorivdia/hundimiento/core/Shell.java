package com.leorivdia.hundimiento.core;

import java.util.Arrays;
import java.util.HashMap;
import java.util.stream.IntStream;

/**
 * Chapa calculada con elementos de lamina de cuatro nudos, los de Belytschko, Lin y Tsay (1984), que son los que se usan para estudiar choques de barcos. Cada elemento lleva en sus ejes, que giran con el,
 * la tension en las dos direcciones, el cortante y varias capas en el espesor, asi que el coeficiente de Poisson, la flexion y la plasticidad salen de la misma cuenta y no hay que ponerlos aparte.
 * Todo se integra paso a paso, con la masa y la rigidez de verdad.
 * <p>
 * Cada elemento tiene sus cuatro esquinas propias. Las de elementos vecinos van cosidas en un nudo comun, y una grieta es descoser un borde: no se quita chapa, no desaparece masa.
 */
public final class Shell {
    /** Capas de Gauss en el espesor, de -1 a 1, y su peso. Cinco bastan para una chapa que se dobla y cede. */
    private static final double[] AT = {-0.9061798459, -0.5384693101, 0, 0.5384693101, 0.9061798459}, WEIGHT = {0.2369268851, 0.4786286705, 0.5688888889, 0.4786286705, 0.2369268851};
    static final int LAYERS = 5;
    private static final double NU = 0.3, SHEAR = 5 / 6.0;
    /** Rigidez que frena los modos de reloj de arena, los que el elemento no ve porque solo mira en su centro. Es una parte pequena de la suya, y lo que gasta se cuenta aparte: no debe pasar de unos pocos por ciento. */
    public double hourglass = Double.parseDouble(System.getProperty("arena", "0.03"));

    /** Cuanto se ata el giro de los nudos alrededor de la normal al de la chapa en su plano, en veces su rigidez a cortante. */
    public double drill = Double.parseDouble(System.getProperty("taladro", "0.1"));
    /** Cuanto se afloja el cortante que atraviesa la chapa cuando los elementos son mucho mas largos que ella es gruesa: evita que una malla torcida se bloquee, y desaparece al afinarla (MacNeal, 1978). */
    public double loose = Double.parseDouble(System.getProperty("suelto", "0"));

    /** Nudos y elementos. Los nudos crecen al rajarse la chapa. */
    public int n;
    public final int m;
    /** Nudos: donde estan, a que velocidad van y como giran. */
    public final double[] x, v, w, old, mass, inertia, load, start;
    public final int[] fixed;
    /** Elementos: sus cuatro nudos, seguidos, y su espesor. */
    public final int[] at;
    public final double[] thick, area;
    /** El espesor que tenia de nueva, y con el la masa, que no cambia. */
    public final double[] gauge;
    public final Steel[] steel;
    /** Tensiones de cada capa en los ejes del elemento (a lo largo, atravesado y cortante), y los dos cortantes que atraviesan la chapa. */
    final double[] stress, across, sand, turn;
    /** Lo que ha cedido cada capa, y el dano de cada una: con 1 se rompe. */
    public final double[] drawn, hurt;
    /** Lo que ha cedido la chapa de ese elemento, de media en su espesor. */
    public double stretched(int e) {
        double sum = 0;
        for (int l = 0; l < LAYERS; l++) sum += drawn[LAYERS * e + l];
        return sum / LAYERS;
    }

    private final double[] force;
    public double step, time;
    /** Balance, en julios. */
    public final double[] spent, sandy, stored;
    public double given;
    public boolean parallel = true;
    /** De cada nudo, las esquinas que cuelgan de el. */
    private int[] first, corner;

    public Shell(double[] points, int[] quads, double[] thick, Steel[] steel) {
        n = points.length / 3;
        m = quads.length / 4;
        // Sitio de sobra: lo mas roto que puede quedar es cada esquina por su lado.
        int most = Math.max(n, 4 * m);
        x = Arrays.copyOf(points, 3 * most);
        start = Arrays.copyOf(points, 3 * most);
        v = new double[3 * most];
        w = new double[3 * most];
        old = new double[6 * most];
        mass = new double[most];
        inertia = new double[most];
        load = new double[3 * most];
        fixed = new int[most];
        front = new double[3 * most];
        drag = new double[3 * most];
        bump = new double[3 * most];
        at = quads.clone();
        this.thick = thick.clone();
        gauge = thick.clone();
        this.steel = steel;
        area = new double[m];
        stress = new double[3 * LAYERS * m];
        across = new double[2 * m];
        sand = new double[5 * m];
        turn = new double[5 * m];
        drawn = new double[LAYERS * m];
        hurt = new double[LAYERS * m];
        force = new double[24 * m];
        spent = new double[m];
        sandy = new double[m];
        stored = new double[m];
        close = new double[m];
        spoiled = new boolean[m];
        way = new double[2 * m];
        rested = new int[m];
        crack = new boolean[most];
        whole = new byte[4 * m];
        origin = new int[most];
        for (int i = 0; i < most; i++) origin[i] = i;
        step = Double.MAX_VALUE;
        double[] f = new double[32];
        for (int e = 0; e < m; e++) {
            now(e, f);
            area[e] = f[17];
            double heft = steel[e].density * area[e] * thick[e], long_ = 0;
            for (int c = 0; c < 4; c++) {
                int i = at[4 * e + c], j = at[4 * e + (c + 1) % 4];
                mass[i] += heft / 4;
                // La inercia de giro de una chapa tan fina obligaria a pasos diminutos. Se le da la de un trozo del tamano del elemento, como en todos los programas de este tipo: solo cambia como vibra algo mas pequeno que un elemento.
                inertia[i] += heft / 4 * (thick[e] * thick[e] + area[e]) / 12;
                long_ = Math.max(long_, Math.sqrt(sq(x[3 * i] - x[3 * j]) + sq(x[3 * i + 1] - x[3 * j + 1]) + sq(x[3 * i + 2] - x[3 * j + 2])));
            }
            step = Math.min(step, 0.8 * area[e] / long_ / Math.sqrt(steel[e].young / (1 - NU * NU) / steel[e].density));
        }
        fresh = step;
        sew();
        for (int e = 0; e < m; e++) for (int k = 0; k < 4; k++) whole[4 * e + k] = (byte) sharing(at[4 * e + k], at[4 * e + (k + 1) % 4]);
    }

    private static double sq(double v) {
        return v * v;
    }

    private void sew() {
        first = new int[n + 1];
        if (corner == null) corner = new int[4 * m];
        for (int c : at) first[c + 1]++;
        for (int i = 0; i < n; i++) first[i + 1] += first[i];
        int[] next = first.clone();
        for (int c = 0; c < 4 * m; c++) corner[next[at[c]]++] = c;
    }

    /** Lo que ceden las capas de un elemento en un paso, y lo que tira de sus esquinas. */
    private void pull(int e, double dt, double[] f, double[] l) {
        // La geometria, a mitad de paso: asi un giro entero no estira nada.
        half(e, dt, f);
        double A = f[17], t = thick[e];
        Steel s = steel[e];
        double b10 = (f[12] - f[16]) / 2, b11 = (f[14] - f[10]) / 2, b20 = (f[15] - f[11]) / 2, b21 = (f[9] - f[13]) / 2;
        // Velocidades y giros en los ejes del elemento, quitando antes lo que gira entero: asi un elemento alabeado que da vueltas no se deforma. l[6 i ...].
        int n0 = 3 * at[4 * e], n1 = 3 * at[4 * e + 1], n2 = 3 * at[4 * e + 2], n3 = 3 * at[4 * e + 3];
        double wx = (w[n0] + w[n1] + w[n2] + w[n3]) / 4, wy = (w[n0 + 1] + w[n1 + 1] + w[n2 + 1] + w[n3 + 1]) / 4, wz = (w[n0 + 2] + w[n1 + 2] + w[n2 + 2] + w[n3 + 2]) / 4;
        for (int i = 0; i < 4; i++) {
            int o = 3 * at[4 * e + i], y = 20 + 3 * i;
            double rx = f[y], ry = f[y + 1], rz = f[y + 2], a = v[o] - (wy * rz - wz * ry), b = v[o + 1] - (wz * rx - wx * rz), c = v[o + 2] - (wx * ry - wy * rx), p = w[o] - wx, q = w[o + 1] - wy, r = w[o + 2] - wz;
            l[6 * i] = a * f[0] + b * f[1] + c * f[2];
            l[6 * i + 1] = a * f[3] + b * f[4] + c * f[5];
            l[6 * i + 2] = a * f[6] + b * f[7] + c * f[8];
            l[6 * i + 3] = p * f[0] + q * f[1] + r * f[2];
            l[6 * i + 4] = p * f[3] + q * f[4] + r * f[5];
            l[6 * i + 5] = p * f[6] + q * f[7] + r * f[8];
        }
        double u13 = l[0] - l[12], u24 = l[6] - l[18], v13 = l[1] - l[13], v24 = l[7] - l[19], z13 = l[2] - l[14], z24 = l[8] - l[20], p13 = l[3] - l[15], p24 = l[9] - l[21], q13 = l[4] - l[16], q24 = l[10] - l[22];
        double k = dt / A, exx = k * (b10 * u13 + b11 * u24), eyy = k * (b20 * v13 + b21 * v24), exy = k * (b20 * u13 + b21 * u24 + b10 * v13 + b11 * v24);
        double cxx = k * (b10 * q13 + b11 * q24), cyy = -k * (b20 * p13 + b21 * p24), cxy = k * (b20 * q13 + b21 * q24 - b10 * p13 - b11 * p24);
        double exz = k * (b10 * z13 + b11 * z24) + dt * (l[4] + l[10] + l[16] + l[22]) / 4, eyz = k * (b20 * z13 + b21 * z24) - dt * (l[3] + l[9] + l[15] + l[21]) / 4;
        double E = s.young, G = E / 2 / (1 + NU), thin = SHEAR * G * t / (1 + loose * A / (t * t)), c1 = E / (1 - NU * NU), nxx = 0, nyy = 0, nxy = 0, mxx = 0, myy = 0, mxy = 0, work = 0, keep = 0, rate = 0, thins = 0;
        boolean gone = true, spoilt = spoiled[e];
        // En la estriccion la chapa solo aguanta lo que su parte mas fina: la franja se alarga lo que le toca y adelgaza en la misma proporcion.
        double fade = close[e] <= 1 ? 1 : 1 / (1 + s.neck * Math.min(1, close[e] - 1));
        for (int g = 0; g < LAYERS; g++) {
            int o = 3 * (LAYERS * e + g), h = LAYERS * e + g;
            if (hurt[h] >= 1 || spoilt) {
                stress[o] = stress[o + 1] = stress[o + 2] = 0;
                continue;
            }
            gone = false;
            double z = AT[g] * t / 2, dxx = exx + z * cxx, dyy = eyy + z * cyy, dxy = exy + z * cxy, volume = A * t * WEIGHT[g] / 2;
            double ox = stress[o], oy = stress[o + 1], os = stress[o + 2], sx = ox + c1 * (dxx + NU * dyy), sy = oy + c1 * (dyy + NU * dxx), ss = os + G * dxy;
            double vm = Math.sqrt(sx * sx - sx * sy + sy * sy + 3 * ss * ss), ep = drawn[h], more = 0;
            double fast = (s.rate <= 0 ? 1 : s.hurry(speed == null ? 0 : speed[e])) * fade, limit = s.flow(ep) * fast;
            if (vm > limit) {
                // Vuelta a la superficie de von Mises en tension plana: Simo y Taylor (1986). Se resuelve cuanto hay que ceder, con el acero endureciendose a la vez.
                double p = (sx + sy), q = (sy - sx), a1 = p * p / 6, a2 = q * q / 2 + 2 * ss * ss, gamma = 0, y = limit;
                double r1 = E / (3 * (1 - NU)), r2 = 2 * G;
                for (int turn = 0; turn < 12; turn++) {
                    double d1 = 1 + r1 * gamma, d2 = 1 + r2 * gamma, phi = a1 / (d1 * d1) + a2 / (d2 * d2), root = Math.sqrt(phi * 2 / 3), now = ep + gamma * root;
                    y = s.flow(now) * fast;
                    double miss = 0.5 * phi - y * y / 3;
                    if (Math.abs(miss) < 1e-6 * y * y) break;
                    double slope = (s.flow(now + 1e-6) - s.flow(now)) * 1e6 * fast, dphi = -2 * a1 * r1 / (d1 * d1 * d1) - 2 * a2 * r2 / (d2 * d2 * d2), droot = root <= 0 ? 0 : dphi / (3 * root), dnow = root + gamma * droot;
                    double next = gamma - miss / (0.5 * dphi - 2 * y * slope * dnow / 3);
                    gamma = next > 0 ? next : gamma / 2;
                }
                double d1 = 1 + r1 * gamma, d2 = 1 + r2 * gamma, np = p / d1, nq = q / d2;
                sx = (np - nq) / 2;
                sy = (np + nq) / 2;
                ss /= d2;
                more = gamma * Math.sqrt((a1 / (d1 * d1) + a2 / (d2 * d2)) * 2 / 3);
                drawn[h] = ep + more;
                rate = Math.max(rate, more);
                if (g == LAYERS / 2 && tears) near(e, s, sx, sy, ss, fast / fade, more);
            }
            // Lo que adelgaza: la parte que ha cedido no cambia de volumen, y la elastica se estrecha segun Poisson.
            thins += WEIGHT[g] / 2 * (dxx + dyy - (1 - 2 * NU) / E * (sx + sy - ox - oy));
            work += volume * 0.5 * ((ox + sx) * dxx + (oy + sy) * dyy + (os + ss) * dxy);
            stress[o] = sx;
            stress[o + 1] = sy;
            stress[o + 2] = ss;
            keep += volume * 0.5 / E * (sx * sx + sy * sy - 2 * NU * sx * sy + 2 * (1 + NU) * ss * ss);
            double part = t * WEIGHT[g] / 2;
            nxx += part * sx;
            nyy += part * sy;
            nxy += part * ss;
            mxx += part * z * sx;
            myy += part * z * sy;
            mxy += part * z * ss;
        }
        thick[e] *= 1 - thins;
        if (speed != null) speed[e] += Math.min(1, dt / 0.002) * (rate / dt - speed[e]);
        double qx = across[2 * e], qy = across[2 * e + 1], kx = gone ? 0 : qx + thin * exz, ky = gone ? 0 : qy + thin * eyz;
        work += A * 0.5 * ((qx + kx) * exz + (qy + ky) * eyz);
        keep += A * 0.5 * (kx * kx + ky * ky) / thin;
        across[2 * e] = kx;
        across[2 * e + 1] = ky;
        spent[e] += work;
        stored[e] = keep;
        // Los modos de reloj de arena.
        double bb = 2 * (b10 * b10 + b11 * b11 + b20 * b20 + b21 * b21), hx = f[9] - f[11] + f[13] - f[15], hy = f[10] - f[12] + f[14] - f[16];
        double g0 = 1 - (hx * b10 + hy * b20) / A, g1 = -1 - (hx * b11 + hy * b21) / A, g2 = 1 + (hx * b10 + hy * b20) / A, g3 = -1 + (hx * b11 + hy * b21) / A;
        double flat = gone ? 0 : hourglass * E * t * bb / (8 * A), up = gone ? 0 : hourglass * SHEAR * G * t * t * t * bb / (12 * A * A), spin = gone ? 0 : hourglass * E * t * t * t * bb / (192 * A);
        int r = 5 * e;
        double lost = 0;
        for (int c = 0; c < 5; c++) {
            double go = dt * (g0 * l[c] + g1 * l[6 + c] + g2 * l[12 + c] + g3 * l[18 + c]), had = sand[r + c], now = had + (c < 2 ? flat : c == 2 ? up : spin) * go;
            if (gone) now = 0;
            lost += 0.5 * (had + now) * go;
            sand[r + c] = now;
        }
        // El giro de cada nudo alrededor de la normal no lo ve la lamina plana, pero en una chapa curva se nota en las vecinas: se ata a lo que gira de verdad el elemento en su plano.
        double tie = gone ? 0 : drill * G * t * A, go0 = -k / 2 * (b10 * v13 + b11 * v24 - b20 * u13 - b21 * u24), had0 = turn[r], now0 = gone ? 0 : had0 + tie * go0;
        lost += 0.5 * (had0 + now0) * go0;
        turn[r] = now0;
        for (int i = 0; i < 4; i++) {
            double go = dt * l[6 * i + 5], had = turn[r + 1 + i], next = gone ? 0 : had + 0.03 * tie / 4 * go;
            lost += 0.5 * (had + next) * go;
            turn[r + 1 + i] = next;
        }
        sandy[e] += lost;
        // Lo que tira de cada esquina, con los nudos donde estan ahora: primero en sus ejes y luego en el espacio.
        now(e, f);
        A = f[17];
        b10 = (f[12] - f[16]) / 2;
        b11 = (f[14] - f[10]) / 2;
        b20 = (f[15] - f[11]) / 2;
        b21 = (f[9] - f[13]) / 2;
        hx = f[9] - f[11] + f[13] - f[15];
        hy = f[10] - f[12] + f[14] - f[16];
        g0 = 1 - (hx * b10 + hy * b20) / A;
        g1 = -1 - (hx * b11 + hy * b21) / A;
        g2 = 1 + (hx * b10 + hy * b20) / A;
        g3 = -1 + (hx * b11 + hy * b21) / A;
        int o = 24 * e;
        double sx = 0, sy = 0, sz = 0;
        for (int i = 0; i < 4; i++) {
            double b1 = i == 0 ? b10 : i == 1 ? b11 : i == 2 ? -b10 : -b11, b2 = i == 0 ? b20 : i == 1 ? b21 : i == 2 ? -b20 : -b21, gi = i == 0 ? g0 : i == 1 ? g1 : i == 2 ? g2 : g3;
            double fx = b1 * nxx + b2 * nxy + gi * sand[r] + turn[r] * b2 / (2 * A), fy = b2 * nyy + b1 * nxy + gi * sand[r + 1] - turn[r] * b1 / (2 * A), fz = b1 * kx + b2 * ky + gi * sand[r + 2];
            double tx = -(b2 * myy + b1 * mxy) + gi * sand[r + 3], ty = b1 * mxx + b2 * mxy + gi * sand[r + 4], tz = turn[r + 1 + i];
            double ax = fx * f[0] + fy * f[3] + fz * f[6], ay = fx * f[1] + fy * f[4] + fz * f[7], az = fx * f[2] + fy * f[5] + fz * f[8], rx = f[20 + 3 * i], ry = f[21 + 3 * i], rz = f[22 + 3 * i];
            double px = tx * f[0] + ty * f[3] + tz * f[6], py = tx * f[1] + ty * f[4] + tz * f[7], pz = tx * f[2] + ty * f[5] + tz * f[8];
            force[o + 6 * i] = ax;
            force[o + 6 * i + 1] = ay;
            force[o + 6 * i + 2] = az;
            force[o + 6 * i + 3] = px;
            force[o + 6 * i + 4] = py;
            force[o + 6 * i + 5] = pz;
            sx += px + ry * az - rz * ay;
            sy += py + rz * ax - rx * az;
            sz += pz + rx * ay - ry * ax;
        }
        // Lo que falta para que el elemento no se empuje a si mismo a girar: es la otra cara de haber quitado el giro medio, y con ello se conserva el momento de giro por muy alabeado que este.
        for (int i = 0; i < 4; i++) {
            force[o + 6 * i + 3] -= sx / 4;
            force[o + 6 * i + 4] -= sy / 4;
            force[o + 6 * i + 5] -= sz / 4;
        }
    }

    int first(int i) {
        return first[i];
    }

    int corner(int k) {
        return corner[k];
    }

    /** De cuantos elementos era ese borde al montar la chapa. */
    int whole(int e, int k) {
        return whole[4 * e + k];
    }

    void now(int e, double[] f) {
        double[] y = HALF.get();
        for (int i = 0; i < 4; i++) System.arraycopy(x, 3 * at[4 * e + i], y, 3 * i, 3);
        axes(y, f);
    }

    // ---------------------------------------------------------------- rotura

    /** Si la chapa puede rajarse. */
    public boolean tears;
    /** De cada elemento, lo cerca que esta de romperse: con 1 empieza la estriccion y la chapa ya no se estira por igual, y con 2 se abre. */
    public final double[] close;
    /** Hacia donde tira lo que mas tira, en los ejes del elemento. */
    private final double[] way;
    private final int[] rested;
    private int steps;
    /** Nudos que se han abierto. */
    public int splits;

    /**
     * Cuando se abre una chapa: el criterio BWH, de Alsos, Hopperstad, Tornqvist y Amdahl (2008), hecho para chapa de barco. Es la tension mayor con la que empieza la estriccion, segun Hill si la chapa se
     * estrecha al estirarse y segun Bressan y Williams si se estira en las dos direcciones. Solo necesita la curva del ensayo de traccion: aqui no hay nada que ajustar.
     */
    private void near(int e, Steel s, double sx, double sy, double ss, double fast, double more) {
        double mid = (sx + sy) / 2, half = Math.sqrt((sx - sy) * (sx - sy) / 4 + ss * ss), one = mid + half, two = mid - half;
        if (one <= 0) {
            if (close[e] < 1) close[e] = 0;
            return;
        }
        double limit;
        if (s.power <= 0) limit = s.yield;
        else {
            double a = two / one, b = Math.max(-0.95, (2 * a - 1) / (2 - a)), k = 2 * s.strength / Math.sqrt(3) * fast, n = s.power;
            limit = b <= 0 ? k * (1 + b / 2) / Math.sqrt(b * b + b + 1) * Math.pow(2 / Math.sqrt(3) * n / (1 + b) * Math.sqrt(b * b + b + 1), n) : k * Math.pow(2 / Math.sqrt(3) * n, n) / Math.sqrt(1 - Math.pow(b / (2 + b), 2));
        }
        // Desde ahi la chapa sigue estirandose solo en una franja tan ancha como gruesa es ella, hasta abrirse. Un elemento mucho mas largo que esa franja casi no lo nota; uno pequeno, si: por eso el
        // estiramiento que le queda es el de la estriccion por espesor entre largo, como en Storheim, Alsos, Hopperstad y Amdahl (2015). Sin esto, cuanto mas fina la malla antes se rasgaria.
        if (close[e] < 1 && one / limit >= 1) close[e] = 1;
        else if (close[e] < 1) close[e] = Math.min(0.999, one / limit);
        else close[e] += more * Math.sqrt(area[e]) / (s.neck * gauge[e]);
        double angle = 0.5 * Math.atan2(2 * ss, sx - sy);
        way[2 * e] = Math.cos(angle);
        way[2 * e + 1] = Math.sin(angle);
    }

    /** Abre la chapa por donde ya no aguanta. Cada elemento agotado separa uno de sus nudos, a los dos lados de un plano a escuadra de lo que mas tira; asi avanza la grieta, borde a borde. */
    private void tear() {
        double[] f = new double[32];
        for (int e = 0; e < m; e++) {
            if (close[e] < 2 || steps < rested[e]) continue;
            now(e, f);
            double dx = way[2 * e] * f[0] + way[2 * e + 1] * f[3], dy = way[2 * e] * f[1] + way[2 * e + 1] * f[4], dz = way[2 * e] * f[2] + way[2 * e + 1] * f[5];
            int best = -1;
            double most = -1e9;
            for (int c = 0; c < 4; c++) {
                double good = worth(at[4 * e + c], dx, dy, dz);
                if (good > most) {
                    most = good;
                    best = at[4 * e + c];
                }
            }
            // Que le de tiempo a enterarse a la chapa de alrededor antes de volver a mirar.
            rested[e] = steps + 12;
            if (best < 0 || most < -1e8) continue;
            split(best, dx, dy, dz);
            sew();
        }
    }

    /** Lo que conviene abrir ese nudo: primero los que ya estan en la punta de una grieta, y de los demas, donde los elementos quedan claramente a un lado o al otro. */
    private double worth(int i, double dx, double dy, double dz) {
        int one = 0, two = 0;
        double clear = 0, near = 0;
        for (int c = first[i]; c < first[i + 1]; c++) {
            double s = lean(corner[c] / 4, i, dx, dy, dz);
            if (s > 0) one++;
            else two++;
            clear += Math.abs(s);
            near = Math.max(near, close[corner[c] / 4]);
        }
        if (one == 0 || two == 0) return -1e9;
        int free = open(i);
        // En el borde de una placa sujeta tambien puede abrirse, si no esta clavado entero.
        return clear / (one + two) + near + (free > 0 && crack[i] ? 2 : 0);
    }

    /** Bordes de ese nudo que son de un solo elemento. */
    private int open(int i) {
        int count = 0;
        for (int c = first[i]; c < first[i + 1]; c++) {
            int e = corner[c] / 4, k = corner[c] % 4;
            for (int d = 1; d < 4; d += 2) if (sharing(i, at[4 * e + (k + d) % 4]) == 1) count++;
        }
        return count;
    }

    int sharing(int i, int j) {
        int count = 0;
        for (int c = first[i]; c < first[i + 1]; c++) {
            int e = corner[c] / 4;
            for (int k = 0; k < 4; k++) if (at[4 * e + k] == j) count++;
        }
        return count;
    }

    /** De que lado de un plano que pasa por el nudo queda un elemento, de -1 a 1. */
    private double lean(int e, int i, double dx, double dy, double dz) {
        double cx = 0, cy = 0, cz = 0;
        for (int k = 0; k < 4; k++) {
            int j = 3 * at[4 * e + k];
            cx += x[j] / 4;
            cy += x[j + 1] / 4;
            cz += x[j + 2] / 4;
        }
        cx -= x[3 * i];
        cy -= x[3 * i + 1];
        cz -= x[3 * i + 2];
        return (cx * dx + cy * dy + cz * dz) / Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    /** Si ese nudo ya es de una grieta. */
    private final boolean[] crack;

    private void split(int i, double dx, double dy, double dz) {
        // Cada elemento, a su lado; y dentro de cada lado, los que solo se tocan en ese punto tambien se sueltan.
        int from = first[i], many = first[i + 1] - from;
        int[] side = new int[many];
        for (int c = 0; c < many; c++) side[c] = lean(corner[from + c] / 4, i, dx, dy, dz) > 0 ? 1 : 0;
        int[] group = new int[many];
        int groups = 0;
        for (int c = 0; c < many; c++) {
            if (group[c] != 0) continue;
            group[c] = ++groups;
            for (boolean more = true; more; ) {
                more = false;
                for (int a = 0; a < many; a++) if (group[a] == groups) for (int b = 0; b < many; b++) if (group[b] == 0 && side[a] == side[b] && touch(corner[from + a] / 4, corner[from + b] / 4, i)) {
                    group[b] = groups;
                    more = true;
                }
            }
        }
        if (groups < 2) return;
        splits++;
        crack[i] = true;
        double[] heft = new double[groups + 1];
        double all = 0;
        for (int c = 0; c < many; c++) {
            int e = corner[from + c] / 4;
            double own = steel[e].density * area[e] * gauge[e] / 4;
            heft[group[c]] += own;
            all += own;
        }
        double m0 = mass[i], j0 = inertia[i];
        for (int g = 1; g <= groups; g++) {
            int j = g == 1 ? i : n++;
            if (g > 1) {
                System.arraycopy(x, 3 * i, x, 3 * j, 3);
                System.arraycopy(start, 3 * i, start, 3 * j, 3);
                System.arraycopy(v, 3 * i, v, 3 * j, 3);
                System.arraycopy(w, 3 * i, w, 3 * j, 3);
                fixed[j] = fixed[i];
                origin[j] = origin[i];
                wait = 0;
                crack[j] = true;
                for (int c = 0; c < many; c++) if (group[c] == g) at[corner[from + c]] = j;
            }
            mass[j] = m0 * heft[g] / all;
            inertia[j] = j0 * heft[g] / all;
        }
        // Los extremos de lo que se acaba de abrir son ahora puntas de grieta.
        for (int c = 0; c < many; c++) for (int k = 0; k < 4; k++) crack[at[4 * (corner[from + c] / 4) + k]] |= at[4 * (corner[from + c] / 4) + k] != i && tip(corner[from + c] / 4, k, side, from, many, c);
    }

    /** Si ese nudo es el otro extremo de un borde que separa los dos lados. */
    private boolean tip(int e, int k, int[] side, int from, int many, int c) {
        int j = at[4 * e + k];
        for (int b = 0; b < many; b++) {
            if (side[b] == side[c]) continue;
            int o = corner[from + b] / 4;
            for (int q = 0; q < 4; q++) if (at[4 * o + q] == j) return true;
        }
        return false;
    }

    /** Si dos elementos comparten un borde que sale de ese nudo. */
    private boolean touch(int a, int b, int i) {
        for (int p = 0; p < 4; p++) for (int q = 0; q < 4; q++) if (at[4 * a + p] == at[4 * b + q] && at[4 * a + p] != i) return true;
        return false;
    }

    /** Metros de grieta: bordes que al montar la chapa eran de varios elementos y ahora no tienen a nadie al otro lado. */
    public double cracked() {
        double sum = 0;
        for (int e = 0; e < m; e++) for (int k = 0; k < 4; k++) {
            int a = at[4 * e + k], b = at[4 * e + (k + 1) % 4];
            if (whole[4 * e + k] > 1 && sharing(a, b) == 1) sum += 0.5 * Math.sqrt(sq(start[3 * a] - start[3 * b]) + sq(start[3 * a + 1] - start[3 * b + 1]) + sq(start[3 * a + 2] - start[3 * b + 2]));
        }
        return sum;
    }

    private final byte[] whole;

    // ----------------------------------------------------------------

    /** Estiramientos por segundo de cada elemento, si la rapidez cuenta. */
    public double[] speed;

    /** Los ejes con los nudos donde estaban a mitad del paso que se acaba de dar. */
    private void half(int e, double dt, double[] f) {
        double[] y = HALF.get();
        for (int i = 0; i < 4; i++) {
            int o = 3 * at[4 * e + i];
            for (int k = 0; k < 3; k++) y[3 * i + k] = x[o + k] - 0.5 * dt * v[o + k];
        }
        axes(y, f);
    }

    private static final ThreadLocal<double[]> HALF = ThreadLocal.withInitial(() -> new double[12]);

    /** Los ejes del elemento (0 a 8, por filas), sus nudos en esos ejes (9 a 16: x e y de cada uno, desde el centro), su area (17), y los nudos desde el centro en el espacio (20 a 31). */
    static void axes(double[] x, double[] f) {
        double ux = x[6] - x[0], uy = x[7] - x[1], uz = x[8] - x[2], vx = x[9] - x[3], vy = x[10] - x[4], vz = x[11] - x[5];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= l;
        ny /= l;
        nz /= l;
        double lu = Math.sqrt(ux * ux + uy * uy + uz * uz), lv = Math.sqrt(vx * vx + vy * vy + vz * vz);
        double px = ux / lu - vx / lv, py = uy / lu - vy / lv, pz = uz / lu - vz / lv, lp = Math.sqrt(px * px + py * py + pz * pz);
        px /= lp;
        py /= lp;
        pz /= lp;
        double qx = ny * pz - nz * py, qy = nz * px - nx * pz, qz = nx * py - ny * px;
        f[0] = px;
        f[1] = py;
        f[2] = pz;
        f[3] = qx;
        f[4] = qy;
        f[5] = qz;
        f[6] = nx;
        f[7] = ny;
        f[8] = nz;
        double mx = (x[0] + x[3] + x[6] + x[9]) / 4, my = (x[1] + x[4] + x[7] + x[10]) / 4, mz = (x[2] + x[5] + x[8] + x[11]) / 4;
        for (int i = 0; i < 4; i++) {
            double dx = x[3 * i] - mx, dy = x[3 * i + 1] - my, dz = x[3 * i + 2] - mz;
            f[9 + 2 * i] = dx * px + dy * py + dz * pz;
            f[10 + 2 * i] = dx * qx + dy * qy + dz * qz;
            f[20 + 3 * i] = dx;
            f[21 + 3 * i] = dy;
            f[22 + 3 * i] = dz;
        }
        f[17] = l / 2;
    }

    public void hold(int i, int how) {
        fixed[i] = how;
    }

    /** Un paso: fuerzas, velocidades, lo rigido que empuja (between) y movimiento. calm, lo que se frena todo por segundo. */
    public void advance(double calm, Runnable between) {
        double dt = step;
        int parts = parallel && m > 600 ? 16 : 1;
        IntStream range = IntStream.range(0, parts);
        (parts > 1 ? range.parallel() : range).forEach(c -> {
            double[] f = new double[32], l = new double[24];
            for (int e = (int) ((long) m * c / parts), to = (int) ((long) m * (c + 1) / parts); e < to; e++) pull(e, dt, f, l);
        });
        range = IntStream.range(0, parts);
        (parts > 1 ? range.parallel() : range).forEach(c -> kick((int) ((long) n * c / parts), (int) ((long) n * (c + 1) / parts), dt, calm));
        if (between != null) between.run();
        if (contact) touch(dt);
        account();
        for (int i = 0; i < 3 * n; i++) x[i] += v[i] * dt;
        time += dt;
        steps++;
        if (tears && steps % 4 == 0) tear();
        if (steps % 20 == 0) pace();
    }

    public double damped;

    // ---------------------------------------------------------------- el paso

    /** El paso con la chapa nueva. */
    private double fresh;
    /** Elementos tan aplastados o tan doblados sobre si mismos que ya no se pueden calcular: dejan de hacer fuerza, pero siguen ahi con su masa. Se cuentan, porque si son muchos el resultado no vale. */
    public final boolean[] spoiled;
    public int spoils;

    /**
     * Lo mas largo que puede ser el paso segun esta ahora la chapa. Un elemento que se aplasta pide pasos mas cortos: se le hace caso hasta una tercera parte del paso del principio, y al que pida menos se le da por
     * perdido.
     */
    private void pace() {
        double least = fresh;
        double[] f = new double[32];
        for (int e = 0; e < m; e++) {
            if (spoiled[e]) continue;
            double own = span(e, f);
            if (own < fresh / 3) {
                spoiled[e] = true;
                spoils++;
                continue;
            }
            least = Math.min(least, own);
        }
        // Que no cambie de golpe.
        step = Math.max(0.9 * step, Math.min(1.02 * step, least));
    }

    /** El paso que admite un elemento: lo que tarda el sonido en cruzarlo por lo mas estrecho. */
    private double span(int e, double[] f) {
        now(e, f);
        double long_ = 0;
        for (int c = 0; c < 4; c++) {
            int a = 9 + 2 * c, b = 9 + 2 * ((c + 1) % 4);
            long_ = Math.max(long_, sq(f[a] - f[b]) + sq(f[a + 1] - f[b + 1]));
        }
        long_ = Math.max(long_, Math.max(sq(f[9] - f[13]) + sq(f[10] - f[14]), sq(f[11] - f[15]) + sq(f[12] - f[16])) / 2);
        // El sonido va por la chapa como cuando era nueva: su masa por metro cuadrado cambia con el area igual que su espesor.
        return 0.8 * f[17] / Math.sqrt(long_) / Math.sqrt(steel[e].young / (1 - NU * NU) / steel[e].density);
    }

    // ---------------------------------------------------------------- chapa contra chapa

    /** Si las chapas chocan entre ellas. */
    public boolean contact;
    /** Rozamiento de acero con acero, seco. */
    public double grip = 0.3;
    /** Julios que se han ido en choques y en roces entre chapas. */
    public double knocked;
    /** Parejas de un nudo y un elemento que estan cerca, y por que cara. */
    private int[] pairs = new int[0];
    private byte[] face = new byte[0];
    private int near, wait;
    /** De que nudo salio cada uno: los dos labios de una grieta nacen en el mismo sitio y no chocan entre ellos. */
    private int[] origin;

    /** Busca que nudos estan cerca de que elementos. */
    private void seek(double dt) {
        double long_ = 0, fast = 0;
        for (int e = 0; e < m; e++) long_ = Math.max(long_, Math.sqrt(area[e]));
        for (int i = 0; i < 3 * n; i++) fast = Math.max(fast, Math.abs(v[i]));
        double margin = 0.35 * long_, cell = 1.6 * long_;
        wait = (int) Math.max(4, Math.min(200, margin / (4 * fast * dt + 1e-12)));
        HashMap<Long, int[]> grid = new HashMap<>();
        int[] next = new int[n];
        for (int i = 0; i < n; i++) {
            long key = key(x[3 * i], x[3 * i + 1], x[3 * i + 2], cell);
            int[] head = grid.computeIfAbsent(key, k -> new int[]{-1});
            next[i] = head[0];
            head[0] = i;
        }
        HashMap<Long, Byte> known = new HashMap<>();
        for (int k = 0; k < near; k++) known.put((long) pairs[2 * k] << 32 | pairs[2 * k + 1], face[k]);
        near = 0;
        double[] f = new double[32], q = new double[4];
        for (int e = 0; e < m; e++) {
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], x[3 * at[4 * e + c] + k] - margin);
                hi[k] = Math.max(hi[k], x[3 * at[4 * e + c] + k] + margin);
            }
            boolean ready = false;
            for (int a = (int) Math.floor(lo[0] / cell); a <= hi[0] / cell; a++) for (int b = (int) Math.floor(lo[1] / cell); b <= hi[1] / cell; b++) for (int c = (int) Math.floor(lo[2] / cell); c <= hi[2] / cell; c++) {
                int[] head = grid.get(pack(a, b, c));
                if (head == null) continue;
                for (int i = head[0]; i >= 0; i = next[i]) {
                    if (x[3 * i] < lo[0] || x[3 * i + 1] < lo[1] || x[3 * i + 2] < lo[2] || x[3 * i] > hi[0] || x[3 * i + 1] > hi[1] || x[3 * i + 2] > hi[2] || kin(i, e)) continue;
                    if (!ready) {
                        now(e, f);
                        ready = true;
                    }
                    double d = beside(i, e, f, q, 0.6);
                    if (Double.isNaN(d)) continue;
                    if (2 * near + 2 > pairs.length) {
                        pairs = Arrays.copyOf(pairs, Math.max(4096, 2 * pairs.length));
                        face = Arrays.copyOf(face, pairs.length / 2);
                    }
                    Byte was = known.get((long) i << 32 | e);
                    pairs[2 * near] = i;
                    pairs[2 * near + 1] = e;
                    face[near++] = was != null ? was : (byte) (d >= 0 ? 1 : -1);
                }
            }
        }
    }

    private boolean kin(int i, int e) {
        for (int c = 0; c < 4; c++) if (origin[at[4 * e + c]] == origin[i]) return true;
        return false;
    }

    private static long key(double x, double y, double z, double cell) {
        return pack((int) Math.floor(x / cell), (int) Math.floor(y / cell), (int) Math.floor(z / cell));
    }

    private static long pack(int a, int b, int c) {
        return (long) (a & 0x1FFFFF) << 42 | (long) (b & 0x1FFFFF) << 21 | c & 0x1FFFFF;
    }

    /** A que altura sobre un elemento esta un nudo, y en q cuanto le toca a cada esquina de donde cae. NaN si cae fuera. slop, cuanto se admite que se salga, en veces el elemento. */
    private double beside(int i, int e, double[] f, double[] q, double slop) {
        int a = 3 * at[4 * e], b = 3 * at[4 * e + 1], c = 3 * at[4 * e + 2], d = 3 * at[4 * e + 3];
        double rx = x[3 * i] - (x[a] + x[b] + x[c] + x[d]) / 4, ry = x[3 * i + 1] - (x[a + 1] + x[b + 1] + x[c + 1] + x[d + 1]) / 4, rz = x[3 * i + 2] - (x[a + 2] + x[b + 2] + x[c + 2] + x[d + 2]) / 4;
        double u = rx * f[0] + ry * f[1] + rz * f[2], v = rx * f[3] + ry * f[4] + rz * f[5], s = 0, t = 0;
        for (int k = 0; k < 4; k++) {
            double n0 = (1 - s) * (1 - t) / 4, n1 = (1 + s) * (1 - t) / 4, n2 = (1 + s) * (1 + t) / 4, n3 = (1 - s) * (1 + t) / 4;
            double px = n0 * f[9] + n1 * f[11] + n2 * f[13] + n3 * f[15] - u, py = n0 * f[10] + n1 * f[12] + n2 * f[14] + n3 * f[16] - v;
            double as = (-(1 - t) * f[9] + (1 - t) * f[11] + (1 + t) * f[13] - (1 + t) * f[15]) / 4, at_ = (-(1 - s) * f[9] - (1 + s) * f[11] + (1 + s) * f[13] + (1 - s) * f[15]) / 4;
            double bs = (-(1 - t) * f[10] + (1 - t) * f[12] + (1 + t) * f[14] - (1 + t) * f[16]) / 4, bt = (-(1 - s) * f[10] - (1 + s) * f[12] + (1 + s) * f[14] + (1 - s) * f[16]) / 4;
            double det = as * bt - at_ * bs;
            if (Math.abs(det) < 1e-14) return Double.NaN;
            s -= (px * bt - py * at_) / det;
            t -= (as * py - bs * px) / det;
            if (Math.abs(s) > 4 || Math.abs(t) > 4) return Double.NaN;
        }
        if (Math.abs(s) > 1 + slop || Math.abs(t) > 1 + slop) return Double.NaN;
        s = Math.max(-1, Math.min(1, s));
        t = Math.max(-1, Math.min(1, t));
        q[0] = (1 - s) * (1 - t) / 4;
        q[1] = (1 + s) * (1 - t) / 4;
        q[2] = (1 + s) * (1 + t) / 4;
        q[3] = (1 - s) * (1 + t) / 4;
        // La altura, contando que el elemento puede estar alabeado.
        double h = 0;
        for (int k = 0; k < 4; k++) h += q[k] * (f[20 + 3 * k] * f[6] + f[21 + 3 * k] * f[7] + f[22 + 3 * k] * f[8]);
        return rx * f[6] + ry * f[7] + rz * f[8] - h;
    }

    /**
     * Dos chapas que se tocan dejan de acercarse: se les cambia la velocidad lo justo, lo mismo a una que a otra segun su masa, asi que el momento se conserva y nadie recibe energia. El rebote de verdad, el de la
     * chapa que se dobla y vuelve, sale de lo elastico que guarda.
     */
    private void touch(double dt) {
        if (--wait <= 0) seek(dt);
        double[] f = new double[32], q = new double[4];
        int last = -1;
        for (int k = 0; k < near; k++) {
            int i = pairs[2 * k], e = pairs[2 * k + 1];
            if (e != last) {
                now(e, f);
                last = e;
            }
            double d = beside(i, e, f, q, 0.02);
            if (Double.isNaN(d)) continue;
            double side = face[k], gap = side * d - 0.5 * (thick[e] + thick[corner[first[i]] / 4]);
            if (gap > 0) continue;
            // Lo que haya pasado al otro lado mas de un cuarto de elemento ya no se arregla empujando.
            if (gap < -0.25 * Math.sqrt(area[e])) continue;
            double nx = side * f[6], ny = side * f[7], nz = side * f[8], ux = v[3 * i], uy = v[3 * i + 1], uz = v[3 * i + 2], soft = free(i) ? 1 / mass[i] : 0;
            for (int c = 0; c < 4; c++) {
                int j = at[4 * e + c];
                ux -= q[c] * v[3 * j];
                uy -= q[c] * v[3 * j + 1];
                uz -= q[c] * v[3 * j + 2];
                if (free(j)) soft += q[c] * q[c] / mass[j];
            }
            if (soft == 0) continue;
            double go = ux * nx + uy * ny + uz * nz, want = Math.min(-gap / (40 * dt), 0.25);
            if (go >= want) continue;
            double hit = (want - go) / soft, tx = ux - go * nx, ty = uy - go * ny, tz = uz - go * nz, slide = Math.sqrt(tx * tx + ty * ty + tz * tz), rub = slide < 1e-9 ? 0 : Math.min(grip * hit, slide / soft) / slide;
            double jx = hit * nx - rub * tx, jy = hit * ny - rub * ty, jz = hit * nz - rub * tz;
            give(i, jx, jy, jz, 1);
            for (int c = 0; c < 4; c++) give(at[4 * e + c], jx, jy, jz, -q[c]);
        }
    }

    /** Cuantas parejas se estan vigilando. */
    public int close() {
        return near;
    }

    /** Empujones de este paso sobre cada nudo: los de lo rigido, de frente y de roce, y los de otras chapas. */
    private final double[] front, drag, bump;
    private final double[] pusher = new double[3];
    private boolean shoved;
    /** Julios que se han ido en rozar con lo rigido, y en chocar con ello. */
    public double rubbed, struck;

    /** El trabajo de cada empujon es por lo que se mueve el nudo de media en el paso, y eso solo se sabe cuando ya han empujado todos. */
    private void account() {
        if (!shoved) return;
        shoved = false;
        for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) {
            int o = 3 * i + k;
            double mean = (old[6 * i + k] + v[o]) / 2;
            struck -= front[o] * (mean - pusher[k]);
            rubbed -= drag[o] * (mean - pusher[k]);
            knocked -= bump[o] * mean;
            front[o] = drag[o] = bump[o] = 0;
        }
    }

    private boolean free(int i) {
        return (fixed[i] & 7) == 0;
    }

    private void give(int i, double jx, double jy, double jz, double part) {
        if (!free(i)) return;
        shoved = true;
        bump[3 * i] += part * jx;
        bump[3 * i + 1] += part * jy;
        bump[3 * i + 2] += part * jz;
        v[3 * i] += part * jx / mass[i];
        v[3 * i + 1] += part * jy / mass[i];
        v[3 * i + 2] += part * jz / mass[i];
    }

    // ---------------------------------------------------------------- algo rigido que empuja

    /** Lo mismo que Banco.press: algo rigido que se mueve a esa velocidad. Devuelve la fuerza por cada eje. Solo puede haber uno por paso. */
    public double[] press(Banco.Ram ram, double vx, double vy, double vz, double grip) {
        double[] sum = new double[3], o = new double[3];
        pusher[0] = vx;
        pusher[1] = vy;
        pusher[2] = vz;
        for (int i = 0; i < n; i++) {
            int k = 3 * i;
            double d = ram.deep(x[k], x[k + 1], x[k + 2], o);
            if (d <= 0 || !free(i)) continue;
            double ux = v[k] - vx, uy = v[k + 1] - vy, uz = v[k + 2] - vz, q = ux * o[0] + uy * o[1] + uz * o[2], out = Math.min(d / (40 * step), 0.25), add = out - q;
            if (add <= 0) continue;
            double tx = ux - q * o[0], ty = uy - q * o[1], tz = uz - q * o[2], go = Math.sqrt(tx * tx + ty * ty + tz * tz), rub = go < 1e-9 ? 0 : Math.min(grip * add, go) / go, h = mass[i] / step;
            double[] by = {add * o[0] - rub * tx, add * o[1] - rub * ty, add * o[2] - rub * tz};
            for (int a = 0; a < 3; a++) sum[a] += h * by[a];
            double[] t = {tx, ty, tz};
            for (int a = 0; a < 3; a++) {
                front[k + a] += mass[i] * add * o[a];
                drag[k + a] -= mass[i] * rub * t[a];
            }
            shoved = true;
            for (int a = 0; a < 3; a++) v[k + a] += by[a];
        }
        return sum;
    }

    private void kick(int from, int to, double dt, double calm) {
        double brake = 1 - calm * dt, lost = 0;
        for (int i = from; i < to; i++) {
            double fx = load[3 * i], fy = load[3 * i + 1], fz = load[3 * i + 2], tx = 0, ty = 0, tz = 0;
            for (int c = first[i]; c < first[i + 1]; c++) {
                int o = 6 * corner[c];
                fx -= force[o];
                fy -= force[o + 1];
                fz -= force[o + 2];
                tx -= force[o + 3];
                ty -= force[o + 4];
                tz -= force[o + 5];
            }
            int o = 3 * i, how = fixed[i];
            for (int k = 0; k < 3; k++) {
                old[2 * o + k] = v[o + k];
                old[2 * o + 3 + k] = w[o + k];
            }
            double q = dt / mass[i], r = dt / inertia[i];
            if ((how & 1) == 0) v[o] += fx * q;
            if ((how & 2) == 0) v[o + 1] += fy * q;
            if ((how & 4) == 0) v[o + 2] += fz * q;
            if ((how & 8) == 0) w[o] += tx * r;
            if ((how & 16) == 0) w[o + 1] += ty * r;
            if ((how & 32) == 0) w[o + 2] += tz * r;
            if (calm <= 0) continue;
            for (int k = 0; k < 3; k++) {
                if ((how >> k & 1) == 0) {
                    lost += 0.5 * mass[i] * v[o + k] * v[o + k] * (1 - brake * brake);
                    v[o + k] *= brake;
                }
                if ((how >> 3 + k & 1) == 0) {
                    lost += 0.5 * inertia[i] * w[o + k] * w[o + k] * (1 - brake * brake);
                    w[o + k] *= brake;
                }
            }
        }
        if (calm > 0) synchronized (this) {
            damped += lost;
        }
    }

    public double kinetic() {
        double e = 0;
        for (int i = 0; i < n; i++) e += 0.5 * mass[i] * (sq(v[3 * i]) + sq(v[3 * i + 1]) + sq(v[3 * i + 2])) + 0.5 * inertia[i] * (sq(w[3 * i]) + sq(w[3 * i + 1]) + sq(w[3 * i + 2]));
        return e;
    }

    /** Lo que hace fuerza sobre un nudo la chapa que cuelga de el: en un apoyo, su reaccion cambiada de signo. */
    public double pulls(int i, int axis) {
        double sum = 0;
        for (int c = first[i]; c < first[i + 1]; c++) sum -= force[6 * corner[c] + axis];
        return sum;
    }

    public static double sum(double[] a) {
        double s = 0;
        for (double v : a) s += v;
        return s;
    }
}
