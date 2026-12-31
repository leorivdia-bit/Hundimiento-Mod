package com.leorivdia.hundimiento.core;

import java.util.Locale;

/** El barco entero como viga, contra lo que se sabe del Titanic. */
public final class Viga {
    static void say(String s, Object... a) {
        System.out.printf(Locale.ROOT, s + "%n", a);
    }

    public static void main(String[] args) {
        // Manga, puntal hasta la cubierta resistente (B, 22,3 m) y alturas de sus cubiertas. Encima, una caseta, que no debe contar.
        int long_ = 269, wide = 28, high = 23;
        HullGrid g = new HullGrid(0, 0, 0, long_ + 4, high + 8, wide + 4);
        int[] decks = {0, 2, 5, 8, 11, 14, 17, 20, high - 1};
        for (int x = 0; x < long_; x++) for (int y = 0; y < high; y++) for (int z = 0; z < wide; z++) {
            boolean in = z == 0 || z == wide - 1;
            for (int d : decks) in |= y == d;
            in |= x % 18 == 9 && y < 14;
            if (in) g.solid[g.index(x + 2, y + 1, z + 2)] = 32;
        }
        for (int x = 80; x < 190; x++) for (int y = high; y < high + 4; y++) for (int z = 3; z < wide - 3; z++) if (z == 3 || z == wide - 4 || y == high + 3) g.solid[g.index(x + 2, y + 1, z + 2)] = 32;
        double sigma = Steel.TITANIC.yield, broke = 5.436e9, module = 24.64;
        for (int what : new int[]{Mould.STEEL, Mould.OWN + Mould.WELDED}) {
            Girder b = new Girder(0, 0, g.nx, g.nz).of(what, long_);
            for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) if (g.solid[g.index(x, y, z)] != 0) b.add(x, y, z, 1, Scantling.hold(what, long_), Naufragios.flat(g, x, y, z), 1);
            double m = b.moment(true, 2 + 135, true) * 1000, sag = b.moment(true, 2 + 135, false) * 1000, y = Scantling.steel(what).yield;
            say("%s, chapa de %.1f mm: cede con %.2f GN m arqueado y %.2f al reves; modulo %.1f m3 (el deducido de los estudios de la rotura, %.1f: %+.0f %%)%s", Scantling.steel(what).name, 1000 * Scantling.thick(what, long_), m / 1e9, sag / 1e9, m / y, module, 100 * (m / y / module - 1),
                    what == Mould.STEEL ? String.format(Locale.ROOT, "; el Titanic se partio con unos %.2f GN m: %+.0f %%", broke / 1e9, 100 * (m / broke - 1)) : "");
        }
        say("eslora, chapa, cuadernas cada, aguanta apretada, momento de las olas de la norma y lo que resiste una caja de esa eslora");
        for (int l : new int[]{30, 60, 100, 150, 200, 269}) say("  %3d m: %4.1f mm, %.2f m, %.2f, IACS %.3f GN m", l, 1000 * Scantling.plate(l), Scantling.gap(l), Scantling.squeezed(Mould.STEEL, l), Girder.waveMoment(l, l / 8.0, 1) / 1e6);
    }
}
