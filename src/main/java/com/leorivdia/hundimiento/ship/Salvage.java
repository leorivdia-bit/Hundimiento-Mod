package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

/**
 * Reflotar un pecio: globos llenos de aire tiran de el desde la cubierta, lo enderezan, lo sacan despacio a la superficie y lo sostienen
 * mientras se repara, como los cajones que pusieron a flote el Costa Concordia. Lo que mas cuesta es despegarlo del fondo: hay que
 * apartar con agua a presion la arena que lo agarra y tirar bastante mas de lo que pesa.
 */
final class Salvage {
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private double seconds, idle, extra;
    private boolean out, free;
    private double from = Double.NaN;

    /** Lo que tienen que tirar los globos. lift es lo que ya flota solo y rise la velocidad a la que sube. */
    double pull(double weight, double lift, double exposed, double rise, double dt) {
        seconds += dt;
        // Clavado en el fondo, se hinchan cada vez mas; en cuanto sube, se les va soltando aire.
        if (exposed < 0.2 && rise < 0.5) extra = Math.min(1.2, extra + 0.12 * dt);
        else extra = Math.max(0, extra - (rise > 1.2 ? 1.5 : 0.4) * dt);
        double want = weight * (1 + extra + Math.max(-0.12, Math.min(0.12, 0.6 * (0.55 - exposed))));
        double pull = Math.max(0, want - lift) * Math.min(1, seconds / 5);
        idle = pull > 0 ? 0 : idle + dt;
        return pull;
    }

    /** Devuelve true cuando el barco ya flota por su cuenta y los globos sobran. */
    boolean tick(ServerLevel level, Ship ship, long now) {
        double exposed = ship.exposed(), y = ship.body.logicalPose().position().y();
        if (Double.isNaN(from)) from = y;
        if (!free && y > from + 5) free = true;
        if (!free && now % 2 == 0) loosen(level, ship);
        BoundingBox3dc box = ship.body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, rx = (box.maxX() - box.minX()) / 3, rz = (box.maxZ() - box.minZ()) / 3, sea = ship.seaOver(x, z);
        if (!out && sea > SeaMap.DRY / 2 && box.maxY() > sea + 0.5) {
            out = true;
            level.sendParticles(ParticleTypes.SPLASH, x, sea + 0.3, z, 400, rx, 0.4, rz, 0.4);
            level.sendParticles(ParticleTypes.CLOUD, x, sea + 0.5, z, 60, rx, 0.5, rz, 0.05);
            level.playSound(null, x, sea, z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.BLOCKS, 3, 0.5f);
        }
        if (!out && now % 3 == 0) {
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

    /** Aparta la tierra que toca el casco por los lados y por encima; la que tiene debajo se queda. */
    private void loosen(ServerLevel level, Ship ship) {
        var solids = ship.sim().layout.solids;
        var l = ship.sim().layout;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d p = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int washed = 0;
        for (int k = 0; k < 160 && washed < 60 && solids.count > 0; k++) {
            int b = level.random.nextInt(solids.count);
            pose.transformPosition(p.set(l.ox + solids.x[b], l.oy + solids.y[b], l.oz + solids.z[b]));
            for (int dy = 0; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                at.set(Math.floor(p.x) + dx, Math.floor(p.y) + dy, Math.floor(p.z) + dz);
                if (!level.isLoaded(at)) continue;
                BlockState state = level.getBlockState(at);
                if (!Toughness.isSoil(state) || state.hasBlockEntity()) continue;
                level.setBlock(at, ship.seaOver(p.x, p.z) > at.getY() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), UPDATE);
                if (washed++ % 12 == 0) Seabed.cloud(level, at.immutable(), state, 1.5);
            }
        }
    }
}
