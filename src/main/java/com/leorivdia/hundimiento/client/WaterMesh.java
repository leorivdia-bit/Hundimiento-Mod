package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Fluid;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.Surface;
import com.leorivdia.hundimiento.net.WaterPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Hace la malla del agua de un barco. Lleva consigo todo lo que usa: asi cada barco puede hacer la suya en otro hilo mientras el juego dibuja la anterior, y el hilo
 * del juego solo tiene que cargarla en la tarjeta.
 */
final class WaterMesh {
    private final ByteBufferBuilder waterBytes = new ByteBufferBuilder(1 << 20), fallBytes = new ByteBufferBuilder(1 << 16), packBytes = new ByteBufferBuilder(1 << 16);
    private final PlaneClip CLIP = new PlaneClip();
    private final Long2IntOpenHashMap LIGHT = new Long2IntOpenHashMap();
    private final Vector3d TMP = new Vector3d(), TMP2 = new Vector3d();
    private final double[] PLANE = new double[4];
    /** Con un paquete de shaders, la misma agua otra vez, para que la dibuje el. */
    private @Nullable BufferBuilder pack;
    private TextureAtlasSprite still;
    private int packTint, have;
    private final int[] TRIANGLE = new int[3];
    private long lit;
    /** Hasta donde llega el detalle fino del agua, de 0 a 1. */
    private float fine;
    /** Los huecos por los que ya se ve caer un chorro. */
    private final LongOpenHashSet pouring = new LongOpenHashSet();

    /** Lo que sale: el agua, la misma para el paquete de shaders y las laminas que caen. */
    record Made(@Nullable MeshData water, @Nullable MeshData pack, @Nullable MeshData falls, long cost, double stamp) {
        void close() {
            if (water != null) water.close();
            if (pack != null) pack.close();
            if (falls != null) falls.close();
        }
    }

    /** El agua que corre, tal como estaba al empezar. */
    record Running(RoomWater.Pool pool, Fluid fluid) {
    }

    /** Todo lo que hay que mirar en el hilo del juego antes de empezar. Lo que devuelve se ejecuta en cualquier otro. */
    java.util.concurrent.Callable<Made> prepare(Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, float partial, int range, boolean diving, boolean shaded, float fine, List<Running> pools) {
        this.fine = fine;
        BufferBuilder water = new BufferBuilder(waterBytes, VertexFormat.Mode.TRIANGLES, WaterRenderer.SURFACE_FORMAT);
        BufferBuilder falls = new BufferBuilder(fallBytes, VertexFormat.Mode.QUADS, WaterRenderer.SURFACE_FORMAT);
        pack = null;
        have = 0;
        if (shaded) {
            still = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(ResourceLocation.withDefaultNamespace("block/water_still"));
            packTint = 0xFF000000 | BiomeColors.getAverageWaterColor(mc.level, BlockPos.containing(camera));
            Shaders.asWater(pack = new BufferBuilder(packBytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.BLOCK));
        }
        pouring.clear();
        for (var e : ship.streams.entrySet()) if (e.getValue().shown() && e.getValue().strength > 0.35f) pouring.add((long) e.getKey());
        return () -> {
            long from = System.nanoTime();
            try {
                if (from - lit > 700_000_000L) {
                    lit = from;
                    LIGHT.clear();
                }
                stamp = Torrent.now();
                level();
                buildSurfaces(water, mc, ship, body, pose, camera, range);
                for (Running r : pools) buildPool(water, falls, mc, ship, body, pose, camera, r.pool, r.fluid, partial, range);
                buildWalls(water, mc, ship, body, pose, camera);
                if (!diving) buildPanes(water, mc, ship, body, pose, camera);
                level();
                return new Made(water.build(), pack == null ? null : pack.build(), falls.build(), System.nanoTime() - from, stamp);
            } catch (Throwable e) {
                // Lo que quede a medias no se puede dejar para la siguiente.
                waterBytes.clear();
                fallBytes.clear();
                packBytes.clear();
                throw e;
            }
        };
    }

    /** Se olvida de la luz que habia. */
    void dim() {
        LIGHT.clear();
    }

    void close() {
        waterBytes.close();
        fallBytes.close();
        packBytes.close();
    }

    /** Un vertice mas para el paquete de shaders. De cada tres sale un triangulo, con su direccion y con el dibujo del agua del juego. */
    private void gather(int k) {
        TRIANGLE[have++] = k;
        if (have < 3) return;
        have = 0;
        int a = TRIANGLE[0], b = TRIANGLE[1], c = TRIANGLE[2];
        float ax = VX[b] - VX[a], ay = VY[b] - VY[a], az = VZ[b] - VZ[a], bx = VX[c] - VX[a], by = VY[c] - VY[a], bz = VZ[c] - VZ[a];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, size = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (size < 1e-7f) return;
        // Mirando siempre hacia quien la ve.
        if (nx * VX[a] + ny * VY[a] + nz * VZ[a] > 0) size = -size;
        // El paquete da la vuelta a la direccion de las caras que se ven por detras: con los tres puntos al reves, el agua miraba hacia abajo y salia como un espejo opaco.
        if (size < 0) {
            TRIANGLE[1] = c;
            TRIANGLE[2] = b;
        }
        // La curva de la ola, si la hay, y por el mismo lado.
        boolean smooth = VNX[a] * VNX[a] + VNY[a] * VNY[a] + VNZ[a] * VNZ[a] > 0.5f;
        float side = VNX[a] * nx + VNY[a] * ny + VNZ[a] * nz >= 0 == size > 0 ? 1 : -1;
        float u0 = Math.min(VU[a], Math.min(VU[b], VU[c])), v0 = Math.min(VV[a], Math.min(VV[b], VV[c])), wide = Math.max(VU[a], Math.max(VU[b], VU[c])) - u0, tall = Math.max(VV[a], Math.max(VV[b], VV[c])) - v0;
        float fu = u0 - (float) Math.floor(u0), fv = v0 - (float) Math.floor(v0), su = fu + wide <= 1 ? 1 : 0, sv = fv + tall <= 1 ? 1 : 0;
        for (int i : TRIANGLE) {
            float u = su == 1 ? VU[i] - u0 + fu : (VU[i] - u0) / Math.max(1, wide), v = sv == 1 ? VV[i] - v0 + fv : (VV[i] - v0) / Math.max(1, tall);
            // En el opaco va lo hondo que es ahi: en la orilla, donde la lamina acaba, se funde con el suelo.
            pack.addVertex(VX[i], VY[i], VZ[i]).setColor(packTint & 0xFFFFFF | Math.max(3, shallow(VC[i] & 255)) << 24).setUv(still.getU(u), still.getV(v)).setLight(VL[i]).setNormal(smooth ? side * VNX[i] : nx / size, smooth ? side * VNY[i] : ny / size, smooth ? side * VNZ[i] : nz / size);
        }
    }

    /** De lo hondo que lleva un punto a lo opaco que lo quiere el paquete: medio metro ya es agua del todo. */
    private int shallow(int blue) {
        float root = blue / 255f;
        return channel(root * root * 8);
    }

    /** Las cajas de las salas se agrandan un poco, hacia dentro de las paredes y del suelo, para que no quede ni una raya de mar en las juntas. */
    private static final double SPREAD = 0.04;

    /** Donde cortaria el mar las salas del barco: ahi dentro no se dibuja. */
    void buildSection(BufferBuilder out, ClientShip ship, Pose3dc pose, Vec3 camera) {
        if (ship.sea < -1e8) return;
        HullLayout l = ship.layout;
        double ux = ship.up.x, uy = ship.up.y, uz = ship.up.z;
        double d = ship.sea - (pose.position().y() + ux * (l.ox - pose.rotationPoint().x()) + uy * (l.oy - pose.rotationPoint().y()) + uz * (l.oz - pose.rotationPoint().z()));
        int[] at = ship.boxes.at;
        int down = com.leorivdia.hundimiento.core.Wells.down(ux, uy, uz);
        for (int k = 0; k < ship.boxes.count * 6; k += 6) {
            int room = ship.boxes.room[k / 6];
            // Donde el agua de dentro ya esta a la altura del mar, y encima de un boquete del fondo, lo que se ve es el mismo mar.
            if (ship.flush[room] || down >= 0 && ship.vents[room] && (ship.boxes.sides[k / 6] >> down & 1) != 0) continue;
            double x0 = at[k] - SPREAD, y0 = at[k + 1] - SPREAD, z0 = at[k + 2] - SPREAD, x1 = at[k + 3] + SPREAD, y1 = at[k + 4] + SPREAD, z1 = at[k + 5] + SPREAD;
            int n = CLIP.clip(ux, uy, uz, d, x0, y0, z0, x1, y1, z1);
            for (int c = 0; c < n; c++) {
                pose.transformPosition(TMP.set(l.ox + CLIP.x[c], l.oy + CLIP.y[c], l.oz + CLIP.z[c]));
                VX[c] = (float) (TMP.x - camera.x);
                VY[c] = (float) (TMP.y - camera.y);
                VZ[c] = (float) (TMP.z - camera.z);
            }
            for (int c = 1; c + 1 < n; c++) {
                out.addVertex(VX[0], VY[0], VZ[0]);
                out.addVertex(VX[c], VY[c], VZ[c]);
                out.addVertex(VX[c + 1], VY[c + 1], VZ[c + 1]);
            }
        }
    }

    // ---------------------------------------------------------------- superficie

    private void buildSurfaces(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, int range) {
        HullLayout l = ship.layout;
        int size = HullLayout.BRICK;
        for (int r = 1; r <= l.roomCount; r++) {
            double water = ship.sim.water[r];
            if (water < 0.02 || water >= l.roomCells[r] * 0.999 || ship.flush[r] || ship.running.pool(r) != null) continue;
            // Cada sala tiene su propia superficie: el agua suelta va y viene.
            ship.sim.plane(r, PLANE);
            double ux = PLANE[0], uy = PLANE[1], uz = PLANE[2], d = PLANE[3], reach = size * (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2, cellReach = (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2;
            // Sobre un hueco no se sostiene una lamina de agua: se ve caer, no flotar.
            if (ship.floorless[r] && uy > 0.7 && d - ship.floor[r] * uy < 0.9) continue;
            float churn = Math.min(1, ship.turbulence[r] + 0.35f * (float) ship.sim.churn(r));
            oil = ship.running.oily(r) ? OILY : 0;
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                int bx = (int) l.bx[b] / size, by = (int) l.by[b] / size, bz = (int) l.bz[b] / size;
                double cx = (bx + 0.5) * size, cy = (by + 0.5) * size, cz = (bz + 0.5) * size;
                if (Math.abs(ux * cx + uy * cy + uz * cz - d) > reach) continue;
                pose.transformPosition(TMP.set(l.ox + cx, l.oy + cy, l.oz + cz));
                if (TMP.distanceSquared(camera.x, camera.y, camera.z) > (double) range * range) continue;
                if (TMP.distanceSquared(camera.x, camera.y, camera.z) > 56 * 56 && isOpenWater(ship, r, bx, by, bz)) {
                    int n = CLIP.clip(ux, uy, uz, d, bx * size, by * size, bz * size, (bx + 1) * size, (by + 1) * size, (bz + 1) * size);
                    if (n > 0) fan(out, mc, body, pose, l, camera, churn, n, -1, 0, 0, 0);
                    continue;
                }
                int x1 = Math.min(l.nx, (bx + 1) * size), y1 = Math.min(l.ny, (by + 1) * size), z1 = Math.min(l.nz, (bz + 1) * size);
                for (int y = by * size; y < y1; y++) {
                    for (int z = bz * size; z < z1; z++) {
                        int i = bx * size + l.nx * (z + l.nz * y);
                        for (int x = bx * size; x < x1; x++, i++) {
                            if ((l.labels[i] & 0xFFFF) != r) continue;
                            if (Math.abs(ux * (x + 0.5) + uy * (y + 0.5) + uz * (z + 0.5) - d) >= cellReach) continue;
                            int n = CLIP.clip(ux, uy, uz, d, x, y, z, x + 1, y + 1, z + 1);
                            if (n > 0) fan(out, mc, body, pose, l, camera, churn, n, i, x, y, z);
                        }
                    }
                }
            }
        }
    }

    /** Color de un punto de agua: rojo y verde, la corriente a lo largo de x y de z del mundo; azul, lo honda que es; opaco, la espuma. */
    private static final int STILL = 0x8080FF;
    /** Lo que se le suma a la coordenada del dibujo para decirle al sombreado que esa agua lleva aceite. */
    private static final float OILY = 4096;
    private float oil;
    private static final double SWIFT = 16;

    private int current(double foam, double vx, double vz, double deep) {
        return channel((float) foam) << 24 | (int) Math.round(Math.max(0, Math.min(255, 128 + vx / SWIFT * 256))) << 16 | (int) Math.round(Math.max(0, Math.min(255, 128 + vz / SWIFT * 256))) << 8 | channel((float) Math.sqrt(Math.max(0, deep) / 4));
    }

    private final Surface SURFACE = new Surface();

    /**
     * El agua que corre por las salas. La forma la da Surface: una sola pieza, sin rendijas, plana donde se remansa y pegada al suelo donde es una lamina, con
     * una cortina donde salta un escalon.
     */
    /** El instante con el que se dibuja todo lo que cae en esta malla. */
    private volatile double stamp;
    private final Torrent torrent = new Torrent();

    private void buildPool(BufferBuilder out, BufferBuilder falls, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, RoomWater.Pool pool, Fluid f, float partial, int range) {
        HullLayout l = ship.layout;
        double baseX = Math.floor(camera.x / 256) * 256, baseY = Math.floor(camera.y / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        boolean some = false;
        for (boolean b : ship.flush) some |= b;
        boolean any = some;
        pose.transformPositionInverse(TMP.set(camera.x, camera.y, camera.z)).sub(l.ox, l.oy, l.oz);
        double eu = f.axis == 0 ? TMP.z : TMP.x, ev = f.axis == 1 ? TMP.z : TMP.y;
        double near1 = Math.pow(9 * fine, 2), near2 = Math.pow(24 * fine, 2);
        SURFACE.build(f, partial, pool.churn, System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0, new Surface.Sink() {
            @Override
            public int detail(int i) {
                double du = f.u[i] + 0.5 - eu, dv = f.v[i] + 0.5 - ev, far = du * du + dv * dv;
                return far < near1 ? 4 : far < near2 ? 2 : 1;
            }

            private void place(double[] p) {
                double s = f.sense * p[2];
                X = f.axis == 0 ? s : p[0];
                Y = f.axis == 1 ? s : p[1];
                Z = f.axis == 0 ? p[0] : f.axis == 1 ? p[1] : s;
                pose.transformPosition(TMP.set(l.ox + X, l.oy + Y, l.oz + Z));
            }

            private double X, Y, Z;

            @Override
            public void fall(int column, double[][] points) {
                place(points[0]);
                if (TMP.distanceSquared(camera.x, camera.y, camera.z) > 64 * 64) return;
                double[][] c = new double[4][];
                double[] along = new double[4], age = new double[4];
                double thick = 0, shown = 0;
                int lit = 0;
                for (int k = 0; k < 4; k++) {
                    double[] p = points[k];
                    place(p);
                    c[k] = new double[]{TMP.x - camera.x, TMP.y - camera.y, TMP.z - camera.z};
                    along[k] = p[3];
                    age[k] = p[5];
                    thick = Math.max(thick, p[8]);
                    shown = Math.max(shown, p[7]);
                    if (k == 0) lit = light(mc, body, l, X, Y, Z);
                }
                // La lamina tiene dos caras, y cada una lleva sus pegotes.
                double[] p = points[0];
                torrent.sheet(falls, c, along, age, thick, (float) shown, lit, p[9] + 3 * p[10] + 7 * p[11] > 0 ? 0 : 100, stamp);
            }

            @Override
            public void face(int i, int n, double[][] points, boolean curtain) {
                if (!curtain && (f.sea != null && f.sea[i] || any && level(ship, f, i))) return;
                boolean near = false, oily = !curtain && ship.running.oily(f.room[i]);
                for (int k = 0; k < n; k++) {
                    double[] p = points[k];
                    place(p);
                    VX[k] = (float) (TMP.x - camera.x);
                    VY[k] = (float) (TMP.y - camera.y);
                    VZ[k] = (float) (TMP.z - camera.z);
                    near |= VX[k] * VX[k] + VY[k] * VY[k] + VZ[k] * VZ[k] < (float) range * range;
                    if (curtain) {
                        boolean side = Math.abs(points[0][0] - points[1][0]) > Math.abs(points[0][1] - points[1][1]);
                        VU[k] = (float) (side == (f.axis != 0) ? TMP.x - baseX : TMP.z - baseZ);
                        VV[k] = (float) (TMP.y - baseY);
                        VC[k] = channel((float) Math.min(1, p[4])) << 24 | STILL;
                        VNX[k] = VNY[k] = VNZ[k] = 0;
                    } else {
                        VU[k] = (float) (TMP.x - baseX) + (oily ? OILY : 0);
                        VV[k] = (float) (TMP.z - baseZ);
                        pose.orientation().transform(f.axis == 0 ? TMP2.set(0, p[6], p[5]) : f.axis == 1 ? TMP2.set(p[5], 0, p[6]) : TMP2.set(p[5], p[6], 0));
                        VC[k] = current(Math.min(1, p[4]), TMP2.x, TMP2.z, p[3]);
                        pose.orientation().transform(f.axis == 0 ? TMP2.set(f.sense, -p[8], -p[7]) : f.axis == 1 ? TMP2.set(-p[7], f.sense, -p[8]) : TMP2.set(-p[7], -p[8], f.sense)).normalize();
                        VNX[k] = (float) TMP2.x;
                        VNY[k] = (float) TMP2.y;
                        VNZ[k] = (float) TMP2.z;
                    }
                    VL[k] = light(mc, body, l, X, Y, Z);
                }
                BufferBuilder kept = pack;
                if (curtain) pack = null;
                if (near) for (int k = 1; k + 1 < n; k++) {
                    vertex(out, 0);
                    vertex(out, k);
                    vertex(out, k + 1);
                }
                pack = kept;
                level();
            }
        });
    }

    /** Deja la superficie mirando hacia arriba, que es como esta casi siempre. */
    private void level() {
        java.util.Arrays.fill(VNX, 0);
        java.util.Arrays.fill(VNY, 1);
        java.util.Arrays.fill(VNZ, 0);
    }

    /** Si la superficie de ese tramo cae en una sala que ya esta a la altura del mar. */
    private boolean level(ClientShip ship, Fluid f, int i) {
        int c = (int) Math.floor(f.sense * (f.floor[i] + Math.min(f.depth[i], f.cap[i]) - 0.05));
        HullLayout l = ship.layout;
        int r = l.roomAtBlock(l.ox + (f.axis == 0 ? c : f.u[i]), l.oy + (f.axis == 1 ? c : f.v[i]), l.oz + (f.axis == 0 ? f.u[i] : f.axis == 1 ? f.v[i] : c));
        return ship.flush[r];
    }

    /** Capas de humo colgadas del techo de cada sala: cuanto mas espeso, mas bajan. */
    void buildSmoke(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        HullLayout l = ship.layout;
        double ux = ship.up.x, uy = ship.up.y, uz = ship.up.z;
        double h0 = pose.position().y() + ux * (l.ox - pose.rotationPoint().x()) + uy * (l.oy - pose.rotationPoint().y()) + uz * (l.oz - pose.rotationPoint().z());
        int size = HullLayout.BRICK;
        double reach = size * (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2, cellReach = (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2;
        for (int r = 1; r <= l.roomCount; r++) {
            float thick = ship.shownSmoke(r);
            if (thick < 0.02f) continue;
            double base = Math.max(ship.smokeBase(r), ship.sim.level[r] > ship.sim.floor(r) && ship.sim.water[r] > 0.02 ? ship.sim.level[r] + 0.05 : -1e9), top = ship.sim.ceiling(r) - 0.12;
            int layers = (int) Math.max(1, Math.min(4, (top - base) / 0.4));
            for (int k = 0; k < layers; k++) {
                double d = base + (top - base) * (k + 0.15) / layers - h0;
                int color = pack(Math.min(0.9f, 0.32f + thick * 0.9f), k / 40f + 0.002f, 0, 0);
                for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                    int bx = (int) l.bx[b] / size, by = (int) l.by[b] / size, bz = (int) l.bz[b] / size;
                    double cx = (bx + 0.5) * size, cy = (by + 0.5) * size, cz = (bz + 0.5) * size;
                    if (Math.abs(ux * cx + uy * cy + uz * cz - d) > reach) continue;
                    pose.transformPosition(TMP.set(l.ox + cx, l.oy + cy, l.oz + cz));
                    if (TMP.distanceSquared(camera.x, camera.y, camera.z) > 48 * 48) continue;
                    if (isOpenWater(ship, r, bx, by, bz)) {
                        int n = CLIP.clip(ux, uy, uz, d, bx * size, by * size, bz * size, (bx + 1) * size, (by + 1) * size, (bz + 1) * size);
                        if (n > 0) sheet(out, mc, body, pose, l, camera, color, n);
                        continue;
                    }
                    int x1 = Math.min(l.nx, (bx + 1) * size), y1 = Math.min(l.ny, (by + 1) * size), z1 = Math.min(l.nz, (bz + 1) * size);
                    for (int y = by * size; y < y1; y++) for (int z = bz * size; z < z1; z++) {
                        int i = bx * size + l.nx * (z + l.nz * y);
                        for (int x = bx * size; x < x1; x++, i++) {
                            if ((l.labels[i] & 0xFFFF) != r || Math.abs(ux * (x + 0.5) + uy * (y + 0.5) + uz * (z + 0.5) - d) >= cellReach) continue;
                            int n = CLIP.clip(ux, uy, uz, d, x, y, z, x + 1, y + 1, z + 1);
                            if (n > 0) sheet(out, mc, body, pose, l, camera, color, n);
                        }
                    }
                }
            }
        }
    }

    private void sheet(BufferBuilder out, Minecraft mc, ClientSubLevel body, Pose3dc pose, HullLayout l, Vec3 camera, int color, int n) {
        double baseX = Math.floor(camera.x / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        for (int k = 0; k < n; k++) {
            pose.transformPosition(TMP.set(l.ox + CLIP.x[k], l.oy + CLIP.y[k], l.oz + CLIP.z[k]));
            VX[k] = (float) (TMP.x - camera.x);
            VY[k] = (float) (TMP.y - camera.y);
            VZ[k] = (float) (TMP.z - camera.z);
            VU[k] = (float) (TMP.x - baseX);
            VV[k] = (float) (TMP.z - baseZ);
            VC[k] = color;
            VL[k] = light(mc, body, l, CLIP.x[k], CLIP.y[k] - 0.6, CLIP.z[k]);
        }
        for (int k = 1; k + 1 < n; k++) {
            vertex(out, 0);
            vertex(out, k);
            vertex(out, k + 1);
        }
    }

    final double[] PX = new double[12], PY = new double[12], PZ = new double[12], QX = new double[12], QY = new double[12], QZ = new double[12];

    /**
     * La cara vertical del agua: donde dos salas tienen el agua a distinta altura, o el mar esta mas alto que la sala, se ve la pared
     * de agua que cae por el hueco. Sin ella se veria el suelo seco de la sala de al lado con el agua flotando encima.
     */
    private void buildWalls(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        java.util.Arrays.fill(VNY, 0);
        HullLayout l = ship.layout;
        for (int o = 0; o < l.openingCount; o++) {
            // Entre dos salas que comparten el agua en marcha no hay pared que valga: se la ve pasar.
            if (l.crack[o] || ship.running.joined(l.oa[o], l.ob[o])) continue;
            java.util.Arrays.fill(VNY, 1);
            boolean sewn = (l.oa[o] == 0 || l.ob[o] == 0) && seam(out, mc, ship, body, pose, camera, o);
            java.util.Arrays.fill(VNY, 0);
            if (sewn || pouring(ship, o)) continue;
            double a = ship.surfaceBeside(l.oa[o], o), b = ship.surfaceBeside(l.ob[o], o), low = Math.min(a, b), high = Math.max(a, b);
            if (high - low < 0.002) continue;
            pose.transformPosition(TMP.set(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            if (TMP.distanceSquared(camera.x, camera.y, camera.z) > 96 * 96) continue;
            int axis = l.axis[o];
            // Con la boca casi horizontal, un escalon minimo entre dos aguas se ve como una raya ancha sin agua.
            pose.orientation().transform(TMP2.set(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
            if (high - low < 0.06 * Math.sqrt(Math.max(0, 1 - TMP2.y * TMP2.y)) + 0.002) continue;
            // El mar se deja de dibujar un pelo antes de llegar al barco: la pared de agua sale a buscarlo para que no quede una raya.
            double out0 = l.oa[o] == 0 || l.ob[o] == 0 ? SPREAD * (l.oa[o] == 0 ? -l.dir[o] : l.dir[o]) : 0;
            corners(ship, pose, axis, l.px[o] + (axis == 0 ? out0 : 0), l.py[o] + (axis == 1 ? out0 : 0), l.pz[o] + (axis == 2 ? out0 : 0), l.ex[o], l.ey[o], l.ez[o]);
            int n = level(4, low, 1);
            n = level(n, high, -1);
            if (n < 3) continue;
            pose.transformPositionInverse(TMP.set(camera.x, camera.y, camera.z));
            // La luz se toma del lado desde el que se mira.
            double side = (axis == 0 ? TMP.x - l.ox - l.px[o] : axis == 1 ? TMP.y - l.oy - l.py[o] : TMP.z - l.oz - l.pz[o]) >= 0 ? 0.6 : -0.6;
            int light = light(mc, body, l, l.px[o] + (axis == 0 ? side : 0), l.py[o] + (axis == 1 ? side : 0), l.pz[o] + (axis == 2 ? side : 0));
            pose.orientation().transform(TMP2.set(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
            boolean flat = Math.abs(TMP2.y) > 0.6;
            double hx = -TMP2.z, hz = TMP2.x, size = Math.max(1e-6, Math.hypot(hx, hz));
            int rough = (int) (255 * Math.min(1, 0.55 + 0.25 * Math.min(2, high - low))) << 24 | STILL;
            double baseX = Math.floor(camera.x / 256) * 256, baseY = Math.floor(camera.y / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
            // El agua no se queda de pie en una puerta: sale hacia el lado bajo y cae en curva, tanto mas lejos cuanto mas alta estaba.
            double way = (a > b ? l.dir[o] : -l.dir[o]) / size, gx = TMP2.x * way, gz = TMP2.z * way, reach = flat ? 0 : 0.55 * Math.sqrt(high - low);
            int rows = flat ? 1 : (int) Math.max(1, Math.min(8, Math.ceil((high - low) / 0.35)));
            System.arraycopy(PX, 0, HX, 0, n);
            System.arraycopy(PY, 0, HY, 0, n);
            System.arraycopy(PZ, 0, HZ, 0, n);
            int whole = n;
            // Es espuma cayendo, no un espejo: el paquete de shaders la dibujaria como un cristal.
            BufferBuilder kept = pack;
            pack = null;
            for (int row = 0; row < rows; row++) {
                System.arraycopy(HX, 0, PX, 0, whole);
                System.arraycopy(HY, 0, PY, 0, whole);
                System.arraycopy(HZ, 0, PZ, 0, whole);
                // Las filas de arriba, mas finas: es donde mas se curva.
                double from = high - (high - low) * Math.pow((double) row / rows, 1.6), to = high - (high - low) * Math.pow((row + 1.0) / rows, 1.6);
                n = rows == 1 ? whole : level(level(whole, to, 1), from, -1);
                if (n < 3) continue;
                for (int k = 0; k < n; k++) {
                    double ahead = reach * Math.sqrt(Math.max(0, high - PY[k]));
                    VX[k] = (float) (PX[k] + gx * ahead - camera.x);
                    VY[k] = (float) (PY[k] - camera.y);
                    VZ[k] = (float) (PZ[k] + gz * ahead - camera.z);
                    VU[k] = (float) (flat ? PX[k] - baseX : ((PX[k] - baseX) * hx + (PZ[k] - baseZ) * hz) / size);
                    VV[k] = (float) (flat ? PZ[k] - baseZ : PY[k] - baseY);
                    VC[k] = rough;
                    VL[k] = light;
                }
                for (int k = 1; k + 1 < n; k++) {
                    vertex(out, 0);
                    vertex(out, k);
                    vertex(out, k + 1);
                }
            }
            pack = kept;
        }
    }

    private final double[] HX = new double[12], HY = new double[12], HZ = new double[12];

    /** Si por ese hueco ya se ve entrar el chorro: entonces no hay pared de agua, que es el propio chorro el que sale de ella. */
    private boolean pouring(ClientShip ship, int o) {
        HullLayout l = ship.layout;
        for (int dir = -1; dir < 2; dir += 2) {
            if (pouring.contains(Stream.key(new WaterPayload.Jet(l.px[o], l.py[o], l.pz[o], 0, 0, 0, l.axis[o], (byte) dir, 0, 0, 0, 0, 0, false)))) return true;
        }
        return false;
    }

    private static final double PANES = 28;

    /** El agua que hay al otro lado de una reja, una trampilla con huecos o un cristal: desde fuera se ve la de la sala, y desde dentro, el mar. */
    private void buildPanes(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        java.util.Arrays.fill(VNY, 0);
        HullLayout l = ship.layout;
        int size = HullLayout.BRICK, layer = l.nx * l.nz;
        ship.panes.begin(l);
        pose.transformPositionInverse(TMP2.set(camera.x, camera.y, camera.z)).sub(l.ox, l.oy, l.oz);
        double ex = TMP2.x, ey = TMP2.y, ez = TMP2.z, baseX = Math.floor(camera.x / 256) * 256, baseY = Math.floor(camera.y / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        int x0 = Math.max(0, (int) (ex - PANES) / size), y0 = Math.max(0, (int) (ey - PANES) / size), z0 = Math.max(0, (int) (ez - PANES) / size);
        int x1 = Math.min((l.nx - 1) / size, (int) Math.floor((ex + PANES) / size)), y1 = Math.min((l.ny - 1) / size, (int) Math.floor((ey + PANES) / size)), z1 = Math.min((l.nz - 1) / size, (int) Math.floor((ez + PANES) / size));
        for (int by = y0; by <= y1; by++) for (int bz = z0; bz <= z1; bz++) for (int bx = x0; bx <= x1; bx++) {
            int[] list = ship.panes.of(mc.level, bx, by, bz);
            if (list == null) continue;
            for (int q = 0; q < list.length; q += 3) {
                int i = list[q], side = list[q + 1] & 7, r = list[q + 2], y = i / layer, z = i % layer / l.nx, x = i % l.nx, axis = side >> 1, sign = (side & 1) == 0 ? -1 : 1;
                boolean sea = (list[q + 1] & 8) != 0;
                double face = (axis == 0 ? x : axis == 1 ? y : z) + (sign > 0 ? 1 : 0), eye = axis == 0 ? ex : axis == 1 ? ey : ez;
                boolean outside = (eye - face) * sign > 0;
                double here = ship.running.surfaceAt(r, x + 0.5, y + 0.5, z + 0.5);
                if (Double.isNaN(here)) here = ship.surface(r);
                double low, high;
                if (outside) {
                    // Desde fuera de la sala: su agua, pegada a la reja por dentro.
                    if (here < -1e8) continue;
                    low = -1e9;
                    high = here;
                    face -= 0.004 * sign;
                } else {
                    // Desde dentro, por encima del agua que haya: el mar al otro lado del cristal.
                    if (!sea || ship.sea < -1e8 || (eye - face) * -sign > PANES) continue;
                    low = here;
                    high = ship.sea;
                    face += 1.002 * sign;
                    if (high - low < 0.02) continue;
                }
                double cx = axis == 0 ? face : x + 0.5, cy = axis == 1 ? face : y + 0.5, cz = axis == 2 ? face : z + 0.5;
                if ((cx - ex) * (cx - ex) + (cy - ey) * (cy - ey) + (cz - ez) * (cz - ez) > PANES * PANES) continue;
                corners(ship, pose, axis, cx, cy, cz, axis == 0 ? 0 : 0.5, axis == 1 ? 0 : 0.5, axis == 2 ? 0 : 0.5);
                int n = level(4, high, -1);
                if (n >= 3 && low > -1e8) n = level(n, low, 1);
                if (n < 3) continue;
                pose.orientation().transform(TMP2.set(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
                boolean flat = Math.abs(TMP2.y) > 0.6;
                double hx = -TMP2.z, hz = TMP2.x, long_ = Math.max(1e-6, Math.hypot(hx, hz));
                int light = light(mc, body, l, x + 0.5, y + 0.2, z + 0.5);
                for (int k = 0; k < n; k++) {
                    VX[k] = (float) (PX[k] - camera.x);
                    VY[k] = (float) (PY[k] - camera.y);
                    VZ[k] = (float) (PZ[k] - camera.z);
                    VU[k] = (float) (flat ? PX[k] - baseX : ((PX[k] - baseX) * hx + (PZ[k] - baseZ) * hz) / long_);
                    VV[k] = (float) (flat ? PZ[k] - baseZ : PY[k] - baseY);
                    VC[k] = STILL;
                    VL[k] = light;
                }
                for (int k = 1; k + 1 < n; k++) {
                    vertex(out, 0);
                    vertex(out, k);
                    vertex(out, k + 1);
                }
            }
        }
    }

    private final double[] UNDER = new double[12], UNDER2 = new double[12];

    /**
     * Donde el mar y el agua de cubierta se juntan por una boca tumbada, el mar se corta un pelo antes y el agua de dentro empieza un pelo despues:
     * con el barco poco inclinado, ese pelo es una raya de cubierta seca de medio bloque. Se cosen las dos orillas.
     */
    private boolean seam(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, int o) {
        HullLayout l = ship.layout;
        int axis = l.axis[o], room = l.oa[o] + l.ob[o];
        if (ship.sea < -1e8 || ship.sim.water[room] < 0.02) return false;
        pose.orientation().transform(TMP2.set(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
        double rise = SPREAD * Math.abs(TMP2.y), shore = ship.sea - rise;
        if (rise < 0.3 * SPREAD) return false;
        pose.transformPosition(TMP.set(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
        double reach = l.ex[o] + l.ey[o] + l.ez[o];
        if (TMP.y + reach < shore || TMP.distanceSquared(camera.x, camera.y, camera.z) > 96 * 96) return false;
        double beside = ship.running.surfaceBeside(room, o);
        boolean running = !Double.isNaN(beside);
        if (!running) ship.sim.plane(room, PLANE);
        int n = corners(ship, pose, axis, l.px[o], l.py[o], l.pz[o], l.ex[o], l.ey[o], l.ez[o]);
        for (int k = 0; k < n; k++) {
            if (running) {
                UNDER[k] = beside - PY[k];
                continue;
            }
            pose.transformPositionInverse(TMP.set(PX[k], PY[k], PZ[k]));
            UNDER[k] = PLANE[3] - PLANE[0] * (TMP.x - l.ox) - PLANE[1] * (TMP.y - l.oy) - PLANE[2] * (TMP.z - l.oz);
        }
        n = cut(cut(n, shore, true), 0, false);
        if (n < 3) return false;
        double tall = 0, baseX = Math.floor(camera.x / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        for (int k = 0; k < n; k++) tall = Math.max(tall, PY[k] - ship.sea);
        int color = (int) (255 * Math.min(0.6, tall < 0.15 ? 0 : tall * 0.5)) << 24 | STILL;
        for (int k = 0; k < n; k++) {
            double under = Math.max(0, UNDER[k]), over = Math.max(0, PY[k] - shore), y = PY[k] + rise * (under + over < 1e-6 ? 0.5 : under / (under + over));
            pose.transformPositionInverse(TMP.set(PX[k], y, PZ[k]));
            VX[k] = (float) (PX[k] - camera.x);
            VY[k] = (float) (y - camera.y);
            VZ[k] = (float) (PZ[k] - camera.z);
            VU[k] = (float) (PX[k] - baseX);
            VV[k] = (float) (PZ[k] - baseZ);
            VC[k] = color;
            VL[k] = light(mc, body, l, TMP.x - l.ox, TMP.y - l.oy, TMP.z - l.oz);
        }
        for (int k = 1; k + 1 < n; k++) {
            vertex(out, 0);
            vertex(out, k);
            vertex(out, k + 1);
        }
        return true;
    }

    /** Se queda con lo que este por encima de una altura, o por debajo del agua de la sala. */
    private int cut(int count, double limit, boolean height) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            int j = i + 1 == count ? 0 : i + 1;
            double di = height ? PY[i] - limit : UNDER[i], dj = height ? PY[j] - limit : UNDER[j];
            if (di >= 0) {
                QX[n] = PX[i];
                QY[n] = PY[i];
                QZ[n] = PZ[i];
                UNDER2[n++] = UNDER[i];
            }
            if (di >= 0 != dj >= 0) {
                double t = di / (di - dj);
                QX[n] = PX[i] + (PX[j] - PX[i]) * t;
                QY[n] = PY[i] + (PY[j] - PY[i]) * t;
                QZ[n] = PZ[i] + (PZ[j] - PZ[i]) * t;
                UNDER2[n++] = UNDER[i] + (UNDER[j] - UNDER[i]) * t;
            }
        }
        System.arraycopy(QX, 0, PX, 0, n);
        System.arraycopy(QY, 0, PY, 0, n);
        System.arraycopy(QZ, 0, PZ, 0, n);
        System.arraycopy(UNDER2, 0, UNDER, 0, n);
        return n;
    }

    /** Las cuatro esquinas de un hueco, en el mundo. */
    int corners(ClientShip ship, Pose3dc pose, int axis, double px, double py, double pz, double ex, double ey, double ez) {
        HullLayout l = ship.layout;
        for (int c = 0; c < 4; c++) {
            double s = c == 0 || c == 3 ? -1 : 1, t = c < 2 ? -1 : 1;
            double x = px + (axis == 0 ? 0 : s * ex), y = py + (axis == 1 ? 0 : axis == 0 ? s * ey : t * ey), z = pz + (axis == 2 ? 0 : t * ez);
            pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
            PX[c] = TMP.x;
            PY[c] = TMP.y;
            PZ[c] = TMP.z;
        }
        return 4;
    }

    /** Recorta el poligono por una altura; sign 1 conserva lo de encima y -1 lo de debajo. */
    int level(int count, double limit, int sign) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            int j = i + 1 == count ? 0 : i + 1;
            double di = (PY[i] - limit) * sign, dj = (PY[j] - limit) * sign;
            if (di >= 0) {
                QX[n] = PX[i];
                QY[n] = PY[i];
                QZ[n++] = PZ[i];
            }
            if (di >= 0 != dj >= 0) {
                double t = di / (di - dj);
                QX[n] = PX[i] + (PX[j] - PX[i]) * t;
                QY[n] = PY[i] + (PY[j] - PY[i]) * t;
                QZ[n++] = PZ[i] + (PZ[j] - PZ[i]) * t;
            }
        }
        System.arraycopy(QX, 0, PX, 0, n);
        System.arraycopy(QY, 0, PY, 0, n);
        System.arraycopy(QZ, 0, PZ, 0, n);
        return n;
    }

    /** Un grupo entero rodeado de grupos enteros se dibuja de una pieza: no toca ninguna pared. */
    private boolean isOpenWater(ClientShip s, int r, int x, int y, int z) {
        return s.fullBricks.contains(ClientShip.brickKey(r, x, y, z))
                && s.fullBricks.contains(ClientShip.brickKey(r, x - 1, y, z)) && s.fullBricks.contains(ClientShip.brickKey(r, x + 1, y, z))
                && s.fullBricks.contains(ClientShip.brickKey(r, x, y, z - 1)) && s.fullBricks.contains(ClientShip.brickKey(r, x, y, z + 1));
    }

    private final float[] VX = new float[16], VY = new float[16], VZ = new float[16], VNX = new float[16], VNY = new float[16], VNZ = new float[16], VU = new float[16], VV = new float[16];
    private final int[] VC = new int[16], VL = new int[16];

    WaterMesh() {
        LIGHT.defaultReturnValue(-1);
        level();
    }

    private void fan(BufferBuilder out, Minecraft mc, ClientSubLevel body, Pose3dc pose, HullLayout l, Vec3 camera, float churn,
                            int n, int cell, int cx, int cy, int cz) {
        double baseX = Math.floor(camera.x / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        for (int k = 0; k < n; k++) {
            double x = CLIP.x[k], y = CLIP.y[k], z = CLIP.z[k];
            pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
            VX[k] = (float) (TMP.x - camera.x);
            VY[k] = (float) (TMP.y - camera.y);
            VZ[k] = (float) (TMP.z - camera.z);
            VU[k] = (float) (TMP.x - baseX) + oil;
            VV[k] = (float) (TMP.z - baseZ);
            float foam = churn * 0.24f;
            if (cell >= 0) foam = Math.max(foam, 0.24f * edge(l, cell, x - cx, z - cz) + churn * 0.24f);
            VC[k] = (int) (Math.min(1, foam) * 255) << 24 | STILL;
            VL[k] = light(mc, body, l, x, y, z);
        }
        for (int k = 1; k + 1 < n; k++) {
            vertex(out, 0);
            vertex(out, k);
            vertex(out, k + 1);
        }
    }

    private void vertex(BufferBuilder out, int k) {
        out.addVertex(VX[k], VY[k], VZ[k]).setColor(VC[k]).setUv(VU[k], VV[k]).setLight(VL[k]).setNormal(VNX[k], VNY[k], VNZ[k]);
        if (pack != null) gather(k);
    }

    /** Espuma junto a las paredes: 1 en el borde de la celda que toca un bloque. */
    private float edge(HullLayout l, int i, double fx, double fz) {
        double e = 0;
        if (l.labels[i - 1] == 0) e = Math.max(e, 1 - fx);
        if (l.labels[i + 1] == 0) e = Math.max(e, fx);
        if (l.labels[i - l.nx] == 0) e = Math.max(e, 1 - fz);
        if (l.labels[i + l.nx] == 0) e = Math.max(e, fz);
        return (float) e;
    }

    int light(Minecraft mc, ClientSubLevel body, HullLayout l, double x, double y, double z) {
        int bx = l.ox + (int) Math.floor(x), by = l.oy + (int) Math.floor(y + 0.3), bz = l.oz + (int) Math.floor(z);
        long key = BlockPos.asLong(bx, by, bz);
        int light = LIGHT.get(key);
        if (light == -1) {
            BlockPos pos = new BlockPos(bx, by, bz);
            // Dentro de una pared no hay luz: se toma la de la celda libre mas cercana.
            for (int k = 0; k < 4 && l.roomAtBlock(pos.getX(), pos.getY(), pos.getZ()) == 0; k++) {
                pos = new BlockPos(bx - (k & 1), by, bz - (k >> 1));
            }
            light = body.scaleLightColor(LevelRenderer.getLightColor(mc.level, pos));
            LIGHT.put(key, light);
        }
        return light;
    }

    private static int pack(float a, float r, float g, float b) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }
}
