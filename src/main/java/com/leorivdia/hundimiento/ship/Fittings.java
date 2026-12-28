package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.FloodSim;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Lo que el agua estropea a bordo: apaga y arranca antorchas, empapa esponjas y revienta puertas de madera. */
final class Fittings {
    /** Diferencia de altura de agua, en metros, que aguanta una puerta de madera cerrada. */
    private static final double DOOR_LIMIT = 4;
    private static final int PER_PASS = 12;

    private final LongOpenHashSet fragile = new LongOpenHashSet(), doors = new LongOpenHashSet(), sponges = new LongOpenHashSet();
    private final Vector3d tmp = new Vector3d();

    void track(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        if (washable(state)) fragile.add(key);
        else fragile.remove(key);
        if (state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand() && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) doors.add(key);
        else doors.remove(key);
        if (state.is(Blocks.SPONGE)) sponges.add(key);
        else sponges.remove(key);
    }

    private static boolean washable(BlockState state) {
        Block b = state.getBlock();
        return b instanceof BaseTorchBlock || b instanceof RedStoneWireBlock || b instanceof BushBlock || b instanceof BaseFireBlock
                || (b instanceof CampfireBlock || b instanceof CandleBlock) && state.getValue(BlockStateProperties.LIT);
    }

    void tick(ServerLevel level, Ship ship) {
        FloodSim sim = ship.sim();
        LongArrayList soaked = new LongArrayList();
        for (LongIterator it = fragile.iterator(); it.hasNext() && soaked.size() < PER_PASS; ) {
            long key = it.nextLong();
            if (underwater(ship, sim, BlockPos.of(key))) soaked.add(key);
        }
        for (long key : soaked) {
            BlockPos pos = BlockPos.of(key);
            BlockState state = level.getBlockState(pos);
            fragile.remove(key);
            if (!washable(state)) continue;
            if (state.hasProperty(BlockStateProperties.LIT) && !(state.getBlock() instanceof BaseTorchBlock)) {
                level.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3f, 1.2f);
            } else {
                level.destroyBlock(pos, true);
            }
        }
        for (long key : sponges.toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (!underwater(ship, sim, next) || !ship.takeWater(next, 65, false)) continue;
                level.setBlock(pos, Blocks.WET_SPONGE.defaultBlockState(), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.SPONGE_ABSORB, SoundSource.BLOCKS, 1, 1);
                break;
            }
        }
        if (Config.PUERTAS_CEDEN.get()) doors(level, ship, sim);
    }

    private boolean underwater(Ship ship, FloodSim sim, BlockPos pos) {
        int room = ship.roomAt(pos);
        if (room == 0 || sim.water[room] < 0.05) return false;
        return ship.body.logicalPose().transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5)).y < sim.level[room];
    }

    private void doors(ServerLevel level, Ship ship, FloodSim sim) {
        Pose3dc pose = ship.body.logicalPose();
        for (long key : doors.toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.OPEN)) continue;
            Direction facing = state.getValue(DoorBlock.FACING);
            pose.transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5));
            double front = ship.headAt(pos.relative(facing), tmp.x, tmp.y, tmp.z), back = ship.headAt(pos.relative(facing.getOpposite()), tmp.x, tmp.y, tmp.z);
            if (Math.abs(front - back) < DOOR_LIMIT) continue;
            doors.remove(key);
            level.playSound(null, pos, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.8f, 0.8f);
            level.destroyBlock(pos, true);
        }
    }
}
