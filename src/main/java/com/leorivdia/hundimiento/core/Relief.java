package com.leorivdia.hundimiento.core;

/**
 * El relieve de un bloque castigado. Donde la chapa se dobla en seco o esta rota no basta con mover las ocho esquinas: ahi el bloque se dibuja en cuartos y se
 * calcula cada punto. En lo demas, que es casi todo, siguen bastando las esquinas. No sabe nada del juego: lo usan el dibujo y las pruebas.
 */
public final class Relief {
    /** Lo que se puede apartar el dibujo de la forma de verdad antes de partir el bloque en cuartos. */
    private static final double SLACK = 0.035;

    private final float[] spot = new float[375];
    private final long[] known = new long[2];
    private final Strain.Probe probe = new Strain.Probe();
    private final float[] out = new float[3];
    private Strain.Entry[] entries;
    private Curve curve;
    /** El casco alisado, o null; y cuanto se alisa, de 0 a 1. */
    private Fair fair;
    private double smooth;
    private int bx, by, bz;
    /** Lo que suma en cada esquina lo que no son deformaciones, o null. */
    private float[] extra;
    public boolean fine;

    /** Lo alisado que hay que dibujar el casco: vale para los bloques que se preparen despues. */
    public void fair(Fair fair, double smooth) {
        this.fair = smooth > 0.01 ? fair : null;
        this.smooth = smooth;
    }

    /** Prepara un bloque. Devuelve lo que mas se mueve una esquina. */
    public double start(Strain.Entry[] entries, Curve curve, int bx, int by, int bz, float[] extra) {
        this.entries = entries;
        this.curve = curve;
        this.bx = bx;
        this.by = by;
        this.bz = bz;
        this.extra = extra;
        known[0] = known[1] = 0;
        fine = false;
        double most = 0;
        for (int c = 0; c < 8; c++) {
            int i = lattice(4 * (c & 1), 4 * (c >> 1 & 1), 4 * (c >> 2));
            most = Math.max(most, Math.abs(spot[i]) + Math.abs(spot[i + 1]) + Math.abs(spot[i + 2]));
        }
        if (entries != null) fine = sharp();
        return most;
    }

    /** Si por dentro del bloque pasa un doblez, una arista o un borde. */
    private boolean sharp() {
        for (int side = 0; side < 6; side++) {
            int axis = side >> 1, at = (side & 1) * 4;
            for (int k = 0; k < 5; k++) {
                int u = k == 0 ? 2 : k == 1 ? 0 : k == 2 ? 4 : 2, v = k == 0 ? 2 : k < 3 ? 2 : k == 3 ? 0 : 4;
                if (k > 0 && side > 1 && (u == 2 ? v : u) != 2 && axis == 1) continue;
                int x = axis == 0 ? at : u, y = axis == 1 ? at : axis == 0 ? u : v, z = axis == 2 ? at : v;
                int i = lattice(x, y, z);
                for (int a = 0; a < 3; a++) if (Math.abs(spot[i + a] - plain(x / 4f, y / 4f, z / 4f, a)) > SLACK) return true;
            }
        }
        return false;
    }

    private float plain(float x, float y, float z, int axis) {
        float sum = 0;
        for (int c = 0; c < 8; c++) {
            float w = ((c & 1) == 0 ? 1 - x : x) * ((c & 2) == 0 ? 1 - y : y) * ((c & 4) == 0 ? 1 - z : z);
            if (w != 0) sum += w * spot[3 * ((c & 1) * 4 + 5 * (c >> 1 & 1) * 4 + 25 * (c >> 2) * 4) + axis];
        }
        return sum;
    }

    /** Lo que se mueve un punto de la rejilla de cuartos; devuelve donde esta apuntado. */
    private int lattice(int x, int y, int z) {
        int n = x + 5 * y + 25 * z, i = 3 * n;
        if ((known[n >> 6] >> n & 1) != 0) return i;
        known[n >> 6] |= 1L << n;
        double fx = x / 4.0, fy = y / 4.0, fz = z / 4.0;
        float dx = 0, dy = 0, dz = 0;
        probe.at(bx, by, bz, bx + fx, by + fy, bz + fz);
        if (entries != null) {
            Strain.apply(entries, probe);
            dx = (float) probe.dx;
            dy = (float) probe.dy;
            dz = (float) probe.dz;
        }
        if (curve != null) {
            int slice = curve.alongX ? bx : bz;
            double part = curve.alongX ? fx : fz;
            dy += curve.shift(slice, part);
            float side = curve.swerve(slice, part);
            if (curve.alongX) dz += side;
            else dx += side;
        }
        if (fair != null) {
            // El casco alisado se midio con cada bloque donde estaba antes de los golpes.
            float out = (float) (smooth * fair.shift(probe.bx, probe.by, probe.bz, fx, fy, fz));
            if (fair.alongX()) dz += out;
            else dx += out;
        }
        if (extra != null) for (int c = 0; c < 8; c++) {
            double w = ((c & 1) == 0 ? 1 - fx : fx) * ((c & 2) == 0 ? 1 - fy : fy) * ((c & 4) == 0 ? 1 - fz : fz);
            dx += (float) (w * extra[3 * c]);
            dy += (float) (w * extra[3 * c + 1]);
            dz += (float) (w * extra[3 * c + 2]);
        }
        spot[i] = dx;
        spot[i + 1] = dy;
        spot[i + 2] = dz;
        return i;
    }

    /** Lo que se mueve un punto del bloque, de 0 a 1 en cada eje. Lo devuelto vale hasta la siguiente llamada. */
    public float[] at(float x, float y, float z) {
        x = Math.max(0, Math.min(1, x));
        y = Math.max(0, Math.min(1, y));
        z = Math.max(0, Math.min(1, z));
        int n = fine ? 4 : 1, step = 4 / n;
        float px = x * n, py = y * n, pz = z * n;
        int ix = Math.min(n - 1, (int) px), iy = Math.min(n - 1, (int) py), iz = Math.min(n - 1, (int) pz);
        px -= ix;
        py -= iy;
        pz -= iz;
        out[0] = out[1] = out[2] = 0;
        for (int c = 0; c < 8; c++) {
            float w = ((c & 1) == 0 ? 1 - px : px) * ((c & 2) == 0 ? 1 - py : py) * ((c & 4) == 0 ? 1 - pz : pz);
            if (w < 1e-6f) continue;
            int i = lattice((ix + (c & 1)) * step, (iy + (c >> 1 & 1)) * step, (iz + (c >> 2)) * step);
            for (int k = 0; k < 3; k++) out[k] += w * spot[i + k];
        }
        return out;
    }
}
