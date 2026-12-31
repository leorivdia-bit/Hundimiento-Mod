package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Salpicaduras, burbujas de aire que escapa, ruido del agua y crujidos del casco. */
final class Effects {
    static final SoundEvent FLOW = sound("agua_entrando");
    private static final SoundEvent BUBBLES = sound("burbujas"), WOOD = sound("madera_cruje"), METAL = sound("metal_cruje");

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(Hundimiento.id(name));
    }

    private Effects() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        for (ClientShip ship : ClientShips.all()) {
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            ship.lights.tick(mc.level, body, ear);
            if (ship.layout == null || ship.sim == null) continue;
            if (mc.level.getGameTime() % 10 == 0) ship.findSea(mc.level, body);
            Pose3dc pose = body.logicalPose();
            ship.wake.tick(mc.level, ship, body, ear);
            ship.feel(body);
            ship.level();
            ship.updatePose(pose);
            ship.running.tick(mc.level, pose, ear);
            ship.aboard.tick(mc.level, body, pose, ear);
            slap(mc.level, ship, pose, ear);
            if (ship.smoke.length > 0 && Config.PARTICULAS.get()) Haze.plumes(mc.level, ship, pose, ear);
            if (ship.jets.length > 0) {
                ship.updatePose(pose);
                if (Config.PARTICULAS.get()) particles(mc.level, ship, pose, ear);
                sound(mc.level, ship, pose, ear);
            }
            creak(mc.level, ship, body, pose, ear);
            if (Config.PARTICULAS.get() && ship.drowned(body.boundingBox())) murk(mc.level, body, ear);
            if (Config.PARTICULAS.get()) drip(mc.level, ship, body, pose, ear);
        }
    }

    /** Sobre una cubierta con la sala de abajo inundada los pasos suenan mas apagados y chapotean. */
    static void onStep(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition event) {
        muffle(event, event.getPosition());
    }

    static void onStep(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity event) {
        muffle(event, event.getEntity().position());
    }

    private static void muffle(net.neoforged.neoforge.event.PlayLevelSoundEvent event, Vec3 at) {
        if (!(event.getLevel() instanceof ClientLevel level) || event.getSound() == null || !event.getSound().value().getLocation().getPath().endsWith(".step")) return;
        for (ClientShip ship : ClientShips.all()) {
            ClientSubLevel body = ship.layout == null || ship.sim == null ? null : ClientShips.body(ship);
            if (body == null || !body.boundingBox().contains(at.x, at.y, at.z)) continue;
            for (double down = 0.5; down < 3; down += 0.8) {
                int room = ship.roomAt(body, body.logicalPose(), at.x, at.y - down, at.z, new Vector3d());
                if (room == 0 || ship.sim.water[room] < 0.35 * ship.layout.roomCells[room] || ship.sim.level[room] > at.y) continue;
                double full = Math.max(0, 1 - (at.y - ship.sim.level[room]) / 3);
                event.setNewPitch(event.getOriginalPitch() * (float) (1 - 0.3 * full));
                if (level.random.nextInt(3) == 0) level.playLocalSound(at.x, at.y - 1, at.z, SoundEvents.GENERIC_SWIM, SoundSource.BLOCKS, (float) (0.12 * full * Config.VOLUMEN.get()), 0.6f, false);
                return;
            }
        }
    }

    /** Cerca de un pecio el agua esta turbia: cae nieve marina y se levanta polvo fino. */
    private static void murk(ClientLevel level, ClientSubLevel body, Vec3 ear) {
        if (!level.getFluidState(BlockPos.containing(ear)).is(FluidTags.WATER)) return;
        var box = body.boundingBox();
        double dx = Math.max(0, Math.max(box.minX() - ear.x, ear.x - box.maxX())), dy = Math.max(0, Math.max(box.minY() - ear.y, ear.y - box.maxY())), dz = Math.max(0, Math.max(box.minZ() - ear.z, ear.z - box.maxZ()));
        double far = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (far > 30) return;
        if (body.logicalPose().position().distance(body.lastPose().position()) < 0.02) SiltCloud.stir(level, body, ear);
        for (int k = 0; k < 3; k++) if (level.random.nextDouble() > far / 30) {
            level.addParticle(ParticleTypes.WHITE_ASH, ear.x + (level.random.nextDouble() - 0.5) * 22, ear.y + (level.random.nextDouble() - 0.3) * 12, ear.z + (level.random.nextDouble() - 0.5) * 22, 0, -0.01, 0);
        }
    }

    /** Una burbuja. Dentro de una sala solo sube hasta la superficie del agua de esa sala: para el juego, lo que hay ahi sigue siendo mar. */
    private static void bubble(ClientShip ship, Pose3dc pose, net.minecraft.core.particles.ParticleOptions kind, double x, double y, double z, double vx, double vy, double vz) {
        Minecraft mc = Minecraft.getInstance();
        int room = ship.roomAt(null, pose, x, y, z, new Vector3d());
        double left = room == 0 ? 1e9 : ship.sim.level[room] - y;
        if (room != 0 && (ship.sim.water[room] < 0.05 || left < 0.1)) return;
        var p = mc.particleEngine.createParticle(kind, x, y, z, vx, vy, vz);
        if (p != null && room != 0) p.setLifetime((int) Math.max(1, Math.min(p.getLifetime(), left / (kind == ParticleTypes.BUBBLE ? 0.035 : 0.1))));
    }

    private static void particles(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        RandomSource random = level.random;
        int budget = 160;
        Vector3d p = new Vector3d(), n = new Vector3d();
        // Un pecio lleno ya no tiene aire que soltar, aunque el agua se siga moviendo por dentro.
        double water = 0;
        for (float w : ship.target) water += w;
        boolean full = water > 0.95 * ship.layout.totalRoomCells();
        for (WaterPayload.Jet jet : ship.jets) {
            if (budget <= 0) return;
            pose.transformPosition(p.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
            double distance = p.distance(ear.x, ear.y, ear.z);
            if (distance > 80) continue;
            float detail = distance < 24 ? 1 : 0.4f;
            if (!ship.watched) {
                budget -= bubbles(level, random, jet, p, detail, full);
                continue;
            }
            Stream fall = ship.streams.get(Stream.key(jet));
            if (fall != null && fall.shown()) {
                Vector3d end = new Vector3d();
                int count = (int) (Math.min(14, 1 + jet.flow() * 2.5f * detail) * Math.min(1, fall.strength * 1.5f));
                budget -= count;
                for (int i = 0; i < count; i++) {
                    // A lo largo de toda la linea en la que cae.
                    fall.end(random.nextInt(fall.columns + 1), end);
                    double spread = Math.min(1.2, 0.5 + fall.width / fall.columns);
                    level.addParticle(ParticleTypes.SPLASH, end.x + (random.nextDouble() - 0.5) * spread, end.y + 0.1, end.z + (random.nextDouble() - 0.5) * spread, 0, 0.15, 0);
                }
                int column = random.nextInt(fall.columns + 1);
                fall.end(column, end);
                if (fall.wet[column] && random.nextFloat() < detail) {
                    // Burbujas que el chorro mete bajo la superficie, y gotas que saltan alrededor.
                    int plunge = Math.min(5, 1 + (int) (jet.flow() * fall.speed * 0.15f));
                    for (int i = 0; i < plunge; i++) {
                        fall.end(random.nextInt(fall.columns + 1), end);
                        bubble(ship, pose, ParticleTypes.BUBBLE, end.x + (random.nextDouble() - 0.5) * 0.8, end.y - 0.3 - random.nextDouble() * 1.4, end.z + (random.nextDouble() - 0.5) * 0.8, 0, -0.1, 0);
                    }
                    budget -= plunge;
                }
                // Agua pulverizada donde rompe un chorro fuerte.
                if (jet.flow() * fall.speed > 8 && random.nextFloat() < 0.5f * detail && level.getFluidState(BlockPos.containing(end.x, end.y + 0.8, end.z)).isEmpty()) {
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
                bubble(ship, pose, air ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.BUBBLE, x, y, z, 0, air ? 0.12 : 0, 0);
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

    /** Un barco bajo el agua visto desde fuera: por los huecos solo sale aire, en burbujas sueltas que suben. Devuelve cuantas. */
    private static int bubbles(ClientLevel level, RandomSource random, WaterPayload.Jet jet, Vector3d p, float detail, boolean full) {
        double air = jet.air() * 1.5 + (jet.crack() || full ? 0 : 0.12 * jet.flow());
        int count = (int) Math.min(6, air * detail) + (random.nextDouble() < air * detail % 1 ? 1 : 0);
        for (int i = 0; i < count; i++) {
            level.addParticle(ParticleTypes.BUBBLE_COLUMN_UP, p.x + (random.nextDouble() - 0.5) * (jet.ex() * 2 + 0.3), p.y + (random.nextDouble() - 0.5) * (jet.ey() * 2 + 0.3),
                    p.z + (random.nextDouble() - 0.5) * (jet.ez() * 2 + 0.3), 0, 0.08 + random.nextDouble() * 0.08, 0);
        }
        return count;
    }

    /** El casco recien sacado del mar chorrea: mucho al principio, despues gotas sueltas. */
    private static void drip(ClientLevel level, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 ear) {
        var box = body.boundingBox();
        double cx = (box.minX() + box.maxX()) / 2, cz = (box.minZ() + box.maxZ()) / 2;
        if (level.getFluidState(BlockPos.containing(cx, box.minY() + 0.3, cz)).is(FluidTags.WATER)) {
            ship.soaked = 1;
            return;
        }
        if (ship.soaked <= 0) return;
        ship.soaked -= 1 / 280f;
        double dx = Math.max(0, Math.max(box.minX() - ear.x, ear.x - box.maxX())), dz = Math.max(0, Math.max(box.minZ() - ear.z, ear.z - box.maxZ()));
        if (dx * dx + dz * dz > 70 * 70) return;
        RandomSource random = level.random;
        HullLayout l = ship.layout;
        int count = (int) Math.ceil(70 * ship.soaked * ship.soaked);
        Vector3d p = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < count; k++) {
            int x = l.ox + 1 + random.nextInt(Math.max(1, l.nx - 2)), z = l.oz + 1 + random.nextInt(Math.max(1, l.nz - 2));
            // Primer bloque del casco visto desde abajo.
            for (int y = l.oy; y < l.oy + l.ny; y++) {
                if (level.getBlockState(at.set(x, y, z)).isAir()) continue;
                pose.transformPosition(p.set(x + random.nextDouble(), y - 0.06, z + random.nextDouble()));
                level.addParticle(ParticleTypes.FALLING_WATER, p.x, p.y, p.z, 0, 0, 0);
                break;
            }
        }
    }

    // ---------------------------------------------------------------- sonido

    /** El agua suelta golpea contra las paredes de la sala. */
    private static void slap(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        double master = Config.VOLUMEN.get();
        if (master <= 0 || --ship.nextSlap > 0 || !ship.watched) return;
        HullLayout l = ship.layout;
        for (int r = 1; r <= l.roomCount; r++) {
            double speed = ship.sim.churn(r);
            if (ship.sim.water[r] < 4 || speed < 0.9 || l.brickStart[r] == l.brickStart[r + 1]) continue;
            int b = l.brickStart[r] + level.random.nextInt(l.brickStart[r + 1] - l.brickStart[r]);
            Vector3d p = pose.transformPosition(new Vector3d(l.ox + l.bx[b], l.oy + l.by[b], l.oz + l.bz[b]));
            if (p.distanceSquared(ear.x, ear.y, ear.z) > 24 * 24) continue;
            float volume = (float) (master * Math.min(0.5, 0.06 + 0.05 * speed + 0.004 * Math.sqrt(ship.sim.water[r])));
            level.playLocalSound(p.x, ship.sim.level[r], p.z, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, volume, 0.5f + 0.2f * level.random.nextFloat(), false);
            ship.nextSlap = 22 + level.random.nextInt(20);
            return;
        }
    }

    /** Un rumor suave en el hueco que mas se oye; con poca agua apenas un hilo, con mucha mas grave. */
    private static void sound(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        double master = Config.VOLUMEN.get();
        if (master <= 0 || --ship.nextFlowSound > 0) return;
        Vector3d p = new Vector3d(), best = new Vector3d();
        double loudest = 0, total = 0;
        boolean air = false, hissing = false;
        for (WaterPayload.Jet jet : ship.jets) {
            pose.transformPosition(p.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
            double s = (jet.flow() + jet.air() * 0.5) / (p.distanceSquared(ear.x, ear.y, ear.z) + 9);
            total += jet.flow();
            if (s > loudest) {
                loudest = s;
                best.set(p);
                air = jet.air() > 0 && jet.flow() < 0.3f;
                // Por encima del agua el aire que se va por una rendija silba.
                hissing = air && level.getFluidState(BlockPos.containing(p.x, p.y, p.z)).isEmpty();
            }
        }
        ship.nextFlowSound = 28 + level.random.nextInt(14);
        if (loudest <= 0 || best.distanceSquared(ear.x, ear.y, ear.z) > 28 * 28) return;
        float volume = (float) (master * Math.min(0.45, 0.10 + 0.09 * Math.log1p(total)));
        float pitch = (float) Math.max(0.6, 1.05 - 0.1 * Math.log1p(total)) + (level.random.nextFloat() - 0.5f) * 0.08f;
        level.playLocalSound(best.x, best.y, best.z, air ? hissing ? com.leorivdia.hundimiento.Sounds.WHISTLE : BUBBLES : FLOW, SoundSource.BLOCKS, hissing && air ? volume * 1.4f : volume, pitch, false);
    }

    /** Crujidos sueltos y lejanos mientras el casco trabaja: mas frecuentes cuanto mas inclinado. */
    private static void creak(ClientLevel level, ClientShip ship, ClientSubLevel body, Pose3dc pose, Vec3 ear) {
        double master = Config.VOLUMEN.get(), water = 0;
        if (master <= 0 || level.random.nextInt(200) != 0) return;
        for (float w : ship.target) water += w;
        double cells = ship.layout.totalRoomCells();
        if (cells < 60 || water < cells * 0.05 || water > cells * 0.97) return;
        double tilt = Math.acos(Math.min(1, Math.abs(ship.up.y)));
        if (level.random.nextDouble() > 0.2 + tilt) return;
        // Sale de un bloque del casco cercano al jugador, y suena segun de que esta hecho.
        Vector3d local = pose.transformPositionInverse(new Vector3d(ear.x, ear.y, ear.z));
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 24; k++) {
            at.set(local.x + level.random.nextInt(17) - 8, local.y + level.random.nextInt(9) - 4, local.z + level.random.nextInt(17) - 8);
            BlockState state = level.getBlockState(at);
            if (state.isAir() || state.getCollisionShape(level, at).isEmpty()) continue;
            boolean metal = state.is(BlockTags.MINEABLE_WITH_PICKAXE);
            Vector3d p = pose.transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
            float pitch = 0.5f + level.random.nextFloat() * 0.12f;
            level.playLocalSound(p.x, p.y, p.z, metal ? METAL : WOOD, SoundSource.BLOCKS, (float) (master * (0.12 + 0.12 * level.random.nextFloat())), pitch, true);
            return;
        }
    }
}
