package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.net.FlarePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/** Gases ardiendo: nacen casi blancos, se hacen naranjas mientras se abren y acaban en humo negro que sube. */
final class Flare extends TextureSheetParticle {
    private static final List<Burst> BURSTS = new ArrayList<>();
    private static ClientLevel world;
    private final float full;
    private final int burning;

    private static final class Burst {
        final FlarePayload p;
        int age;

        Burst(FlarePayload p) {
            this.p = p;
        }
    }

    private Flare(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float size, int burning) {
        super(level, x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        hasPhysics = false;
        full = size * (0.7f + 0.6f * random.nextFloat());
        this.burning = burning;
        lifetime = burning + 30 + random.nextInt(50);
        roll = oRoll = random.nextFloat() * 6.28f;
        look("generic_" + (4 + random.nextInt(4)));
        tone(0);
    }

    private void look(String name) {
        setSprite(((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES)).getSprite(ResourceLocation.withDefaultNamespace(name)));
    }

    static void receive(FlarePayload p) {
        if (Config.PARTICULAS.get() && BURSTS.size() < 8) BURSTS.add(new Burst(p));
    }

    static void emit() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) {
            world = mc.level;
            BURSTS.clear();
        }
        if (world == null || mc.isPaused() || BURSTS.isEmpty()) return;
        ParticleStatus status = mc.options.particles().get();
        double part = status == ParticleStatus.ALL ? 1 : status == ParticleStatus.DECREASED ? 0.6 : 0.4;
        RandomSource r = world.random;
        BURSTS.removeIf(b -> b.age > 9);
        for (Burst b : BURSTS) {
            int age = b.age++;
            FlarePayload p = b.p;
            boolean ball = p.dx() == 0 && p.dy() == 0 && p.dz() == 0;
            double left = 1 - age / 11.0;
            for (int k = 0; k < (ball ? 26 : 18) * part; k++) {
                double sx = r.nextGaussian(), sy = r.nextGaussian(), sz = r.nextGaussian(), v = p.force() * left * (0.25 + 0.55 * r.nextDouble()), open = ball ? 0.5 : 0.20;
                mc.particleEngine.add(new Flare(world, p.x() + 0.35 * sx, p.y() + 0.45 * sy, p.z() + 0.35 * sz, p.dx() * v + sx * open * v * 0.7, p.dy() * v + sy * open * v * 0.6 + 0.03, p.dz() * v + sz * open * v * 0.7,
                        (float) (0.7 + 0.5 * p.force()), 9 + r.nextInt(12)));
            }
        }
    }

    private void tone(float t) {
        // t: 0 recien encendido, 1 apagado.
        float[] a = {1, 0.95f, 0.68f}, m = {1, 0.55f, 0.13f}, z = {0.20f, 0.17f, 0.15f};
        float k = t < 0.45f ? t / 0.45f : (t - 0.45f) / 0.55f;
        float[] from = t < 0.45f ? a : m, to = t < 0.45f ? m : z;
        rCol = from[0] + (to[0] - from[0]) * k;
        gCol = from[1] + (to[1] - from[1]) * k;
        bCol = from[2] + (to[2] - from[2]) * k;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (age == burning) look("big_smoke_" + random.nextInt(12));
        xd *= 0.86;
        zd *= 0.86;
        yd = yd * 0.88 + (age < burning ? 0.012 : 0.006);
        move(xd, yd, zd);
        roll += 0.02f;
        tone(Math.min(1, (float) age / burning));
        float smoke = Math.max(0, (float) (age - burning) / (lifetime - burning));
        alpha = age < burning ? 0.92f : 0.5f * (1 - smoke);
    }

    @Override
    protected int getLightColor(float partial) {
        return age < burning ? 0xF000F0 : super.getLightColor(partial);
    }

    @Override
    public float getQuadSize(float partial) {
        return full * (0.30f + (age < burning ? 0.40f : 0.70f) * Math.min(1, (age + partial) / 12f) + 0.5f * Math.max(0, age - burning) / 60f);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
