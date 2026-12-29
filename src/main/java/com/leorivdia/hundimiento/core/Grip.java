package com.leorivdia.hundimiento.core;

/**
 * El agarre de un fondo blando sobre un cuerpo rigido. El barro no rebota ni empuja: solo se opone al movimiento, hasta un limite que crece con
 * la profundidad. Si puede con la carga, el cuerpo se queda donde esta; si no, sigue bajando despacio. Se resuelve a la vez para todos los
 * puntos y para los seis movimientos del cuerpo, asi que nunca se pasa de frenada por muy firme que sea.
 */
public final class Grip {
    /** Por debajo de esta velocidad ya cuenta como quieto. */
    private static final double CREEP = 0.012;

    /** Cuanto mas cuesta sacar el casco que seguir metiendolo. */
    private static final double LIFT = 2;
    /** Al tumbarse, la parte de delante se levanta: ahi solo pesa la arena que ha caido encima, que aguanta mucho menos que la de debajo. */
    private static final double TILT = 0.25;

    /** Eje largo del casco, 0 x o 2 z, o -1 si no lo tiene; y cuantas veces mas le cuesta tumbarse de lado que cabecear, metido hasta los costados en el barro. */
    public int axle = -1;
    public double stiff = 1;

    private final double[][] a = new double[6][7];
    /** Velocidad y giro con los que se queda el cuerpo. */
    public final double[] moved = new double[6];

    /** Puntos de apoyo: posicion respecto al centro de masas y resistencia del barro en cada uno. */
    public double[] x = new double[64], y = new double[64], z = new double[64], hold = new double[64];
    public int count;

    public void clear() {
        count = 0;
    }

    public void add(double px, double py, double pz, double resistance) {
        if (count == x.length) {
            x = java.util.Arrays.copyOf(x, 2 * count);
            y = java.util.Arrays.copyOf(y, 2 * count);
            z = java.util.Arrays.copyOf(z, 2 * count);
            hold = java.util.Arrays.copyOf(hold, 2 * count);
        }
        x[count] = px;
        y[count] = py;
        z[count] = pz;
        hold[count++] = resistance;
    }

    /**
     * mass e inertia (matriz por filas) son del cuerpo, (ux, uy, uz) la vertical, v su velocidad y giro, y push el impulso y el giro que le dan las demas
     * fuerzas en este paso, incluido el peso; todo en ejes del cuerpo. drag es lo que crece la resistencia con la velocidad, flow lo que cuesta apartar el barro por cada (m/s) al cuadrado, y across la parte que
     * tambien frena de lado. Deja en moved como se mueve despues y devuelve false si no hay nada que lo sujete.
     */
    public boolean solve(double mass, double[] inertia, double ux, double uy, double uz, double[] v, double[] push, double drag, double flow, double across, double dt) {
        if (count == 0) return false;
        System.arraycopy(v, 0, moved, 0, 6);
        for (int turn = 0; turn < 3; turn++) {
            for (double[] row : a) java.util.Arrays.fill(row, 0);
            for (int k = 0; k < 3; k++) {
                a[k][k] = mass;
                a[k][6] = mass * v[k] + push[k];
                for (int j = 0; j < 3; j++) a[3 + k][3 + j] = inertia[3 * k + j];
                a[3 + k][6] = inertia[3 * k] * v[3] + inertia[3 * k + 1] * v[4] + inertia[3 * k + 2] * v[5] + push[3 + k];
            }
            double s = 0, sx = 0, sy = 0, sz = 0, xx = 0, yy = 0, zz = 0, xy = 0, xz = 0, yz = 0;
            double lift = moved[0] * ux + moved[1] * uy + moved[2] * uz > 0 ? LIFT : TILT;
            for (int i = 0; i < count; i++) {
                double px = x[i], py = y[i], pz = z[i];
                double vx = moved[0] + moved[4] * pz - moved[5] * py, vy = moved[1] + moved[5] * px - moved[3] * pz, vz = moved[2] + moved[3] * py - moved[4] * px;
                double speed = Math.sqrt(vx * vx + vy * vy + vz * vz), rise = vx * ux + vy * uy + vz * uz;
                double c = dt * (hold[i] * (1 + drag * speed) + flow * speed * speed) / Math.max(CREEP, speed), side = across * c;
                // Lo que esta bien clavado no sale solo: el barro tira de el como una ventosa y encima lleva la arena que ha caido.
                // Lo de TILT vale para que un casco largo baje el extremo que tiene en alto, no para que vuelque.
                double lever = axle == 0 ? py * uz - pz * uy : axle == 2 ? px * uy - py * ux : 0, roll = axle < 0 ? 0 : moved[3 + axle] * lever;
                double free = lift == LIFT ? LIFT : TILT + (LIFT - TILT) * Math.abs(roll) / (Math.abs(roll) + Math.abs(rise - roll) + 1e-6);
                double extra = (rise > 0 ? free * c : c) - side;
                if (axle >= 0) a[3 + axle][3 + axle] += (stiff - 1) * c * lever * lever;
                s += side;
                sx += side * px;
                sy += side * py;
                sz += side * pz;
                xx += side * px * px;
                yy += side * py * py;
                zz += side * pz * pz;
                xy += side * px * py;
                xz += side * px * pz;
                yz += side * py * pz;
                double g3 = py * uz - pz * uy, g4 = pz * ux - px * uz, g5 = px * uy - py * ux;
                a[0][0] += extra * ux * ux;
                a[0][1] += extra * ux * uy;
                a[0][2] += extra * ux * uz;
                a[0][3] += extra * ux * g3;
                a[0][4] += extra * ux * g4;
                a[0][5] += extra * ux * g5;
                a[1][1] += extra * uy * uy;
                a[1][2] += extra * uy * uz;
                a[1][3] += extra * uy * g3;
                a[1][4] += extra * uy * g4;
                a[1][5] += extra * uy * g5;
                a[2][2] += extra * uz * uz;
                a[2][3] += extra * uz * g3;
                a[2][4] += extra * uz * g4;
                a[2][5] += extra * uz * g5;
                a[3][3] += extra * g3 * g3;
                a[3][4] += extra * g3 * g4;
                a[3][5] += extra * g3 * g5;
                a[4][4] += extra * g4 * g4;
                a[4][5] += extra * g4 * g5;
                a[5][5] += extra * g5 * g5;
            }
            for (int k = 0; k < 3; k++) a[k][k] += s;
            // v del punto = V + w x r
            a[0][4] += sz;
            a[0][5] -= sy;
            a[1][3] -= sz;
            a[1][5] += sx;
            a[2][3] += sy;
            a[2][4] -= sx;
            a[3][3] += yy + zz;
            a[4][4] += xx + zz;
            a[5][5] += xx + yy;
            a[3][4] -= xy;
            a[3][5] -= xz;
            a[4][5] -= yz;
            for (int r = 1; r < 6; r++) for (int c = 0; c < r; c++) a[r][c] = a[c][r];
            if (!eliminate()) return false;
        }
        for (double m : moved) if (!Double.isFinite(m)) return false;
        return true;
    }

    private boolean eliminate() {
        for (int k = 0; k < 6; k++) {
            int best = k;
            for (int r = k + 1; r < 6; r++) if (Math.abs(a[r][k]) > Math.abs(a[best][k])) best = r;
            if (Math.abs(a[best][k]) < 1e-9) return false;
            double[] swap = a[k];
            a[k] = a[best];
            a[best] = swap;
            for (int r = k + 1; r < 6; r++) {
                double f = a[r][k] / a[k][k];
                if (f == 0) continue;
                for (int c = k; c < 7; c++) a[r][c] -= f * a[k][c];
            }
        }
        for (int k = 5; k >= 0; k--) {
            double sum = a[k][6];
            for (int c = k + 1; c < 6; c++) sum -= a[k][c] * moved[c];
            moved[k] = sum / a[k][k];
        }
        return true;
    }
}
