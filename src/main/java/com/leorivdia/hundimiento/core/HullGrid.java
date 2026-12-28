package com.leorivdia.hundimiento.core;

import java.util.BitSet;
import java.util.HashMap;

/**
 * Copia compacta de un barco: un byte por celda. Los bits 0-5 dicen por que caras puede pasar el agua
 * (-x, +x, -y, +y, -z, +z) y el bit 6 marca puertas y trampillas, que siempre separan salas.
 * Un valor 0 es un bloque estanco. La rejilla lleva una celda libre de margen en cada lado.
 */
public final class HullGrid {
    public static final int OPEN = 0x3F;
    public static final int DOOR = 0x40;

    public final int nx, ny, nz;
    /** Coordenadas del bloque que ocupa el indice (0, 0, 0). */
    public final int ox, oy, oz;
    public final byte[] mask;
    /** Volumen macizo de cada celda en unidades de 1/32 m3; decide cuanto flota el propio material. */
    public final byte[] solid;
    /** Celdas rotas con el barco navegando: huecos del casco, no parte del diseno. */
    public final BitSet breaches;
    /** Chapas agrietadas: bloques que siguen en su sitio pero dejan pasar agua. Indice y area de la grieta en m2. */
    public final HashMap<Integer, Float> cracks;

    public HullGrid(int ox, int oy, int oz, int nx, int ny, int nz) {
        this(ox, oy, oz, nx, ny, nz, new byte[Math.multiplyExact(Math.multiplyExact(nx, ny), nz)], new byte[nx * ny * nz], new BitSet(), new HashMap<>());
        java.util.Arrays.fill(mask, (byte) OPEN);
    }

    private HullGrid(int ox, int oy, int oz, int nx, int ny, int nz, byte[] mask, byte[] solid, BitSet breaches, HashMap<Integer, Float> cracks) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.mask = mask;
        this.solid = solid;
        this.breaches = breaches;
        this.cracks = cracks;
    }

    public HullGrid copy() {
        return new HullGrid(ox, oy, oz, nx, ny, nz, mask.clone(), solid.clone(), (BitSet) breaches.clone(), new HashMap<>(cracks));
    }

    public int index(int x, int y, int z) {
        return x + nx * (z + nz * y);
    }

    public static byte packVolume(double volume) {
        return (byte) Math.max(0, Math.min(255, Math.round(volume * 32)));
    }

    /** Indice de un bloque, o -1 si queda fuera de la zona interior de la rejilla. */
    public int indexOfBlock(int bx, int by, int bz) {
        int x = bx - ox, y = by - oy, z = bz - oz;
        if (x < 1 || y < 1 || z < 1 || x >= nx - 1 || y >= ny - 1 || z >= nz - 1) return -1;
        return index(x, y, z);
    }
}
