package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Toughness;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.List;

/** El terreno contra el que choca un barco: la arena se aparta y forma un reborde, la roca salta en pedazos. */
final class Seabed {
    private Seabed() {
    }

    /** El bloque de terreno cede. away es la direccion horizontal que se aleja del barco. */
    static void yield(ServerLevel level, BlockPos pos, BlockState state, Vector3d away, Vector3d velocity, RandomSource random) {
        boolean wet = !level.getFluidState(pos.above()).isEmpty() || !level.getFluidState(pos.relative(net.minecraft.core.Direction.getNearest(-away.x, 0.2, -away.z))).isEmpty();
        BlockState empty = wet ? Fluids.WATER.defaultFluidState().createLegacyBlock() : Blocks.AIR.defaultBlockState();
        if (state.hasBlockEntity()) {
            level.destroyBlock(pos, true);
            return;
        }
        level.setBlock(pos, empty, Block.UPDATE_ALL);
        if (Toughness.isSoil(state) || Toughness.isSnow(state)) {
            if (!pile(level, pos, state, away, random)) {
                Debris.spawn(level, List.of(new Debris.Piece(BlockPos.ZERO, state, null)), new Vector3d(pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5),
                        new Quaternionf(), new Vector3d(away).mul(4).add(0, 4, 0), random);
            }
        } else {
            Vector3d kick = new Vector3d(away).mul(1.5 + 2 * random.nextDouble()).add(0, 1 + 2 * random.nextDouble(), 0).fma(0.3, velocity);
            Debris.spawn(level, List.of(new Debris.Piece(BlockPos.ZERO, state, null)), new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5),
                    new Quaternionf(), kick, random);
        }
    }

    /** Busca, alejandose del casco, el primer sitio donde amontonar la tierra apartada. */
    private static boolean pile(ServerLevel level, BlockPos pos, BlockState state, Vector3d away, RandomSource random) {
        double angle = Math.atan2(away.z, away.x) + (random.nextDouble() - 0.5) * 1.2;
        double dx = Math.cos(angle), dz = Math.sin(angle);
        for (int d = 2 + random.nextInt(2); d < 28; d++) {
            BlockPos.MutableBlockPos at = BlockPos.containing(pos.getX() + 0.5 + dx * d, pos.getY(), pos.getZ() + 0.5 + dz * d).mutable();
            if (!level.isLoaded(at)) return false;
            for (int k = 0; k < 6 && !level.getBlockState(at).canBeReplaced(); k++) at.move(0, 1, 0);
            for (int k = 0; k < 8 && level.getBlockState(at.below()).canBeReplaced(); k++) at.move(0, -1, 0);
            if (!level.getBlockState(at).canBeReplaced() || level.getBlockState(at.below()).canBeReplaced()) continue;
            if (ShipManager.touches(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)) continue;
            level.setBlock(at.immutable(), state, Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    /** Nube de sedimento que levanta el casco al tocar fondo. */
    static void cloud(ServerLevel level, BlockPos pos, BlockState state, double strength) {
        double x = pos.getX() + 0.5, y = pos.getY() + 1, z = pos.getZ() + 0.5;
        int n = (int) Math.min(10, 2 + strength * 1.5);
        plume(level, x, y, z, 0, 0, state, strength, 2.2, 1 + n / 4);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), x, y, z, n, 0.6, 0.2, 0.6, 0.1);
        if (!level.getFluidState(pos.above()).isEmpty()) level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, y, z, n / 2 + 1, 0.6, 0.3, 0.6, 0.1);
    }

    /** Una bocanada de sedimento en el agua, que se ve desde lejos y tarda en posarse. size es lo ancha que llega a ser, en bloques. */
    static void plume(ServerLevel level, double x, double y, double z, double vx, double vz, BlockState state, double strength, double size, int count) {
        BlockPos at = BlockPos.containing(x, y, z);
        if (level.getFluidState(at).isEmpty() && level.getFluidState(at.above()).isEmpty()) return;
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(level, null, x, y, z, 220, new com.leorivdia.hundimiento.net.SiltPayload(x, y, z, (float) vx, (float) Math.min(0.22, 0.03 + 0.022 * strength), (float) vz,
                (float) (0.6 * size), (float) size, state.getMapColor(level, at).col, count));
    }
}
