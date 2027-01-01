package com.leorivdia.hundimiento.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Para modelar piezas redondas: tubos que siguen una linea, discos y palas. Se dibuja mirando al norte y turn lo gira hacia donde toque, alrededor del centro del bloque. */
final class Shape3 {
    final List<BakedQuad> out = new ArrayList<>();
    private final TextureAtlasSprite blank;
    private final int turns;

    Shape3(TextureAtlasSprite blank, Direction facing) {
        this.blank = blank;
        turns = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private Vector3f turn(Vector3f p, float c) {
        float x = p.x - c, z = p.z - c;
        for (int k = 0; k < turns; k++) {
            float t = x;
            x = -z;
            z = t;
        }
        return new Vector3f(x + c, p.y, z + c);
    }

    /** Una cara de cuatro puntos que mira hacia normal. */
    void face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f normal, int color) {
        Vector3f n = turn(normal, 0);
        if (n.lengthSquared() < 1e-9f) return;
        n.normalize();
        Direction look = Direction.getNearest(n.x, n.y, n.z);
        out.add(ShapedModel.quad(new Vector3f[]{turn(a, 0.5f), turn(b, 0.5f), turn(c, 0.5f), turn(d, 0.5f)}, grain(a, b, d), look, blank, 0, 0xFF000000 | color, -1, n, ShapedModel.light(n, look)));
    }

    /** Lo mismo, visto por los dos lados. */
    void both(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
        Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
        face(a, b, c, d, n, color);
        face(new Vector3f(a), new Vector3f(b), new Vector3f(c), new Vector3f(d), new Vector3f(n).negate(), color);
    }

    /** Un tubo de sides caras por los puntos de path, con el radio de cada uno. inside, si se ve por dentro. */
    void tube(Vector3f[] path, float[] radius, int sides, int color, boolean inside) {
        int n = path.length;
        Vector3f[][] ring = new Vector3f[n][sides + 1];
        Vector3f side = new Vector3f(1, 0, 0);
        for (int i = 0; i < n; i++) {
            Vector3f way = new Vector3f(path[Math.min(n - 1, i + 1)]).sub(path[Math.max(0, i - 1)]).normalize();
            if (Math.abs(way.dot(side)) > 0.95f) side.set(0, 0, 1);
            Vector3f u = new Vector3f(side).sub(new Vector3f(way).mul(way.dot(side))).normalize(), v = new Vector3f(way).cross(u);
            for (int k = 0; k <= sides; k++) {
                double a = 2 * Math.PI * k / sides;
                ring[i][k] = new Vector3f(path[i]).add(new Vector3f(u).mul((float) Math.cos(a) * radius[i])).add(new Vector3f(v).mul((float) Math.sin(a) * radius[i]));
            }
        }
        for (int i = 0; i + 1 < n; i++) for (int k = 0; k < sides; k++) {
            Vector3f middle = new Vector3f(ring[i][k]).add(ring[i][k + 1]).add(ring[i + 1][k]).add(ring[i + 1][k + 1]).mul(0.25f);
            Vector3f nrm = new Vector3f(ring[i + 1][k + 1]).sub(ring[i][k]).cross(new Vector3f(ring[i + 1][k]).sub(ring[i][k + 1]));
            Vector3f away = middle.sub(new Vector3f(path[i]).add(path[i + 1]).mul(0.5f));
            if (nrm.dot(away) < 0 != inside) nrm.negate();
            face(new Vector3f(ring[i][k]), new Vector3f(ring[i][k + 1]), new Vector3f(ring[i + 1][k + 1]), new Vector3f(ring[i + 1][k]), nrm, color);
        }
    }

    /** Un disco. */
    void disc(Vector3f c, Vector3f normal, float r, int sides, int color) {
        Vector3f way = new Vector3f(normal).normalize(), u = Math.abs(way.x) > 0.9f ? new Vector3f(0, 0, 1) : new Vector3f(1, 0, 0);
        u.sub(new Vector3f(way).mul(way.dot(u))).normalize();
        Vector3f v = new Vector3f(way).cross(u);
        Vector3f[] p = new Vector3f[sides + 1];
        for (int k = 0; k <= sides; k++) {
            double a = 2 * Math.PI * k / sides;
            p[k] = new Vector3f(c).add(new Vector3f(u).mul((float) Math.cos(a) * r)).add(new Vector3f(v).mul((float) Math.sin(a) * r));
        }
        for (int k = 1; k + 1 < sides; k += 2) face(new Vector3f(p[0]), new Vector3f(p[k]), new Vector3f(p[k + 1]), new Vector3f(p[Math.min(k + 2, sides)]), way, color);
    }

    static Vector3f at(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    /** El trozo de pintura que le toca a una cara, al tamano de los pixeles del juego: sin esto, en una barra fina salian aplastados. */
    static float[][] grain(Vector3f a, Vector3f b, Vector3f d) {
        float u = Math.max(0.0625f, Math.min(1, a.distance(b))), v = Math.max(0.0625f, Math.min(1, a.distance(d)));
        return new float[][]{{0, 0}, {u, 0}, {u, v}, {0, v}};
    }
}
