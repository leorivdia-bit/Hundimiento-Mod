package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;

import java.util.Arrays;

/** Superficie que envuelve todas las salas, con las caras contiguas unidas para que un barco enorme siga siendo ligero. */
final class MaskMesh implements AutoCloseable {
    /** Las caras se solapan un poco para que no queden rendijas de un pixel entre ellas. */
    private static final float OVERLAP = 0.004f;

    private float[] quads;
    private int count;
    private VertexBuffer buffer;

    /** Se puede llamar fuera del hilo de dibujo. */
    static MaskMesh build(HullLayout l) {
        MaskMesh mesh = new MaskMesh();
        mesh.quads = new float[12 * 1024];
        int[] size = {l.nx, l.ny, l.nz}, stride = {1, l.nx * l.nz, l.nx};
        short[] labels = l.labels;
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            int nu = size[u], nv = size[v];
            boolean[] face = new boolean[nu * nv];
            for (int side = 0; side < 2; side++) {
                int next = side == 0 ? -stride[axis] : stride[axis];
                for (int k = 1; k < size[axis] - 1; k++) {
                    boolean any = false;
                    for (int j = 0; j < nv; j++) {
                        int i = k * stride[axis] + j * stride[v];
                        for (int q = 0; q < nu; q++, i += stride[u]) {
                            boolean f = labels[i] != 0 && labels[i + next] == 0;
                            face[j * nu + q] = f;
                            any |= f;
                        }
                    }
                    if (any) mesh.merge(face, nu, nv, axis, u, v, k + side, side == 1);
                }
            }
        }
        mesh.quads = Arrays.copyOf(mesh.quads, mesh.count * 12);
        return mesh;
    }

    private void merge(boolean[] face, int nu, int nv, int axis, int u, int v, int plane, boolean positive) {
        for (int j = 0; j < nv; j++) {
            for (int q = 0; q < nu; ) {
                if (!face[j * nu + q]) {
                    q++;
                    continue;
                }
                int w = 1;
                while (q + w < nu && face[j * nu + q + w]) w++;
                int h = 1;
                grow:
                while (j + h < nv) {
                    for (int t = 0; t < w; t++) if (!face[(j + h) * nu + q + t]) break grow;
                    h++;
                }
                for (int a = 0; a < h; a++) Arrays.fill(face, (j + a) * nu + q, (j + a) * nu + q + w, false);
                quad(axis, u, v, plane, q - OVERLAP, j - OVERLAP, q + w + OVERLAP, j + h + OVERLAP, positive);
                q += w;
            }
        }
    }

    private void quad(int axis, int u, int v, float plane, float u0, float v0, float u1, float v1, boolean positive) {
        if ((count + 1) * 12 > quads.length) quads = Arrays.copyOf(quads, quads.length * 2);
        float[][] corners = positive ? new float[][]{{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}} : new float[][]{{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
        int at = count++ * 12;
        for (float[] c : corners) {
            quads[at + axis] = plane;
            quads[at + u] = c[0];
            quads[at + v] = c[1];
            at += 3;
        }
    }

    boolean isEmpty() {
        return count == 0;
    }

    VertexBuffer buffer() {
        if (buffer == null) {
            try (ByteBufferBuilder bytes = new ByteBufferBuilder(Math.max(1536, count * 48))) {
                BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
                for (int i = 0; i < count * 12; i += 3) b.addVertex(quads[i], quads[i + 1], quads[i + 2]);
                MeshData data = b.buildOrThrow();
                buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(data);
                VertexBuffer.unbind();
            }
            quads = null;
        }
        return buffer;
    }

    @Override
    public void close() {
        if (buffer != null) buffer.close();
        buffer = null;
        count = 0;
    }
}
