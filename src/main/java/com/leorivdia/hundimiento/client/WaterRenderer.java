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

import java.util.ArrayList;
import java.util.List;

/** Dibuja el agua embarcada, con su superficie siempre horizontal, y los chorros que entran por los huecos. */
public final class WaterRenderer {
    static @Nullable ShaderInstance waterShader, jetShader, smokeShader;

    private static final ByteBufferBuilder WATER_BYTES = new ByteBufferBuilder(1 << 20), JET_BYTES = new ByteBufferBuilder(1 << 16), SMOKE_BYTES = new ByteBufferBuilder(1 << 12), SECTION_BYTES = new ByteBufferBuilder(1 << 16);
    private static @Nullable VertexBuffer jetBuffer, smokeBuffer;
    private static final PlaneClip CLIP = new PlaneClip();
    private static final Long2IntOpenHashMap LIGHT = new Long2IntOpenHashMap();
    private static final Vector3d TMP = new Vector3d(), TMP2 = new Vector3d();
    private static final double[] PLANE = new double[4];
    private static long lastFrame;

    static {
        LIGHT.defaultReturnValue(-1);
    }

    private WaterRenderer() {
    }

    /** Si quedan cascadas por dibujar en este fotograma, y la altura del mar vista desde la camara. */
    private static boolean above;
    private static float seaLine;

    /**
     * Las cascadas se dibujan en dos veces: antes del agua del mundo, lo que queda por debajo del mar, para que el mar lo tape; y despues, lo que asoma,
     * para que el mar se siga viendo a traves. side es -1, 1 o 0 para dibujarlo todo.
     */
    private static void split(int side) {
        if (jetShader != null) jetShader.safeGetUniform("SeaSplit").set(seaLine, (float) (seaLine < 0 ? side : side > 0 ? 0 : 2));
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) shaded();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS && above) {
            above = false;
            split(1);
            Shaders.own(() -> draw(null, jetBuffer, jetShader, event.getModelViewMatrix(), event, event.getCamera().getPosition()));
        }
        // Antes del agua del mundo: asi los cristales del barco se dibujan encima del agua que tienen detras.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        long now = System.nanoTime();
        float seconds = Math.min(0.25f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        if (ClientShips.all().isEmpty()) {
            SeaMask.disable();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        int range = Config.DISTANCIA.get();
        List<SeaMask.Entry> masks = new ArrayList<>();
        boolean cameraInside = false, diving = mc.level.getFluidState(event.getCamera().getBlockPosition()).is(FluidTags.WATER);
        BufferBuilder section = new BufferBuilder(SECTION_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        List<Shot> shots = new ArrayList<>();
        BufferBuilder jets = new BufferBuilder(JET_BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        BufferBuilder smoke = null;
        if (now - lit > 700_000_000L) {
            lit = now;
            LIGHT.clear();
        }
        boolean shaded = Shaders.on();
        pack = null;
        have = 0;
        if (shaded) {
            still = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(ResourceLocation.withDefaultNamespace("block/water_still"));
            packTint = 0xFF000000 | BiomeColors.getAverageWaterColor(mc.level, BlockPos.containing(camera));
        }

        for (ClientShip ship : ClientShips.all()) {
            if (ship.layout == null || ship.layout.roomCount == 0) continue;
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            ship.animate(seconds);
            Pose3dc pose = body.renderPose(partial);
            ship.updatePose(pose);
            BoundingBox3dc b = body.boundingBox();
            AABB box = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).inflate(2);
            if (box.distanceToSqr(camera) > (double) range * range) continue;
            boolean aboard = ship.aboardNow(box.contains(camera), body, pose, camera, now);
            cameraInside |= aboard;
            if (!event.getFrustum().isVisible(box)) continue;
            if (!ship.mask.isEmpty()) {
                masks.add(new SeaMask.Entry(ship.mask, shipMatrix(event.getModelViewMatrix(), pose, ship.layout, camera)));
                buildSection(section, ship, pose, camera);
            }
            // Bajo el mar todo es agua: sus chorros y sus salas a medio llenar solo se ven desde dentro de una bolsa de aire.
            ship.watched = aboard || !diving && !ship.drowned(b);
            if (!ship.watched) continue;
            if (Config.SUPERFICIE.get()) {
                if (ship.film.stale(now, aboard, ship.version, shaded)) {
                    BufferBuilder water = new BufferBuilder(WATER_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
                    have = 0;
                    if (shaded) Shaders.asWater(pack = new BufferBuilder(PACK_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.BLOCK));
                    buildSurfaces(water, mc, ship, body, pose, camera, range);
                    for (RoomWater.Pool pool : ship.running.all()) buildPool(water, mc, ship, body, pose, camera, pool, partial, range);
                    buildWalls(water, mc, ship, body, pose, camera);
                    if (!diving) buildPanes(water, mc, ship, body, pose, camera);
                    ship.film.keep(water.build(), pack == null ? null : pack.build(), pose, camera, now, ship.version, shaded);
                    pack = null;
                }
                if (ship.film.any) shots.add(new Shot(ship.film, ship.film.follow(event.getModelViewMatrix(), pose, camera)));
            }
            if (Config.CHORROS.get()) buildJets(jets, ship, body, pose, camera, seconds);
            if (ship.smoke.length > 0) {
                if (smoke == null) smoke = new BufferBuilder(SMOKE_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
                buildSmoke(smoke, mc, ship, body, pose, camera);
            }
        }

        SeaMask.render(masks, cameraInside, section.build(), event.getModelViewMatrix(), event.getProjectionMatrix());
        MeshData falling = jets.build(), fumes = smoke == null ? null : smoke.build();
        above = falling != null;
        if (!shaded) {
            finish(shots, falling, fumes, event, camera);
            return;
        }
        // Con shaders se dibuja un poco mas tarde, cuando el paquete ya ha terminado con lo opaco: el agua, como si fuera del mar, y encima lo nuestro.
        later = () -> {
            // Primero el agua del paquete, que borra lo que haya debajo para poner su refraccion, y encima la espuma y el aceite.
            for (Shot shot : shots) if (shot.film.packed) drawPacked(shot.film.pack, shot.view, event);
            if (waterShader != null) waterShader.safeGetUniform("Veil").set(1f);
            Shaders.own(() -> {
                for (Shot shot : shots) draw(null, shot.film.water, waterShader, shot.view, event, camera);
            });
            if (waterShader != null) waterShader.safeGetUniform("Veil").set(0f);
            Shaders.own(() -> finish(List.of(), falling, fumes, event, camera));
        };
    }

    private static @Nullable Runnable later;
    private static final ByteBufferBuilder PACK_BYTES = new ByteBufferBuilder(1 << 16);
    /** Con un paquete de shaders, la misma agua otra vez, para que la dibuje el. */
    private static @Nullable BufferBuilder pack;
    private static TextureAtlasSprite still;
    private static int packTint, have;
    private static final int[] TRIANGLE = new int[3];

    /** Lo llama el juego justo antes de dibujar el agua del mundo. */
    public static void shaded() {
        Runnable work = later;
        later = null;
        if (work != null && !Shaders.shadows()) work.run();
    }

    private static long lit;

    /** El agua de un barco lista para dibujar, y desde donde se ve. */
    private record Shot(Film film, Matrix4f view) {
    }

    /**
     * El agua de un barco, ya cargada en la tarjeta. En uno enorme a medio hundir son decenas de miles de caras: rehacerla en cada fotograma se comia el juego. Se rehace cada
     * pocas centesimas, tanto mas espaciado cuanto mas cuesta, y entre medias se mueve con el barco.
     */
    static final class Film {
        private @Nullable VertexBuffer water, pack;
        private final Vector3d eye = new Vector3d(), at = new Vector3d();
        private final org.joml.Quaterniond turn = new org.joml.Quaterniond();
        private long built, cost;
        private int version = -1;
        private boolean shaded, packed;
        boolean any;

        boolean stale(long now, boolean aboard, int version, boolean shaded) {
            started = now;
            long wait = aboard ? Math.min(60_000_000L, 4 * cost) : Math.min(220_000_000L, 14 * cost);
            return version != this.version || shaded != this.shaded || now - built >= wait;
        }

        private long started;

        void keep(@Nullable MeshData mesh, @Nullable MeshData packedMesh, Pose3dc pose, Vec3 camera, long now, int version, boolean shaded) {
            any = mesh != null;
            packed = packedMesh != null;
            water = load(water, mesh);
            pack = load(pack, packedMesh);
            VertexBuffer.unbind();
            eye.set(camera.x, camera.y, camera.z);
            at.set(pose.position());
            turn.set(pose.orientation());
            built = now;
            cost = System.nanoTime() - started;
            this.version = version;
            this.shaded = shaded;
        }

        private static @Nullable VertexBuffer load(@Nullable VertexBuffer buffer, @Nullable MeshData mesh) {
            if (mesh == null) return buffer;
            if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            buffer.bind();
            buffer.upload(mesh);
            return buffer;
        }

        /** Lo que se han movido el barco y la camara desde que se hizo. */
        Matrix4f follow(Matrix4f view, Pose3dc pose, Vec3 camera) {
            org.joml.Quaterniond spin = new org.joml.Quaterniond(pose.orientation()).mul(new org.joml.Quaterniond(turn).conjugate());
            Vector3d shift = spin.transform(new Vector3d(eye).sub(at)).add(pose.position()).sub(camera.x, camera.y, camera.z);
            return new Matrix4f(view).translate((float) shift.x, (float) shift.y, (float) shift.z).rotate(new Quaternionf(spin));
        }

        void close() {
            if (water != null) water.close();
            if (pack != null) pack.close();
            water = pack = null;
            any = packed = false;
            version = -1;
        }
    }

    private static void drawPacked(VertexBuffer buffer, Matrix4f view, RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getRendertypeTranslucentShader);
        buffer.bind();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        buffer.drawWithShader(view, event.getProjectionMatrix(), RenderSystem.getShader());
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
    }

    /** Un vertice mas para el paquete de shaders. De cada tres sale un triangulo, con su direccion y con el dibujo del agua del juego. */
    private static void gather(int k) {
        TRIANGLE[have++] = k;
        if (have < 3) return;
        have = 0;
        int a = TRIANGLE[0], b = TRIANGLE[1], c = TRIANGLE[2];
        float ax = VX[b] - VX[a], ay = VY[b] - VY[a], az = VZ[b] - VZ[a], bx = VX[c] - VX[a], by = VY[c] - VY[a], bz = VZ[c] - VZ[a];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, size = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (size < 1e-7f) return;
        // Mirando siempre hacia quien la ve.
        if (nx * VX[a] + ny * VY[a] + nz * VZ[a] > 0) size = -size;
        float u0 = Math.min(VU[a], Math.min(VU[b], VU[c])), v0 = Math.min(VV[a], Math.min(VV[b], VV[c])), wide = Math.max(VU[a], Math.max(VU[b], VU[c])) - u0, tall = Math.max(VV[a], Math.max(VV[b], VV[c])) - v0;
        float fu = u0 - (float) Math.floor(u0), fv = v0 - (float) Math.floor(v0), su = fu + wide <= 1 ? 1 : 0, sv = fv + tall <= 1 ? 1 : 0;
        for (int i : TRIANGLE) {
            float u = su == 1 ? VU[i] - u0 + fu : (VU[i] - u0) / Math.max(1, wide), v = sv == 1 ? VV[i] - v0 + fv : (VV[i] - v0) / Math.max(1, tall);
            // En el opaco va lo hondo que es ahi: en la orilla, donde la lamina acaba, se funde con el suelo.
            pack.addVertex(VX[i], VY[i], VZ[i]).setColor(packTint & 0xFFFFFF | Math.max(3, VC[i] & 255) << 24).setUv(still.getU(u), still.getV(v)).setLight(VL[i]).setNormal(nx / size, ny / size, nz / size);
        }
    }

    private static void finish(List<Shot> pools, @Nullable MeshData falling, @Nullable MeshData fumes, RenderLevelStageEvent event, Vec3 camera) {
        for (Shot shot : pools) draw(null, shot.film.water, waterShader, shot.view, event, camera);
        if (falling != null) {
            double line = -1e9;
            for (ClientShip ship : ClientShips.all()) line = Math.max(line, ship.sea);
            seaLine = (float) Math.max(-1e6, line - camera.y);
            split(-1);
            jetBuffer = draw(falling, jetBuffer, jetShader, event.getModelViewMatrix(), event, camera);
        }
        if (fumes != null) smokeBuffer = draw(fumes, smokeBuffer, smokeShader, event.getModelViewMatrix(), event, camera);
    }

    private static Matrix4f shipMatrix(Matrix4f view, Pose3dc pose, HullLayout l, Vec3 camera) {
        var p = pose.position();
        var c = pose.rotationPoint();
        return new Matrix4f(view)
                .translate((float) (p.x() - camera.x), (float) (p.y() - camera.y), (float) (p.z() - camera.z))
                .rotate(new Quaternionf(pose.orientation()))
                .translate((float) (l.ox - c.x()), (float) (l.oy - c.y()), (float) (l.oz - c.z()));
    }

    private static @Nullable VertexBuffer draw(@Nullable MeshData mesh, @Nullable VertexBuffer buffer, @Nullable ShaderInstance shader,
                                               Matrix4f view, RenderLevelStageEvent event, Vec3 camera) {
        // Sin malla nueva se repite la que ya esta cargada.
        if (mesh == null && (shader == smokeShader || buffer == null)) return buffer;
        if (shader == null) {
            if (mesh != null) mesh.close();
            return buffer;
        }
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        // El humo y el agua que cae no tapan lo que se dibuja despues.
        RenderSystem.depthMask(shader == waterShader && !Shaders.isOwn());
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShader(() -> shader);
        TextureAtlasSprite sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                .apply(ResourceLocation.withDefaultNamespace(shader == jetShader ? "block/water_flow" : "block/water_still"));
        int tint = BiomeColors.getAverageWaterColor(mc.level, BlockPos.containing(camera));
        shader.safeGetUniform("WaterTint").set((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f);
        shader.safeGetUniform("SpriteRect").set(sprite.getU0(), sprite.getV0(), sprite.getU1() - sprite.getU0(), sprite.getV1() - sprite.getV0());
        // Segundos con periodo largo, para que las ondas no salten.
        shader.safeGetUniform("Seconds").set((float) (System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0));
        Vec3 sky = mc.level.getSkyColor(camera, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        shader.safeGetUniform("SkyTint").set((float) sky.x, (float) sky.y, (float) sky.z);
        buffer.bind();
        if (mesh != null) buffer.upload(mesh);
        // Una lamina pegada a la cara de un bloque gana siempre: si no, las dos se pelean por el mismo sitio y parpadea.
        boolean flush = shader == waterShader;
        if (flush) {
            RenderSystem.enablePolygonOffset();
            RenderSystem.polygonOffset(-1, -6);
        }
        buffer.drawWithShader(view, event.getProjectionMatrix(), shader);
        if (flush) {
            RenderSystem.polygonOffset(0, 0);
            RenderSystem.disablePolygonOffset();
        }
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
        return buffer;
    }

    /** Las cajas de las salas se agrandan un poco, hacia dentro de las paredes y del suelo, para que no quede ni una raya de mar en las juntas. */
    private static final double SPREAD = 0.04;

    /** Donde cortaria el mar las salas del barco: ahi dentro no se dibuja. */
    private static void buildSection(BufferBuilder out, ClientShip ship, Pose3dc pose, Vec3 camera) {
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

    private static void buildSurfaces(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, int range) {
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
    private static float oil;
    private static final double SWIFT = 16;

    private static int current(double foam, double vx, double vz, double deep) {
        return channel((float) foam) << 24 | (int) Math.round(Math.max(0, Math.min(255, 128 + vx / SWIFT * 256))) << 16 | (int) Math.round(Math.max(0, Math.min(255, 128 + vz / SWIFT * 256))) << 8 | channel((float) (deep / 0.5));
    }

    private static final Surface SURFACE = new Surface();

    /**
     * El agua que corre por las salas. La forma la da Surface: una sola pieza, sin rendijas, plana donde se remansa y pegada al suelo donde es una lamina, con
     * una cortina donde salta un escalon.
     */
    private static void buildPool(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, RoomWater.Pool pool, float partial, int range) {
        Fluid f = pool.fluid;
        HullLayout l = ship.layout;
        double baseX = Math.floor(camera.x / 256) * 256, baseY = Math.floor(camera.y / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        boolean some = false;
        for (boolean b : ship.flush) some |= b;
        boolean any = some;
        SURFACE.build(f, partial, pool.churn, (i, n, points, curtain) -> {
            if (!curtain && (f.sea != null && f.sea[i] || any && level(ship, f, i))) return;
            boolean near = false, oily = !curtain && ship.running.oily(f.room[i]);
            for (int k = 0; k < n; k++) {
                double[] p = points[k];
                double s = f.sense * p[2], x = f.axis == 0 ? s : p[0], y = f.axis == 1 ? s : p[1], z = f.axis == 0 ? p[0] : f.axis == 1 ? p[1] : s;
                pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
                VX[k] = (float) (TMP.x - camera.x);
                VY[k] = (float) (TMP.y - camera.y);
                VZ[k] = (float) (TMP.z - camera.z);
                near |= VX[k] * VX[k] + VY[k] * VY[k] + VZ[k] * VZ[k] < (float) range * range;
                if (curtain) {
                    boolean side = Math.abs(points[0][0] - points[1][0]) > Math.abs(points[0][1] - points[1][1]);
                    VU[k] = (float) (side == (f.axis != 0) ? TMP.x - baseX : TMP.z - baseZ);
                    VV[k] = (float) (TMP.y - baseY);
                    VC[k] = channel((float) Math.min(1, p[4])) << 24 | STILL;
                } else {
                    VU[k] = (float) (TMP.x - baseX) + (oily ? OILY : 0);
                    VV[k] = (float) (TMP.z - baseZ);
                    pose.orientation().transform(f.axis == 0 ? TMP2.set(0, p[6], p[5]) : f.axis == 1 ? TMP2.set(p[5], 0, p[6]) : TMP2.set(p[5], p[6], 0));
                    VC[k] = current(Math.min(1, p[4]), TMP2.x, TMP2.z, p[3]);
                }
                VL[k] = light(mc, body, l, x, y, z);
            }
            if (!near) return;
            for (int k = 1; k + 1 < n; k++) {
                vertex(out, 0);
                vertex(out, k);
                vertex(out, k + 1);
            }
        });
    }

    /** Si la superficie de ese tramo cae en una sala que ya esta a la altura del mar. */
    private static boolean level(ClientShip ship, Fluid f, int i) {
        int c = (int) Math.floor(f.sense * (f.floor[i] + Math.min(f.depth[i], f.cap[i]) - 0.05));
        HullLayout l = ship.layout;
        int r = l.roomAtBlock(l.ox + (f.axis == 0 ? c : f.u[i]), l.oy + (f.axis == 1 ? c : f.v[i]), l.oz + (f.axis == 0 ? f.u[i] : f.axis == 1 ? f.v[i] : c));
        return ship.flush[r];
    }

    /** Capas de humo colgadas del techo de cada sala: cuanto mas espeso, mas bajan. */
    private static void buildSmoke(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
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

    private static void sheet(BufferBuilder out, Minecraft mc, ClientSubLevel body, Pose3dc pose, HullLayout l, Vec3 camera, int color, int n) {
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

    static final double[] PX = new double[12], PY = new double[12], PZ = new double[12], QX = new double[12], QY = new double[12], QZ = new double[12];

    /**
     * La cara vertical del agua: donde dos salas tienen el agua a distinta altura, o el mar esta mas alto que la sala, se ve la pared
     * de agua que cae por el hueco. Sin ella se veria el suelo seco de la sala de al lado con el agua flotando encima.
     */
    private static void buildWalls(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        HullLayout l = ship.layout;
        for (int o = 0; o < l.openingCount; o++) {
            // Entre dos salas que comparten el agua en marcha no hay pared que valga: se la ve pasar.
            if (l.crack[o] || ship.running.joined(l.oa[o], l.ob[o])) continue;
            if ((l.oa[o] == 0 || l.ob[o] == 0) && seam(out, mc, ship, body, pose, camera, o)) continue;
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
            int rough = (int) (255 * Math.min(1, 0.25 + 0.25 * Math.min(3, high - low))) << 24 | STILL;
            double baseX = Math.floor(camera.x / 256) * 256, baseY = Math.floor(camera.y / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
            for (int k = 0; k < n; k++) {
                VX[k] = (float) (PX[k] - camera.x);
                VY[k] = (float) (PY[k] - camera.y);
                VZ[k] = (float) (PZ[k] - camera.z);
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
    }

    private static final double PANES = 28;

    /** El agua que hay al otro lado de una reja, una trampilla con huecos o un cristal: desde fuera se ve la de la sala, y desde dentro, el mar. */
    private static void buildPanes(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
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

    private static final double[] UNDER = new double[12], UNDER2 = new double[12];

    /**
     * Donde el mar y el agua de cubierta se juntan por una boca tumbada, el mar se corta un pelo antes y el agua de dentro empieza un pelo despues:
     * con el barco poco inclinado, ese pelo es una raya de cubierta seca de medio bloque. Se cosen las dos orillas.
     */
    private static boolean seam(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, int o) {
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
    private static int cut(int count, double limit, boolean height) {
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
    static int corners(ClientShip ship, Pose3dc pose, int axis, double px, double py, double pz, double ex, double ey, double ez) {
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
    static int level(int count, double limit, int sign) {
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
    private static boolean isOpenWater(ClientShip s, int r, int x, int y, int z) {
        return s.fullBricks.contains(ClientShip.brickKey(r, x, y, z))
                && s.fullBricks.contains(ClientShip.brickKey(r, x - 1, y, z)) && s.fullBricks.contains(ClientShip.brickKey(r, x + 1, y, z))
                && s.fullBricks.contains(ClientShip.brickKey(r, x, y, z - 1)) && s.fullBricks.contains(ClientShip.brickKey(r, x, y, z + 1));
    }

    private static final float[] VX = new float[16], VY = new float[16], VZ = new float[16], VU = new float[16], VV = new float[16];
    private static final int[] VC = new int[16], VL = new int[16];

    private static void fan(BufferBuilder out, Minecraft mc, ClientSubLevel body, Pose3dc pose, HullLayout l, Vec3 camera, float churn,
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

    private static void vertex(BufferBuilder out, int k) {
        out.addVertex(VX[k], VY[k], VZ[k]).setColor(VC[k]).setUv(VU[k], VV[k]).setLight(VL[k]);
        if (pack != null) gather(k);
    }

    /** Espuma junto a las paredes: 1 en el borde de la celda que toca un bloque. */
    private static float edge(HullLayout l, int i, double fx, double fz) {
        double e = 0;
        if (l.labels[i - 1] == 0) e = Math.max(e, 1 - fx);
        if (l.labels[i + 1] == 0) e = Math.max(e, fx);
        if (l.labels[i - l.nx] == 0) e = Math.max(e, 1 - fz);
        if (l.labels[i + l.nx] == 0) e = Math.max(e, fz);
        return (float) e;
    }

    static int light(Minecraft mc, ClientSubLevel body, HullLayout l, double x, double y, double z) {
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

    // ---------------------------------------------------------------- chorros

    /** El agua que cae por los huecos: una cortina de varias columnas, con una cara por delante y otra por detras. */
    private static void buildJets(BufferBuilder out, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, float seconds) {
        HullLayout l = ship.layout;
        for (var it = ship.streams.values().iterator(); it.hasNext(); ) {
            Stream s = it.next();
            if (!s.settle(seconds)) {
                it.remove();
                continue;
            }
            pose.transformPosition(TMP.set(l.ox + s.jet.x(), l.oy + s.jet.y(), l.oz + s.jet.z()));
            double distance = Math.sqrt(TMP.distanceSquared(camera.x, camera.y, camera.z));
            if (distance > 96 || !s.trace(ship, pose, distance)) continue;
            // La luz se toma de la zona mas clara del recorrido: el hueco recien abierto puede no tenerla todavia.
            int light = LightTexture.pack(3, 0), middle = (s.columns + 1) / 2 * Stream.ROWS;
            for (int k = 0; k < s.rows; k += 5) {
                pose.transformPositionInverse(TMP2.set(s.x[middle + k], s.y[middle + k], s.z[middle + k]), TMP);
                int here = body.scaleLightColor(LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(TMP.x, TMP.y, TMP.z)));
                light = Math.max(light & 0xFFFF, here & 0xFFFF) | Math.max(light >>> 16, here >>> 16) << 16;
            }
            double thick = 0;
            for (int i = 0; i <= s.columns; i++) thick = Math.max(thick, s.half[i]);
            curtain(out, s, camera, 1, 0, light);
            if (thick > 0.05) curtain(out, s, camera, -1, 5.3f, light);
            if (thick > 0.1) {
                edge(out, s, camera, 0, light);
                edge(out, s, camera, s.columns, light);
            }
            foam(out, s, camera, light);
        }
    }

    private static final float[] RING = new float[8 * Stream.ROWS], NEXT = new float[8 * Stream.ROWS];

    /** Los puntos de una columna por una de sus caras: posicion, recorrido, ancho y velocidad. */
    private static void rail(float[] out, Stream s, int column, Vec3 camera, double face) {
        int base = column * Stream.ROWS;
        double along = 0, first = Math.max(0.8, s.speed), breadth = s.width * column / s.columns;
        for (int k = 0; k < s.rows; k++) {
            int at = base + k, a = base + Math.max(0, k - 1), b = base + Math.min(Math.max(1, s.last[column]), k + 1);
            if (b <= a) b = a + 1;
            double dx = s.x[b] - s.x[a], dy = s.y[b] - s.y[a], dz = s.z[b] - s.z[a], step = 0, fast = first;
            if (k > 0) {
                step = Math.sqrt((s.x[at] - s.x[at - 1]) * (s.x[at] - s.x[at - 1]) + (s.y[at] - s.y[at - 1]) * (s.y[at] - s.y[at - 1]) + (s.z[at] - s.z[at - 1]) * (s.z[at] - s.z[at - 1]));
                fast = step / Math.max(1e-3, s.time[k] - s.time[k - 1]);
            }
            along += step;
            // Perpendicular a la caida: al acelerar, la lamina adelgaza.
            TMP2.set(dx, dy, dz).cross(s.side);
            double size = TMP2.length(), h = size < 1e-6 ? 0 : face * s.half[column] * Math.pow(first / Math.max(first, fast), 0.5) / size;
            out[k * 8] = (float) (s.x[at] + TMP2.x * h - camera.x);
            out[k * 8 + 1] = (float) (s.y[at] + TMP2.y * h - camera.y);
            out[k * 8 + 2] = (float) (s.z[at] + TMP2.z * h - camera.z);
            out[k * 8 + 3] = (float) along;
            out[k * 8 + 4] = (float) breadth;
            out[k * 8 + 5] = (float) fast;
        }
    }

    private static void curtain(BufferBuilder out, Stream s, Vec3 camera, int face, float shift, int light) {
        rail(RING, s, 0, camera, face);
        for (int i = 0; i < s.columns; i++) {
            rail(NEXT, s, i + 1, camera, face);
            float apart = distance(RING, 0, NEXT, 0);
            for (int k = 0; k + 1 < s.rows && (k < s.last[i] || k < s.last[i + 1]); k++) {
                // Si una parte se queda en un escalon y la otra sigue cayendo, la cortina se rasga por ahi.
                if (distance(RING, k + 1, NEXT, k + 1) > 2.2f * apart + 0.6f) break;
                jetVertex(out, RING, k, s, shift, light);
                jetVertex(out, NEXT, k, s, shift, light);
                jetVertex(out, NEXT, k + 1, s, shift, light);
                jetVertex(out, RING, k + 1, s, shift, light);
            }
            System.arraycopy(NEXT, 0, RING, 0, s.rows * 8);
        }
    }

    /** El canto de un chorro grueso. */
    private static void edge(BufferBuilder out, Stream s, Vec3 camera, int column, int light) {
        rail(RING, s, column, camera, -1);
        rail(NEXT, s, column, camera, 1);
        float middle = (float) s.width / 2;
        for (int k = 0; k < s.rows; k++) {
            RING[k * 8 + 4] = middle - (float) s.half[column];
            NEXT[k * 8 + 4] = middle + (float) s.half[column];
        }
        for (int k = 0; k < s.last[column]; k++) {
            jetVertex(out, RING, k, s, 2.7f, light);
            jetVertex(out, NEXT, k, s, 2.7f, light);
            jetVertex(out, NEXT, k + 1, s, 2.7f, light);
            jetVertex(out, RING, k + 1, s, 2.7f, light);
        }
    }

    private static float distance(float[] a, int i, float[] b, int j) {
        float x = a[i * 8] - b[j * 8], y = a[i * 8 + 1] - b[j * 8 + 1], z = a[i * 8 + 2] - b[j * 8 + 2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static void jetVertex(BufferBuilder out, float[] rail, int k, Stream s, float shift, int light) {
        // Rojo, la velocidad; verde, el ancho de la cortina; azul, el tiempo de caida. El opaco del todo se reserva para la espuma.
        out.addVertex(rail[k * 8], rail[k * 8 + 1], rail[k * 8 + 2])
                .setColor(pack(s.strength * 0.95f, rail[k * 8 + 5] / 25, (float) Math.sqrt(s.width / 32), s.time[k] / 5)).setUv(rail[k * 8 + 4], rail[k * 8 + 3] + shift).setLight(light);
    }

    /** Espuma a lo largo de la linea en la que cae al agua: una franja que sigue la cortina, mas ancha cuanto mas fuerte y de mas alto cae. */
    private static void foam(BufferBuilder out, Stream s, Vec3 camera, int light) {
        float reach = (float) (Math.min(1.7, 0.25 + 0.4 * Math.sqrt(s.flow / Math.max(1, s.width / 2) * s.speed * 0.5)) * Math.min(1, s.strength * 1.5) * Math.min(1, s.drop / 0.7));
        if (reach < 0.2f) return;
        boolean point = s.width < 1.3;
        int color = pack(1, Math.min(1, s.speed / 12), reach / 10, point ? 0 : 1);
        float along = 0;
        for (int i = 0; i < s.columns; i++) {
            s.end(i, TMP);
            s.end(i + 1, TMP2);
            double gap = TMP.distance(TMP2);
            along += (float) gap;
            if (!s.wet[i] || !s.wet[i + 1] || !point && (gap < 1e-3 || gap > 5)) continue;
            double y0 = TMP.y, y1 = TMP2.y;
            if (s.jet.room() == 0) y0 = y1 = seaTop((TMP.x + TMP2.x) / 2, y0, (TMP.z + TMP2.z) / 2);
            float x0 = (float) (TMP.x - camera.x), z0 = (float) (TMP.z - camera.z), x1 = (float) (TMP2.x - camera.x), z1 = (float) (TMP2.z - camera.z);
            float h0 = (float) (y0 + 0.03 - camera.y), h1 = (float) (y1 + 0.03 - camera.y);
            if (point) {
                float cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
                for (int c = 0; c < 4; c++) {
                    float dx = c == 0 || c == 3 ? -reach : reach, dz = c < 2 ? -reach : reach;
                    out.addVertex(cx + dx, h0, cz + dz).setColor(color).setUv(dx, dz).setLight(light);
                }
                continue;
            }
            // De lado a lado de la linea de caida.
            float nx = (float) (-(z1 - z0) / gap) * reach, nz = (float) ((x1 - x0) / gap) * reach, a0 = along - (float) gap;
            out.addVertex(x0 - nx, h0, z0 - nz).setColor(color).setUv(a0, -reach).setLight(light);
            out.addVertex(x1 - nx, h1, z1 - nz).setColor(color).setUv(along, -reach).setLight(light);
            out.addVertex(x1 + nx, h1, z1 + nz).setColor(color).setUv(along, reach).setLight(light);
            out.addVertex(x0 + nx, h0, z0 + nz).setColor(color).setUv(a0, reach).setLight(light);
        }
    }

    /** El mar queda un poco por debajo del borde del bloque. */
    private static double seaTop(double x, double y, double z) {
        BlockPos at = BlockPos.containing(x, y, z);
        var world = Minecraft.getInstance().level;
        for (int k = 0; k < 3 && !world.getFluidState(at.above()).isEmpty(); k++) at = at.above();
        return at.getY() + world.getFluidState(at).getHeight(world, at);
    }

    private static int pack(float a, float r, float g, float b) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }
}
