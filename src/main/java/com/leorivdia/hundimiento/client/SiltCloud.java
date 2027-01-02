package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.net.SiltPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;

/** La nube que levanta un barco al clavarse en el fondo: sale a borbotones, se extiende y tarda en volver a posarse. */
final class SiltCloud extends TextureSheetParticle {
    /** Las que hay, contadas en cada tick: el juego puede quitar particulas sin avisar. */
    private static int alive, counting;
    private static long counted;
    private static ClientLevel world;
    private final float full, thick;

    private SiltCloud(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float size, int color) {
        super(level, x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        hasPhysics = false;
        gravity = 0;
        full = size * (0.7f + 0.6f * random.nextFloat());
        thick = 0.42f + 0.25f * random.nextFloat();
        lifetime = 180 + random.nextInt(260);
        float tone = 0.86f + 0.2f * random.nextFloat();
        rCol = Math.min(1, (color >> 16 & 255) / 255f * tone);
        gCol = Math.min(1, (color >> 8 & 255) / 255f * tone);
        bCol = Math.min(1, (color & 255) / 255f * tone);
        alpha = 0;
        setSprite(((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES))
                .getSprite(ResourceLocation.withDefaultNamespace("big_smoke_" + random.nextInt(12))));
        alive++;
        counting++;
    }

    static void receive(SiltPayload p) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        fresh(level);
        ParticleStatus status = mc.options.particles().get();
        int most = status == ParticleStatus.ALL ? 700 : status == ParticleStatus.DECREASED ? 300 : 90;
        RandomSource random = level.random;
        for (int k = 0; k < p.count() && alive < most; k++) {
            double x = p.x() + (random.nextDouble() * 2 - 1) * p.spread(), z = p.z() + (random.nextDouble() * 2 - 1) * p.spread(), swirl = 0.012 * p.size();
            mc.particleEngine.add(new SiltCloud(level, x, p.y() + random.nextDouble() * 0.4 * p.size(), z, p.vx() + (random.nextDouble() - 0.5) * 2 * swirl,
                    p.vy() * (0.4 + 0.9 * random.nextDouble()), p.vz() + (random.nextDouble() - 0.5) * 2 * swirl, p.size(), p.color()));
        }
    }

    private static void fresh(ClientLevel level) {
        if (level != world || level.getGameTime() > counted + 2) alive = counting = 0;
        world = level;
    }

    /** Para las pruebas. */
    static String why = "";

    static int count() {
        return alive;
    }

    /**
     * Quien bucea por un pecio levanta con las aletas el lodo posado, y dentro, donde no hay corriente que se lo lleve, en un momento no se ve nada: es lo que
     * mas miedo da a los buzos de naufragios.
     */
    static void stir(ClientLevel level, dev.ryanhcode.sable.sublevel.ClientSubLevel body, net.minecraft.world.phys.Vec3 ear) {
        fresh(level);
        ParticleStatus status = Minecraft.getInstance().options.particles().get();
        if (alive > (status == ParticleStatus.ALL ? 420 : status == ParticleStatus.DECREASED ? 180 : 40)) return;
        var box = body.boundingBox();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        why = level.players().size() + " jugadores";
        for (var diver : level.players()) {
            double x = diver.getX(), y = diver.getY(), z = diver.getZ(), dx = x - diver.xo, dy = y - diver.yo, dz = z - diver.zo, speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (speed < 0.05 || speed > 2 || !diver.isInWater() || diver.distanceToSqr(ear) > 40 * 40) continue;
            if (x < box.minX() - 4 || x > box.maxX() + 4 || y < box.minY() - 3 || y > box.maxY() + 3 || z < box.minZ() - 4 || z > box.maxZ() + 4) continue;
            why += ", cerca";
            for (double down = 0.2; down < 2.8; down += 0.5) {
                org.joml.Vector3d in = body.logicalPose().transformPositionInverse(new org.joml.Vector3d(x, y - down, z));
                boolean wreck = !level.getBlockState(at.set((int) Math.floor(in.x), (int) Math.floor(in.y), (int) Math.floor(in.z))).getCollisionShape(level, at).isEmpty();
                if (!wreck && !com.leorivdia.hundimiento.wreck.Toughness.isSoil(level.getBlockState(at.set((int) Math.floor(x), (int) Math.floor(y - down), (int) Math.floor(z))))) continue;
                RandomSource random = level.random;
                why += ", suelo a " + down;
                // Cuanto mas cerca del suelo pasan las aletas, mas lodo se levanta.
                if (random.nextFloat() > (0.35 + 1.6 * speed) * (1.15 - 0.3 * down)) break;
                for (int n = 0; n < (status == ParticleStatus.ALL ? 3 : 1); n++) Minecraft.getInstance().particleEngine.add(new SiltCloud(level, x - dx * 4 * random.nextDouble() + (random.nextDouble() - 0.5) * 1.3, y - down + 0.35, z - dz * 4 * random.nextDouble() + (random.nextDouble() - 0.5) * 1.3,
                        dx * 0.12 + (random.nextDouble() - 0.5) * 0.03, 0.012 + 0.014 * random.nextDouble(), dz * 0.12 + (random.nextDouble() - 0.5) * 0.03, 1.5f, wreck ? 0x6E5A44 : 0x9C9072));
                break;
            }
        }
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
        if (age++ >= lifetime || age % 20 == 10 && !level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER) && level.getBlockState(BlockPos.containing(x, y, z)).isAir()) {
            remove();
            return;
        }
        xd *= 0.965;
        zd *= 0.965;
        // Sube con el golpe y luego, muy despacio, vuelve a caer.
        yd = (yd + 0.0045) * 0.955 - 0.0045;
        move(xd, yd, zd);
        float life = (float) age / lifetime;
        alpha = thick * Math.min(1, age / 14f) * (life < 0.35f ? 1 : (1 - life) / 0.65f);
    }

    /** Pegada a la cara, una voluta es un cuadrado gigante: se va deshaciendo segun se entra en ella. */
    @Override
    public void render(com.mojang.blaze3d.vertex.VertexConsumer out, net.minecraft.client.Camera camera, float partial) {
        float was = alpha, size = Math.max(0.6f, getQuadSize(partial));
        double far = camera.getPosition().distanceTo(new net.minecraft.world.phys.Vec3(x, y, z));
        alpha *= (float) Math.max(0, Math.min(1, (far - 0.9 * size) / (2.2 * size)));
        if (alpha > 0.01f) super.render(out, camera, partial);
        alpha = was;
    }

    @Override
    public float getQuadSize(float partial) {
        return full * (0.3f + 0.7f * Math.min(1, (age + partial) / 110f));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
