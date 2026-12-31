package com.leorivdia.hundimiento.core;

/** La proa de una caja sacada del juego, mirada de frente y de lado, sin inclinar ni enterrar. */
public final class Roda {
    public static void main(String[] a) throws Exception {
        Estudio e = a[1].equals("barco") ? Estudio.barco(Integer.parseInt(a[2]), Integer.parseInt(a[3])) : Estudio.caja(a[1], Integer.parseInt(a[2]), Integer.parseInt(a[3]), true);
        double far = Double.parseDouble(a[4]), high = Double.parseDouble(a[5]);
        double[][] cam = {{far + 24, high, 7, far, high - 6, 0, 45}, {far + 10, high + 5, 22, far - 8, high - 4, 0, 45}, {far + 14, high - 14, 9, far - 2, high - 6, 0, 45}, {far - 5, high + 34, 1, far - 7, high, 0, 45}, {-far - 24, high, 9, -far, high - 6, 0, 45}, {-far - 14, high - 14, 12, -far + 2, high - 6, 0, 45}};
        if (a.length > 6) cam = new double[][]{{-far - 1, high + 34, 0.5, -far + 12, high, 0, 45}, {-far - 26, high + 8, 14, -far + 6, high - 6, 0, 45}, {-far - 22, high - 14, 10, -far + 6, high - 8, 0, 45}, {-far - 28, high - 2, 0.5, -far + 6, high - 6, 0, 45}};
        for (int k = 0; k < cam.length; k++) {
            double[] v = cam[k];
            Lienzo c = new Lienzo(1200, 900, new double[]{v[0], v[1], v[2]}, new double[]{v[3], v[4], v[5]}, v[6]);
            e.draw(c);
            c.save(a[0] + k + ".png", 2);
        }
    }
}
