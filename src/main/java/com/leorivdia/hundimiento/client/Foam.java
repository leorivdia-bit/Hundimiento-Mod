package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.net.SeaPayload;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Manchas de espuma en el mar: donde hierve el aire que suelta un barco al hundirse, donde revienta una carga bajo el agua y donde salta algo a la superficie.
 * Una explosion submarina no es una bola de fuego: primero la onda pone blanca la superficie, un instante despues la burbuja la rompe y levanta una columna
 * de agua, y cuando todo vuelve a caer queda un rato una mancha blanca y verdosa. A mucha profundidad el gas se deshace por el camino y solo hierve.
 */
public final class Foam {
    private static final int SECTORS = 20;
    private static final List<Patch> PATCHES = new ArrayList<>();
    private static final List<Blast> BLASTS = new ArrayList<>();
    private static ClientLevel level;

    private static final class Patch {
        final double x, y, z;
        final float radius, strength;
        final int life;
        final boolean boils;
        int age;
        boolean wet = true;

        Patch(double x, double y, double z, float radius, float strength, int life, boolean boils) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.strength = strength;
            this.life = life;
            this.boils = boils;
        }

        /** Se abre deprisa al principio y luego apenas. */
        float reach(float age) {
            return radius * (0.35f + 0.65f * (1 - (float) Math.exp(-age / 18f)) + 0.25f * age / life);
        }

        float force(float age) {
            return strength * Math.min(1, age / 5f) * (float) Math.pow(Math.max(0, 1 - age / life), 0.8);
        }
    }

    private static final class Blast {
        final SeaPayload info;
        final double depth, tall;
        /** Hasta donde llega el casco que tiene encima hacia cada lado, y lo que sale de agua por ahi. Null en mar abierto. */
        double[] edge, share;
        int age;

        Blast(SeaPayload p) {
            info = p;
            depth = Math.max(0, p.top() - p.y());
            // Un torpedo levanta una columna de decenas de metros; cuanto mas hondo, menos.
            tall = (8 + 5.5 * p.size()) * Math.exp(-Math.pow(depth / (4.5 * p.size() + 3), 2));
        }
    }

    private static final int WAYS = 32;

    /** Con un barco encima, el agua y el gas no lo atraviesan: rodean el casco y salen por donde tienen menos camino, que son los costados. */
    private static void around(Blast b) {
        SeaPayload p = b.info;
        double[] edge = new double[WAYS];
        boolean any = false;
        org.joml.Vector3d at = new org.joml.Vector3d();
        for (ClientShip ship : ClientShips.all()) {
            var body = ClientShips.body(ship);
            if (body == null || !body.boundingBox().contains(p.x(), p.top() - 0.4, p.z())) continue;
            for (int k = 0; k < WAYS; k++) for (double d = edge[k]; d < 45; d += 0.5) {
                at.set(p.x() + d * Math.cos(2 * Math.PI * k / WAYS), p.top() - 0.4, p.z() + d * Math.sin(2 * Math.PI * k / WAYS));
                body.logicalPose().transformPositionInverse(at);
                if (level.getBlockState(BlockPos.containing(at.x, at.y, at.z)).isAir()) continue;
                edge[k] = d + 0.8;
                any = true;
            }
        }
        if (!any) return;
        double least = 99, sum = 0;
        for (double e : edge) least = Math.min(least, e);
        double[] share = new double[WAYS];
        for (int k = 0; k < WAYS; k++) share[k] = sum += Math.exp(-(edge[k] - least) / 1.5);
        for (int k = 0; k < WAYS; k++) share[k] /= sum;
        b.edge = edge;
        b.share = share;
    }

    private Foam() {
    }

    static void receive(SeaPayload p) {
        if (!Config.PARTICULAS.get()) return;
        if (p.blast()) {
            if (BLASTS.size() < 12) BLASTS.add(new Blast(p));
        } else patch(p.x(), p.top(), p.z(), p.size(), p.strength(), p.life(), true);
    }

    static void patch(double x, double y, double z, float radius, float strength, int life, boolean boils) {
        if (PATCHES.size() >= 60) PATCHES.removeFirst();
        PATCHES.add(new Patch(x, y, z, radius, strength, Math.max(10, life), boils));
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            PATCHES.clear();
            BLASTS.clear();
        }
        if (level == null || mc.isPaused()) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        RandomSource random = level.random;
        PATCHES.removeIf(p -> ++p.age >= p.life);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Patch p : PATCHES) {
            if (p.age % 10 == 1) p.wet = level.getFluidState(at.set(p.x, p.y - 0.4, p.z)).is(FluidTags.WATER) && level.getBlockState(at.above()).isAir();
            if (!p.boils || !p.wet || eye.distanceToSqr(p.x, p.y, p.z) > 90 * 90) continue;
            float force = p.force(p.age), reach = p.reach(p.age), room = Spray.room();
            // El aire que llega de abajo rompe la superficie: borbotones y gotas que saltan.
            for (int k = 0; k < 1 + reach * 0.5f; k++) if (random.nextFloat() < force * 0.7f * room) {
                double turn = random.nextDouble() * Math.PI * 2, out = Math.sqrt(random.nextDouble()) * reach * 0.8, x = p.x + Math.cos(turn) * out, z = p.z + Math.sin(turn) * out;
                if (random.nextInt(3) == 0) Spray.add(x, p.y + 0.1, z, 0, 0.10 + 0.16 * force * random.nextDouble(), 0, 0.5f + 0.5f * force, 0.55f, 0.03f, 26, p.y - 0.2);
                else level.addParticle(random.nextBoolean() ? ParticleTypes.BUBBLE_POP : ParticleTypes.SPLASH, x, p.y + 0.05, z, 0, 0.12 * force, 0);
            }
            if (p.age % 16 == 3 && force > 0.15f) level.playLocalSound(p.x, p.y, p.z, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.4f + 1.2f * force, 0.6f + 0.3f * random.nextFloat(), false);
        }
        BLASTS.removeIf(b -> b.age > 200);
        for (Blast b : BLASTS) burst(b, random);
    }

    private static void burst(Blast b, RandomSource random) {
        int age = b.age++;
        SeaPayload p = b.info;
        double power = p.size(), wide = 0.8 + 0.42 * power, top = p.top();
        // La burbuja sube y rompe la superficie: tarda mas cuanto mas hondo.
        int late = (int) Math.min(60, 2 + b.depth * 0.45);
        if (age == 0) around(b);
        if (age == 1) {
            // La onda llega antes que el gas: el mar se pone blanco de golpe en un circulo grande.
            patch(p.x(), top, p.z(), (float) (3.2 * power + 0.6 * b.depth), (float) Math.min(1, 0.35 + b.tall / 60), 26, false);
            level.addParticle(ParticleTypes.FLASH, p.x(), p.y(), p.z(), 0, 0, 0);
        }
        float room = Spray.room();
        if (age < 5) for (int k = 0; k < 14 * room; k++) {
            double turn = random.nextDouble() * Math.PI * 2, out = Math.sqrt(random.nextDouble()) * 2.2 * wide;
            Spray.add(p.x() + Math.cos(turn) * out, top + 0.1, p.z() + Math.sin(turn) * out, 0, (0.18 + 0.03 * b.tall * 0.2) * (1.2 - out / (2.4 * wide)), 0, 0.9f + 0.1f * (float) power, 0.7f, 0.03f, 30, top - 0.3);
        }
        if (age == late) {
            patch(p.x(), top, p.z(), (float) (2.6 * power + 2), 1, (int) (300 + 90 * power), true);
            level.playLocalSound(p.x(), top, p.z(), SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 4, 0.45f, false);
        }
        int up = age - late;
        if (b.tall < 1.5 || up < 0 || up > 14) return;
        double fall = 0.035, first = Math.sqrt(2 * fall * b.tall);
        for (int k = 0; k < (26 + 8 * power) * room; k++) {
            // El centro sube mas alto y mas recto; los bordes se abren como una corona.
            double turn = random.nextDouble() * Math.PI * 2, out = Math.sqrt(random.nextDouble()), open = up < 5 ? 0.10 : 0.035;
            double v = first * (1 - 0.55 * out * out) * (1 - up / 24.0) * (0.75 + 0.3 * random.nextDouble());
            if (b.edge != null) {
                // Un muro de agua pegado a cada costado, algo abierto hacia fuera.
                double pick = random.nextDouble();
                int way = 0;
                while (way < WAYS - 1 && b.share[way] < pick) way++;
                turn = 2 * Math.PI * (way + random.nextDouble() - 0.5) / WAYS;
                double from = b.edge[way] + out * 0.9 * wide;
                Spray.add(p.x() + Math.cos(turn) * from, top + random.nextDouble() * v, p.z() + Math.sin(turn) * from, Math.cos(turn) * (0.04 + 0.08 * out) * first, v, Math.sin(turn) * (0.04 + 0.08 * out) * first,
                        (float) (1.0 + 0.22 * power), 0.92f, (float) fall, 170, top - 0.4);
                continue;
            }
            Spray.add(p.x() + Math.cos(turn) * out * wide, top + random.nextDouble() * v, p.z() + Math.sin(turn) * out * wide, Math.cos(turn) * out * open * first, v, Math.sin(turn) * out * open * first,
                    (float) (1.0 + 0.22 * power), 0.92f, (float) fall, 170, top - 0.4);
        }
        if (up == 12) for (int k = 0; k < (6 + 2 * power) * room; k++) {
            // La neblina que se queda colgada cuando la columna ya ha caido.
            double turn = random.nextDouble() * Math.PI * 2, out = random.nextDouble() * 1.6 * wide;
            Spray.add(p.x() + Math.cos(turn) * out, top + b.tall * (0.15 + 0.6 * random.nextDouble()), p.z() + Math.sin(turn) * out, 0.02 * Math.cos(turn), 0.01, 0.02 * Math.sin(turn), (float) (2.5 + 0.5 * power), 0.22f, 0, 160, top);
        }
    }

    /** Una helice cerca de la superficie: detras de ella el mar sale revuelto y blanco. Si asoma, ademas azota el agua y salpica. */
    public static void churn(net.minecraft.world.level.Level world, BlockPos pos, org.joml.Vector3dc push, double radius, double speed) {
        if (!(world instanceof ClientLevel here) || world.getGameTime() % 5 != 0 || Math.abs(speed) < 0.15) return;
        var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(world, pos);
        org.joml.Vector3d at = new org.joml.Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), way = new org.joml.Vector3d(push);
        if (body != null) {
            body.logicalPose().transformPosition(at);
            body.logicalPose().orientation().transform(way);
        }
        BlockPos.MutableBlockPos up = BlockPos.containing(at.x, at.y, at.z).mutable();
        int n = 0;
        while (n < 12 && here.getFluidState(up).is(FluidTags.WATER)) {
            up.move(0, 1, 0);
            n++;
        }
        if (n == 0 || n == 12) return;
        double top = up.getY() - 1 + here.getFluidState(up.below()).getHeight(here, up.below()), deep = top - at.y - radius;
        if (deep > 2 + radius) return;
        double strong = Math.min(1, 0.25 + Math.abs(speed) * 0.6) * Math.min(1, 1.2 - deep / (2 + radius)), flow = Math.signum(speed);
        RandomSource random = here.random;
        patch(at.x + way.x * flow * (1 + radius) + (random.nextDouble() - 0.5) * radius, top, at.z + way.z * flow * (1 + radius) + (random.nextDouble() - 0.5) * radius, (float) (0.9 + 1.1 * radius), (float) strong, 110, false);
        if (deep < 0) for (int k = 0; k < 6; k++) here.addParticle(ParticleTypes.SPLASH, at.x + (random.nextDouble() - 0.5) * 2 * radius, top + 0.1, at.z + (random.nextDouble() - 0.5) * 2 * radius, way.x * flow * 0.3, 0.35, way.z * flow * 0.3);
    }

    static boolean any() {
        return !PATCHES.isEmpty();
    }

    static void draw(BufferBuilder out, Minecraft mc, Vec3 camera, float partial) {
        for (Patch p : PATCHES) {
            if (!p.wet || camera.distanceToSqr(p.x, p.y, p.z) > 260 * 260) continue;
            float age = p.age + partial, reach = p.reach(age), force = p.force(age);
            if (force < 0.02f) continue;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x, p.y + 0.6, p.z)), old = Math.round(Math.min(1, age / p.life) * 200);
            // Tres coronas: por dentro cubre del todo y por fuera se deshace.
            float[] rings = {0, 0.45f, 0.78f, 1}, cover = {1, 0.92f, 0.55f, 0};
            for (int r = 0; r < 3; r++) for (int s = 0; s < SECTORS; s++) {
                corner(out, p, camera, reach * rings[r], s, force * cover[r], old, light);
                corner(out, p, camera, reach * rings[r + 1], s, force * cover[r + 1], old, light);
                corner(out, p, camera, reach * rings[r + 1], s + 1, force * cover[r + 1], old, light);
                corner(out, p, camera, reach * rings[r], s + 1, force * cover[r], old, light);
            }
        }
    }

    /** Con el azul a 0,8 el sombreador sabe que es una mancha redonda y no una cinta. */
    private static void corner(BufferBuilder out, Patch p, Vec3 camera, float radius, int sector, float alpha, int old, int light) {
        double turn = Math.PI * 2 * sector / SECTORS, dx = Math.cos(turn) * radius, dz = Math.sin(turn) * radius;
        // Un poco irregular, que una mancha de espuma no es un plato.
        double wobble = radius == 0 ? 1 : 1 + 0.10 * Math.sin(3 * turn + p.x) + 0.07 * Math.sin(5 * turn + p.z);
        out.addVertex((float) (p.x + dx * wobble - camera.x), (float) (p.y + 0.035 - camera.y), (float) (p.z + dz * wobble - camera.z)).setColor(Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | old << 16 | 255 << 8 | 204)
                .setUv((float) (dx * wobble), (float) (dz * wobble + Math.floorMod((int) p.x, 64))).setLight(light);
    }
}
