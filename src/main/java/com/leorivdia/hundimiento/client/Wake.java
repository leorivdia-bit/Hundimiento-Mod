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

/**
 * La estela: el agua revuelta que deja la popa y las dos olas que abre la proa, que se van separando igual que las de un barco de verdad. Y pegado al casco, el
 * bigote: el agua que la proa levanta contra la chapa, mas alta cuanto mas corre, y la espuma que baja por los costados.
 */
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

    /** Hasta que rebanada se mira el casco, contando desde la proa. */
    private static final int SLICES = 220;
    /** Lo que sale la chapa a cada banda del eje, a la altura del agua y rebanada a rebanada desde la proa; 0 donde no hay casco. */
    private float[][] skin = {{}, {}};
    private long measured = Long.MIN_VALUE;
    private boolean alongX, forward;
    private int stem, middle;
    private double row;
    private float rush;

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
        rush = (float) Math.abs(ahead);
        if (this.alongX != alongX || forward != ahead > 0 || clock - measured > 60) outline(level, pose, b, alongX, ahead > 0);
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
        // Rocio del tajamar: salta de la cresta del bigote hacia fuera y se lo lleva la marcha.
        RandomSource random = level.random;
        int drops = (int) Math.min(40, (speed - 2) * 4);
        double tall = crest(rush), wave = 0.641 * rush * rush;
        for (int k = 0; k < drops; k++) {
            int side = random.nextBoolean() ? 1 : 0, s = (int) (random.nextDouble() * random.nextDouble() * Math.min(skin[side].length, 0.22 * wave + 3));
            if (s >= skin[side].length || skin[side][s] <= 0) continue;
            Vector3d at = pose.transformPosition(edge(side, s, 0.15 + 0.5 * random.nextDouble(), new Vector3d()));
            var drop = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.SPLASH, at.x, sea + tall * swell(s, wave) * (0.5 + 0.6 * random.nextDouble()), at.z, 0, 0.1, 0);
            if (drop == null) continue;
            Vector3d away = pose.orientation().transform(new Vector3d(alongX ? 0 : side == 0 ? 1 : -1, 0, alongX ? side == 0 ? 1 : -1 : 0));
            double out = (0.04 + 0.012 * speed) * (0.4 + random.nextDouble()), push = 0.02 * speed;
            drop.setParticleSpeed(away.x * out + ax * push, 0.05 + 0.022 * speed * random.nextDouble(), away.z * out + az * push);
            drop.scale(1.2f + 1.3f * random.nextFloat());
            drop.setLifetime(12 + random.nextInt(14));
        }
    }

    /** Lo alta que es la ola contra la proa: parte de lo que subiria el agua si chocara de lleno contra una pared, v2/2g. */
    private static double crest(double speed) {
        return Math.min(2.4, 0.3 * speed * speed / 19.62);
    }

    /** El perfil de esa ola a lo largo del casco: sube en el tajamar, baja, y vuelve a asomar una onda mas atras. */
    private static double swell(double s, double wave) {
        double t = s / Math.max(2, wave);
        return Math.min(1, 0.45 + 12 * t) * Math.exp(-2.2 * t) * Math.max(0, Math.cos(2 * Math.PI * (t - 0.08)));
    }

    /** Un punto a esa distancia de la chapa, en la parcela del barco y a la altura del agua. */
    private Vector3d edge(int side, int s, double out, Vector3d to) {
        double along = stem + (forward ? 0.5 - s : 0.5 + s), across = middle / 2.0 + (side == 0 ? 1 : -1) * (skin[side][s] + out);
        return alongX ? to.set(along, row, across) : to.set(across, row, along);
    }

    /** Busca donde esta la chapa a la altura del agua. */
    private void outline(ClientLevel level, Pose3dc pose, BoundingBox3ic b, boolean alongX, boolean forward) {
        this.alongX = alongX;
        this.forward = forward;
        measured = clock;
        int a0 = alongX ? b.minX() : b.minZ(), a1 = alongX ? b.maxX() : b.maxZ(), c0 = alongX ? b.minZ() : b.minX(), c1 = alongX ? b.maxZ() : b.maxX();
        stem = forward ? a1 : a0;
        middle = c0 + c1 + 1;
        int count = Math.min(SLICES, a1 - a0 + 1);
        double near = (a0 + a1 + 1) / 2.0 + (forward ? 0.35 : -0.35) * (a1 - a0), mid = middle / 2.0;
        Vector3d at = pose.transformPosition(alongX ? new Vector3d(near, b.minY(), mid) : new Vector3d(mid, b.minY(), near));
        pose.transformPositionInverse(at.set(at.x, sea, at.z));
        row = at.y;
        int y = (int) Math.floor(row);
        float[][] found = new float[2][count];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int side = 0; side < 2; side++) for (int s = 0; s < count; s++) {
            int along = forward ? stem - s : stem + s;
            for (int k = 0; k <= (c1 - c0) / 2; k++) {
                int across = side == 0 ? c1 - k : c0 + k;
                if (level.getBlockState(alongX ? p.set(along, y, across) : p.set(across, y, along)).isAir()) continue;
                found[side][s] = (float) Math.abs(across + (side == 0 ? 1 : 0) - mid);
                break;
            }
        }
        // Los escalones de los bloques se redondean: el agua no los sigue uno a uno.
        for (int side = 0; side < 2; side++) {
            float[] raw = found[side], soft = new float[count];
            for (int s = 0; s < count; s++) {
                float sum = 0, most = 0;
                int n = 0;
                for (int k = Math.max(0, s - 2); k <= Math.min(count - 1, s + 2); k++) if (raw[k] > 0) {
                    sum += raw[k];
                    most = Math.max(most, raw[k]);
                    n++;
                }
                soft[s] = raw[s] <= 0 ? 0 : Math.max(raw[s], sum / n);
            }
            skin[side] = soft;
        }
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (shader == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ClientShips.all().isEmpty() && !Foam.any() || !Config.ESTELA.get()) return;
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
            ClientSubLevel body = ClientShips.body(ship);
            if (body != null && camera.distanceToSqr(near.x, w.sea, near.z) < 200 * 200) w.moustache(out, mc, camera, body.renderPose(partial));
        }
        if (Foam.any()) {
            if (out == null) out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
            Foam.draw(out, mc, camera, partial);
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

    /** El bigote de la proa y la espuma de los costados. */
    private void moustache(BufferBuilder out, Minecraft mc, Vec3 camera, Pose3dc pose) {
        if (rush < 1.2f || speed < 1 || stern.isEmpty() || clock - stern.getLast().time > EVERY * 3) return;
        double tall = crest(rush), wave = 0.641 * rush * rush;
        float force = Math.min(1, (rush - 1.2f) / 3.5f);
        Vector3d a = new Vector3d(), b = new Vector3d(), c = new Vector3d();
        for (int side = 0; side < 2; side++) {
            float[] hull = skin[side];
            double[] last = null;
            int light = 0;
            for (int s = 0; s < hull.length; s++) {
                if (hull[s] <= 0) {
                    last = null;
                    continue;
                }
                double high = tall * swell(s, wave), wide = 0.45 + 1.1 * high + 0.4 * force + Math.min(0.9, 0.012 * s);
                pose.transformPosition(edge(side, s, -0.2, a));
                pose.transformPosition(edge(side, s, 0.4 * wide, b));
                pose.transformPosition(edge(side, s, wide, c));
                // A popa queda solo un cordon de espuma a ras de agua.
                float strength = force * (float) (0.42 + 0.58 * Math.min(1, high / Math.max(0.2, tall)) - 0.12 * Math.min(1, s / 60.0));
                double base = sea - camera.y;
                double[] now = {a.x - camera.x, base + 0.05 + high, a.z - camera.z, b.x - camera.x, base + 0.045 + 0.62 * high, b.z - camera.z, c.x - camera.x, base + 0.035, c.z - camera.z, wide, strength, run + 0.0 - s};
                if (light == 0 || s % 12 == 0) light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(c.x, sea + 0.6, c.z));
                if (last != null) {
                    strip(out, last, now, 0, 3, 0, 0.4, light);
                    strip(out, last, now, 3, 6, 0.4, 1, light);
                }
                last = now;
            }
        }
    }

    private static void strip(BufferBuilder out, double[] m, double[] n, int in, int far, double u0, double u1, int light) {
        lace(out, m, in, u0, light);
        lace(out, m, far, u1, light);
        lace(out, n, far, u1, light);
        lace(out, n, in, u0, light);
    }

    private static void lace(BufferBuilder out, double[] m, int at, double across, int light) {
        int color = Math.round((float) Math.max(0, Math.min(1, m[10])) * 255) << 24 | Math.min(255, (int) Math.round(m[9] * 10)) << 8 | 128;
        out.addVertex((float) m[at], (float) m[at + 1], (float) m[at + 2]).setColor(color).setUv((float) (across * m[9]), (float) (m[11] % 1024)).setLight(light);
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
            float w = side == 0 ? beam * 0.34f * (1 + 0.07f * seconds) : 0.45f + 0.07f * beam + 0.12f * seconds, a = push * (side == 0 ? 1 : 0.92f) * (1 - t);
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
