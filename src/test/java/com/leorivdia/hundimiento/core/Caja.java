package com.leorivdia.hundimiento.core;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Repasa la caja negra de un barco sacada del juego: donde se abre el dibujo entre dos bloques seguidos, y quien tiene la culpa. */
public final class Caja {
    public static void main(String[] a) throws Exception {
        int x0, y0, z0, lx, ly, lz;
        boolean[] solid;
        String[] names;
        short[] cells;
        List<Strain.Entry> all;
        Curve curve = null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(a[0]))))) {
            x0 = in.readInt();
            y0 = in.readInt();
            z0 = in.readInt();
            lx = in.readInt();
            ly = in.readInt();
            lz = in.readInt();
            int n = in.readInt();
            names = new String[n];
            boolean[] whole = new boolean[n];
            for (int i = 0; i < n; i++) {
                names[i] = in.readUTF();
                whole[i] = in.readBoolean();
            }
            solid = new boolean[lx * ly * lz];
            cells = new short[solid.length];
            for (int i = 0; i < solid.length; i++) solid[i] = whole[cells[i] = (short) in.readUnsignedShort()];
            all = Strain.readAll(in);
            if (in.readBoolean()) {
                boolean alongX = in.readBoolean();
                int hinge = in.readInt(), way = in.readInt(), sense = in.readInt(), count = in.readInt();
                float arc = in.readFloat(), slope = in.readFloat(), turn = in.readFloat();
                byte[] moved = new byte[count], aside = new byte[count];
                in.readFully(moved);
                in.readFully(aside);
                curve = new Curve(alongX, hinge, way, sense, arc, slope, moved, turn, aside);
                System.out.printf("curva: a lo largo de x %s, bisagra %d (de 0 a %d), hacia %d, sentido %d, arco %.1f, pendiente %.4f, de lado %.4f%n movido %s%n", alongX, hinge - (alongX ? x0 : z0), alongX ? lx : lz, way, sense, arc, slope, turn, java.util.Arrays.toString(moved));
            }
        }
        final int X = x0, Y = y0, Z = z0, LX = lx, LY = ly, LZ = lz;
        Fair.Solid at = (x, y, z) -> x >= X && y >= Y && z >= Z && x < X + LX && y < Y + LY && z < Z + LZ && solid[x - X + LX * (z - Z + LZ * (y - Y))];
        Fair fair = new Fair(at, curve, lx >= lz, x0, y0, z0, x0 + lx - 1, y0 + ly - 1, z0 + lz - 1);
        Strain.Entry[] entries = all.toArray(new Strain.Entry[0]);
        int row = a.length > 1 ? Integer.parseInt(a[1]) : 12;
        for (int z = lz - 1; z > lz - 60; z--) {
            StringBuilder s = new StringBuilder(String.format("z %3d:", z));
            for (int y = row; y < row + 4; y++) {
                int out = -1;
                for (int x = 0; x < lx && out < 0; x++) if (at.at(x0 + x, y0 + y, z0 + z)) out = x;
                if (out < 0) {
                    s.append("      -             ");
                    continue;
                }
                Strain.Probe p = new Strain.Probe().at(x0 + out, y0 + y, z0 + z, x0 + out, y0 + y + 0.5, z0 + z + 0.5);
                Strain.apply(entries, p);
                s.append(String.format(java.util.Locale.ROOT, " %2d l%5.2f c%5.2f,%5.2f e%5.2f |", out, fair.shift(x0 + out, y0 + y, z0 + z, 0, 0.5, 0.5), curve == null ? 0 : curve.shift(z0 + z, 0.5), curve == null ? 0 : curve.swerve(z0 + z, 0.5), p.dx));
            }
            System.out.println(s);
        }
    }
}
