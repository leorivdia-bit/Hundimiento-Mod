package com.leorivdia.hundimiento.core;

import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.BufferedOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Una sala como las de un transatlantico, con columnas, un boquete en el costado y una escotilla en el suelo: corre el agua y guarda la malla para verla con tools/agua.py. */
public final class Sala {
    public static void main(String[] a) throws Exception {
        double flow = Double.parseDouble(a[0]), seconds = Double.parseDouble(a[1]);
        boolean hatch = a[2].equals("si");
        String out = a[3];
        int nx = 24, nz = 22, low = 4, high = 5, deck = 2 + low;
        HullGrid g = new HullGrid(0, 0, 0, nx + 4, low + high + 6, nz + 4);
        int roof = deck + high + 1;
        for (int x = 1; x <= nx + 2; x++) for (int y = 1; y <= roof; y++) for (int z = 1; z <= nz + 2; z++)
            if (x == 1 || y == 1 || z == 1 || x == nx + 2 || y == roof || z == nz + 2 || y == deck && !(hatch && x >= 17 && x < 19 && z >= 11 && z < 14)) Medidas.solid(g, x, y, z);
        // Columnas a los lados.
        for (int z = 5; z < nz; z += 5) for (int y = deck + 1; y < roof; y++) for (int x : new int[]{6, nx - 3}) {
            Medidas.solid(g, x, y, z);
            Medidas.solid(g, x, y, z + 1);
        }
        HullLayout l = HullAnalyzer.analyze(g);
        boolean[] in = new boolean[l.roomCount + 1];
        int[] rooms = new int[l.roomCount];
        for (int r = 1; r <= l.roomCount; r++) {
            in[r] = true;
            rooms[r - 1] = r;
        }
        double tx = Math.tan(Math.toRadians(a.length > 4 ? Double.parseDouble(a[4]) : 1.3)), n = Math.sqrt(1 + tx * tx);
        Fluid f = Fluid.of(l, rooms, Fluid.merged(l, in), tx / n, 1 / n, 0, -1);
        Surface s = new Surface();
        float[] calm = new float[l.roomCount + 1];
        java.util.Arrays.fill(calm, 0.3f);
        double lo = l.ox, lz = l.oz;
        try (DataOutputStream d = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            for (int t = 0; t <= seconds * 20; t++) {
                f.keep();
                // Entra por el costado de babor, de z 9 a 13, y cae a un par de metros.
                double each = flow * 0.05 / 8;
                for (int z = 9; z < 13; z++) for (int x = 3; x < 5; x++) {
                    int i = f.at(x + 0.5 - lo, deck + 1.2 - l.oy, z + 0.5 - lz);
                    if (i >= 0) f.pour(i, each, 3.2, 0);
                }
                f.step(0.025);
                f.step(0.025);
                f.currents();
                if (t % 20 == 0) {
                    double top = 0, sum = 0, foam = 0, step = 0;
                    int wet = 0;
                    for (int i = 0; i < f.count; i++) if (f.floor[i] > low - 2) {
                        top = Math.max(top, f.depth[i]);
                        sum += f.depth[i];
                        foam += f.foam[i];
                        wet++;
                        for (int w = 0; w < 2; w++) if (f.neighbor(i, w) >= 0) step = Math.max(step, Math.abs(f.surface(i) - f.surface(f.neighbor(i, w))));
                    }
                    System.out.printf(java.util.Locale.ROOT, "%5.1f s  media %.2f  mayor %.2f  escalon %.2f  espuma %.2f  rapidez %.1f%n", t / 20.0, sum / wet, top, step, foam / wet, f.fastest());
                }
                if (t % 20 != 0 && !(a.length > 5)) continue;
                for (int part = 0; part < 2; part++) {
                    boolean falls = part == 1;
                    java.io.ByteArrayOutputStream mesh = new java.io.ByteArrayOutputStream();
                    int[] count = {0};
                    s.build(f, 1, calm, t / 20.0, new Surface.Sink() {
                        void put(double... v) {
                            ByteBuffer b = ByteBuffer.allocate(4 * v.length).order(ByteOrder.LITTLE_ENDIAN);
                            for (double x : v) b.putFloat((float) x);
                            mesh.writeBytes(b.array());
                            count[0]++;
                        }

                        @Override
                        public void face(int i, int m, double[][] p, boolean curtain) {
                            if (falls) return;
                            for (int k = 1; k + 1 < m; k++) for (int q : new int[]{0, k, k + 1}) {
                                double[] v = p[q];
                                double n = Math.sqrt(1 + v[7] * v[7] + v[8] * v[8]);
                                put(v[0] + lo, v[2] + l.oy, v[1] + lz, v[3], v[4], v[5], v[6], curtain ? 1 : 0, -v[7] / n, 1 / n, -v[8] / n);
                            }
                        }

                        @Override
                        public void fall(int i, double[][] p) {
                            if (!falls) return;
                            for (int q : new int[]{0, 1, 2, 0, 2, 3}) {
                                double[] v = p[q];
                                put(v[0] + lo, v[2] + l.oy, v[1] + lz, v[6] / 25, Math.min(1, v[8]), v[5] / 5, 0.95 * v[7], v[3], v[4], 0, 0);
                            }
                        }
                    });
                    d.writeInt(count[0]);
                    d.write(mesh.toByteArray());
                }
            }
        }
    }
}
