package com.leorivdia.hundimiento.core;

/**
 * El color que va tomando un pecio, punto a punto. No son manchas sobre la pintura: todo el casco se va apagando hacia el pardo del fondo del
 * mar, con chorretones que bajan, y el lodo se posa en lo que mira hacia arriba. Cambia tan poco a poco, en el tiempo y de un bloque al de al
 * lado, que no se ve ningun borde. Las coordenadas van con h hacia arriba, este como este tumbado el barco.
 */
public final class Tint {
    public static final int PAINT = 0, RED = 1, WHITE = 2, WOOD = 3, COPPER = 4, GLASS = 5, CLOTH = 6;
    /** Cuanto se aleja cada material de su color de siempre: la pintura roja del fondo lleva veneno y es la que mas aguanta. */
    private static final double[] MOST = {0.90, 0.86, 0.80, 0.85, 0.85, 0.7, 0.85}, PACE = {1, 0.75, 0.85, 1.1, 1.1, 0.8, 1.2};

    private Tint() {
    }

    /** Lo maduro que esta un punto, de 0 a 1. Cada zona empieza a su hora, sin saltos entre una y otra. */
    public static double ripe(int coat, double age, double a, double h, double c) {
        double late = 0.6 * noise(a / 11, h / 6, c / 11, 1) + 0.4 * noise(a / 3.7, h / 9, c / 3.7, 2);
        return clamp((1.75 * age - 0.75 * late) * PACE[coat]);
    }

    /** Que parte de los pixeles tapa ya la patina. Al principio es del mismo color que la pintura, asi que no se nota cuando sale. */
    public static double cover(int coat, double ripe) {
        return coat == WOOD || coat == GLASS ? 0 : Math.min(coat == WHITE ? 0.55 : 1, 1.25 * ripe);
    }

    /** Lo que ya era claro no necesita patina: basta con multiplicar su propio dibujo, y asi la madera sigue teniendo tablas y las ventanas marco. */
    public static int wash(int own, int target) {
        int out = 0;
        for (int s = 0; s < 24; s += 8) out |= Math.min(255, (int) (0.88 * 255 * (target >> s & 255) / Math.max(1, own >> s & 255))) << s;
        return out;
    }

    /** El color de la patina en ese punto. own es el color medio del bloque; top, si la cara mira hacia arriba; shallow, de 0 a 1, si el agua es poco honda y crecen algas. */
    public static int color(int coat, int own, boolean top, double ripe, double shallow, double a, double h, double c) {
        return color(coat, own, top, ripe, shallow, -100, a, h, c);
    }

    /** above es lo que queda por encima del agua, en bloques; negativo, por debajo. Lo que asoma no cria limo: se oxida al aire, y lo ensucian las gaviotas. */
    public static int color(int coat, int own, boolean top, double ripe, double shallow, double above, double a, double h, double c) {
        double big = noise(a / 13, h / 7, c / 13, 3), run = noise(a / 2.1, h / 13, c / 2.1, 4), mid = noise(a / 5, h / 4, c / 5, 5), pale = noise(a / 9, h / 10, c / 9, 6);
        double[] t;
        // El oxido, los chorretones y las costuras los pone el dibujo; aqui solo va el tono de fondo, que cambia despacio de un sitio a otro.
        if (top) {
            t = mix(rgb(146, 137, 117), rgb(110, 102, 86), 0.55 * mid + 0.45 * big);
        } else switch (coat) {
            case RED -> t = mix(mix(rgb(104, 62, 50), rgb(82, 54, 46), big), rgb(116, 78, 56), 0.5 * step(0.5, 0.9, mid));
            case WHITE -> t = mix(mix(rgb(164, 158, 144), rgb(128, 120, 106), big), rgb(142, 112, 82), 0.45 * step(0.55, 0.92, mid));
            case WOOD -> t = mix(rgb(78, 70, 57), rgb(104, 94, 76), 0.6 * big + 0.4 * run);
            case COPPER -> t = mix(rgb(78, 128, 108), rgb(112, 150, 126), big);
            case GLASS -> t = rgb(118, 120, 104);
            case CLOTH -> t = mix(rgb(94, 86, 70), rgb(120, 110, 88), big);
            default -> {
                t = mix(rgb(100, 93, 84), rgb(72, 70, 68), big);
                t = mix(t, rgb(118, 86, 62), 0.55 * step(0.5, 0.9, mid));
                t = mix(t, rgb(122, 118, 106), 0.35 * step(0.6, 0.95, pale));
            }
        }
        if (shallow > 0 && coat != GLASS) t = mix(t, mix(rgb(84, 100, 72), rgb(130, 134, 104), mid), 0.6 * shallow);
        double dry = clamp((above + 0.2) / 0.9), tide = clamp(1 - Math.abs(above + 0.6) / 1.3);
        if (dry > 0 && coat != GLASS) {
            double[] air = switch (coat) {
                case WHITE -> mix(mix(rgb(188, 176, 152), rgb(158, 140, 112), big), rgb(142, 88, 50), 0.75 * step(0.42, 0.85, run));
                case WOOD -> mix(rgb(146, 138, 124), rgb(112, 104, 92), 0.5 * big + 0.5 * run);
                case COPPER -> mix(rgb(92, 150, 128), rgb(124, 170, 146), big);
                case CLOTH -> mix(rgb(150, 140, 120), rgb(120, 108, 88), big);
                default -> mix(mix(rgb(108, 60, 36), rgb(140, 82, 46), big), rgb(168, 104, 58), 0.6 * step(0.45, 0.9, run));
            };
            if (top) air = mix(air, rgb(208, 204, 192), 0.55 * step(0.55, 0.95, pale));
            t = mix(t, air, dry);
        }
        // Donde sube y baja la marea, la franja oscura de algas.
        if (tide > 0 && coat != GLASS) t = mix(t, mix(rgb(52, 64, 38), rgb(74, 82, 48), mid), 0.75 * tide);
        double k = (top ? 0.86 * (1 - dry) + 0.8 * dry : MOST[coat]) * ripe * ripe * (3 - 2 * ripe);
        // El dibujo de la patina es algo mas oscuro que el blanco: se compensa.
        double[] from = rgb(own >> 16 & 255, own >> 8 & 255, own & 255), out = mix(from, t, k);
        int r = (int) Math.min(255, out[0] / 0.88), g = (int) Math.min(255, out[1] / 0.88), b = (int) Math.min(255, out[2] / 0.88);
        return r << 16 | g << 8 | b;
    }

    /** El oxido vivo que chorrea desde un borde o cuelga de el, sobre un fondo de ese color. */
    public static int rust(int under, double fresh) {
        double[] t = mix(rgb(under >> 16 & 255, under >> 8 & 255, under & 255), rgb(138, 82, 47), fresh);
        return (int) t[0] << 16 | (int) t[1] << 8 | (int) t[2];
    }

    private static double[] rgb(double r, double g, double b) {
        return new double[]{r, g, b};
    }

    private static double[] mix(double[] a, double[] b, double k) {
        return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    private static double step(double from, double to, double x) {
        double k = clamp((x - from) / (to - from));
        return k * k * (3 - 2 * k);
    }

    private static double clamp(double x) {
        return Math.max(0, Math.min(1, x));
    }

    /** Ruido suave de 0 a 1, algo estirado hacia los extremos para que se use toda la gama. */
    static double noise(double x, double y, double z, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = x - ix, fy = y - iy, fz = z - iz, out = 0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        fz = fz * fz * (3 - 2 * fz);
        for (int c = 0; c < 8; c++) {
            int i = c & 1, j = c >> 1 & 1, k = c >> 2;
            out += Strain.hash(ix + i + 7919L * seed, iy + j, iz + k) * (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fy : fy) * (k == 0 ? 1 - fz : fz);
        }
        return clamp(0.5 + 1.35 * (out - 0.5));
    }
}
