package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.net.FlotsamPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Tablas que se mecen y manchas de aceite que se extienden donde se hundio un barco. No son bloques ni tienen fisicas: en unos minutos se van. */
final class Flotsam {
    static @Nullable ShaderInstance slickShader;
    /** Lo que dura una mancha, en ticks. */
    private static final int LIFE = 20 * 60 * 9;
    private static final List<Patch> PATCHES = new ArrayList<>();
    private static ClientLevel level;

    private static final class Piece {
        final double angle, reach, drift, phase, spin;
        final float length, width, thick;
        final BlockState state;
        final int sinks;
        boolean wet = true;

        Piece(Random r, float radius, BlockState state) {
            angle = r.nextDouble() * Math.PI * 2;
            reach = radius * Math.sqrt(r.nextDouble());
            drift = 0.0006 + 0.0022 * r.nextDouble();
            phase = r.nextDouble() * 6.28;
            spin = (r.nextDouble() - 0.5) * 0.0022;
            length = 0.5f + 1.1f * r.nextFloat();
            width = 0.16f + 0.3f * r.nextFloat();
            thick = 0.07f + 0.1f * r.nextFloat();
            this.state = state;
            // Unas se empapan enseguida y otras aguantan casi hasta el final.
            sinks = (int) (LIFE * (0.2 + 0.75 * r.nextDouble()));
        }
    }

    private static final class Patch {
        final FlotsamPayload info;
        final List<Piece> pieces = new ArrayList<>();
        int age;

        Patch(FlotsamPayload p) {
            info = p;
            Random r = new Random(p.seed());
            for (int k = 0; k < p.pieces() && p.blocks().length > 0; k++) {
                BlockState state = Block.stateById(p.blocks()[r.nextInt(p.blocks().length)]);
                if (state.getRenderShape() == RenderShape.MODEL) pieces.add(new Piece(r, p.radius(), state));
            }
        }
    }

    private Flotsam() {
    }

    static void receive(FlotsamPayload p) {
        if (PATCHES.size() >= 12) PATCHES.removeFirst();
        PATCHES.add(new Patch(p));
    }

    static void tick() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            level = now;
            PATCHES.clear();
        }
        if (now == null || Minecraft.getInstance().isPaused()) return;
        PATCHES.removeIf(p -> ++p.age > LIFE);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Patch p : PATCHES) for (int k = p.age % 20; k < p.pieces.size(); k += 20) {
            // Las que llegan a tierra dejan de verse.
            Piece q = p.pieces.get(k);
            double d = q.reach + q.drift * p.age;
            at.set(p.info.x() + Math.cos(q.angle) * d, p.info.y() - 0.4, p.info.z() + Math.sin(q.angle) * d);
            q.wet = now.getFluidState(at).is(FluidTags.WATER) && now.getBlockState(at.above()).isAir();
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (PATCHES.isEmpty() || !Config.PARTICULAS.get()) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) planks(event);
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) slicks(event);
    }

    private static void planks(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        boolean any = false;
        for (Patch p : PATCHES) {
            double far = p.info.radius() + 20;
            if (camera.distanceToSqr(p.info.x(), p.info.y(), p.info.z()) > (96 + far) * (96 + far)) continue;
            if (!event.getFrustum().isVisible(new AABB(p.info.x() - far, p.info.y() - 4, p.info.z() - far, p.info.x() + far, p.info.y() + 2, p.info.z() + far))) continue;
            float age = p.age + partial;
            for (Piece q : p.pieces) {
                if (!q.wet || age > q.sinks + 160) continue;
                double d = q.reach + q.drift * age, x = p.info.x() + Math.cos(q.angle) * d, z = p.info.z() + Math.sin(q.angle) * d;
                double t = age * 0.05, bob = 0.045 * Math.sin(t * 1.3 + q.phase) + 0.03 * Math.sin(t * 2.1 + q.phase * 2), down = age > q.sinks ? Math.pow((age - q.sinks) / 40, 1.6) * 0.3 : 0;
                double y = p.info.y() - 0.06 + bob - down;
                // Al hundirse el barco suben de golpe desde abajo.
                if (age < 60) y -= 2.5 * Math.pow(1 - age / 60, 2);
                pose.pushPose();
                pose.translate(x - camera.x, y - camera.y, z - camera.z);
                pose.mulPose(Axis.YP.rotation((float) (q.phase + q.spin * age)));
                pose.mulPose(Axis.XP.rotation((float) (0.10 * Math.sin(t * 1.1 + q.phase) + down * 0.4)));
                pose.mulPose(Axis.ZP.rotation((float) (0.07 * Math.cos(t * 0.9 + q.phase * 1.7))));
                pose.scale(q.length, q.thick, q.width);
                pose.translate(-0.5, -0.5, -0.5);
                int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, p.info.y() + 0.5, z));
                mc.getBlockRenderer().renderSingleBlock(q.state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
                any = true;
            }
        }
        if (!any) return;
        RenderSystem.getModelViewStack().pushMatrix().set(event.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        buffers.endBatch();
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Aceite sobre el agua: oscuro en el centro y con irisaciones en el borde, cada vez mas extendido y mas tenue. */
    private static void slicks(RenderLevelStageEvent event) {
        if (slickShader == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        for (Patch p : PATCHES) {
            if (!p.info.oil() || camera.distanceToSqr(p.info.x(), p.info.y(), p.info.z()) > 220 * 220) continue;
            float age = p.age + event.getPartialTick().getGameTimeDeltaPartialTick(false), grow = (float) (1 - Math.exp(-age / 1600)), radius = p.info.radius() * (0.35f + 1.5f * grow);
            float alpha = Math.min(1, age / 200) * Math.min(1, (LIFE - age) / 2400f);
            if (alpha <= 0) continue;
            float y = (float) (p.info.y() + 0.018 - camera.y), x = (float) (p.info.x() - camera.x), z = (float) (p.info.z() - camera.z);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.info.x(), p.info.y() + 0.6, p.info.z()));
            BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            int color = Math.round(alpha * 255) << 24 | (int) (p.info.seed() & 0xFF) << 16 | Math.min(255, Math.round(radius * 2)) << 8;
            // En cuadros, para que la mancha no atraviese la orilla de lado a lado.
            int n = 6;
            for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
                float x0 = (i * 2f / n - 1) * radius, x1 = ((i + 1) * 2f / n - 1) * radius, z0 = (k * 2f / n - 1) * radius, z1 = ((k + 1) * 2f / n - 1) * radius;
                BlockPos at = BlockPos.containing(p.info.x() + (x0 + x1) / 2, p.info.y() - 0.4, p.info.z() + (z0 + z1) / 2);
                if (!mc.level.getFluidState(at).is(FluidTags.WATER)) continue;
                out.addVertex(x + x0, y, z + z0).setColor(color).setUv(x0, z0).setLight(light);
                out.addVertex(x + x0, y, z + z1).setColor(color).setUv(x0, z1).setLight(light);
                out.addVertex(x + x1, y, z + z1).setColor(color).setUv(x1, z1).setLight(light);
                out.addVertex(x + x1, y, z + z0).setColor(color).setUv(x1, z0).setLight(light);
            }
            MeshData mesh = out.build();
            if (mesh == null) continue;
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(() -> slickShader);
            slickShader.safeGetUniform("Seconds").set((float) (System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0));
            RenderSystem.getModelViewStack().pushMatrix().set(event.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            BufferUploader.drawWithShader(mesh);
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
        }
    }
}
