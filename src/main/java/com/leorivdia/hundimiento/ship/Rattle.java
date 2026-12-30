package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.SolidBricks;
import com.leorivdia.hundimiento.core.Strain;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que a bordo no esta sujeto. Segun se va inclinando el barco se caen las macetas, los jarrones y las velas, y cada tantos grados se va de golpe todo
 * lo demas: es el estruendo que contaban los de los botes del Titanic. La campana suena sola con las sacudidas.
 */
final class Rattle {
    /** Grados a los que se suelta otra tanda. */
    private static final int[] STEPS = {14, 24, 35, 47, 62};

    private final List<BlockPos> bells = new ArrayList<>(), fragile = new ArrayList<>();
    private final Vector3d last = new Vector3d(), motion = new Vector3d(), now3 = new Vector3d();
    private boolean moved;
    private long looked = Long.MIN_VALUE / 2, quiet;
    private int step;
    private final List<long[]> crashes = new ArrayList<>();

    void tick(ServerLevel level, Ship ship, long now) {
        Pose3dc pose = ship.body.logicalPose();
        var q = pose.orientation();
        double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, 1 - 2 * (q.x() * q.x() + q.z() * q.z())))));
        // La sacudida es lo que cambia la velocidad en un cuarto de segundo, en m/s.
        now3.set(pose.position()).sub(last).mul(4);
        double jolt = moved ? now3.distance(motion) : 0;
        motion.set(now3);
        last.set(pose.position());
        moved = true;
        if (jolt > 50) jolt = 0;
        if (tilt < 10 && jolt < 0.6) {
            if (tilt < 6) step = 0;
            return;
        }
        if (now - looked > 600) look(ship, now);
        RandomSource random = level.random;
        if (!bells.isEmpty() && (jolt > 0.6 || tilt > 18 && random.nextInt(30) == 0)) for (BlockPos at : bells) ring(level, pose, at, random);
        drop(level, tilt, jolt, random);
        crash(level, ship, pose, tilt, now, random);
    }

    private void look(Ship ship, long now) {
        looked = now;
        bells.clear();
        fragile.clear();
        for (PlotChunkHolder holder : ship.body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir() || !sections[i].maybeHas(s -> s.getBlock() instanceof BellBlock || fragile(s))) continue;
                int x0 = chunk.getPos().getMinBlockX(), y0 = chunk.getSectionYFromSectionIndex(i) << 4, z0 = chunk.getPos().getMinBlockZ();
                for (int k = 0; k < 4096; k++) {
                    BlockState s = sections[i].getBlockState(k & 15, k >> 8, k >> 4 & 15);
                    boolean bell = s.getBlock() instanceof BellBlock;
                    if (bell || fragile(s)) (bell ? bells : fragile).add(new BlockPos(x0 + (k & 15), y0 + (k >> 8), z0 + (k >> 4 & 15)));
                }
            }
        }
    }

    private static boolean fragile(BlockState state) {
        Block b = state.getBlock();
        return b instanceof FlowerPotBlock || b instanceof DecoratedPotBlock || b instanceof CandleBlock || b instanceof CakeBlock;
    }

    private static void ring(ServerLevel level, Pose3dc pose, BlockPos at, RandomSource random) {
        if (!(level.getBlockState(at).getBlock() instanceof BellBlock bell)) return;
        Vector3d p = pose.transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
        if (ShipWater.isUnder(level, p.x, p.y, p.z)) return;
        bell.attemptToRing(null, level, at, Direction.from2DDataValue(random.nextInt(4)));
    }

    /** Cada cosa aguanta lo suyo; un golpe fuerte la tira aunque el barco siga derecho. */
    private void drop(ServerLevel level, double tilt, double jolt, RandomSource random) {
        for (int k = fragile.size() - 1; k >= 0; k--) {
            BlockPos at = fragile.get(k);
            double holds = 21 + 26 * Strain.hash(at.getX(), at.getY(), at.getZ());
            if (tilt < holds && jolt < 0.09 * holds || random.nextInt(3) > 0) continue;
            fragile.remove(k);
            if (fragile(level.getBlockState(at))) level.destroyBlock(at, true);
        }
    }

    /** Tandas de cosas que se van contra el mamparo, primero en una sala y luego en otra. */
    private void crash(ServerLevel level, Ship ship, Pose3dc pose, double tilt, long now, RandomSource random) {
        HullLayout layout = ship.sim() == null ? null : ship.sim().layout;
        if (layout == null || layout.roomCount < 2) return;
        if (step < STEPS.length && tilt > STEPS[step] && now > quiet) {
            step++;
            quiet = now + 160;
            int many = (int) Math.min(5, 1 + layout.totalRoomCells() / 900);
            for (int k = 0; k < many; k++) crashes.add(new long[]{now + 14L * k + random.nextInt(20)});
        }
        SolidBricks s = layout.solids;
        for (int k = crashes.size() - 1; k >= 0; k--) {
            if (crashes.get(k)[0] > now) continue;
            crashes.remove(k);
            if (s.count == 0) continue;
            int b = random.nextInt(s.count);
            Vector3d p = pose.transformPosition(new Vector3d(layout.ox + s.x[b], layout.oy + s.y[b], layout.oz + s.z[b]));
            level.playSound(null, p.x, p.y, p.z, Sounds.CRASH, SoundSource.BLOCKS, ShipWater.isUnder(level, p.x, p.y, p.z) ? 1.2f : 2.4f, 0.8f + 0.35f * random.nextFloat());
        }
    }
}
