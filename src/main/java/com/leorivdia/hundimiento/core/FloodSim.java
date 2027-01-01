package com.leorivdia.hundimiento.core;

/**
 * Inundacion progresiva y flotabilidad de un barco.
 * <p>
 * Sigue el metodo habitual en ingenieria naval: cada sala tiene una superficie de agua horizontal, el caudal por cada
 * hueco sale de la ecuacion de Bernoulli con un coeficiente de descarga, y el aire atrapado se comprime segun la ley de
 * Boyle. Las presiones se miden en metros de columna de agua. No depende de Minecraft.
 * <p>
 * El agua suelta tiene inercia: cuando el barco se mueve, la superficie de cada sala se queda atras, llega tarde a la banda baja y se pasa de
 * largo, con el periodo de vaiven que le corresponde por el ancho de la sala y el agua que lleva.
 */
public final class FloodSim {
    /** Presion atmosferica en metros de agua. */
    public static final double ATM = 10.33;
    private static final double G = 9.81;
    private static final double[] QUANTILES = {-0.75, -0.25, 0.25, 0.75};
    private static final double DRY = -1e9;

    public final HullLayout layout;
    private final int n;

    /** Agua (m3) y aire (presion absoluta por volumen) de cada sala. */
    public final double[] water, air;
    /** Aire que se queda atrapado contra el techo aunque el resto se escape por las rendijas. Presion absoluta por volumen. */
    public final double[] reserve;
    /** Aire ya respirado en cada sala, en metros cubicos a presion normal. */
    public final double[] breathed;
    /** Altura del agua en el mundo, o un valor muy bajo si la sala esta seca. */
    public final double[] level;
    /** Presion del aire por encima de la atmosferica. */
    public final double[] gauge;
    public final boolean[] vented;
    private final double[] surface, bottom, top, head, stiff, escape, escapeArea, groupVolume, groupAir, groupReserve, groupSeep;
    private final int[] group, escapeTo;
    /** Vertical de la superficie de cada sala en ejes del barco y como cambia; solo cuenta en las salas con el agua suelta (loose). */
    private final double[] nx, ny, nz, vx, vy, vz;
    private final boolean[] loose;
    /** Centro de cada sala y lo que mide a lo largo de cada eje. */
    private final double[] midX, midY, midZ, spanX, spanY, spanZ;
    /** La vertical con la que se mide ahora el agua de una sala, y la altura del origen en ella. */
    private double sx = 0, sy = 1, sz = 0, sh = 0;
    /** Lamina de agua que no llega a tapar un hueco horizontal grande: por el cae el agua a golpes y a la vez sube el aire. */
    private final double[] spill;

    // Datos por hueco que se envian al jugador.
    public final float[] flow, airFlow, speed;
    /** Nivel del mar en cada hueco y en cada grupo de celdas; muy bajo donde no hay agua. */
    public final double[] openingSea, brickSea;
    /** Superficie y fondo del agua en cada grupo de bloques macizos. */
    public final double[] solidTop, solidFloor;

    /** Vertical del mundo vista desde el barco, y altura del origen de la rejilla. */
    private double ux = 0, uy = 1, uz = 0, h0 = 0;

    // Movimiento del barco en sus propios ejes, y su centro de masas: el agua entra con mas fuerza por los huecos que miran a proa.
    private double mvx, mvy, mvz, mwx, mwy, mwz, mcx, mcy, mcz;
    private boolean moving;

    /** Paso de calculo mas largo, en segundos. El pronostico lo alarga para ir mas deprisa. */
    public double longestStep = 0.05;

    public double dischargeCoefficient = 0.6;
    /** Segundos que tarda en escapar el aire atrapado por rendijas; 0 para salas hermeticas. */
    public double airLeakTime = 150;
    /** Segundos que tarda el mar en colarse en cada sala por las costuras abiertas de un casco roto; 0 si el casco aguanta. */
    public double seepTime;

    // Resultado de computeForces: fuerza vertical neta y su momento respecto al origen de la rejilla.
    public double lift, momentX, momentY, momentZ;
    /** Volumen de casco sumergido que sigue desplazando agua. */
    public double displaced;

    public FloodSim(HullLayout layout) {
        this.layout = layout;
        this.n = layout.roomCount + 1;
        water = new double[n];
        air = new double[n];
        reserve = new double[n];
        breathed = new double[n];
        level = new double[n];
        gauge = new double[n];
        vented = new boolean[n];
        surface = new double[n];
        bottom = new double[n];
        top = new double[n];
        head = new double[n];
        stiff = new double[n];
        escape = new double[n];
        escapeArea = new double[n];
        groupSeep = new double[n];
        groupVolume = new double[n];
        groupAir = new double[n];
        groupReserve = new double[n];
        group = new int[n];
        escapeTo = new int[n];
        spill = new double[layout.openingCount];
        for (int from = 0; from < spill.length; ) {
            int to = from;
            double total = 0;
            while (to < spill.length && layout.oa[to] == layout.oa[from] && layout.ob[to] == layout.ob[from] && layout.axis[to] == layout.axis[from]) {
                if (!layout.crack[to]) total += layout.area[to];
                to++;
            }
            for (int o = from; o < to; o++) spill[o] = total < 2 ? 0 : Math.min(2, 0.25 * Math.sqrt(total));
            from = to;
        }
        flow = new float[layout.openingCount];
        airFlow = new float[layout.openingCount];
        speed = new float[layout.openingCount];
        openingSea = new double[layout.openingCount];
        brickSea = new double[layout.brickCount];
        int solids = layout.solids == null ? 0 : layout.solids.count;
        solidTop = new double[solids];
        solidFloor = new double[solids];
        java.util.Arrays.fill(solidTop, DRY);
        java.util.Arrays.fill(solidFloor, DRY);
        java.util.Arrays.fill(openingSea, DRY);
        java.util.Arrays.fill(brickSea, DRY);
        for (int r = 1; r < n; r++) air[r] = ATM * capacity(r);
        nx = new double[n];
        ny = new double[n];
        nz = new double[n];
        vx = new double[n];
        vy = new double[n];
        vz = new double[n];
        loose = new boolean[n];
        midX = new double[n];
        midY = new double[n];
        midZ = new double[n];
        spanX = new double[n];
        spanY = new double[n];
        spanZ = new double[n];
        for (int r = 1; r < n; r++) {
            double[] low = {1e9, 1e9, 1e9}, high = {-1e9, -1e9, -1e9};
            for (int b = layout.brickStart[r]; b < layout.brickStart[r + 1]; b++) {
                double part = layout.bn[b] / capacity(r);
                midX[r] += part * layout.bx[b];
                midY[r] += part * layout.by[b];
                midZ[r] += part * layout.bz[b];
                span(low, high, 0, layout.bx[b], layout.cxx[b]);
                span(low, high, 1, layout.by[b], layout.cyy[b]);
                span(low, high, 2, layout.bz[b], layout.czz[b]);
            }
            spanX[r] = Math.max(1, high[0] - low[0]);
            spanY[r] = Math.max(1, high[1] - low[1]);
            spanZ[r] = Math.max(1, high[2] - low[2]);
        }
    }

    private static void span(double[] low, double[] high, int axis, double center, double spread) {
        double half = Math.sqrt(3 * spread);
        low[axis] = Math.min(low[axis], center - half);
        high[axis] = Math.max(high[axis], center + half);
    }

    public double capacity(int room) {
        return layout.roomCells[room];
    }

    public double fill(int room) {
        return Math.min(1, water[room] / capacity(room));
    }

    public double totalWater() {
        double sum = 0;
        for (int r = 1; r < n; r++) sum += Math.min(water[r], capacity(r));
        return sum;
    }

    /** Copia el agua, el aire y el mar de otra simulacion del mismo barco. */
    public void copyState(FloodSim o) {
        if (o.layout != layout) throw new IllegalArgumentException("la copia es de otro barco");
        System.arraycopy(o.water, 0, water, 0, n);
        System.arraycopy(o.air, 0, air, 0, n);
        System.arraycopy(o.reserve, 0, reserve, 0, n);
        System.arraycopy(o.level, 0, level, 0, n);
        dischargeCoefficient = o.dischargeCoefficient;
        airLeakTime = o.airLeakTime;
        setPose(o.ux, o.uy, o.uz, o.h0);
    }

    public void setMotion(double vx, double vy, double vz, double wx, double wy, double wz, double cx, double cy, double cz) {
        mvx = vx;
        mvy = vy;
        mvz = vz;
        mwx = wx;
        mwy = wy;
        mwz = wz;
        mcx = cx;
        mcy = cy;
        mcz = cz;
        moving = vx * vx + vy * vy + vz * vz > 0.04 || wx * wx + wy * wy + wz * wz > 1e-4;
    }

    /** Presion extra, en metros de agua, por avanzar contra el mar con el hueco por delante. */
    private double ram(int o) {
        if (!moving) return 0;
        HullLayout l = layout;
        double rx = l.px[o] - mcx, ry = l.py[o] - mcy, rz = l.pz[o] - mcz;
        // dir apunta del mar a la sala: hacia fuera es el sentido contrario.
        double v = -l.dir[o] * switch (l.axis[o]) {
            case 0 -> mvx + mwy * rz - mwz * ry;
            case 1 -> mvy + mwz * rx - mwx * rz;
            default -> mvz + mwx * ry - mwy * rx;
        };
        return v > 0 ? 0.8 * v * v / (2 * G) : -0.3 * v * v / (2 * G);
    }

    public void setAllSea(double height) {
        java.util.Arrays.fill(openingSea, height);
        java.util.Arrays.fill(brickSea, height);
    }

    /** Orientacion del barco: la vertical del mundo en ejes del barco y la altura de la esquina de la rejilla. */
    public void setPose(double upX, double upY, double upZ, double originHeight) {
        ux = upX;
        uy = upY;
        uz = upZ;
        h0 = originHeight;
    }

    /** Toma la postura de otra simulacion del mismo barco, aunque su rejilla empiece en otro sitio. */
    public void follow(FloodSim o) {
        setPose(o.ux, o.uy, o.uz, o.h0 + o.ux * (layout.ox - o.layout.ox) + o.uy * (layout.oy - o.layout.oy) + o.uz * (layout.oz - o.layout.oz));
        solveLevels();
    }

    // ---------------------------------------------------------------- niveles

    private double brickHeight(int b) {
        return h0 + ux * layout.bx[b] + uy * layout.by[b] + uz * layout.bz[b];
    }

    /** Media altura del grupo de celdas en la direccion vertical. */
    private double brickHalf(int b) {
        return half(b, ux, uy, uz);
    }

    private double half(int b, double ax, double ay, double az) {
        HullLayout l = layout;
        double var = ax * ax * l.cxx[b] + ay * ay * l.cyy[b] + az * az * l.czz[b]
                + 2 * (ax * ay * l.cxy[b] + ax * az * l.cxz[b] + ay * az * l.cyz[b]);
        return Math.sqrt(3 * Math.max(var, 0.02));
    }

    // ---------------------------------------------------------------- vaiven

    /** Lo mas que se puede desviar la superficie de lo que pediria en calma: a partir de ahi rompe como una ola. */
    private static final double STEEPEST = 0.42;

    /**
     * Avanza el vaiven del agua suelta. (ax, ay, az) es la aceleracion del barco en sus propios ejes, en m/s2: al frenar, al girar o al chocar el agua se
     * va hacia un lado. Si no se llama nunca, la superficie de todas las salas esta siempre horizontal.
     */
    public void slosh(double dt, double ax, double ay, double az) {
        double ex = G * ux + ax, ey = G * uy + ay, ez = G * uz + az, size = Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (size < 1) return;
        ex /= size;
        ey /= size;
        ez /= size;
        for (int r = 1; r < n; r++) {
            double cap = capacity(r);
            if (cap < 12 || water[r] < 0.05 || water[r] > 0.985 * cap) {
                loose[r] = false;
                continue;
            }
            if (!loose[r]) {
                loose[r] = true;
                nx[r] = ux;
                ny[r] = uy;
                nz[r] = uz;
                vx[r] = vy[r] = vz[r] = 0;
            }
            double deep = water[r] / Math.max(1, surface[r]), dx = nx[r] - ex, dy = ny[r] - ey, dz = nz[r] - ez, off = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // Se frena mas cuanto mas se levanta: el agua rompe contra las paredes.
            double drag = 0.14 + 1.4 * off;
            vx[r] += push(spanX[r], deep, dx, vx[r], drag) * dt;
            vy[r] += push(spanY[r], deep, dy, vy[r], drag) * dt;
            vz[r] += push(spanZ[r], deep, dz, vz[r], drag) * dt;
            dx += vx[r] * dt;
            dy += vy[r] * dt;
            dz += vz[r] * dt;
            off = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (off > STEEPEST) {
                double k = STEEPEST / off;
                dx *= k;
                dy *= k;
                dz *= k;
                vx[r] *= 0.6;
                vy[r] *= 0.6;
                vz[r] *= 0.6;
            }
            double x = ex + dx, y = ey + dy, z = ez + dz, len = Math.sqrt(x * x + y * y + z * z);
            nx[r] = x / len;
            ny[r] = y / len;
            nz[r] = z / len;
        }
    }

    /** Periodo de una ola que va y viene entre dos paredes: mas lento cuanto mas ancha es la sala y menos agua hay. */
    private static double push(double span, double deep, double away, double speed, double drag) {
        double k = Math.PI / span, w2 = G * k * Math.tanh(k * deep);
        return -w2 * away - drag * Math.sqrt(w2) * speed;
    }

    /** Lo deprisa que se mueve la superficie de una sala junto a las paredes, en m/s. */
    public double churn(int r) {
        return loose[r] ? Math.sqrt(vx[r] * vx[r] + vy[r] * vy[r] + vz[r] * vz[r]) * 0.5 * Math.max(spanX[r], spanZ[r]) : 0;
    }

    /** Prepara la vertical con la que se mide el agua de una sala. */
    private void lean(int r) {
        if (!loose[r]) {
            sx = ux;
            sy = uy;
            sz = uz;
            sh = h0;
            return;
        }
        sx = nx[r];
        sy = ny[r];
        sz = nz[r];
        sh = h0 + (ux - sx) * midX[r] + (uy - sy) * midY[r] + (uz - sz) * midZ[r];
    }

    /** Altura en el mundo del origen de la rejilla. */
    public double origin() {
        return h0;
    }

    /** Altura del agua de una sala sobre un punto de la rejilla. */
    public double surfaceOver(int r, double x, double y, double z) {
        if (!loose[r]) return level[r];
        lean(r);
        double straight = Math.max(0.3, sx * ux + sy * uy + sz * uz);
        return heightOf(x, y, z) + (level[r] - (sh + sx * x + sy * y + sz * z)) / straight;
    }

    /**
     * Altura del agua de una sala vista desde un hueco. El vaiven solo se nota cerca de la superficie: en un hueco muy por debajo, el agua apenas se entera,
     * como un buzo bajo las olas. Y en una sala larga puesta casi de pie, la superficie es solo un trozo pequeno: no se puede alargar su inclinacion hasta el otro extremo.
     */
    private double levelAt(int r, int o) {
        if (!loose[r]) return level[r];
        double wide = Math.max(2, surface[r] / Math.max(1, Math.min(spanX[r], Math.min(spanY[r], spanZ[r])))), most = 0.5 * STEEPEST * wide;
        double away = surfaceOver(r, layout.px[o], layout.py[o], layout.pz[o]) - level[r];
        return level[r] + Math.max(-most, Math.min(most, away)) * Math.exp(-Math.max(0, level[r] - openingHeight(o)) * Math.PI / wide);
    }

    /** El plano de la superficie de una sala en ejes de la rejilla: normal y distancia. */
    public void plane(int r, double[] out) {
        // Sin tocar nada de la simulacion: la malla del agua se hace en otro hilo.
        double x = ux, y = uy, z = uz, h = h0;
        if (loose[r]) {
            x = nx[r];
            y = ny[r];
            z = nz[r];
            h += (ux - x) * midX[r] + (uy - y) * midY[r] + (uz - z) * midZ[r];
        }
        out[0] = x;
        out[1] = y;
        out[2] = z;
        out[3] = level[r] - h;
    }

    /** Calcula la altura de la superficie del agua de una sala a partir de su volumen. */
    private void solveLevel(int r) {
        int from = layout.brickStart[r], to = layout.brickStart[r + 1];
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        lean(r);
        for (int b = from; b < to; b++) {
            double c = sh + sx * layout.bx[b] + sy * layout.by[b] + sz * layout.bz[b], w = half(b, sx, sy, sz);
            lo = Math.min(lo, c - w);
            hi = Math.max(hi, c + w);
        }
        bottom[r] = lo;
        top[r] = hi;
        double cap = capacity(r), v = water[r];
        double extraArea = 0.5 + cap * 0.002;
        if (v >= cap) {
            level[r] = hi;
            surface[r] = extraArea;
            head[r] = hi + (v - cap) / extraArea;
            return;
        }
        double a = lo, b = hi, h = level[r];
        if (!(h > a && h < b)) h = a + (b - a) * v / cap;
        double area = 1;
        for (int it = 0; it < 40; it++) {
            double sum = 0;
            area = 0;
            for (int k = from; k < to; k++) {
                double w = half(k, sx, sy, sz), f = (h - (sh + sx * layout.bx[k] + sy * layout.by[k] + sz * layout.bz[k]) + w) / (2 * w);
                if (f <= 0) continue;
                if (f >= 1) sum += layout.bn[k];
                else {
                    sum += layout.bn[k] * f;
                    area += layout.bn[k] / (2 * w);
                }
            }
            double err = sum - v;
            if (Math.abs(err) < 1e-4 * cap + 1e-6) break;
            if (err > 0) b = h;
            else a = h;
            double nextH = area > 1e-6 ? h - err / area : 0.5 * (a + b);
            h = nextH > a && nextH < b ? nextH : 0.5 * (a + b);
        }
        level[r] = h;
        surface[r] = Math.max(area, extraArea);
        head[r] = h;
    }

    private boolean wet(int r) {
        return water[r] > 1e-3;
    }

    private double airVolume(int r) {
        return Math.max(0, capacity(r) - water[r]);
    }

    public void solveLevels() {
        for (int r = 1; r < n; r++) {
            solveLevel(r);
            if (!wet(r)) head[r] = level[r] = bottom[r];
        }
    }

    // ---------------------------------------------------------------- flujo

    private double openingHeight(int o) {
        return h0 + ux * layout.px[o] + uy * layout.py[o] + uz * layout.pz[o];
    }

    private double openingHalf(int o) {
        return Math.abs(ux) * layout.ex[o] + Math.abs(uy) * layout.ey[o] + Math.abs(uz) * layout.ez[o];
    }

    private int root(int r) {
        while (group[r] != r) {
            group[r] = group[group[r]];
            r = group[r];
        }
        return r;
    }

    /** Avanza la inundacion. Los pasos largos se dividen para que el resultado siga siendo estable. */
    public void step(double dt) {
        int parts = Math.max(1, (int) Math.ceil(dt / longestStep - 1e-6));
        for (int i = 0; i < parts; i++) subStep(dt / parts);
        if (seepTime > 0) {
            seep(dt);
            gape(dt);
        }
    }

    /**
     * Un casco partido hace agua por todas partes: remaches saltados, mamparos torcidos, tuberias rotas. Cada sala se acerca poco a poco
     * al nivel del mar aunque ningun hueco le llegue, y el aire que ocupaba ese sitio se escapa.
     */
    private void seep(double dt) {
        double part = 1 - Math.exp(-dt / seepTime);
        for (int r = 1; r < n; r++) {
            double under = 0;
            for (int b = layout.brickStart[r]; b < layout.brickStart[r + 1]; b++) {
                if (brickSea[b] <= DRY / 2) continue;
                double w = brickHalf(b);
                under += layout.bn[b] * clamp((brickSea[b] - brickHeight(b) + w) / (2 * w));
            }
            double pressure = vented[r] ? ATM : Math.max(ATM, gauge[r] + ATM), more = Math.min((under - water[r]) * part, airVolume(r) - reserve[r] / pressure);
            if (more <= 0) continue;
            water[r] += more;
            air[r] = Math.max(0, air[r] - more * pressure);
        }
    }

    /** Metros cuadrados abiertos al mar a partir de los que una sala de un casco partido ya no es una sala. */
    private static final double GAPE = 4;
    private double[] mouth = new double[0], sill = new double[0];

    private void mouths() {
        if (mouth.length != n) {
            mouth = new double[n];
            sill = new double[n];
        }
        java.util.Arrays.fill(mouth, 0);
        java.util.Arrays.fill(sill, Double.MAX_VALUE);
        HullLayout l = layout;
        for (int o = 0; o < l.openingCount; o++) {
            if (l.crack[o] || l.oa[o] != 0 && l.ob[o] != 0) continue;
            int r = l.oa[o] + l.ob[o];
            mouth[r] += l.area[o];
            sill[r] = Math.min(sill[r], openingHeight(o) - openingHalf(o));
        }
    }

    /** Las salas de un casco partido que se han quedado sin pared: por sus huecos no cae ningun chorro, que es el mismo mar. */
    public boolean[] gaping() {
        mouths();
        boolean[] open = new boolean[n];
        for (int r = 1; r < n; r++) open[r] = mouth[r] >= GAPE;
        return open;
    }

    /**
     * En el corte de un casco partido las salas se quedan sin pared: lo de fuera y lo de dentro es la misma agua. Por debajo del mar se llenan hasta su altura en lo que dura una ola, y por
     * encima escurren igual de deprisa: no puede quedar un cuarto lleno de agua de pie, colgado sobre el hueco.
     */
    private void gape(double dt) {
        mouths();
        double part = 1 - Math.exp(-dt / 0.5);
        for (int r = 1; r < n; r++) {
            if (mouth[r] < GAPE) continue;
            double stays = 0;
            for (int b = layout.brickStart[r]; b < layout.brickStart[r + 1]; b++) {
                double w = brickHalf(b), up = Math.max(sill[r], brickSea[b] <= DRY / 2 ? -Double.MAX_VALUE : brickSea[b]);
                stays += layout.bn[b] * clamp((up - brickHeight(b) + w) / (2 * w));
            }
            // Un charco por debajo del borde se queda; de mas, no entra si el mar no llega.
            boolean sea = false;
            for (int b = layout.brickStart[r]; b < layout.brickStart[r + 1] && !sea; b++) sea = brickSea[b] > sill[r];
            double change = (stays - water[r]) * part;
            if (change > 0 && !sea || Math.abs(change) < 1e-6) continue;
            double pressure = vented[r] ? ATM : Math.max(ATM, gauge[r] + ATM);
            if (change > 0) change = Math.min(change, airVolume(r));
            water[r] += change;
            if (vented[r]) air[r] = ATM * airVolume(r);
            else air[r] = Math.max(0, air[r] - change * pressure);
        }
    }

    private void subStep(double dt) {
        solveLevels();
        shareAir(dt);
        for (int r = 1; r < n; r++) {
            escape[r] = Double.MAX_VALUE;
            escapeArea[r] = 0;
            escapeTo[r] = 0;
            double k = water[r] >= capacity(r) ? 1 / (0.5 + capacity(r) * 0.002) : 1 / surface[r];
            if (!vented[r] && air[r] > 1e-6) k += (gauge[r] + ATM) / Math.max(airVolume(r), 1e-3);
            stiff[r] = k;
        }
        HullLayout l = layout;
        for (int from = 0; from < l.openingCount; ) {
            int to = from + 1;
            while (to < l.openingCount && l.oa[to] == l.oa[from] && l.ob[to] == l.ob[from]) to++;
            exchange(from, to, dt);
            from = to;
        }
        releaseAir(dt);
    }

    /** Lo que suman las rendijas que cada sala tiene al aire libre, en metros cuadrados. */
    private double[] seep = new double[0];

    /** Las salas que comparten aire por encima del agua quedan a la misma presion; si dan al exterior, a la atmosferica. */
    private void shareAir(double dt) {
        if (seep.length != n) seep = new double[n];
        for (int r = 0; r < n; r++) {
            group[r] = r;
            vented[r] = false;
            seep[r] = 0;
        }
        HullLayout l = layout;
        for (int o = 0; o < l.openingCount; o++) {
            int a = l.oa[o], b = l.ob[o];
            double upper = openingHeight(o) + 0.75 * openingHalf(o);
            if (Math.abs(l.axis[o] == 0 ? ux : l.axis[o] == 1 ? uy : uz) > 0.6) upper += spill[o];
            double ha = a == 0 ? openingSea[o] : wet(a) ? surfaceAt(a, o) : DRY;
            double hb = wet(b) ? surfaceAt(b, o) : DRY;
            if (upper > ha && upper > hb && airVolume(b) > 1e-3 && (a == 0 || airVolume(a) > 1e-3)) {
                if (a == 0 && l.crack[o]) {
                    // Una rendija deja salir el aire, pero no todo el que haga falta: si el agua entra en tromba, abajo se comprime.
                    seep[b] += l.area[o];
                    continue;
                }
                int ra = root(a), rb = root(b);
                // La raiz del exterior es siempre 0.
                if (ra != rb) group[Math.max(ra, rb)] = Math.min(ra, rb);
            }
        }
        double[] vol = groupVolume, amount = groupAir;
        java.util.Arrays.fill(vol, 0);
        java.util.Arrays.fill(amount, 0);
        java.util.Arrays.fill(groupReserve, 0);
        java.util.Arrays.fill(groupSeep, 0);
        for (int r = 1; r < n; r++) {
            int g = root(r);
            vol[g] += airVolume(r);
            amount[g] += air[r];
            groupReserve[g] += reserve[r];
            groupSeep[g] += seep[r];
        }
        double keep = airLeakTime > 0 ? Math.exp(-dt / airLeakTime) : 1;
        for (int r = 1; r < n; r++) {
            int g = root(r);
            double v = airVolume(r), rush = 0;
            boolean free = g == 0;
            if (!free && groupSeep[g] > 0 && vol[g] > 1e-3) {
                rush = amount[g] / vol[g] - ATM;
                // Lo que se escapa por ahi en este paso, con lo que aprieta el aire. Las juntas de alrededor tambien ceden: cuentan cuatro veces mas.
                double out = 2.4 * groupSeep[g] * Math.sqrt(2 * G * Math.abs(rush) * 800) * dt * (ATM + Math.max(0, rush)) / vol[g];
                rush = Math.signum(rush) * Math.max(0, Math.abs(rush) - out);
                free = Math.abs(rush) < 0.004;
            }
            if (free) {
                vented[r] = true;
                gauge[r] = 0;
                air[r] = ATM * v;
                breathed[r] = 0;
            } else if (v <= 1e-3 || vol[g] <= 1e-3) {
                gauge[r] = 0;
                air[r] = 0;
            } else {
                // Por las rendijas solo se va lo que no ha quedado atrapado contra el techo.
                double rest = Math.max(ATM * vol[g], Math.min(amount[g], groupReserve[g]));
                double p = (rest + (amount[g] - rest) * keep) / vol[g] - ATM;
                if (groupSeep[g] > 0) p = Math.abs(p) < Math.abs(rush) ? p : rush;
                gauge[r] = Math.max(p, -ATM * 0.9);
                air[r] = (gauge[r] + ATM) * v;
            }
        }
    }

    /** Hasta donde moja el agua en ese hueco. Una sala llena del todo moja tambien su techo, y con la presion que tenga: por un hueco de arriba sube, aunque encima ya haya agua. */
    private double surfaceAt(int r, int o) {
        double h = levelAt(r, o);
        return water[r] >= 0.9995 * capacity(r) ? Math.max(h, Math.max(head[r], openingHeight(o) + openingHalf(o) + 1e-3)) : h;
    }

    private void exchange(int from, int to, double dt) {
        HullLayout l = layout;
        int a = l.oa[from], b = l.ob[from];
        double net = 0, maxDrive = 0, lowest = Double.MAX_VALUE;
        boolean submerged = false;
        for (int o = from; o < to; o++) {
            double ha = a == 0 ? openingSea[o] : wet(a) ? surfaceAt(a, o) : DRY;
            double hb = wet(b) ? surfaceAt(b, o) : DRY;
            double ea = a == 0 ? ha + ram(o) : head[a] + gauge[a] + (loose[a] && wet(a) ? ha - level[a] : 0);
            double eb = head[b] + gauge[b] + (loose[b] && wet(b) ? hb - level[b] : 0);
            double ga = a == 0 ? 0 : gauge[a], gb = gauge[b];
            double z = openingHeight(o), w = openingHalf(o), part = l.area[o] / QUANTILES.length;
            double q = 0, bubbles = 0, fastest = 0;
            for (double t : QUANTILES) {
                double zq = z + t * w;
                boolean wa = zq < ha, wb = zq < hb;
                if (!wa && !wb) continue;
                lowest = Math.min(lowest, zq);
                double drive;
                if (wa && wb) {
                    drive = ea - eb;
                    submerged = true;
                } else if (wa) {
                    drive = ea - zq - gb;
                    if (drive < 0) {
                        noteEscape(b, a, ea - zq, part);
                        bubbles += part;
                        continue;
                    }
                } else {
                    drive = -(eb - zq - ga);
                    if (drive > 0) {
                        if (a != 0) noteEscape(a, b, eb - zq, part);
                        bubbles += part;
                        continue;
                    }
                }
                double v = Math.sqrt(2 * G * Math.abs(drive));
                q += Math.signum(drive) * dischargeCoefficient * part * v;
                fastest = Math.max(fastest, v);
                maxDrive = Math.max(maxDrive, Math.abs(drive));
            }
            q += glug(o, z, w, a, b, ha, hb, dt);
            flow[o] = (float) q;
            airFlow[o] = (float) bubbles;
            speed[o] = (float) fastest;
            net += q;
        }
        if (net == 0) return;
        double volume = net * dt;
        int source = net > 0 ? a : b, target = net > 0 ? b : a;
        double k = target == 0 ? 0 : submerged || !vented[target] ? stiff[target] : 0;
        if (source != 0) k += stiff[source];
        double limit = k > 0 ? 0.5 * Math.max(maxDrive, 0.02) / k : Double.MAX_VALUE;
        double scale = Math.min(1, limit / Math.abs(volume));
        if (source != 0) {
            double available = Math.max(0, Math.min(water[source],
                    submerged ? water[source] : (head[source] - lowest) * surface[source]));
            scale = Math.min(scale, available / Math.abs(volume));
        }
        volume *= scale;
        if (scale < 1) for (int o = from; o < to; o++) flow[o] *= (float) scale;
        if (a != 0) addWater(a, -volume);
        addWater(b, volume);
    }

    /** Con agua encima de una sala llena de aire, el agua cae a golpes mientras el aire sube por el mismo hueco. */
    private double glug(int o, double z, double w, int a, int b, double ha, double hb, double dt) {
        HullLayout l = layout;
        double up = (l.axis[o] == 0 ? ux : l.axis[o] == 1 ? uy : uz) * l.dir[o];
        if (Math.abs(up) < 0.5) return 0;
        // up > 0: b esta encima de a.
        int above = up > 0 ? b : a, below = up > 0 ? a : b;
        double hAbove = up > 0 ? hb : ha, hBelow = up > 0 ? ha : hb;
        if (below == 0 || vented[below] || z >= hAbove || z <= hBelow || airVolume(below) < 1e-2) return 0;
        double size = Math.sqrt(l.area[o]);
        double q = 0.2 * l.area[o] * Math.sqrt(G * Math.min(size, 3));
        q = Math.min(q, 0.25 * airVolume(below) / dt);
        double amount = Math.min(air[below], q * dt * (gauge[below] + ATM));
        air[below] -= amount;
        if (above != 0) air[above] += amount;
        return below == b ? q : -q;
    }

    private void noteEscape(int room, int towards, double pressure, double area) {
        if (vented[room] || airVolume(room) < 1e-3) return;
        if (pressure < escape[room]) {
            escape[room] = pressure;
            escapeTo[room] = towards;
        }
        escapeArea[room] += area;
    }

    private void addWater(int r, double dv) {
        water[r] = Math.max(0, water[r] + dv);
        // Correccion local para que los siguientes huecos de esta sala ya vean el cambio.
        double rise = dv / surface[r];
        head[r] += rise;
        if (water[r] < capacity(r)) level[r] = Math.min(top[r], Math.max(bottom[r], level[r] + rise));
        if (!vented[r]) {
            double v = airVolume(r);
            gauge[r] = v > 1e-3 && air[r] > 1e-6 ? air[r] / v - ATM : 0;
        }
    }

    /** El aire con mas presion que el agua del hueco sale en burbujas. */
    private void releaseAir(double dt) {
        for (int r = 1; r < n; r++) {
            if (escapeArea[r] <= 0 || gauge[r] <= escape[r]) continue;
            double v = airVolume(r);
            double excess = gauge[r] - escape[r];
            double rate = 0.6 * escapeArea[r] * Math.sqrt(2 * G * excess * 800) * dt;
            double target = (Math.max(escape[r], -ATM * 0.9) + ATM) * v;
            double amount = Math.min(air[r] - target, rate * (gauge[r] + ATM));
            if (amount <= 0) continue;
            air[r] -= amount;
            if (escapeTo[r] != 0) air[escapeTo[r]] += amount;
        }
    }

    // ---------------------------------------------------------------- fuerzas

    /**
     * Empuje del mar sobre el volumen de las salas menos el peso del agua embarcada, cada uno aplicado en su centro.
     * La superficie libre aparece sola: al escorar, el centro del agua embarcada se desplaza hacia la banda baja.
     */
    public void computeForces(double waterWeight) {
        computeForces(waterWeight, waterWeight);
    }

    /** Permite que el agua embarcada pese mas que la desplazada, para imitar el casco que se empapa y se lastra. */
    public void computeForces(double seaWeight, double floodWeight) {
        lift = momentX = momentY = momentZ = displaced = 0;
        if (stations != null) java.util.Arrays.fill(stations, 0);
        HullLayout l = layout;
        for (int r = 1; r < n; r++) {
            boolean wet = wet(r);
            boolean full = water[r] >= capacity(r);
            if (wet && !full) solveLevel(r);
            boolean slack = wet && !full && loose[r];
            if (slack) lean(r);
            double h = level[r];
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                double w = brickHalf(b), c = brickHeight(b);
                double sea = brickSea[b] <= DRY / 2 ? 0 : clamp((brickSea[b] + swell(l.bx[b], l.by[b], l.bz[b]) - c + w) / (2 * w));
                double v = slack ? half(b, sx, sy, sz) : w, d = slack ? sh + sx * l.bx[b] + sy * l.by[b] + sz * l.bz[b] : c;
                double in = full ? 1 : wet ? clamp((h - d + v) / (2 * v)) : 0;
                if (sea == 0 && in == 0 || sea == 1 && in == 1 && seaWeight == floodWeight) continue;
                addColumn(b, w, sea, l.bn[b] * sea * seaWeight, ux, uy, uz);
                if (slack) addColumn(b, v, in, -l.bn[b] * in * floodWeight, sx, sy, sz);
                else addColumn(b, w, in, -l.bn[b] * in * floodWeight, ux, uy, uz);
                displaced += l.bn[b] * (sea - in);
            }
        }
    }

    /** Fuerza vertical repartida a lo largo del casco, en tramos de STATION bloques, para saber cuanto se dobla. */
    public static final int STATION = 8;
    public double[] stations;
    public boolean alongX;

    private void load(double x, double z, double force) {
        if (stations != null) stations[Math.max(0, Math.min(stations.length - 1, (int) (alongX ? x : z) / STATION))] += force;
    }

    /** De 0 a 1: cuanto manda el freno de un pecio que cae, que crece con el cuadrado de la velocidad. */
    public double fall;
    /** Volumen de bloques bajo el agua en el ultimo calculo. */
    public double wetSolids;
    private double formX, formY, formZ;
    /** Cuanto mas frena cuando va por delante un extremo roto: por el que mira hacia menos x, hacia mas x, hacia menos z y hacia mas z. */
    private final double[] open = {1, 1, 1, 1};

    /**
     * Freno de forma de un pecio: media densidad por coeficiente por superficie de cada cara, repartido por el volumen del casco.
     * De punta corta el agua; de plano o de costado cae como una plancha. Es lo que limita la velocidad de caida.
     */
    public void setFallShape(double density) {
        SolidBricks s = layout.solids;
        double total = 0;
        for (float v : s.volume) total += v;
        double lx = s.maxX - s.minX + 1, ly = s.maxY - s.minY + 1, lz = s.maxZ - s.minZ + 1, skin = 0.004 * 2 * (s.areaX + s.areaY + s.areaZ);
        double k = 0.5 * density / Math.max(total, 1e-6);
        formX = k * (slender(lx, ly, lz) * s.areaX + skin);
        formY = k * (Math.max(0.6, slender(ly, lx, lz)) * 1.2 * s.areaY + skin);
        formZ = k * (slender(lz, ly, lx) * s.areaZ + skin);
        shareX = share(s, total, 0);
        shareY = share(s, total, 1);
        shareZ = share(s, total, 2);
    }

    /** De lo que frena el casco en cada eje, lo que le toca a cada grupo de bloques, comparado con lo que le tocaria por su volumen. */
    private float[] shareX, shareY, shareZ;

    /**
     * Lo que frena el agua es lo que ve por delante, no lo que hay dentro: una fila de bloques de treinta de hondo frena lo mismo que una de cinco. Por eso una punta estrecha y maciza
     * baja antes que una panza ancha y hueca. Cada fila se lleva lo que tapa, repartido entre los suyos; en total sigue siendo lo mismo.
     */
    private static float[] share(SolidBricks s, double total, int axis) {
        float[] p = axis == 0 ? s.y : s.x, q = axis == 2 ? s.y : s.z, out = new float[s.count];
        int size = s.count == 0 ? 1 : s.grain;
        java.util.HashMap<Long, double[]> rows = new java.util.HashMap<>();
        long[] key = new long[s.count];
        for (int b = 0; b < s.count; b++) {
            key[b] = (long) ((int) p[b] / size) << 32 | (int) q[b] / size;
            double[] r = rows.computeIfAbsent(key[b], k -> new double[2]);
            r[0] += s.volume[b];
            // Lo tapado de la fila: como mucho la casilla entera.
            r[1] = Math.min(size * size, r[1] + s.blocks[b]);
        }
        double seen = 0;
        for (double[] r : rows.values()) seen += r[1];
        for (int b = 0; b < s.count; b++) {
            double[] r = rows.get(key[b]);
            out[b] = (float) (r[1] / Math.max(1e-6, r[0]) * total / Math.max(1e-6, seen));
        }
        return out;
    }

    /**
     * Ese extremo esta roto: una seccion abierta de banda a banda no corta el agua, la recoge, y frena como una taza (1,3). Por eso la proa del Titanic planeo hacia delante
     * y la popa, con la rotura por delante, cayo casi a plomo y dando vueltas, a seiscientos metros. Va despues de setFallShape.
     */
    public void openEnd(boolean alongX, int way) {
        SolidBricks s = layout.solids;
        double lx = s.maxX - s.minX + 1, ly = s.maxY - s.minY + 1, lz = s.maxZ - s.minZ + 1;
        open[(alongX ? 0 : 2) + (way > 0 ? 1 : 0)] = 1.3 / (alongX ? slender(lx, ly, lz) : slender(lz, ly, lx));
    }

    /** Coeficiente de resistencia: 1.1 para una cara plana, cerca de 0.2 para la proa de un casco alargado. */
    private static double slender(double length, double a, double b) {
        return 1.1 - 0.88 * clamp((length / Math.max(a, b) - 1) / 5);
    }

    /** Coeficientes del freno de caida, para limitar el paso de calculo. */
    public double strongestForm() {
        return Math.max(formX * Math.max(open[0], open[1]), Math.max(formY, formZ * Math.max(open[2], open[3])));
    }

    /** Bloques mojados en el ultimo calculo y su centro, en ejes de la rejilla. */
    public double wetBlocks, wetX, wetY, wetZ;

    /** Resistencia del agua sobre los bloques, en ejes del barco, y su momento respecto al centro de masas. */
    public double dragX, dragY, dragZ, dragTorqueX, dragTorqueY, dragTorqueZ;

    /**
     * Flotacion y freno del material macizo. Suma el empuje a lift y a los momentos, asi que va despues de computeForces.
     * Las velocidades y el centro de masas estan en ejes de la rejilla.
     */
    public void addSolids(double weight, double drag, double vx, double vy, double vz, double wx, double wy, double wz,
                          double cx, double cy, double cz) {
        dragX = dragY = dragZ = dragTorqueX = dragTorqueY = dragTorqueZ = wetSolids = wetBlocks = wetX = wetY = wetZ = 0;
        SolidBricks s = layout.solids;
        for (int b = 0; b < s.count; b++) {
            if (solidTop[b] <= DRY / 2) continue;
            double x = s.x[b], y = s.y[b], z = s.z[b];
            double c = h0 + ux * x + uy * y + uz * z;
            double var = ux * ux * s.cxx[b] + uy * uy * s.cyy[b] + uz * uz * s.czz[b]
                    + 2 * (ux * uy * s.cxy[b] + ux * uz * s.cxz[b] + uy * uz * s.cyz[b]);
            double w = Math.sqrt(3 * Math.max(var, 0.02));
            double f = clamp((solidTop[b] + swell(x, y, z) - c + w) / (2 * w)), dry = clamp((solidFloor[b] - c + w) / (2 * w));
            if (f <= dry) continue;
            // Centro de la parte mojada: la franja entre el fondo y la superficie.
            double shift = (f + dry - 1) * w * 3 / (w * w);
            x += shift * (ux * s.cxx[b] + uy * s.cxy[b] + uz * s.cxz[b]);
            y += shift * (ux * s.cxy[b] + uy * s.cyy[b] + uz * s.cyz[b]);
            z += shift * (ux * s.cxz[b] + uy * s.cyz[b] + uz * s.czz[b]);
            double force = s.volume[b] * (f - dry) * weight;
            wetSolids += s.volume[b] * (f - dry);
            load(x, z, force);
            lift += force;
            momentX += force * x;
            momentY += force * y;
            momentZ += force * z;
            double wet = s.blocks[b] * (f - dry);
            wetBlocks += wet;
            wetX += wet * x;
            wetY += wet * y;
            wetZ += wet * z;
            double rx = x - cx, ry = y - cy, rz = z - cz, k = -drag * (1 - fall) * wet;
            double ax = vx + wy * rz - wz * ry, ay = vy + wz * rx - wx * rz, az = vz + wx * ry - wy * rx;
            double q = -fall * s.volume[b] * (f - dry) * Math.sqrt(ax * ax + ay * ay + az * az);
            if (shareX != null && q != 0) {
                double fx = (k + q * shareX[b] * formX * open[ax > 0 ? 1 : 0]) * ax, fy = (k + q * shareY[b] * formY) * ay, fz = (k + q * shareZ[b] * formZ * open[az > 0 ? 3 : 2]) * az;
                dragX += fx;
                dragY += fy;
                dragZ += fz;
                dragTorqueX += ry * fz - rz * fy;
                dragTorqueY += rz * fx - rx * fz;
                dragTorqueZ += rx * fy - ry * fx;
                continue;
            }
            double fx = (k + q * formX * open[ax > 0 ? 1 : 0]) * ax, fy = (k + q * formY) * ay, fz = (k + q * formZ * open[az > 0 ? 3 : 2]) * az;
            dragX += fx;
            dragY += fy;
            dragZ += fz;
            dragTorqueX += ry * fz - rz * fy;
            dragTorqueY += rz * fx - rx * fz;
            dragTorqueZ += rx * fy - ry * fx;
        }
        if (wetBlocks > 0) {
            wetX /= wetBlocks;
            wetY /= wetBlocks;
            wetZ /= wetBlocks;
        }
    }

    private void addColumn(int b, double w, double fraction, double force, double ax, double ay, double az) {
        if (fraction <= 0) return;
        HullLayout l = layout;
        double x = l.bx[b], y = l.by[b], z = l.bz[b];
        if (fraction < 1) {
            // Centro de la parte mojada del grupo.
            double shift = w * (fraction - 1) * 3 / (w * w);
            x += shift * (ax * l.cxx[b] + ay * l.cxy[b] + az * l.cxz[b]);
            y += shift * (ax * l.cxy[b] + ay * l.cyy[b] + az * l.cyz[b]);
            z += shift * (ax * l.cxz[b] + ay * l.cyz[b] + az * l.czz[b]);
        }
        load(x, z, force);
        lift += force;
        momentX += force * x;
        momentY += force * y;
        momentZ += force * z;
    }

    /** Olas como {kx, ky, kz, fase, altura} en ejes de la rejilla, o null con el mar en calma. Solo mueven el barco: no meten agua. */
    public double[][] waves;

    private double swell(double x, double y, double z) {
        if (waves == null) return 0;
        double h = 0;
        for (double[] w : waves) h += w[4] * Math.sin(w[0] * x + w[1] * y + w[2] * z + w[3]);
        return h;
    }

    private static double clamp(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** Celdas que comparten las salas de dos analisis. Se calcula en segundo plano. */
    public static final class Transfer {
        private final HullLayout from;
        private final int[] a, b, cells;

        public Transfer(HullLayout old, HullLayout now) {
            this.from = old;
            java.util.HashMap<Long, int[]> shared = new java.util.HashMap<>();
            int dx = now.ox - old.ox, dy = now.oy - old.oy, dz = now.oz - old.oz;
            long lastKey = -1;
            int[] last = null;
            int x0 = Math.max(0, dx), x1 = Math.min(old.nx, now.nx + dx);
            for (int y = Math.max(0, dy); y < Math.min(old.ny, now.ny + dy); y++) {
                for (int z = Math.max(0, dz); z < Math.min(old.nz, now.nz + dz); z++) {
                    int i = x0 + old.nx * (z + old.nz * y);
                    int j = x0 - dx + now.nx * (z - dz + now.nz * (y - dy));
                    for (int x = x0; x < x1; x++, i++, j++) {
                        int ra = old.labels[i] & 0xFFFF, rb = now.labels[j] & 0xFFFF;
                        if (ra == 0 || rb == 0) continue;
                        long key = (long) ra << 32 | rb;
                        if (key != lastKey) {
                            last = shared.computeIfAbsent(key, k -> new int[1]);
                            lastKey = key;
                        }
                        last[0]++;
                    }
                }
            }
            a = new int[shared.size()];
            b = new int[a.length];
            cells = new int[a.length];
            int k = 0;
            for (var e : shared.entrySet()) {
                a[k] = (int) (e.getKey() >> 32);
                b[k] = (int) (long) e.getKey();
                cells[k++] = e.getValue()[0];
            }
        }
    }

    /** Recibe el agua y el aire de la simulacion anterior segun las celdas que comparten. */
    public void inherit(FloodSim old, Transfer t) {
        if (t.from != old.layout) throw new IllegalArgumentException("el traspaso es de otro analisis");
        double[] total = new double[old.n], known = new double[n], pressed = new double[n];
        for (int k = 0; k < t.a.length; k++) total[t.a[k]] += t.cells[k];
        java.util.Arrays.fill(water, 0);
        java.util.Arrays.fill(air, 0);
        java.util.Arrays.fill(breathed, 0);
        for (int k = 0; k < t.a.length; k++) {
            int ra = t.a[k], rb = t.b[k];
            double part = t.cells[k] / total[ra];
            water[rb] += old.water[ra] * part;
            // En una sala llena a presion entra algo mas de lo que cabe: esa agua va camino de la sala siguiente. Si se perdiera cada vez que se vuelve a
            // estudiar el casco, un barco con las costuras abriendose no terminaria nunca de hundirse.
            pressed[rb] += Math.max(0, old.water[ra] - old.capacity(ra)) * part;
            air[rb] += old.air[ra] * part;
            breathed[rb] += old.breathed[ra] * part;
            known[rb] += t.cells[k];
        }
        for (int r = 1; r < n; r++) {
            water[r] = Math.min(water[r], capacity(r) + pressed[r]);
            air[r] += ATM * Math.max(0, capacity(r) - known[r]);
        }
        int[] most = new int[n];
        for (int k = 0; k < t.a.length; k++) {
            int ra = t.a[k], rb = t.b[k];
            if (!old.loose[ra] || t.cells[k] <= most[rb]) continue;
            most[rb] = t.cells[k];
            loose[rb] = true;
            nx[rb] = old.nx[ra];
            ny[rb] = old.ny[ra];
            nz[rb] = old.nz[ra];
            vx[rb] = old.vx[ra];
            vy[rb] = old.vy[ra];
            vz[rb] = old.vz[ra];
        }
    }

    /** Altura en el mundo de un punto de la rejilla. */
    public double heightOf(double x, double y, double z) {
        return h0 + ux * x + uy * y + uz * z;
    }

    /** Lo vertical que es un hueco, de -1 a 1: 1 si une una sala con la que tiene encima siguiendo el eje del barco. */
    public double steepness(int opening) {
        return layout.axis[opening] == 0 ? ux : layout.axis[opening] == 1 ? uy : uz;
    }

    /** Si un hueco queda tapado del todo por el agua, por un lado o por el otro. */
    public boolean isDrowned(int o) {
        int a = layout.oa[o], b = layout.ob[o];
        double top = openingHeight(o) + openingHalf(o);
        return (a == 0 ? openingSea[o] : wet(a) ? level[a] : DRY) > top || wet(b) && level[b] > top;
    }

    /** Altura del techo de una sala, en el mundo. */
    public double ceiling(int room) {
        return top[room];
    }

    /** Altura del suelo de una sala, en el mundo. */
    public double floor(int room) {
        return bottom[room];
    }

    /** Volumen de aire de una sala, en metros cubicos. */
    public double airIn(int room) {
        return airVolume(room);
    }

    /** Parte del aire de una sala cerrada que todavia se puede respirar, de 0 a 1, contando con las que comparten aire con ella. */
    public double freshAir(int room) {
        if (vented[room]) return 1;
        int g = root(room);
        double amount = 0, used = 0;
        for (int r = 1; r < n; r++) if (root(r) == g) {
            amount += air[r];
            used += breathed[r];
        }
        return amount <= 1e-6 ? 0 : Math.max(0, 1 - used * ATM / amount);
    }

    /** Carga de presion en un punto de una sala: metros de agua por encima mas la presion del aire. */
    public double headAt(int room, double height) {
        return Math.max(0, wet(room) ? head[room] - height : 0) + gauge[room];
    }

    /** Anade o quita agua a mano: cubos, bombas y esponjas. */
    public void changeWater(int room, double volume) {
        water[room] = Math.max(0, Math.min(capacity(room), water[room] + volume));
    }

    /** Fija el agua de una sala, por ejemplo al cargar la partida o al achicar. */
    public void setWater(int room, double volume) {
        water[room] = Math.max(0, Math.min(capacity(room), volume));
        air[room] = ATM * airVolume(room);
    }
}
