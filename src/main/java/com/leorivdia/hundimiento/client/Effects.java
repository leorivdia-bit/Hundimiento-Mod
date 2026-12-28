package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Salpicaduras, burbujas de aire que escapa, ruido del agua y crujidos del casco. */
final class Effects {
    private static final SoundEvent FLOW = SoundEvent.createVariableRangeEvent(Hundimiento.id("agua_entrando"));
    private static final SoundEvent CREAK = SoundEvent.createFixedRangeEvent(Hundimiento.id("casco_cruje"), 96);
    private static final Map<UUID, FlowSound> SOUNDS = new HashMap<>();

    private Effects() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        SOUNDS.values().removeIf(FlowSound::isStopped);
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        for (ClientShip ship : ClientShips.all()) {
            if (ship.layout == null || ship.sim == null) continue;
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            Pose3dc pose = body.logicalPose();
            if (ship.jets.length > 0) {
                ship.updatePose(pose);
                if (Config.PARTICULAS.get()) particles(mc.level, ship, pose, ear);
                sound(mc, ship, body, pose, ear);
            }
            creak(mc.level, ship, pose);
        }
    }

    private static void particles(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        RandomSource random = level.random;
        int budget = 160;
        Vector3d p = new Vector3d(), n = new Vector3d();
        for (WaterPayload.Jet jet : ship.jets) {
            if (budget <= 0) return;
            pose.transformPosition(p.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
            double distance = p.distance(ear.x, ear.y, ear.z);
            if (distance > 80) continue;
            JetPath path = JetPath.trace(ship, pose, jet);
            float detail = distance < 24 ? 1 : 0.4f;
            if (path != null) {
                Vector3d end = path.end(), v = path.velocity[path.points - 1];
                int count = Math.min(14, 1 + (int) (jet.flow() * 2.5f * detail));
                budget -= count;
                for (int i = 0; i < count; i++) {
                    double x = end.x + (random.nextDouble() - 0.5) * (path.halfWidth * 2 + 1);
                    double z = end.z + (random.nextDouble() - 0.5) * (path.halfWidth * 2 + 1);
                    level.addParticle(ParticleTypes.SPLASH, x, end.y + 0.1, z, v.x * 0.03, 0.15, v.z * 0.03);
                }
                // Agua pulverizada donde rompe un chorro fuerte.
                if (jet.flow() * path.speed > 8 && random.nextFloat() < 0.5f * detail) {
                    level.addParticle(ParticleTypes.CLOUD, end.x, end.y + 0.3, end.z,
                            (random.nextDouble() - 0.5) * 0.12, 0.04 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.12);
                }
                continue;
            }
            n.set(jet.axis() == 0 ? jet.dir() : 0, jet.axis() == 1 ? jet.dir() : 0, jet.axis() == 2 ? jet.dir() : 0);
            pose.orientation().transform(n);
            // Aire que escapa al mar: columna de burbujas y hervor en la superficie.
            boolean air = jet.air() > 0;
            int count = air ? 3 + (int) Math.min(8, jet.air() * 2) : Math.min(4, (int) (jet.flow() * detail));
            budget -= count;
            for (int i = 0; i < count; i++) {
                double out = air && jet.room() != 0 ? -(0.6 + random.nextDouble()) : 0.6 + random.nextDouble();
                double x = p.x + n.x * out + (random.nextDouble() - 0.5) * (jet.ex() * 2 + 0.3);
                double y = p.y + n.y * out + (random.nextDouble() - 0.5) * (jet.ey() * 2 + 0.3);
                double z = p.z + n.z * out + (random.nextDouble() - 0.5) * (jet.ez() * 2 + 0.3);
                level.addParticle(air ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.BUBBLE, x, y, z, 0, air ? 0.12 : 0, 0);
            }
            if (air && random.nextInt(2) == 0) {
                BlockPos.MutableBlockPos top = BlockPos.containing(p.x, p.y, p.z).mutable();
                for (int k = 0; k < 48 && level.getFluidState(top).is(FluidTags.WATER); k++) top.move(0, 1, 0);
                double x = p.x + (random.nextDouble() - 0.5) * 2, z = p.z + (random.nextDouble() - 0.5) * 2;
                level.addParticle(ParticleTypes.SPLASH, x, top.getY(), z, 0, 0.1, 0);
                level.addParticle(ParticleTypes.BUBBLE_POP, x, top.getY(), z, 0, 0.02, 0);
            }
        }
    }

    // ---------------------------------------------------------------- sonido

    private static void sound(Minecraft mc, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 ear) {
        if (Config.VOLUMEN.get() <= 0) return;
        FlowSound sound = SOUNDS.get(ship.id);
        if (sound == null) {
            sound = new FlowSound();
            sound.follow(ship, pose, ear);
            SOUNDS.put(ship.id, sound);
            mc.getSoundManager().play(sound);
        } else {
            sound.follow(ship, pose, ear);
        }
    }

    private static void creak(ClientLevel level, ClientShip ship, Pose3dc pose) {
        double volume = Config.VOLUMEN.get(), water = 0;
        if (volume <= 0 || level.random.nextInt(140) != 0) return;
        for (float w : ship.target) water += w;
        double cells = ship.layout.totalRoomCells();
        if (cells < 60 || water < cells * 0.04 || water > cells * 0.98) return;
        double tilt = Math.acos(Math.min(1, Math.abs(ship.up.y)));
        if (level.random.nextDouble() > 0.35 + tilt) return;
        float pitch = (float) Math.max(0.55, 1.25 - Math.log10(cells) * 0.12) * (0.9f + level.random.nextFloat() * 0.2f);
        level.playLocalSound(pose.position().x(), pose.position().y(), pose.position().z(), CREAK, SoundSource.BLOCKS, (float) volume, pitch, true);
    }

    /** Ruido continuo que se coloca en el hueco que mas se oye. */
    private static final class FlowSound extends AbstractTickableSoundInstance {
        private int idle;
        private float goal;

        FlowSound() {
            super(FLOW, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            volume = 0.01f;
        }

        void follow(ClientShip ship, Pose3dc pose, Vec3 ear) {
            Vector3d p = new Vector3d(), best = new Vector3d();
            double loudest = 0, total = 0;
            for (WaterPayload.Jet jet : ship.jets) {
                pose.transformPosition(p.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
                double s = (jet.flow() + jet.air()) / (p.distanceSquared(ear.x, ear.y, ear.z) + 16);
                total += jet.flow();
                if (s > loudest) {
                    loudest = s;
                    best.set(p);
                }
            }
            if (loudest <= 0) return;
            idle = 0;
            x = best.x;
            y = best.y;
            z = best.z;
            goal = (float) (Math.min(1, 0.2 + 0.25 * Math.log1p(total)) * Config.VOLUMEN.get());
            pitch = (float) Math.max(0.65, 1.25 - 0.15 * Math.log1p(total));
        }

        @Override
        public void tick() {
            if (++idle > 15) goal = 0;
            volume += (goal - volume) * 0.15f;
            if (idle > 60) stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
