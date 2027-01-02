package com.leorivdia.hundimiento.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;

/** Agua pulverizada: un trozo de surtidor que sube, se abre y vuelve a caer al mar, o la neblina que queda despues en el aire. */
final class Spray extends TextureSheetParticle {
    private static int alive, counting;
    private static long counted;
    private final float full, thick, fall;
    private final double sea;

    private Spray(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float size, float thick, float fall, int life, double sea) {
        super(level, x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        hasPhysics = false;
        full = size * (0.7f + 0.6f * random.nextFloat());
        this.thick = thick * (0.8f + 0.3f * random.nextFloat());
        this.fall = fall;
        this.sea = sea;
        lifetime = life;
        float tone = 0.90f + 0.10f * random.nextFloat();
        rCol = 0.97f * tone;
        gCol = 0.99f * tone;
        bCol = tone;
        alpha = 0;
        roll = oRoll = random.nextFloat() * 6.28f;
        setSprite(((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES))
                .getSprite(com.leorivdia.hundimiento.Hundimiento.id(fall > 0.01f ? "rocio_" + random.nextInt(6) : "bruma_" + random.nextInt(4))));
        counting++;
    }

    /** Cuantas de cada cien se dibujan, segun lo que haya elegido el jugador y las que ya hay. */
    static float room() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.getGameTime() > counted + 2) alive = counting = 0;
        ParticleStatus status = mc.options.particles().get();
        int most = status == ParticleStatus.ALL ? 1500 : status == ParticleStatus.DECREASED ? 700 : 260;
        return Math.max(0, Math.min(1, 2 - 2f * alive / most)) * (status == ParticleStatus.ALL ? 1 : status == ParticleStatus.DECREASED ? 0.6f : 0.4f);
    }

    /** fall: lo que acelera hacia abajo en cada tick. Al volver al mar, sea, desaparece. */
    static void add(double x, double y, double z, double vx, double vy, double vz, float size, float thick, float fall, int life, double sea) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) mc.particleEngine.add(new Spray(mc.level, x, y, z, vx, vy, vz, size, thick, fall, life, sea));
    }

    @Override
    public void tick() {
        long now = level.getGameTime();
        if (now != counted) {
            alive = counting;
            counting = 0;
            counted = now;
        }
        counting++;
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime || yd < 0 && y < sea) {
            remove();
            return;
        }
        yd -= fall;
        double drag = fall > 0.01 ? 0.985 : 0.95;
        xd *= drag;
        zd *= drag;
        yd *= fall > 0.01 ? 0.995 : 0.95;
        move(xd, yd, zd);
        roll += 0.01f;
        float life = (float) age / lifetime;
        alpha = thick * Math.min(1, age / 2f) * (life < 0.5f ? 1 : (1 - life) / 0.5f);
    }

    @Override
    public float getQuadSize(float partial) {
        return full * (0.45f + 0.55f * Math.min(1, (age + partial) / 22f));
    }

    /** El agua pulverizada es blanca porque recoge la luz de todo el cielo: se ilumina como lo que hay al raso encima del mar. */
    @Override
    protected int getLightColor(float partial) {
        return net.minecraft.client.renderer.LevelRenderer.getLightColor(level, net.minecraft.core.BlockPos.containing(x, Math.max(y, sea + 1), z));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
