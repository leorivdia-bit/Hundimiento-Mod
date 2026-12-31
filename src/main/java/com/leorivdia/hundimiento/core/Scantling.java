package com.leorivdia.hundimiento.core;

/**
 * Las chapas de un barco segun lo que mide y de que es: lo mismo para el casco entero, visto como una viga (ver Girder), que para el calculo de detalle (ver Mould). Lo que aguanta un barco sale
 * de aqui, del espesor y del acero, y no de lo que cuesta picar el bloque con el que esta hecho.
 */
public final class Scantling {
    /** Parte del espesor del costado que llevan las cubiertas de dentro. En el Titanic, de 0,30 a 0,40 pulgadas con un costado de 1. */
    public static final double INNER = 0.37;

    private Scantling() {
    }

    /** Chapa del costado, en metros. 24,8 mm con la eslora del Titanic, que llevaba 25,4. La regla de Bureau Veritas, raiz de la eslora mas 2, da el minimo: 9 mm con 50 m y 18 con 269. */
    public static double plate(double long_) {
        return (6 + 0.07 * long_) / 1000;
    }

    /** Separacion entre cuadernas, en metros: 480 mm mas 2 por metro de eslora, la regla clasica de Det Norske Veritas, sin pasar de las 36 pulgadas del Titanic. */
    public static double gap(double long_) {
        return Math.min(0.9144, 0.48 + 0.002 * long_);
    }

    /** De que acero, madera o fibra es un bloque, con los numeros de Mould. */
    public static Steel steel(int what) {
        if (what == Mould.WOOD) return Steel.WOOD;
        if (what < Mould.OWN) return Steel.TITANIC;
        return switch (what - Mould.OWN) {
            case Mould.WELDED, Mould.BULKHEAD, Mould.DOUBLE_BOTTOM, Mould.STEEL_DECK, Mould.CONTAINER -> Steel.MILD;
            case Mould.ALUMINIUM -> Steel.ALUMINIUM;
            case Mould.GRP -> Steel.GRP;
            case Mould.CARBON -> Steel.CARBON;
            case Mould.TIMBER, Mould.COPPERED, Mould.SAIL -> Steel.WOOD;
            default -> Steel.TITANIC;
        };
    }

    /** Espesor de la chapa de fuera hecha con ese bloque, en metros. */
    public static double thick(int what, double long_) {
        double t = plate(long_);
        if (what == Mould.GLASS) return 0;
        if (what == Mould.WOOD) return 0.09;
        if (what < Mould.OWN) return t;
        return switch (what - Mould.OWN) {
            case Mould.WELDED, Mould.BULKHEAD, Mould.STEEL_DECK -> 0.8 * t;
            case Mould.DOUBLE_BOTTOM -> 1.6 * t;
            case Mould.ALUMINIUM -> 0.9 * t;
            case Mould.GRP -> 0.012 + 0.0002 * long_;
            case Mould.CARBON -> 0.008;
            case Mould.TIMBER, Mould.COPPERED -> 0.09;
            case Mould.SAIL, Mould.CONTAINER -> 0;
            default -> t;
        };
    }

    /** Lo que aguanta tirando de el un metro de ancho de esa chapa, en kilonewtons: espesor por limite elastico. */
    public static double hold(int what, double long_) {
        return steel(what).yield / 1000 * thick(what, long_);
    }

    /** Parte de eso que aguanta apretada antes de abollarse entre cuaderna y cuaderna. */
    public static double squeezed(int what, double long_) {
        double t = thick(what, long_);
        return t <= 0 ? 1 : steel(what).crest(t, gap(long_));
    }
}
