package com.leorivdia.hundimiento.core;

import java.io.PrintWriter;
import java.util.Locale;
import java.util.Random;

/** Saca a un archivo lo que se mueve en un ensayo, para poder ensenarlo. */
public final class Dibuja {
    public static void main(String[] a) throws Exception {
        int across = 12;
        double wide = 0.6, long_ = 2.4, s = wide / across, t = 0.008;
        int nx = (int) Math.round(long_ / s);
        Banco b = new Banco(s, Steel.MILD.fine());
        b.sheet(Banco.SHELL, 1, t, 0, nx, 0, 0, 0, across).build(1, 1);
        Frame f = b.f;
        f.even();
        f.contact = false;
        Random dice = new Random(7);
        double rate = 0.006, strain = 0, next = 0;
        for (int i = 0; i < f.n; i++) {
            int how = 0;
            if (f.cx[i] == 0 || f.cx[i] == nx) how |= 1 | 2;
            if (f.cz[i] == 0 || f.cz[i] == across) how |= 2;
            f.hold(i, how);
            if ((how & 2) == 0) f.x[3 * i + 1] += 0.001 * (dice.nextDouble() - 0.5);
            f.v[3 * i] = -rate * long_ * f.cx[i] / nx;
        }
        try (PrintWriter out = new PrintWriter("/tmp/pandeo.csv")) {
            out.println("frame,strain,stress,ix,iz,x,y,z");
            int frame = 0;
            while (strain < 0.006) {
                b.advance(60, null);
                for (int i = 0; i < f.n; i++) if (f.cx[i] == nx) f.v[3 * i] = -rate * long_;
                strain += rate * f.step;
                if (strain < next) continue;
                double stress = -Acero.across(f, nx / 2) / ((across + 1) * s * t) / 1e6;
                for (int i = 0; i < f.n; i++) out.printf(Locale.ROOT, "%d,%.6f,%.2f,%d,%d,%.5f,%.6f,%.5f%n", frame, strain, stress, f.cx[i], f.cz[i], f.x[3 * i] - s / 2, f.x[3 * i + 1] - s / 2, f.x[3 * i + 2] - s / 2);
                frame++;
                next += strain < 0.0015 ? 0.00002 : 0.0001;
            }
            System.out.println(frame + " fotogramas");
        }
    }
}
