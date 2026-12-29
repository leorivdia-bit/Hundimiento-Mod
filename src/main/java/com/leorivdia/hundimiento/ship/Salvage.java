package com.leorivdia.hundimiento.ship;

import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;

/**
 * Reflotar un pecio: globos llenos de aire tiran de el desde la cubierta, lo enderezan, lo sacan despacio a la superficie y lo sostienen
 * mientras se repara, como los cajones que pusieron a flote el Costa Concordia.
 */
final class Salvage {
    private double seconds, idle, pull;
    private boolean out;

    /** Lo que tienen que tirar los globos: algo mas de lo que pesa mientras sube, y lo justo para dejarlo asomando. lift es lo que ya flota solo. */
    double pull(double weight, double lift, double exposed, double dt) {
        seconds += dt;
        // Se hinchan poco a poco: primero tiene que soltarse del barro.
        double want = weight * (1 + Math.max(-0.12, Math.min(0.12, 0.6 * (0.55 - exposed))));
        pull = Math.max(0, want - lift) * Math.min(1, seconds / 6);
        idle = pull > 0 ? 0 : idle + dt;
        return pull;
    }

    /** Devuelve true cuando el barco ya flota por su cuenta y los globos sobran. */
    boolean tick(ServerLevel level, Ship ship, long now) {
        double exposed = ship.exposed();
        if (!out && exposed > 0.04) {
            out = true;
            BoundingBox3dc box = ship.body.boundingBox();
            double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, y = ship.seaOver(x, z), rx = (box.maxX() - box.minX()) / 3, rz = (box.maxZ() - box.minZ()) / 3;
            level.sendParticles(ParticleTypes.SPLASH, x, y + 0.3, z, 400, rx, 0.4, rz, 0.4);
            level.sendParticles(ParticleTypes.CLOUD, x, y + 0.5, z, 60, rx, 0.5, rz, 0.05);
            level.playSound(null, x, y, z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.BLOCKS, 3, 0.5f);
        }
        if (exposed < 0.1 && now % 3 == 0) {
            for (int k = 0; k < 3; k++) {
                Vector3d p = ship.somewhere(level.random);
                level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, p.x, p.y + 0.5, p.z, 8, 0.8, 0.6, 0.8, 0.1);
            }
            if (now % 60 == 0) {
                Vector3d p = ship.somewhere(level.random);
                level.playSound(null, p.x, p.y, p.z, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 2.5f, 0.6f);
            }
        }
        return seconds > 20 && idle > 10;
    }
}
