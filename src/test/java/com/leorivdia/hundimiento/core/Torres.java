package com.leorivdia.hundimiento.core;

/** Que chimeneas y palos encuentra el mod en el transatlantico, y a que velocidad los tumbaria el agua. */
public final class Torres {
    public static void main(String[] a) throws Exception {
        Estudio e = Estudio.barco(0, 269);
        HullGrid g = new HullGrid(0, 0, 0, e.nx, e.ny, e.nz);
        for (int i = 0; i < g.solid.length; i++) if (e.id[i] != 0) g.solid[i] = 8; else g.mask[i] = HullGrid.OPEN;
        for (Spires.Spire s : Spires.find(g)) {
            int layer = g.nx * g.nz, i = s.cells()[0];
            System.out.println("a " + i % layer % g.nx + " de popa, pie en " + s.foot() + ": alto " + s.height() + ", grueso " + s.girth() + (s.hollow() ? ", hueco" : "") + ", " + s.cells().length + " bloques");
        }
    }
}
