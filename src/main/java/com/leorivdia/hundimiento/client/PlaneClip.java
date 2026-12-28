package com.leorivdia.hundimiento.client;

/** Corta el plano horizontal del agua con una caja alineada al barco. Reutiliza sus arrays. */
final class PlaneClip {
    double[] x = new double[16], y = new double[16], z = new double[16];
    private double[] ax = new double[16], ay = new double[16], az = new double[16];
    int count;

    /** Plano u·p = d; devuelve el numero de vertices (0 si no corta la caja). */
    int clip(double ux, double uy, double uz, double d, double x0, double y0, double z0, double x1, double y1, double z1) {
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2;
        double off = d - (ux * cx + uy * cy + uz * cz);
        double reach = (Math.abs(ux) * (x1 - x0) + Math.abs(uy) * (y1 - y0) + Math.abs(uz) * (z1 - z0)) / 2;
        count = 0;
        if (Math.abs(off) >= reach) return 0;
        cx += ux * off;
        cy += uy * off;
        cz += uz * off;
        // Dos direcciones dentro del plano.
        double tx, ty, tz;
        if (Math.abs(ux) < 0.7) {
            tx = 1 - ux * ux;
            ty = -ux * uy;
            tz = -ux * uz;
        } else {
            tx = -uz * ux;
            ty = -uz * uy;
            tz = 1 - uz * uz;
        }
        double len = Math.sqrt(tx * tx + ty * ty + tz * tz), s = (x1 - x0) + (y1 - y0) + (z1 - z0);
        tx *= s / len;
        ty *= s / len;
        tz *= s / len;
        double bx = uy * tz - uz * ty, by = uz * tx - ux * tz, bz = ux * ty - uy * tx;
        set(0, cx - tx - bx, cy - ty - by, cz - tz - bz);
        set(1, cx + tx - bx, cy + ty - by, cz + tz - bz);
        set(2, cx + tx + bx, cy + ty + by, cz + tz + bz);
        set(3, cx - tx + bx, cy - ty + by, cz - tz + bz);
        count = 4;
        cut(0, x0, 1);
        cut(0, x1, -1);
        cut(1, y0, 1);
        cut(1, y1, -1);
        cut(2, z0, 1);
        cut(2, z1, -1);
        if (count < 3) count = 0;
        return count;
    }

    private void set(int i, double a, double b, double c) {
        x[i] = a;
        y[i] = b;
        z[i] = c;
    }

    private void cut(int axis, double limit, int sign) {
        double[] v = axis == 0 ? x : axis == 1 ? y : z;
        int n = 0;
        for (int i = 0; i < count; i++) {
            int j = i + 1 == count ? 0 : i + 1;
            double di = (v[i] - limit) * sign, dj = (v[j] - limit) * sign;
            if (di >= 0) {
                ax[n] = x[i];
                ay[n] = y[i];
                az[n++] = z[i];
            }
            if (di >= 0 != dj >= 0) {
                double t = di / (di - dj);
                ax[n] = x[i] + (x[j] - x[i]) * t;
                ay[n] = y[i] + (y[j] - y[i]) * t;
                az[n++] = z[i] + (z[j] - z[i]) * t;
            }
        }
        double[] s = x;
        x = ax;
        ax = s;
        s = y;
        y = ay;
        ay = s;
        s = z;
        z = az;
        az = s;
        count = n;
    }
}
