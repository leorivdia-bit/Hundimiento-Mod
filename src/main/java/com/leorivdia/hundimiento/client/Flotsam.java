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
        final int sinks, born;
        boolean wet = true;

        Piece(Random r, float radius, BlockState state) {
            angle = r.nextDouble() * Math.PI * 2;
            reach = radius * Math.sqrt(r.nextDouble());
            drift = 0.0006 + 0.0022 * r.nextDouble();
            phase = r.nextDouble() * 6.28;
            spin = (r.nextDouble() - 0.5) * 0.0022;
            // Un barril flota entero; una tabla, un cojin o el respaldo de una silla, a trozos.
            boolean barrel = state.is(net.minecraft.world.level.block.Blocks.BARREL), soft = state.is(net.minecraft.tags.BlockTags.WOOL);
            length = barrel ? 0.85f : soft ? 0.4f + 0.4f * r.nextFloat() : 0.5f + 1.1f * r.nextFloat();
            width = barrel ? 0.7f : soft ? 0.35f + 0.3f * r.nextFloat() : 0.16f + 0.3f * r.nextFloat();
            thick = barrel ? 0.7f : soft ? 0.14f : 0.07f + 0.1f * r.nextFloat();
            this.state = state;
            // Unas se empapan enseguida y otras aguantan casi hasta el final.
            // Un tercio sube con el barco; lo demas se va soltando de dentro durante minutos y sale disparado de una en una.
            born = r.nextInt(3) == 0 ? 0 : (int) (20 * (8 + 230 * Math.pow(r.nextDouble(), 1.4)));
            sinks = Math.max(born + 1600, (int) (LIFE * (0.2 + 0.75 * r.nextDouble())));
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
        // Si hay demasiadas, sobra la gota de aceite mas vieja; la mancha del naufragio y sus restos se quedan.
        if (PATCHES.size() >= 12 && !removeDrop()) PATCHES.removeFirst();
        PATCHES.add(new Patch(p));
    }

    private static boolean removeDrop() {
        for (int k = 0; k < PATCHES.size(); k++) if (PATCHES.get(k).info.pieces() == 0) {
            PATCHES.remove(k);
            return true;
        }
        return false;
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
        for (Patch p : PATCHES) if (p.age < p.info.fire() && Config.PARTICULAS.get()) {
            // Humo negro y espeso sobre lo que arde.
            Random r = new Random();
            double radius = p.info.radius() * 0.6;
            for (int k = 0; k < Math.min(6, 1 + radius / 5); k++) {
                double turn = r.nextDouble() * Math.PI * 2, out = Math.sqrt(r.nextDouble()) * radius;
                now.addAlwaysVisibleParticle(r.nextInt(5) == 0 ? net.minecraft.core.particles.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, true, p.info.x() + Math.cos(turn) * out, p.info.y() + 0.8, p.info.z() + Math.sin(turn) * out, 0, 0.07, 0);
            }
            if (p.age % 24 == 0) now.playLocalSound(p.info.x(), p.info.y(), p.info.z(), net.minecraft.sounds.SoundEvents.FIRE_AMBIENT, net.minecraft.sounds.SoundSource.BLOCKS, 2.5f, 0.6f, false);
        }
        for (Patch p : PATCHES) for (int k = p.age % 20; k < p.pieces.size(); k += 20) {
            // Las que llegan a tierra dejan de verse.
            Piece q = p.pieces.get(k);
            double d = q.reach + q.drift * p.age;
            at.set(p.info.x() + Math.cos(q.angle) * d, p.info.y() - 0.4, p.info.z() + Math.sin(q.angle) * d);
            if (q.born > 0 && p.age >= q.born + 12 && p.age < q.born + 32 && q.wet) {
                double x = p.info.x() + Math.cos(q.angle) * d, z = p.info.z() + Math.sin(q.angle) * d;
                Foam.patch(x, p.info.y(), z, 1.1f + q.length, 0.75f, 70, false);
                for (int n = 0; n < 8; n++) now.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, x + (now.random.nextDouble() - 0.5), p.info.y() + 0.1, z + (now.random.nextDouble() - 0.5), 0, 0.2, 0);
                now.playLocalSound(x, p.info.y(), z, net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 0.8f + 0.4f * now.random.nextFloat(), false);
            }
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
            any |= flames(mc, p, age, camera, pose, buffers);
            for (Piece q : p.pieces) {
                if (!q.wet || age > q.sinks + 160 || age < q.born) continue;
                float up = age - q.born;
                double d = q.reach + q.drift * age, x = p.info.x() + Math.cos(q.angle) * d, z = p.info.z() + Math.sin(q.angle) * d;
                double t = age * 0.05, bob = 0.045 * Math.sin(t * 1.3 + q.phase) + 0.03 * Math.sin(t * 2.1 + q.phase * 2), down = age > q.sinks ? Math.pow((age - q.sinks) / 40, 1.6) * 0.3 : 0;
                double y = p.info.y() - 0.06 + bob - down;
                // Al hundirse el barco suben de golpe desde abajo.
                if (q.born == 0 ? age < 60 : up < 14) y -= 2.5 * Math.pow(1 - (q.born == 0 ? age / 60 : up / 14), 2);
                // Lo que se suelta tarde llega con carrerilla: asoma de un salto y vuelve a caer.
                else if (q.born > 0 && up < 34) y += (0.5 + 1.1 * q.thick) * Math.sin(Math.PI * (up - 14) / 20);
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

    /** Aceite ardiendo: llamas que corren por la mancha y se van quedando en unas pocas hasta apagarse. */
    private static boolean flames(Minecraft mc, Patch p, float age, Vec3 camera, PoseStack pose, MultiBufferSource buffers) {
        int life = p.info.fire();
        if (life <= 0 || age >= life) return false;
        float left = 1 - age / life, grow = (float) (1 - Math.exp(-age / 1600)), radius = p.info.radius() * (0.35f + 1.5f * grow) * 0.72f;
        int count = (int) Math.min(70, 6 + radius * 2.2f);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockState fire = net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState();
        boolean any = false;
        for (int k = 0; k < count; k++) {
            long h = p.info.seed() * 31 + k * 0x9E3779B97F4A7C15L;
            h ^= h >>> 29;
            double turn = (h & 0xFFFF) / 65536.0 * Math.PI * 2, out = Math.sqrt((h >>> 16 & 0xFFFF) / 65536.0) * radius, luck = (h >>> 32 & 0xFFFF) / 65536.0, beat = (h >>> 48 & 0xFFFF) / 65536.0 * 6.28;
            // Las de fuera se apagan antes.
            float size = (float) Math.min(1, 3 * (left - 0.75 * luck * (0.4 + 0.6 * out / Math.max(1, radius))));
            if (size <= 0) continue;
            double x = p.info.x() + Math.cos(turn) * out + 0.5 * Math.sin(age * 0.013 + beat), z = p.info.z() + Math.sin(turn) * out + 0.5 * Math.cos(age * 0.011 + beat);
            at.set(x, p.info.y() - 0.4, z);
            if (!mc.level.getFluidState(at).is(FluidTags.WATER)) continue;
            float wide = size * (float) (1.1 + 0.7 * luck), tall = size * (float) (1 + 0.8 * luck + 0.25 * Math.sin(age * 0.31 + beat));
            pose.pushPose();
            pose.translate(x - camera.x, p.info.y() - 0.05 - camera.y, z - camera.z);
            pose.mulPose(Axis.YP.rotation((float) beat));
            pose.scale(wide, tall, wide);
            pose.translate(-0.5, 0, -0.5);
            mc.getBlockRenderer().renderSingleBlock(fire, pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            any = true;
        }
        return any;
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
            Shaders.own(() -> BufferUploader.drawWithShader(mesh));
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            mc.gameRenderer.lightTexture().turnOffLightLayer();
        }
    }
}
