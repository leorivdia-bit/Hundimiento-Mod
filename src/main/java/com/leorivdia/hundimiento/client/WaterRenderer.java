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
    static @Nullable ShaderInstance waterShader, jetShader, smokeShader, dropShader;

    /** El agua lleva ademas hacia donde mira su superficie: asi las olas tienen luz y sombra. */
    static final VertexFormat SURFACE_FORMAT = VertexFormat.builder().add("Position", com.mojang.blaze3d.vertex.VertexFormatElement.POSITION).add("Color", com.mojang.blaze3d.vertex.VertexFormatElement.COLOR)
            .add("UV0", com.mojang.blaze3d.vertex.VertexFormatElement.UV0).add("UV2", com.mojang.blaze3d.vertex.VertexFormatElement.UV2).add("Normal", com.mojang.blaze3d.vertex.VertexFormatElement.NORMAL).padding(1).build();
    private static final ByteBufferBuilder JET_BYTES = new ByteBufferBuilder(1 << 16), SMOKE_BYTES = new ByteBufferBuilder(1 << 12), SECTION_BYTES = new ByteBufferBuilder(1 << 16);
    private static @Nullable VertexBuffer jetBuffer, smokeBuffer, dropBuffer;
    /** Lo que se hace en el propio hilo del juego. */
    private static final WaterMesh MAIN = new WaterMesh();
    static final double[] PX = MAIN.PX, PY = MAIN.PY, PZ = MAIN.PZ;
    private static final Vector3d TMP = new Vector3d(), TMP2 = new Vector3d();
    private static long lastFrame;

    static int corners(ClientShip ship, Pose3dc pose, int axis, double px, double py, double pz, double ex, double ey, double ez) {
        return MAIN.corners(ship, pose, axis, px, py, pz, ex, ey, ez);
    }

    static int level(int count, double limit, int sign) {
        return MAIN.level(count, limit, sign);
    }

    static int light(Minecraft mc, ClientSubLevel body, HullLayout l, double x, double y, double z) {
        return MAIN.light(mc, body, l, x, y, z);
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
        double height = 1e9;
        boolean cameraInside = false, diving = mc.level.getFluidState(event.getCamera().getBlockPosition()).is(FluidTags.WATER);
        BufferBuilder section = new BufferBuilder(SECTION_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        List<Shot> shots = new ArrayList<>();
        BufferBuilder jets = new BufferBuilder(JET_BYTES, VertexFormat.Mode.QUADS, SURFACE_FORMAT);
        BufferBuilder smoke = null;
        if (now - lit > 700_000_000L) {
            lit = now;
            MAIN.dim();
        }
        boolean shaded = Shaders.on();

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
                MAIN.buildSection(section, ship, pose, camera);
                if (ship.sea > -1e8) height = Math.min(height, Math.abs(camera.y - ship.sea));
            }
            // Bajo el mar todo es agua: sus chorros y sus salas a medio llenar solo se ven desde dentro de una bolsa de aire.
            ship.watched = aboard || !diving && !ship.drowned(b);
            if (!ship.watched) continue;
            if (Config.SUPERFICIE.get()) {
                ship.film.collect(shaded);
                if (ship.film.due(now, aboard, ship.version, shaded)) ship.film.order(mc, ship, body, pose, camera, partial, range, diving, shaded, now);
                if (ship.film.any || ship.film.falling) shots.add(new Shot(ship.film, ship.film.follow(event.getModelViewMatrix(), pose, camera)));
            }
            if (Config.CHORROS.get()) buildJets(jets, ship, body, pose, camera, seconds);
            if (ship.smoke.length > 0) {
                if (smoke == null) smoke = new BufferBuilder(SMOKE_BYTES, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
                MAIN.buildSmoke(smoke, mc, ship, body, pose, camera);
            }
        }

        SeaMask.eyes(height);
        SeaMask.render(masks, cameraInside, section.build(), event.getModelViewMatrix(), event.getProjectionMatrix());
        MeshData falling = jets.build(), fumes = smoke == null ? null : smoke.build();
        above = falling != null;
        if (!shaded) {
            finish(shots, true, falling, fumes, event, camera);
            return;
        }
        // Con shaders se dibuja un poco mas tarde, cuando el paquete ya ha terminado con lo opaco: el agua, como si fuera del mar, y encima lo nuestro.
        later = () -> {
            // Primero el agua del paquete, que borra lo que haya debajo para poner su refraccion, y encima la espuma y el aceite.
            for (Shot shot : shots) if (shot.film.packed) drawPacked(shot.film.pack, shot.view, event);
            if (waterShader != null) waterShader.safeGetUniform("Veil").set(1f);
            Shaders.own(() -> {
                for (Shot shot : shots) if (shot.film.any) draw(null, shot.film.water, waterShader, shot.view, event, camera);
            });
            if (waterShader != null) waterShader.safeGetUniform("Veil").set(0f);
            Shaders.own(() -> finish(shots, false, falling, fumes, event, camera));
        };
    }

    private static @Nullable Runnable later;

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
     * El agua de un barco, ya cargada en la tarjeta. En uno enorme a medio hundir son decenas de miles de caras: se hacen en otro hilo, y mientras tanto se sigue viendo la
     * anterior, que se mueve con el barco. El hilo del juego solo la carga.
     */
    static final class Film {
        private @Nullable VertexBuffer water, pack, falls;
        private final Vector3d eye = new Vector3d(), at = new Vector3d();
        private final org.joml.Quaterniond turn = new org.joml.Quaterniond();
        private long built, cost;
        private int version = -1;
        private boolean shaded, packed, falling;
        boolean any;
        /** Hasta donde llega el detalle fino del agua, de 0 a 1. */
        private float fine = 0.5f;

        private @Nullable WaterMesh mesh;
        private @Nullable java.util.concurrent.Future<WaterMesh.Made> job;
        /** Como estaba todo al encargarla. */
        private Order asked;

        private record Order(dev.ryanhcode.sable.companion.math.Pose3d pose, Vec3 camera, int version, boolean shaded, List<WaterMesh.Running> pools) {
        }

        /** Si toca encargar otra. */
        boolean due(long now, boolean aboard, int version, boolean shaded) {
            if (job != null) return false;
            long wait = Math.max(aboard ? 30_000_000L : 90_000_000L, 2 * cost);
            return version != this.version || shaded != this.shaded || now - built >= wait;
        }

        void order(Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 camera, float partial, int range, boolean diving, boolean shaded, long now) {
            if (mesh == null) mesh = new WaterMesh();
            List<WaterMesh.Running> pools = new ArrayList<>();
            for (RoomWater.Pool pool : ship.running.all()) {
                pool.read = pool.fluid;
                pools.add(new WaterMesh.Running(pool, pool.fluid));
            }
            asked = new Order(new dev.ryanhcode.sable.companion.math.Pose3d(pose), camera, ship.version, shaded, pools);
            built = now;
            job = Crew.MESH.submit(mesh.prepare(mc, ship, body, asked.pose, camera, partial, range, diving, shaded, fine, pools));
        }

        /** Si ya esta hecha la que se encargo, la carga en la tarjeta. */
        void collect(boolean shaded) {
            if (job == null || !job.isDone()) return;
            WaterMesh.Made made = take();
            if (made == null) return;
            if (asked.shaded != shaded) {
                made.close();
                return;
            }
            long from = System.nanoTime();
            any = made.water() != null;
            packed = made.pack() != null;
            falling = made.falls() != null;
            water = load(water, made.water());
            pack = load(pack, made.pack());
            falls = load(falls, made.falls());
            VertexBuffer.unbind();
            eye.set(asked.camera.x, asked.camera.y, asked.camera.z);
            at.set(asked.pose.position());
            turn.set(asked.pose.orientation());
            cost = made.cost();
            // Lo que cuesta cargarla si que lo nota quien juega: el detalle de cerca se ajusta solo para que no pase de un milisegundo.
            long load = System.nanoTime() - from;
            fine = (float) Math.max(0, Math.min(1, load > 1_200_000 || cost > 24_000_000 ? fine - 0.06 : load < 700_000 && cost < 16_000_000 ? fine + 0.02 : fine));
            version = asked.version;
            this.shaded = shaded;
        }

        private static int failures;

        private @Nullable WaterMesh.Made take() {
            WaterMesh.Made made = null;
            try {
                made = job.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException e) {
                if (++failures <= 10) com.leorivdia.hundimiento.Hundimiento.LOG.error("Error al preparar el agua de dentro", e.getCause());
            }
            job = null;
            for (WaterMesh.Running r : asked.pools) r.pool().read = null;
            return made;
        }

        /** Espera a la que se este haciendo y la tira: el barco va a cambiar de forma o a desaparecer. */
        void drop() {
            if (job == null) return;
            WaterMesh.Made made = take();
            if (made != null) made.close();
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
            drop();
            if (mesh != null) mesh.close();
            mesh = null;
            if (water != null) water.close();
            if (pack != null) pack.close();
            if (falls != null) falls.close();
            water = pack = falls = null;
            any = packed = falling = false;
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

    private static void finish(List<Shot> pools, boolean surfaces, @Nullable MeshData falling, @Nullable MeshData fumes, RenderLevelStageEvent event, Vec3 camera) {
        if (surfaces) for (Shot shot : pools) if (shot.film.any) draw(null, shot.film.water, waterShader, shot.view, event, camera);
        // Las laminas que caen por las escotillas y los escalones.
        seaLine = -1e6f;
        split(0);
        for (Shot shot : pools) if (shot.film.falling) draw(null, shot.film.falls, jetShader, shot.view, event, camera);
        if (falling != null) {
            double line = -1e9;
            for (ClientShip ship : ClientShips.all()) line = Math.max(line, ship.sea);
            seaLine = (float) Math.max(-1e6, line - camera.y);
            split(-1);
            jetBuffer = draw(falling, jetBuffer, jetShader, event.getModelViewMatrix(), event, camera);
        }
        dropBuffer = draw(Droplets.build(camera, event.getCamera().getLeftVector(), event.getCamera().getUpVector(), event.getPartialTick().getGameTimeDeltaPartialTick(false)), dropBuffer, dropShader, event.getModelViewMatrix(), event, camera);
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
        if (mesh == null && (shader == smokeShader || shader == dropShader || buffer == null)) return buffer;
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
            curtain(out, s, camera, 1, 0, light);
            curtain(out, s, camera, -1, 5.3f, light);
            foam(out, s, camera, light);
        }
    }

    private static final int LANE = 12;
    private static final float[] RING = new float[LANE * Stream.ROWS], NEXT = new float[LANE * Stream.ROWS];

    /** Los puntos de una columna por una de sus caras: posicion, recorrido, ancho, grueso, cuanto se ve y hacia donde mira. El corte es redondo: en los cantos las dos caras se juntan. */
    private static void rail(float[] out, Stream s, int column, Vec3 camera, double face) {
        int base = column * Stream.ROWS;
        double along = 0, first = Math.max(0.8, s.speed), share = s.share(column), breadth = s.width * share, edge = 2 * share - 1, now = System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0;
        // Un chorro estrecho es un cilindro; una cortina ancha, una lamina con los bordes redondos.
        double bank = Math.signum(edge) * Math.pow(Math.abs(edge), Math.max(1, Math.min(9, 1.2 * s.width / Math.max(0.15, 2 * s.half[column])))), round = s.tongue ? 1 : Math.sqrt(Math.max(0, 1 - bank * bank));
        for (int k = 0; k < s.rows; k++) {
            int at = base + k, a = base + Math.max(0, k - 1), b = base + Math.min(Math.max(1, s.last[column]), k + 1);
            if (b <= a) b = a + 1;
            double dx = s.x[b] - s.x[a], dy = s.y[b] - s.y[a], dz = s.z[b] - s.z[a], step = 0, fast = first;
            if (k > 0) {
                step = Math.sqrt((s.x[at] - s.x[at - 1]) * (s.x[at] - s.x[at - 1]) + (s.y[at] - s.y[at - 1]) * (s.y[at] - s.y[at - 1]) + (s.z[at] - s.z[at - 1]) * (s.z[at] - s.z[at - 1]));
                fast = step / Math.max(1e-3, s.time[k] - s.time[k - 1]);
            }
            along += step;
            // Perpendicular a la caida: al acelerar, la lamina adelgaza. En el hueco ocupa todo lo que hay de agua, y en unos palmos se contrae.
            TMP2.set(dx, dy, dz).cross(s.side);
            double size = TMP2.length(), neck = Math.max(0, 1 - along / s.neck), thick = s.half[column] * Math.pow(first / Math.max(first, fast), 0.5);
            neck *= neck;
            thick += (s.mouth[column] - thick) * neck;
            // Lo que sale del hueco ya no es liso: bultos que bajan con el agua, mayores cuanto mas lleva cayendo.
            double born = now - s.time[k], loose = Math.min(1, 1.6 * s.time[k]) * (1 - neck), lump = com.leorivdia.hundimiento.core.Surface.wave(breadth * 2.3 + 1.7 * face, born * 5.1), sway = com.leorivdia.hundimiento.core.Surface.wave(3.7, born * 3.3);
            thick *= round * (1 + 0.38 * loose * lump);
            double h = size < 1e-6 ? 0 : face * thick / size, rise = s.above[column] * neck, wide = loose * (0.10 * sway + 0.16 * edge * lump) * Math.min(0.5, s.width);
            if (s.tongue) {
                TMP2.zero();
                rise = face * s.thick[at];
                wide = 0;
            }
            int o = k * LANE;
            out[o] = (float) (s.x[at] + TMP2.x * h + s.side.x * wide - camera.x);
            out[o + 1] = (float) (s.y[at] + TMP2.y * h + rise - camera.y);
            out[o + 2] = (float) (s.z[at] + TMP2.z * h + s.side.z * wide - camera.z);
            out[o + 3] = (float) along;
            out[o + 4] = (float) breadth;
            out[o + 5] = (float) (2 * Math.max(thick, 0.15 * s.half[column]));
            // Al llegar abajo se deshace: no acaba en una raya.
            int left = s.last[column] - k;
            out[o + 6] = s.tongue ? 1 : left <= 0 ? 0.45f : 1;
            double q = size < 1e-6 ? 0 : face * Math.max(0.05, round) / size, nx = s.tongue ? 0 : TMP2.x * q + s.side.x * bank, ny = s.tongue ? face : TMP2.y * q + s.side.y * bank, nz = s.tongue ? 0 : TMP2.z * q + s.side.z * bank, n = Math.max(1e-6, Math.sqrt(nx * nx + ny * ny + nz * nz));
            out[o + 7] = (float) (nx / n);
            out[o + 8] = (float) (ny / n);
            out[o + 9] = (float) (nz / n);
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
            System.arraycopy(NEXT, 0, RING, 0, s.rows * LANE);
        }
    }

    private static float distance(float[] a, int i, float[] b, int j) {
        float x = a[i * LANE] - b[j * LANE], y = a[i * LANE + 1] - b[j * LANE + 1], z = a[i * LANE + 2] - b[j * LANE + 2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static void jetVertex(BufferBuilder out, float[] rail, int k, Stream s, float shift, int light) {
        int o = k * LANE;
        // Rojo, el grueso; verde, el ancho de la cortina; azul, el tiempo de caida. El opaco del todo se reserva para la espuma.
        out.addVertex(rail[o], rail[o + 1], rail[o + 2]).setColor(pack(s.strength * 0.95f * rail[o + 6], rail[o + 5] / 1.5f, (float) Math.sqrt(s.width / 32), s.time[k] / 5)).setUv(rail[o + 4], rail[o + 3] + shift).setLight(light)
                .setNormal(rail[o + 7], rail[o + 8], rail[o + 9]);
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
                    out.addVertex(cx + dx, h0, cz + dz).setColor(color).setUv(dx, dz).setLight(light).setNormal(0, 1, 0);
                }
                continue;
            }
            // De lado a lado de la linea de caida.
            float nx = (float) (-(z1 - z0) / gap) * reach, nz = (float) ((x1 - x0) / gap) * reach, a0 = along - (float) gap;
            out.addVertex(x0 - nx, h0, z0 - nz).setColor(color).setUv(a0, -reach).setLight(light).setNormal(0, 1, 0);
            out.addVertex(x1 - nx, h1, z1 - nz).setColor(color).setUv(along, -reach).setLight(light).setNormal(0, 1, 0);
            out.addVertex(x1 + nx, h1, z1 + nz).setColor(color).setUv(along, reach).setLight(light).setNormal(0, 1, 0);
            out.addVertex(x0 + nx, h0, z0 + nz).setColor(color).setUv(a0, reach).setLight(light).setNormal(0, 1, 0);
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
