package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** Un barco de bloques que se parte por el mismo camino que en el juego, dibujado con las dos mitades separadas lo que se diga. */
public final class Partir {
    public static void main(String[] a) throws Exception {
        Estudio e = a[0].equals("lana") ? Molde.wool() : a[0].equals("liner") ? Estudio.liner() : Estudio.barco(Integer.parseInt(a[0].split("-")[1]), Integer.parseInt(a[0].split("-")[2]));
        int at = Integer.parseInt(a[1]), wide = Integer.parseInt(a[2]), sense = Integer.parseInt(a[3]);
        Mould.Hull h = Molde.hull(e);
        double bulk = Mould.bulk(h) * 2 * wide / (e.nx - 20);
        Mould m = new Mould(h, new Mould.Fall(new double[]{0, 1, 0}, new double[3], new double[3], Soil.MOVING * bulk, Soil.load(1, 0.45) * bulk, 5, Molde.flat(new double[]{0, 1, 0}, -99, null, 1)), a.length > 5 ? Integer.parseInt(a[5]) : 0, 0, at - wide, at + wide);
        long t = System.nanoTime();
        Mould.Result r = m.rip(sense, 3.2);
        System.out.printf(Locale.ROOT, "%d nudos, %d uniones, paso %.2f ms; %.1f s en %.1f s; %.0f MJ; %d rotas, %d trozos; suelto %b con %.1f grados; %d se mueven, %d se pierden%n", r.nodes, r.bonds, 1000 * m.frame.step, r.seconds, (System.nanoTime() - t) / 1e9, r.work / 1e6, r.cuts, r.pieces, r.severed, r.angle, r.moves.size(), r.lost.length);
        Molde.measure(m);
        if (a[4].equals("-")) return;
        byte[] old = e.id.clone();
        for (int i : r.lost) e.id[i] = 0;
        for (Mould.Move v : r.moves) e.id[v.from()] = 0;
        for (Mould.Move v : r.moves) e.id[v.to()] = old[v.from()];
        // Cada mitad por su cuenta, para ver el corte.
        for (int half = 1; half <= 2; half++) {
            byte[] all = e.id.clone();
            for (int i = 0; i < all.length; i++) {
                int x = i % (e.nx * e.nz) % e.nx, side = r.sides[i] != 0 ? r.sides[i] : x > at ? 2 : 1;
                if (side != half) e.id[i] = 0;
            }
            e.strain.clear();
            e.strain.addAll(r.casts);
            e.age = 0;
            double cx = at - e.nx / 2.0, cy = 0, cz = 0, s = half == 1 ? 1 : -1;
            double[][] cam = {{cx + s * 38, cy + 14, cz + 24}, {cx + s * 30, cy + 4, cz - 22}};
            for (int k = 0; k < cam.length; k++) {
                Lienzo l = new Lienzo(1300, 850, cam[k], new double[]{cx - s * 6, cy - 2, cz}, 50);
                l.lit = false;
                e.draw(l);
                l.save(a[4] + half + k + ".png", 2);
            }
            System.arraycopy(all, 0, e.id, 0, all.length);
        }
    }
}
