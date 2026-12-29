package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.HullLayout;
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
    private static @Nullable VertexBuffer waterBuffer, jetBuffer, smokeBuffer;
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

    static void onRenderStage(RenderLevelStageEvent event) {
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
        BufferBuilder water = new BufferBuilder(WATER_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        BufferBuilder jets = new BufferBuilder(JET_BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        BufferBuilder smoke = null;
        LIGHT.clear();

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
            boolean aboard = box.contains(camera) && ship.roomAt(body, pose, camera.x, camera.y, camera.z, TMP) != 0;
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
                buildSurfaces(water, mc, ship, body, pose, camera, range);
                buildWalls(water, mc, ship, body, pose, camera);
            }
            if (Config.CHORROS.get()) buildJets(jets, ship, body, pose, camera);
            if (ship.smoke.length > 0) {
                if (smoke == null) smoke = new BufferBuilder(SMOKE_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
                buildSmoke(smoke, mc, ship, body, pose, camera);
            }
        }

        SeaMask.render(masks, cameraInside, section.build(), event.getModelViewMatrix(), event.getProjectionMatrix());
        waterBuffer = draw(water.build(), waterBuffer, waterShader, event, camera);
        jetBuffer = draw(jets.build(), jetBuffer, jetShader, event, camera);
        if (smoke != null) smokeBuffer = draw(smoke.build(), smokeBuffer, smokeShader, event, camera);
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
                                               RenderLevelStageEvent event, Vec3 camera) {
        if (mesh == null) return buffer;
        if (shader == null) {
            mesh.close();
            return buffer;
        }
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        // El humo no tapa lo que se dibuja despues.
        RenderSystem.depthMask(shader != smokeShader);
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
        buffer.upload(mesh);
        buffer.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), shader);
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
        for (int k = 0; k < ship.boxes.count * 6; k += 6) {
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
        int tint = BiomeColors.getAverageWaterColor(mc.level, BlockPos.containing(pose.position().x(), pose.position().y(), pose.position().z()));
        int size = HullLayout.BRICK;
        for (int r = 1; r <= l.roomCount; r++) {
            double water = ship.sim.water[r];
            if (water < 0.02 || water >= l.roomCells[r] * 0.999) continue;
            // Cada sala tiene su propia superficie: el agua suelta va y viene.
            ship.sim.plane(r, PLANE);
            double ux = PLANE[0], uy = PLANE[1], uz = PLANE[2], d = PLANE[3], reach = size * (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2, cellReach = (Math.abs(ux) + Math.abs(uy) + Math.abs(uz)) / 2;
            // Sobre un hueco no se sostiene una lamina de agua: se ve caer, no flotar.
            if (ship.floorless[r] && uy > 0.7 && d - ship.floor[r] * uy < 0.9) continue;
            float churn = Math.min(1, ship.turbulence[r] + 0.35f * (float) ship.sim.churn(r));
            for (int b = l.brickStart[r]; b < l.brickStart[r + 1]; b++) {
                int bx = (int) l.bx[b] / size, by = (int) l.by[b] / size, bz = (int) l.bz[b] / size;
                double cx = (bx + 0.5) * size, cy = (by + 0.5) * size, cz = (bz + 0.5) * size;
                if (Math.abs(ux * cx + uy * cy + uz * cz - d) > reach) continue;
                pose.transformPosition(TMP.set(l.ox + cx, l.oy + cy, l.oz + cz));
                if (TMP.distanceSquared(camera.x, camera.y, camera.z) > (double) range * range) continue;
                if (isOpenWater(ship, r, bx, by, bz)) {
                    int n = CLIP.clip(ux, uy, uz, d, bx * size, by * size, bz * size, (bx + 1) * size, (by + 1) * size, (bz + 1) * size);
                    if (n > 0) fan(out, mc, body, pose, l, camera, tint, churn, n, -1, 0, 0, 0);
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
                            if (n > 0) fan(out, mc, body, pose, l, camera, tint, churn, n, i, x, y, z);
                        }
                    }
                }
            }
        }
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

    private static final double[] PX = new double[12], PY = new double[12], PZ = new double[12], QX = new double[12], QY = new double[12], QZ = new double[12];

    /**
     * La cara vertical del agua: donde dos salas tienen el agua a distinta altura, o el mar esta mas alto que la sala, se ve la pared
     * de agua que cae por el hueco. Sin ella se veria el suelo seco de la sala de al lado con el agua flotando encima.
     */
    private static void buildWalls(BufferBuilder out, Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        HullLayout l = ship.layout;
        int tint = BiomeColors.getAverageWaterColor(mc.level, BlockPos.containing(pose.position().x(), pose.position().y(), pose.position().z()));
        for (int o = 0; o < l.openingCount; o++) {
            if (l.crack[o]) continue;
            double a = ship.surface(l.oa[o]), b = ship.surface(l.ob[o]), low = Math.min(a, b), high = Math.max(a, b);
            if (high - low < 0.06) continue;
            pose.transformPosition(TMP.set(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            if (TMP.distanceSquared(camera.x, camera.y, camera.z) > 96 * 96) continue;
            int axis = l.axis[o];
            for (int c = 0; c < 4; c++) {
                double s = c == 0 || c == 3 ? -1 : 1, t = c < 2 ? -1 : 1;
                double x = l.px[o] + (axis == 0 ? 0 : s * l.ex[o]), y = l.py[o] + (axis == 1 ? 0 : axis == 0 ? s * l.ey[o] : t * l.ey[o]),
                        z = l.pz[o] + (axis == 2 ? 0 : t * l.ez[o]);
                pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
                PX[c] = TMP.x;
                PY[c] = TMP.y;
                PZ[c] = TMP.z;
            }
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
            int rough = (int) (255 * Math.min(1, 0.25 + 0.25 * Math.min(3, high - low))) << 24 | tint & 0xFFFFFF;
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

    /** Recorta el poligono por una altura; sign 1 conserva lo de encima y -1 lo de debajo. */
    private static int level(int count, double limit, int sign) {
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

    private static void fan(BufferBuilder out, Minecraft mc, ClientSubLevel body, Pose3dc pose, HullLayout l, Vec3 camera, int tint, float churn,
                            int n, int cell, int cx, int cy, int cz) {
        double baseX = Math.floor(camera.x / 256) * 256, baseZ = Math.floor(camera.z / 256) * 256;
        for (int k = 0; k < n; k++) {
            double x = CLIP.x[k], y = CLIP.y[k], z = CLIP.z[k];
            pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
            VX[k] = (float) (TMP.x - camera.x);
            VY[k] = (float) (TMP.y - camera.y);
            VZ[k] = (float) (TMP.z - camera.z);
            VU[k] = (float) (TMP.x - baseX);
            VV[k] = (float) (TMP.z - baseZ);
            float foam = churn * 0.24f;
            if (cell >= 0) foam = Math.max(foam, 0.24f * edge(l, cell, x - cx, z - cz) + churn * 0.24f);
            VC[k] = (int) (Math.min(1, foam) * 255) << 24 | tint & 0xFFFFFF;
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

    private static int light(Minecraft mc, ClientSubLevel body, HullLayout l, double x, double y, double z) {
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

    /** Un chorro: tubo de seccion rectangular que sigue la parabola del agua hasta la superficie o una pared. */
    private static void buildJets(BufferBuilder out, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera) {
        HullLayout l = ship.layout;
        for (WaterPayload.Jet jet : ship.jets) {
            JetPath path = JetPath.trace(ship, pose, jet);
            if (path == null || path.start.distanceSquared(camera.x, camera.y, camera.z) > 96 * 96) continue;
            // La luz se toma de la zona mas clara del recorrido: el hueco recien abierto puede no tenerla todavia.
            int light = LightTexture.pack(3, 0);
            for (int k = 0; k < path.points; k += 4) {
                pose.transformPositionInverse(path.at[k], TMP);
                int here = body.scaleLightColor(LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(TMP.x, TMP.y, TMP.z)));
                light = Math.max(light & 0xFFFF, here & 0xFFFF) | Math.max(light >>> 16, here >>> 16) << 16;
            }
            float width = (float) Math.max(0.04, path.halfWidth), height = (float) Math.max(0.04, path.halfHeight);
            tube(out, path, camera, width, height, 0, light);
            // Un nucleo por dentro da cuerpo a los chorros anchos.
            if (width > 0.25f && height > 0.15f) tube(out, path, camera, width * 0.6f, height * 0.5f, 5.3f, light);
            if (path.intoWater) splash(out, path, camera, (float) Math.min(3.2, 0.45 + 0.55 * Math.sqrt(jet.flow() * path.speed * 0.4)), light);
        }
    }

    private static void tube(BufferBuilder out, JetPath path, Vec3 camera, float width, float height, float shift, int light) {
        double along = shift;
        float[] prev = null;
        for (int k = 0; k < path.points; k++) {
            Vector3d p = path.at[k], v = path.velocity[k];
            float speed = (float) Math.max(0.5, v.length());
            // Al acelerar, el chorro adelgaza; luego se rompe y se abre en hebras.
            float thin = (float) Math.pow(path.speed / Math.max(path.speed, speed), 0.35), open = 1 + 0.35f * Math.min(1, Math.max(0, path.time[k] - 0.4f));
            float w = width * thin * open, h = height * thin * open;
            TMP2.set(v).cross(path.side).normalize();
            float[] ring = new float[17];
            for (int c = 0; c < 4; c++) {
                double s = (c == 0 || c == 3 ? -w : w), q = (c < 2 ? -h : h);
                ring[c * 3] = (float) (p.x + path.side.x * s + TMP2.x * q - camera.x);
                ring[c * 3 + 1] = (float) (p.y + path.side.y * s + TMP2.y * q - camera.y);
                ring[c * 3 + 2] = (float) (p.z + path.side.z * s + TMP2.z * q - camera.z);
            }
            if (k > 0) along += p.distance(path.at[k - 1]);
            ring[12] = (float) along;
            ring[13] = path.strength;
            ring[14] = path.time[k];
            ring[15] = speed;
            if (prev != null) {
                for (int c = 0; c < 4; c++) {
                    int n = (c + 1) & 3;
                    float across = (c & 1) == 0 ? w * 2 : h * 2;
                    jetVertex(out, prev, c, 0, across, light);
                    jetVertex(out, prev, n, across, across, light);
                    jetVertex(out, ring, n, across, across, light);
                    jetVertex(out, ring, c, 0, across, light);
                }
            }
            prev = ring;
        }
    }

    private static void jetVertex(BufferBuilder out, float[] ring, int corner, float across, float size, int light) {
        // Rojo, la velocidad; verde, el ancho de la cara; azul, el tiempo de caida. El opaco del todo se reserva para la espuma.
        out.addVertex(ring[corner * 3], ring[corner * 3 + 1], ring[corner * 3 + 2])
                .setColor(pack(ring[13] * 0.95f, ring[15] / 25, size / 10, ring[14] / 5)).setUv(across, ring[12]).setLight(light);
    }

    private static int pack(float a, float r, float g, float b) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }

    /** Mancha de espuma sobre la superficie donde cae el chorro. */
    private static void splash(BufferBuilder out, JetPath path, Vec3 camera, float radius, int light) {
        Vector3d p = path.end();
        double top = p.y;
        if (path.outside) {
            // El mar queda un poco por debajo del borde del bloque.
            BlockPos at = BlockPos.containing(p.x, p.y, p.z);
            var world = Minecraft.getInstance().level;
            for (int k = 0; k < 3 && !world.getFluidState(at.above()).isEmpty(); k++) at = at.above();
            top = at.getY() + world.getFluidState(at).getHeight(world, at);
        }
        float y = (float) (top + 0.03 - camera.y);
        int color = pack(1, Math.min(1, path.speed / 12), radius / 10, 0);
        for (int c = 0; c < 4; c++) {
            float x = (c == 0 || c == 3 ? -radius : radius), z = (c < 2 ? -radius : radius);
            out.addVertex((float) (p.x - camera.x) + x, y, (float) (p.z - camera.z) + z).setColor(color).setUv(x, z).setLight(light);
        }
    }
}
