package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ShipWater;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Las gotas, el agua pulverizada y las burbujas de los barcos. Las del juego comprueban en cada paso si chocan con cada bloque de cada barco, y con cientos a la vez se comian un
 * tercio del fotograma; ademas son dibujitos de pocos pixeles. Estas solo saben subir, bajar y desaparecer donde les toca, y se dibujan todas de una vez.
 */
public final class Droplets {
    static final byte DROP = 0, MIST = 1, BUBBLE = 2, MOTE = 3;
    private static final int MOST = 2600;
    private static final double GRAVITY = 9.81 / 400;

    private static final double[] x = new double[MOST], y = new double[MOST], z = new double[MOST], ox = new double[MOST], oy = new double[MOST], oz = new double[MOST];
    private static final float[] vx = new float[MOST], vy = new float[MOST], vz = new float[MOST], size = new float[MOST], seed = new float[MOST];
    /** Donde se acaba: por debajo si cae y por encima si sube. */
    private static final double[] end = new double[MOST];
    private static final short[] age = new short[MOST], life = new short[MOST];
    private static final byte[] kind = new byte[MOST];
    private static final int[] light = new int[MOST];
    private static int count;
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
    private static final Vector3d TMP = new Vector3d();

    private Droplets() {
    }

    static void clear() {
        count = 0;
    }

    /** Si esa particula del juego, cerca de un barco, tiene que ser de las nuestras. Devuelve true si ya se ha encargado de ella. */
    public static boolean instead(ParticleOptions what, double px, double py, double pz, double dx, double dy, double dz) {
        ParticleType<?> t = what.getType();
        boolean drop = t == ParticleTypes.SPLASH || t == ParticleTypes.FALLING_WATER || t == ParticleTypes.DRIPPING_WATER, bubble = t == ParticleTypes.BUBBLE || t == ParticleTypes.BUBBLE_COLUMN_UP, pop = t == ParticleTypes.BUBBLE_POP;
        boolean mote = t == ParticleTypes.UNDERWATER;
        if (!drop && !bubble && !pop && !mote || !near(px, py, pz)) return false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !Config.PARTICULAS.get()) return true;
        RandomSource random = level.random;
        if (pop) return true;
        if (mote) mote(px, py, pz);
        else if (bubble) bubble(px, py, pz, t == ParticleTypes.BUBBLE_COLUMN_UP ? 0.022f : 0.013f);
        else if (t == ParticleTypes.SPLASH) splash(px, py, pz, dx + random.nextGaussian() * 0.05, Math.max(dy, 0.04) + random.nextDouble() * 0.09, dz + random.nextGaussian() * 0.05);
        else splash(px, py, pz, 0, 0, 0);
        return true;
    }

    private static boolean near(double px, double py, double pz) {
        for (ClientShip ship : ClientShips.all()) {
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            var b = body.boundingBox();
            if (px > b.minX() - 24 && px < b.maxX() + 24 && py > b.minY() - 24 && py < b.maxY() + 24 && pz > b.minZ() - 24 && pz < b.maxZ() + 24) return true;
        }
        return false;
    }

    /** Una gota. Velocidad en bloques por tick. */
    static void splash(double px, double py, double pz, double dx, double dy, double dz) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        RandomSource random = level.random;
        double water = look(level, px, py, pz);
        if (py < water - 0.1) return;
        // Casi todas son diminutas; de vez en cuando salta un goteron.
        float r = (float) (0.005 + 0.013 * Math.pow(random.nextDouble(), 2.5));
        add(DROP, px, py, pz, dx, dy, dz, r, 14 + random.nextInt(18), water > -1e8 ? water - 0.05 : bottom);
    }

    /** Agua pulverizada, que flota un momento y se deshace. */
    static void mist(double px, double py, double pz, double dx, double dy, double dz, double wide) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        look(level, px, py, pz);
        add(MIST, px, py, pz, dx, dy, dz, (float) wide, 12 + level.random.nextInt(12), -1e9);
    }

    /** Una mota de las que flotan en el mar: barro, plancton, restos. Las del juego son cuadraditos morados. */
    private static void mote(double px, double py, double pz) {
        ClientLevel level = Minecraft.getInstance().level;
        if (py > look(level, px, py, pz) - 0.1) return;
        RandomSource random = level.random;
        add(MOTE, px, py, pz, random.nextGaussian() * 0.002, -0.0015 - 0.002 * random.nextDouble(), random.nextGaussian() * 0.002, (float) (0.004 + 0.012 * Math.pow(random.nextDouble(), 3)), 60 + random.nextInt(80), -1e9);
    }

    /** Una burbuja, que sube hasta la superficie del agua en la que este. */
    static void bubble(double px, double py, double pz, float wide) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        RandomSource random = level.random;
        double water = look(level, px, py, pz);
        if (py > water - 0.03) return;
        float r = (float) (wide * (0.35 + 0.65 * random.nextDouble()));
        // Las grandes suben mas deprisa, unos treinta centimetros por segundo.
        add(BUBBLE, px, py, pz, random.nextGaussian() * 0.012, 0.012 + 0.25 * r, random.nextGaussian() * 0.012, r, 30 + random.nextInt(50), water - 0.02);
    }

    private static int here;
    private static double bottom;

    /** La luz que hay en un punto, que queda en here, y la altura del agua: la de la sala si es de un barco, y si no la del mar. */
    private static double look(ClientLevel level, double px, double py, double pz) {
        for (ClientShip ship : ClientShips.all()) {
            ClientSubLevel body = ship.layout == null || ship.sim == null ? null : ClientShips.body(ship);
            if (body == null || !body.boundingBox().contains(px, py, pz)) continue;
            int room = ship.roomAt(body, body.logicalPose(), px, py, pz, TMP);
            if (room == 0) continue;
            here = body.scaleLightColor(LevelRenderer.getLightColor(level, BlockPos.containing(TMP.x, TMP.y, TMP.z)));
            bottom = ship.sim.floor(room);
            double water = ShipWater.surfaceAt(level, px, py, pz);
            return Double.isNaN(water) || water < -1e8 ? -1e9 : water;
        }
        BlockPos at = BlockPos.containing(px, py, pz);
        here = LevelRenderer.getLightColor(level, at);
        bottom = py - 12;
        double sea = -1e9;
        for (ClientShip ship : ClientShips.all()) sea = Math.max(sea, ship.sea);
        return sea < py - 12 && level.getFluidState(at).isEmpty() ? -1e9 : sea;
    }

    private static void add(byte what, double px, double py, double pz, double dx, double dy, double dz, float r, int ticks, double until) {
        // Llenas todas, la nueva ocupa el sitio de una cualquiera.
        int i = count < MOST ? count++ : Minecraft.getInstance().level.random.nextInt(MOST);
        kind[i] = what;
        x[i] = ox[i] = px;
        y[i] = oy[i] = py;
        z[i] = oz[i] = pz;
        vx[i] = (float) dx;
        vy[i] = (float) dy;
        vz[i] = (float) dz;
        size[i] = r;
        seed[i] = Minecraft.getInstance().level.random.nextFloat();
        age[i] = 0;
        life[i] = (short) ticks;
        end[i] = until;
        light[i] = here;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            count = 0;
            return;
        }
        if (mc.isPaused()) return;
        for (int i = 0; i < count; i++) {
            ox[i] = x[i];
            oy[i] = y[i];
            oz[i] = z[i];
            if (++age[i] >= life[i]) {
                drop(i--);
                continue;
            }
            switch (kind[i]) {
                case DROP -> {
                    vy[i] -= (float) GRAVITY;
                    vx[i] *= 0.98f;
                    vy[i] *= 0.99f;
                    vz[i] *= 0.98f;
                }
                case MIST -> {
                    vx[i] *= 0.88f;
                    vy[i] = vy[i] * 0.88f - 0.0012f;
                    vz[i] *= 0.88f;
                }
                case MOTE -> {
                }
                default -> {
                    float w = age[i] * 0.55f + seed[i] * 40;
                    vx[i] += (float) Math.sin(w) * 0.0025f;
                    vz[i] += (float) Math.cos(w * 1.13f) * 0.0025f;
                    vx[i] *= 0.92f;
                    vz[i] *= 0.92f;
                }
            }
            x[i] += vx[i];
            y[i] += vy[i];
            z[i] += vz[i];
            if (kind[i] == BUBBLE ? y[i] > end[i] : y[i] < end[i]) drop(i--);
        }
    }

    private static void drop(int i) {
        int j = --count;
        if (i == j) return;
        x[i] = x[j];
        y[i] = y[j];
        z[i] = z[j];
        ox[i] = ox[j];
        oy[i] = oy[j];
        oz[i] = oz[j];
        vx[i] = vx[j];
        vy[i] = vy[j];
        vz[i] = vz[j];
        size[i] = size[j];
        seed[i] = seed[j];
        age[i] = age[j];
        life[i] = life[j];
        end[i] = end[j];
        kind[i] = kind[j];
        light[i] = light[j];
    }

    /** Todas en una malla, mirando a la camara; las gotas, estiradas hacia donde van. */
    static @Nullable MeshData build(Vec3 camera, org.joml.Vector3fc left, org.joml.Vector3fc up, float partial) {
        if (count == 0) return null;
        BufferBuilder out = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        for (int i = 0; i < count; i++) {
            float px = (float) (ox[i] + (x[i] - ox[i]) * partial - camera.x), py = (float) (oy[i] + (y[i] - oy[i]) * partial - camera.y), pz = (float) (oz[i] + (z[i] - oz[i]) * partial - camera.z);
            float far = px * px + py * py + pz * pz;
            if (far > 48 * 48 || far < 0.02f) continue;
            float t = Math.min(1, (age[i] + partial) / life[i]), r = Math.max(size[i], kind[i] == DROP ? 0.0007f * (float) Math.sqrt(far) : 0), alpha = 1, ax = left.x() * r, ay = left.y() * r, az = left.z() * r, bx = up.x() * r, by = up.y() * r, bz = up.z() * r;
            if (kind[i] == DROP) {
                float speed = (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]);
                if (speed > 0.02f) {
                    // A lo largo de su camino, lo que recorre en un parpadeo; a lo ancho, lo que mide.
                    float k = (r + 0.35f * speed) / speed, dx = vx[i] / speed, dy = vy[i] / speed, dz = vz[i] / speed, cx = dy * pz - dz * py, cy = dz * px - dx * pz, cz = dx * py - dy * px, c = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
                    if (c > 1e-4f) {
                        ax = cx / c * r;
                        ay = cy / c * r;
                        az = cz / c * r;
                        bx = vx[i] * k;
                        by = vy[i] * k;
                        bz = vz[i] * k;
                    }
                }
                alpha = Math.min(1, 4 * (1 - t));
            } else if (kind[i] == MIST) {
                float grow = 0.6f + 1.1f * t;
                ax *= grow;
                ay *= grow;
                az *= grow;
                bx *= grow;
                by *= grow;
                bz *= grow;
                alpha = 0.42f * Math.min(1, 5 * t) * (1 - t);
            } else if (kind[i] == MOTE) alpha = 0.5f * Math.min(1, Math.min(6 * t, 5 * (1 - t)));
            else alpha = Math.min(1, Math.min(6 * t, 5 * (1 - t)));
            // Pegadas a los ojos serian globos.
            if (kind[i] != MIST) alpha *= Math.max(0, Math.min(1, ((float) Math.sqrt(far) - 0.35f) / 0.6f));
            if (alpha <= 0) continue;
            int color = Math.round(alpha * 255) << 24 | (kind[i] * 70 + 20) << 16 | Math.round(seed[i] * 255) << 8 | Math.round(t * 255);
            corner(out, px - ax - bx, py - ay - by, pz - az - bz, color, -1, -1, light[i]);
            corner(out, px + ax - bx, py + ay - by, pz + az - bz, color, 1, -1, light[i]);
            corner(out, px + ax + bx, py + ay + by, pz + az + bz, color, 1, 1, light[i]);
            corner(out, px - ax + bx, py - ay + by, pz - az + bz, color, -1, 1, light[i]);
        }
        return out.build();
    }

    private static void corner(BufferBuilder out, float px, float py, float pz, int color, float u, float v, int l) {
        out.addVertex(px, py, pz).setColor(color).setUv(u, v).setLight(l);
    }
}
