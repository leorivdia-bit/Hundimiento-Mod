package com.leorivdia.hundimiento.core;

/**
 * Lo que le hace a un casco una explosion bajo el agua. El hueco es parecido al que abre la dinamita del juego en ese material, y alrededor
 * queda chapa agrietada que se acaba enseguida.
 */
public final class Blast {
    private Blast() {
    }

    /** Radio del hueco, en bloques. */
    public static double crater(double power, double energy) {
        return 0.7 * power * Math.pow(316 / Math.max(20, energy), 0.12);
    }

    public static double reach(double power, double energy) {
        return 2 * crater(power, energy);
    }

    /** Dano a cierta distancia: 1 lo arranca. */
    public static double dose(double distance, double crater) {
        double d = distance / Math.max(0.5, crater);
        return d < 1 ? 1.45 : Math.pow(d, -3.2);
    }

    /**
     * Fuerza con la que la burbuja de gas empuja el casco hacia arriba, en kN. Un bloque de dinamita del juego abre el hueco de una carga de unos
     * 20 kilos: hace falta algo como un torpedo de los grandes, explotando bajo la quilla, para partir un casco sano de cien metros.
     */
    public static double whip(double power) {
        return 450 * power * power;
    }

    /**
     * Cuanto mas empuja dentro del casco, donde los gases no tienen por donde salir. Un bloque de dinamita apenas lo nota; un panol de polvora
     * lleno si, y por eso el Hood y el Barham se partieron en segundos.
     */
    public static double confined(double power) {
        return Math.max(1, Math.min(7, 1.5 * (power - 3)));
    }

    /** Dos explosiones casi a la vez empujan juntas: suman su energia, no su fuerza. */
    public static double together(double one, double other) {
        return Math.pow(Math.pow(one, 1.5) + Math.pow(other, 1.5), 1 / 1.5);
    }
}
