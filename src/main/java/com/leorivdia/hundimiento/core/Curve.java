package com.leorivdia.hundimiento.core;

/**
 * La curva de un casco doblado. A partir de una rebanada, cada una baja un poco mas que la anterior: primero en arco y despues en linea recta. Como un
 * bloque solo puede estar en una celda, cada rebanada se mueve bloques enteros, y lo que falta hasta la curva de verdad se le da al dibujo.
 */
public final class Curve {
    /** Si el largo del barco va por x; rebanada de la parcela donde empieza; hacia que lado se dobla, y hacia donde: -1 hacia abajo del casco. */
    public final boolean alongX;
    public final int hinge, way, sense;
    /** Largo del arco, y pendiente que alcanza. */
    public final float arc, slope;
    /** Bloques que ya se ha movido cada rebanada, contando desde la primera. */
    public final byte[] moved;
    /** Lo mismo de costado: pendiente con su signo, y bloques que se ha movido cada rebanada hacia las coordenadas altas. */
    public final float turn;
    public final byte[] aside;

    public Curve(boolean alongX, int hinge, int way, int sense, float arc, float slope, byte[] moved, float turn, byte[] aside) {
        this.turn = turn;
        this.aside = aside;
        this.alongX = alongX;
        this.hinge = hinge;
        this.way = way;
        this.sense = sense;
        this.arc = arc;
        this.slope = slope;
        this.moved = moved;
    }

    /** Cuanto baja un punto que esta a u bloques del principio. */
    public static double drop(double u, double arc, double slope) {
        return u <= 0 ? 0 : u < arc ? slope * u * u / (2 * arc) : slope * (u - arc / 2);
    }

    /** Numero de orden de una rebanada, o -1 si no se dobla. */
    public int index(int slice) {
        int i = way > 0 ? slice - hinge : hinge - 1 - slice;
        return i < 0 || i >= moved.length ? -1 : i;
    }

    /** Lo que hay que mover el dibujo de un bloque de esa rebanada en un punto de su largo, de 0 a 1. */
    public float shift(int slice, double part) {
        int i = index(slice);
        if (i < 0) return 0;
        double u = way > 0 ? slice + part - hinge : hinge - slice - part;
        return (float) (sense * (drop(u, arc, slope) - moved[i]));
    }

    /** Lo que hay que mover el dibujo hacia un lado, si la proa ha quedado torcida. */
    public float swerve(int slice, double part) {
        int i = index(slice);
        if (i < 0 || turn == 0) return 0;
        double u = way > 0 ? slice + part - hinge : hinge - slice - part;
        return (float) (Math.signum(turn) * drop(u, arc, Math.abs(turn)) - aside[i]);
    }
}
