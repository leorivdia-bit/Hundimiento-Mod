package com.leorivdia.hundimiento.core;

/**
 * Material macizo del barco resumido en grupos: volumen, bloques, centro y dispersion. En un barco pequeno cada bloque es
 * su propio grupo, igual que en Sable; el grupo crece con el barco para que el coste apenas cambie.
 */
public final class SolidBricks {
    public final int count;
    /** Bloques de lado de cada grupo. */
    public final int grain;
    public final float[] volume, blocks, x, y, z, cxx, cyy, czz, cxy, cxz, cyz;

    /** Superficie del casco vista de lado, desde arriba y de frente, en m2: decide cuanto lo frena el agua al caer. */
    public final int areaX, areaY, areaZ;
    /** Primera y ultima capa con bloques en cada eje. */
    public final int minX, maxX, minY, maxY, minZ, maxZ;

    SolidBricks(HullGrid g) {
        java.util.BitSet sideX = new java.util.BitSet(), sideY = new java.util.BitSet(), sideZ = new java.util.BitSet();
        int[] lo = {g.nx, g.ny, g.nz}, hi = {0, 0, 0};
        for (int y = 0, i = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++, i++) {
            if (g.solid[i] == 0) continue;
            sideX.set(z + g.nz * y);
            sideY.set(x + g.nx * z);
            sideZ.set(x + g.nx * y);
            lo[0] = Math.min(lo[0], x);
            hi[0] = Math.max(hi[0], x);
            lo[1] = Math.min(lo[1], y);
            hi[1] = Math.max(hi[1], y);
            lo[2] = Math.min(lo[2], z);
            hi[2] = Math.max(hi[2], z);
        }
        areaX = sideX.cardinality();
        areaY = sideY.cardinality();
        areaZ = sideZ.cardinality();
        minX = lo[0];
        maxX = hi[0];
        minY = lo[1];
        maxY = hi[1];
        minZ = lo[2];
        maxZ = hi[2];
        int blocksTotal = 0;
        for (byte b : g.solid) if (b != 0) blocksTotal++;
        int size = blocksTotal <= 6000 ? 1 : blocksTotal <= 50_000 ? 2 : blocksTotal <= 500_000 ? 4 : 8, n = 0;
        grain = size;
        double[][] all = new double[256][];
        for (int y0 = 0; y0 < g.ny; y0 += size) for (int z0 = 0; z0 < g.nz; z0 += size) for (int x0 = 0; x0 < g.nx; x0 += size) {
            double[] m = null;
            int y1 = Math.min(g.ny, y0 + size), z1 = Math.min(g.nz, z0 + size), x1 = Math.min(g.nx, x0 + size);
            for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) {
                int i = g.index(x0, y, z);
                for (int x = x0; x < x1; x++, i++) {
                    if (g.solid[i] == 0) continue;
                    if (m == null) m = new double[11];
                    double v = (g.solid[i] & 0xFF) / 32.0, fx = x + 0.5, fy = y + 0.5, fz = z + 0.5;
                    m[0] += v;
                    m[1]++;
                    m[2] += v * fx;
                    m[3] += v * fy;
                    m[4] += v * fz;
                    m[5] += v * fx * fx;
                    m[6] += v * fy * fy;
                    m[7] += v * fz * fz;
                    m[8] += v * fx * fy;
                    m[9] += v * fx * fz;
                    m[10] += v * fy * fz;
                }
            }
            if (m != null) {
                if (n == all.length) all = java.util.Arrays.copyOf(all, n * 2);
                all[n++] = m;
            }
        }
        count = n;
        float[][] o = new float[11][n];
        for (int i = 0; i < n; i++) {
            double[] m = all[i];
            double v = m[0], cx = m[2] / v, cy = m[3] / v, cz = m[4] / v;
            double[] r = {v, m[1], cx, cy, cz, m[5] / v - cx * cx + 1.0 / 12, m[6] / v - cy * cy + 1.0 / 12, m[7] / v - cz * cz + 1.0 / 12,
                    m[8] / v - cx * cy, m[9] / v - cx * cz, m[10] / v - cy * cz};
            for (int k = 0; k < 11; k++) o[k][i] = (float) r[k];
        }
        volume = o[0];
        blocks = o[1];
        x = o[2];
        y = o[3];
        z = o[4];
        cxx = o[5];
        cyy = o[6];
        czz = o[7];
        cxy = o[8];
        cxz = o[9];
        cyz = o[10];
    }
}
