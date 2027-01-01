package com.leorivdia.hundimiento.core;

/**
 * Cuanto aguanta cada fondo marino, en kilopascales, segun lo hondo que se ha metido el casco. Es lo que decide como queda enterrado un pecio de verdad:
 * en barro y arcilla el Bismarck se hundio hasta su linea de flotacion y la proa del Titanic mas de doce metros; en arena un casco que llega plano
 * apenas entra, y es la corriente la que lo va enterrando despues.
 */
public enum Soil {
    // Barro: 25 kPa de resistencia sin drenar entre 10 y 16 m de hondo, lo medido y calculado donde esta el Titanic (Best, Powrie y Hayward, 2000). Una zapata aguanta de cinco a nueve
    // veces eso, mas lo que pesa el barro que aparta: unos 235 kPa a doce metros. Con eso una proa como la suya, a siete metros y medio por segundo, entra unos once metros; entro doce.
    BARRO(8, 11, 0.65, 0.55), ARCILLA(17.5, 20, 1.5, 0.45), TIERRA(40, 40, 8, 0.22), ARENA(25, 30, 22, 0.2), GRAVA(60, 80, 40, 0.13);

    /** Peso bajo el agua de un barco de acero inundado, en kPa por cada metro de alto que tiene el casco: unos 68 el Titanic y el Bismarck. */
    public static final double SHIP = 3.4;
    /** Toneladas que hay que frenar por metro cubico de casco: la chapa, el agua que lleva dentro y la que arrastra. */
    public static final double MOVING = 1.3;
    /** Empuje del barro que hay que apartar, en kPa por cada (m/s) al cuadrado. */
    public static final double FLOW = 0.9;

    private final double skin, slope, curve;
    /** Parte de su altura que acaba enterrada con el tiempo, si hay fondo de sobra. */
    public final double share;

    Soil(double skin, double slope, double curve, double share) {
        this.skin = skin;
        this.slope = slope;
        this.curve = curve;
        this.share = share;
    }

    public double strength(double depth) {
        return depth <= 0 ? 0 : skin + (slope + curve * depth) * depth;
    }

    /** Lo que pesa bajo el agua cada metro cuadrado de casco, en kPa. density son sus toneladas por metro cubico: 0,45 las de un transatlantico. */
    public static double load(double height, double density) {
        return SHIP * height * Math.max(0.6, Math.min(1.5, Math.sqrt(density / 0.45)));
    }
}
