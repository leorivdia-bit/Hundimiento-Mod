package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/** La estela: el agua revuelta que deja la popa y las dos olas que abre la proa, que se van separando igual que las de un barco de verdad. */
final class Wake {
    static @Nullable ShaderInstance shader;
    private static final int LIFE = 260, EVERY = 3;
    /** Lo que se abre cada ola de proa por metro que avanza el barco: el angulo de Kelvin, unos diecinueve grados. */
    private static final float KELVIN = 0.34f;

    /** Por donde paso la proa o la popa: sitio, direccion de costado, velocidad y cuando. */
    private record Mark(double x, double z, float sx, float sz, float speed, float run, int time) {
    }

    private final List<Mark> bow = new ArrayList<>(), stern = new ArrayList<>();
    private double lastX, lastZ;
    private boolean known;
    private float speed, run, beam = 1;
    private double sea;
    private int clock;

    void tick(ClientLevel level, ClientShip ship, ClientSubLevel body, Vec3 ear) {
        clock++;
        bow.removeIf(m -> clock - m.time > LIFE);
        stern.removeIf(m -> clock - m.time > LIFE);
        Pose3dc pose = body.logicalPose();
        // Se sigue un punto fijo del casco: el centro de masas salta de sitio cada vez que se le pone o se le quita un bloque.
        BlockPos keel = body.getPlot().getCenterBlock();
        Vector3d now = pose.transformPosition(new Vector3d(keel.getX() + 0.5, keel.getY() + 0.5, keel.getZ() + 0.5));
        double x = now.x, z = now.z, vx = (x - lastX) * 20, vz = (z - lastZ) * 20;
        lastX = x;
        lastZ = z;
        if (!known || vx * vx + vz * vz > 3600) {
            known = true;
            return;
        }
        speed += ((float) Math.hypot(vx, vz) - speed) * 0.2f;
        var box = body.boundingBox();
        // Solo flotando: ni bajo el agua ni fuera de ella.
        if (speed < 0.8f || ship.sea < box.minY() + 0.3 || ship.sea > box.maxY() - 0.3) return;
        sea = ship.sea;
        BoundingBox3ic b = body.getPlot().getBoundingBox();
        boolean alongX = b.maxX() - b.minX() >= b.maxZ() - b.minZ();
        double length = alongX ? b.maxX() - b.minX() + 1 : b.maxZ() - b.minZ() + 1;
        beam = alongX ? b.maxZ() - b.minZ() + 1 : b.maxX() - b.minX() + 1;
        Vector3d axis = pose.orientation().transform(alongX ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1));
        double ahead = axis.x * vx + axis.z * vz, flat = Math.hypot(axis.x, axis.z);
        if (flat < 0.7 || Math.abs(ahead) < 0.6 * speed) return;
        if (ahead < 0) axis.negate();
        if (clock % EVERY != 0) return;
        Vector3d middle = pose.transformPosition(new Vector3d((b.minX() + b.maxX() + 1) / 2.0, (b.minY() + b.maxY() + 1) / 2.0, (b.minZ() + b.maxZ() + 1) / 2.0));
        double ax = axis.x / flat, az = axis.z / flat;
        float sx = (float) -az, sz = (float) ax;
        // El dibujo de la espuma va pegado al agua: se mide por donde ha pasado de verdad, vaya el juego fluido o a tirones.
        double tailX = middle.x - ax * length * 0.47, tailZ = middle.z - az * length * 0.47;
        if (!stern.isEmpty()) run += (float) Math.min(40, Math.hypot(tailX - stern.getLast().x, tailZ - stern.getLast().z));
        bow.add(new Mark(middle.x + ax * length * 0.46, middle.z + az * length * 0.46, sx, sz, speed, run, clock));
        stern.add(new Mark(tailX, tailZ, sx, sz, speed, run, clock));
        if (speed < 2.5f || ear.distanceToSqr(middle.x, sea, middle.z) > 90 * 90) return;
        // Salpicaduras del tajamar.
        RandomSource random = level.random;
        int drops = (int) Math.min(14, speed * 1.2f);
        for (int k = 0; k < drops; k++) {
            int side = random.nextBoolean() ? 1 : -1;
            double back = random.nextDouble() * Math.min(5, length * 0.12), out = 0.4 + back * 0.4;
            level.addParticle(ParticleTypes.SPLASH, middle.x + ax * (length * 0.48 - back) + sx * side * out, sea + 0.1, middle.z + az * (length * 0.48 - back) + sz * side * out,
                    sx * side * 0.1 * speed, 0.2 + 0.05 * speed, sz * side * 0.1 * speed);
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (shader == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ClientShips.all().isEmpty() || !Config.ESTELA.get()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        BufferBuilder out = null;
        for (ClientShip ship : ClientShips.all()) {
            Wake w = ship.wake;
            if (w.stern.size() < 2 && w.bow.size() < 2) continue;
            Mark near = w.stern.isEmpty() ? w.bow.getLast() : w.stern.getLast();
            if (camera.distanceToSqr(near.x, w.sea, near.z) > 320 * 320) continue;
            if (out == null) out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            w.ribbon(out, mc, camera, partial, w.stern, 0);
            w.ribbon(out, mc, camera, partial, w.bow, 1);
            w.ribbon(out, mc, camera, partial, w.bow, -1);
        }
        MeshData mesh = out == null ? null : out.build();
        if (mesh == null) return;
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> shader);
        shader.safeGetUniform("Seconds").set((float) (System.nanoTime() / 1_000_000 % 3_600_000 / 1000.0));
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

    /** Una cinta de espuma sobre el agua. side 0 es la de popa; 1 y -1, las olas de proa de cada banda. */
    private void ribbon(BufferBuilder out, Minecraft mc, Vec3 camera, float partial, List<Mark> marks, int side) {
        float y = (float) (sea + 0.03 - camera.y);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double px = 0, pz = 0;
        float pw = 0, pa = 0, page = 0;
        Mark before = null;
        int light = 0, whole = 0;
        // Con el barco ya parado, la punta mas reciente tambien se deshace en lugar de quedar cortada.
        boolean ended = !marks.isEmpty() && clock - marks.getLast().time > EVERY * 3;
        for (int k = 0; k < marks.size(); k++) {
            Mark m = marks.get(k);
            float age = clock + partial - m.time, t = Math.min(1, age / LIFE), seconds = age / 20, push = Math.min(1, (m.speed - 0.8f) / 4);
            double off = side * (beam * 0.12 + KELVIN * m.speed * seconds);
            double x = m.x + m.sx * off, z = m.z + m.sz * off;
            float w = side == 0 ? beam * 0.34f * (1 + 0.07f * seconds) : 0.35f + 0.05f * beam + 0.10f * seconds, a = push * (side == 0 ? 1 : 0.92f) * (1 - t);
            whole = before != null && m.time - before.time <= EVERY * 3 ? whole + 1 : 0;
            a *= Math.min(1, whole / 6f);
            if (ended) a *= Math.min(1, (marks.size() - 1 - k) / 6f);
            if (before != null && m.time - before.time <= EVERY * 3 && a + pa > 0.02f) {
                at.set((x + px) / 2, sea - 0.4, (z + pz) / 2);
                if (k % 4 == 1 || light == 0) light = LevelRenderer.getLightColor(mc.level, at.above());
                if (mc.level.getFluidState(at).is(FluidTags.WATER)) {
                    corner(out, before, px, pz, -pw, y, camera, page, pw, pa, side == 0, light);
                    corner(out, before, px, pz, pw, y, camera, page, pw, pa, side == 0, light);
                    corner(out, m, x, z, w, y, camera, t, w, a, side == 0, light);
                    corner(out, m, x, z, -w, y, camera, t, w, a, side == 0, light);
                }
            }
            before = m;
            px = x;
            pz = z;
            pw = w;
            pa = a;
            page = t;
        }
    }

    private static void corner(BufferBuilder out, Mark m, double x, double z, float across, float y, Vec3 camera, float age, float half, float alpha, boolean tail, int light) {
        int color = Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | Math.round(Math.min(1, age) * 255) << 16 | Math.min(255, Math.round(half * 10)) << 8 | (tail ? 255 : 0);
        out.addVertex((float) (x + m.sx * across - camera.x), y, (float) (z + m.sz * across - camera.z)).setColor(color).setUv(across, m.run % 1024).setLight(light);
    }
}
