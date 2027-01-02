package com.leorivdia.hundimiento.core;

/**
 * La superficie del fondo del mar: una sola sabana que pasa por encima de los escalones de los bloques. En cada esquina de la cuadricula da la altura media de lo que hay a tres bloques a la
 * redonda. Las cuatro columnas que se juntan en una esquina sacan siempre la misma, asi que no quedan rendijas; y donde hay un cortado de mas de siete bloques, o algo que no es fondo, no se
 * toca nada y siguen los cubos.
 */
public final class Bedding {
    /** Altura del fondo en esa columna, buscandola cerca de y; NaN si ahi no hay fondo que alisar. */
    public interface Tops {
        float top(int x, int z, int y);
    }

    private static final int REACH = 3;
    /** El salto entre dos columnas que todavia es una cuesta y no un cortado, en bloques. */
    public static final float STEEP = 7.01f;
    private static final double[] WEIGHT = new double[4 * REACH * REACH];

    static {
        for (int i = 0, z = -REACH; z < REACH; z++) for (int x = -REACH; x < REACH; x++, i++) WEIGHT[i] = Math.exp(-((x + 0.5) * (x + 0.5) + (z + 0.5) * (z + 0.5)) / (2 * 1.8 * 1.8));
    }

    private Bedding() {
    }

    /** La altura de la sabana en la esquina (x, z), la de menos x y menos z de esa columna; NaN si ahi mandan los cubos. */
    public static float corner(Tops tops, int x, int z, int y) {
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            float t = tops.top(x - (k & 1), z - (k >> 1), y);
            if (Float.isNaN(t)) return Float.NaN;
            low = Math.min(low, t);
            high = Math.max(high, t);
        }
        if (high - low > STEEP) return Float.NaN;
        double sum = 0, all = 0, middle = (low + high) / 2;
        for (int i = 0, dz = -REACH; dz < REACH; dz++) for (int dx = -REACH; dx < REACH; dx++, i++) {
            float t = tops.top(x + dx, z + dz, y);
            // Lo que queda mucho mas alto o mas bajo es otra cosa: una pared, un pozo.
            if (Float.isNaN(t) || Math.abs(t - middle) > 7.6) continue;
            sum += WEIGHT[i] * t;
            all += WEIGHT[i];
        }
        return (float) Math.max(low - 0.5, Math.min(high + 0.5, sum / all));
    }
}
