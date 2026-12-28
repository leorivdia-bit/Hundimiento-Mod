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
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Salpicaduras, burbujas de aire que escapa, ruido del agua y crujidos del casco. */
final class Effects {
    private static final SoundEvent FLOW = sound("agua_entrando"), BUBBLES = sound("burbujas"), WOOD = sound("madera_cruje"), METAL = sound("metal_cruje");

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
            Cracks.tick(mc, ship, body, ear);
            ship.lights.tick(mc.level, body, ear);
            if (ship.layout == null || ship.sim == null) continue;
            if (mc.level.getGameTime() % 10 == 0) ship.findSea(mc.level, body);
            Pose3dc pose = body.logicalPose();
            ship.wake.tick(mc.level, ship, body, ear);
            if (ship.smoke.length > 0 && Config.PARTICULAS.get()) Haze.plumes(mc.level, ship, pose, ear);
            if (ship.jets.length > 0) {
                ship.updatePose(pose);
                if (Config.PARTICULAS.get()) particles(mc.level, ship, pose, ear);
                sound(mc.level, ship, pose, ear);
            }
            creak(mc.level, ship, body, pose, ear);
            if (Config.PARTICULAS.get()) drip(mc.level, ship, body, pose, ear);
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
                if (path.intoWater && random.nextFloat() < detail) {
                    // Burbujas que el chorro mete bajo la superficie, y gotas que saltan alrededor.
                    int plunge = Math.min(5, 1 + (int) (jet.flow() * path.speed * 0.15f));
                    for (int i = 0; i < plunge; i++) {
                        level.addParticle(ParticleTypes.BUBBLE, end.x + (random.nextDouble() - 0.5) * (path.halfWidth * 2 + 0.6), end.y - 0.3 - random.nextDouble() * 1.4,
                                end.z + (random.nextDouble() - 0.5) * (path.halfWidth * 2 + 0.6), v.x * 0.02, -0.1, v.z * 0.02);
                    }
                    budget -= plunge;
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

    /** Un rumor suave en el hueco que mas se oye; con poca agua apenas un hilo, con mucha mas grave. */
    private static void sound(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        double master = Config.VOLUMEN.get();
        if (master <= 0 || --ship.nextFlowSound > 0) return;
        Vector3d p = new Vector3d(), best = new Vector3d();
        double loudest = 0, total = 0;
        boolean air = false;
        for (WaterPayload.Jet jet : ship.jets) {
            pose.transformPosition(p.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
            double s = (jet.flow() + jet.air() * 0.5) / (p.distanceSquared(ear.x, ear.y, ear.z) + 9);
            total += jet.flow();
            if (s > loudest) {
                loudest = s;
                best.set(p);
                air = jet.air() > 0 && jet.flow() < 0.3f;
            }
        }
        ship.nextFlowSound = 28 + level.random.nextInt(14);
        if (loudest <= 0 || best.distanceSquared(ear.x, ear.y, ear.z) > 28 * 28) return;
        float volume = (float) (master * Math.min(0.45, 0.10 + 0.09 * Math.log1p(total)));
        float pitch = (float) Math.max(0.6, 1.05 - 0.1 * Math.log1p(total)) + (level.random.nextFloat() - 0.5f) * 0.08f;
        level.playLocalSound(best.x, best.y, best.z, air ? BUBBLES : FLOW, SoundSource.BLOCKS, volume, pitch, false);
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
