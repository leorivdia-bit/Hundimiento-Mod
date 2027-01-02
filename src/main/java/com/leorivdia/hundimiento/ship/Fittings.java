package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.plate.PortBlock;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.core.FloodSim;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import com.leorivdia.hundimiento.wreck.Toughness;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

/** Lo que el agua estropea a bordo: apaga y arranca antorchas, empapa esponjas y revienta puertas, trampillas y ventanas. */
final class Fittings {
    private static final int PER_PASS = 12;

    private final LongOpenHashSet fragile = new LongOpenHashSet(), weak = new LongOpenHashSet(), sponges = new LongOpenHashSet();
    private final Vector3d tmp = new Vector3d();

    void track(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        if (washable(state)) fragile.add(key);
        else fragile.remove(key);
        if (weak(state)) weak.add(key);
        else if (weak.remove(key)) strained.remove(key);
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
                Spill.smash(level, pos);
                if (state.getBlock() instanceof BaseFireBlock) {
                    // Agua sobre las brasas: silba y se llena todo de vapor.
                    ship.body.logicalPose().transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5));
                    level.playSound(null, tmp.x, tmp.y, tmp.z, Sounds.STEAM, SoundSource.BLOCKS, 0.8f, 1 + 0.3f * level.random.nextFloat());
                    ShipWater.puff(level, tmp.x, tmp.y + 0.5, tmp.z, 16, 0.6, 0.5, 0.6, 0.07);
                }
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
        if (Config.PUERTAS_CEDEN.get()) {
            barriers(level, ship);
            if (!ship.sunk() && !ship.isTower()) bulkheads(level, ship, ship.isPiece());
        }
    }

    private boolean underwater(Ship ship, FloodSim sim, BlockPos pos) {
        int room = ship.roomAt(pos);
        if (room != 0 && sim.water[room] < 0.05) return false;
        ship.body.logicalPose().transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5));
        // Por fuera del casco, lo que moja es el mar.
        return tmp.y < (room != 0 ? sim.level[room] : ship.seaOver(tmp.x, tmp.z));
    }

    // ---------------------------------------------------------------- puertas, trampillas y ventanas

    /** Cuanta altura de agua aguanta sin sufrir mucho y cuantos segundos tarda en ceder con esa altura. */
    private record Grip(double head, double seconds) {
    }

    private static final Grip WOOD_DOOR = new Grip(1.6, 14), METAL_DOOR = new Grip(5, 35), WOOD_HATCH = new Grip(2.5, 18), METAL_HATCH = new Grip(6, 40),
            WOOD_LID = new Grip(0.5, 2.5), METAL_LID = new Grip(1.2, 3), PANE = new Grip(2.5, 10), GLASS = new Grip(6, 16), HARD_GLASS = new Grip(45, 40),
            PORT = new Grip(8, 22);
    private static final int PASS = 500;

    /** Lo que lleva aguantado cada una, de 0 a 1. */
    private final Long2FloatOpenHashMap strained = new Long2FloatOpenHashMap();
    private int cursor;

    /** Si lo que hay detras sirve de puntal: algo firme que a su vez se apoya en otra cosa. */
    private static boolean braces(ServerLevel level, BlockPos at, Direction flow) {
        BlockState state = level.getBlockState(at);
        if (state.isAir() || state.canBeReplaced() || state.getBlock() instanceof DoorBlock || state.getCollisionShape(level, at).isEmpty()) return false;
        BlockState beyond = level.getBlockState(at.relative(flow)), floor = level.getBlockState(at.below());
        return !beyond.getCollisionShape(level, at.relative(flow)).isEmpty() || !floor.getCollisionShape(level, at.below()).isEmpty();
    }

    private static boolean weak(BlockState state) {
        Block b = state.getBlock();
        if (b instanceof DoorBlock) return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
        if (PortBlock.is(state)) return !PortBlock.isOpen(state);
        return b instanceof TrapDoorBlock && !state.is(BlockPassage.GRATE) || state.getSoundType() == SoundType.GLASS && !state.isAir();
    }

    private static Grip grip(BlockState state) {
        boolean metal = Toughness.isMetal(state);
        if (state.getBlock() instanceof DoorBlock door) return metal || !door.type().canOpenByHand() ? METAL_DOOR : WOOD_DOOR;
        if (state.getBlock() instanceof TrapDoorBlock) return metal ? METAL_HATCH : WOOD_HATCH;
        if (com.leorivdia.hundimiento.plate.PortBlock.is(state)) return PORT;
        if (state.getBlock().getExplosionResistance() > 1) return HARD_GLASS;
        return state.getBlock() instanceof IronBarsBlock ? PANE : GLASS;
    }

    /**
     * Lo que cierra un paso aguanta un rato y luego cede, cada vez mas deprisa cuanta mas agua tiene detras: primero filtra por las
     * juntas, despues cruje y se agrieta, y al final revienta y el agua entra de golpe.
     */
    private void barriers(ServerLevel level, Ship ship) {
        if (weak.isEmpty()) return;
        long[] all = weak.toLongArray();
        int count = Math.min(PASS, all.length);
        double dt = 0.5 * Config.VELOCIDAD.get() * all.length / count, resist = Config.RESISTENCIA.get();
        Pose3dc pose = ship.body.logicalPose();
        int bursts = 0;
        for (int k = 0; k < count && bursts < 6; k++) {
            if (cursor >= all.length) cursor = 0;
            long key = all[cursor++];
            BlockPos pos = BlockPos.of(key);
            BlockState state = level.getBlockState(pos);
            if (!weak(state)) {
                weak.remove(key);
                continue;
            }
            boolean door = state.getBlock() instanceof DoorBlock;
            if ((door || state.getBlock() instanceof TrapDoorBlock) && state.getValue(BlockStateProperties.OPEN)) continue;
            pose.transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + (door ? 1 : 0.5), pos.getZ() + 0.5));
            double x = tmp.x, y = tmp.y, z = tmp.z, push = 0;
            Direction flow = null;
            int held = 0;
            for (Direction d : door ? new Direction[]{state.getValue(DoorBlock.FACING)} : state.getBlock() instanceof TrapDoorBlock ? UPWARD : AXES) {
                BlockPos front = pos.relative(d), back = pos.relative(d.getOpposite());
                // Con media puerta tapada, el agua empuja en la otra media.
                if (door && (ship.isWall(front) || ship.isWall(back))) {
                    front = front.above();
                    back = back.above();
                }
                int a = ship.roomAt(front), b = ship.roomAt(back);
                if (a == b || ship.isWall(front) || ship.isWall(back)) continue;
                double h = ship.headAt(front, x, y, z) - ship.headAt(back, x, y, z);
                if (Math.abs(h) > Math.abs(push)) {
                    push = h;
                    flow = h > 0 ? d.getOpposite() : d;
                }
            }
            // Apuntalada: con un tronco, una valla o lo que sea por el lado seco, aguanta mucho mas. Es lo que hace una tripulacion con maderos y cunas.
            if (flow != null) for (int up = 0; up < (door ? 2 : 1); up++) if (braces(level, pos.above(up).relative(flow), flow)) held++;
            Grip grip = grip(state);
            // Una tapa esta hecha para que el agua la apriete por arriba. Si lo que empuja es el aire de debajo, solo la sujeta su peso.
            if (flow != null && state.getBlock() instanceof TrapDoorBlock) {
                Vector3d up = pose.orientation().transform(new Vector3d(flow.getStepX(), flow.getStepY(), flow.getStepZ()));
                if (up.y > 0.5 && !ShipWater.isUnder(level, x - up.x * 0.6, y - up.y * 0.6, z - up.z * 0.6)) grip = Toughness.isMetal(state) ? METAL_LID : WOOD_LID;
            }
            // No hay dos cristales iguales: unos saltan en cuanto los tapa el mar y otros aguantan hasta muy hondo.
            boolean port = PortBlock.is(state);
            double own = port ? 0.55 + 1.1 * ((pos.asLong() * 0x9E3779B97F4A7C15L >>> 40) / (double) 0x1000000) : 1;
            double load = Math.min(5, Math.abs(push) / (own * grip.head * resist * (1 + 1.2 * held)));
            if (flow == null || load < 0.3) continue;
            float before = strained.get(key), after = (float) (before + dt / grip.seconds * Math.pow(load, 2.2) * (0.7 + 0.6 * level.random.nextDouble()));
            if (after >= 1) {
                bursts++;
                strained.remove(key);
                weak.remove(key);
                burst(level, ship, pos, state, flow, Math.abs(push), x, y, z);
                continue;
            }
            strained.put(key, after);
            int stage = stage(after);
            if (stage == stage(before)) continue;
            // Cada etapa filtra mas y se oye mas.
            // El cristal de un ojo de buey no gotea: se agrieta, cruje y al final revienta de golpe.
            if (port) {
                PortBlock.crack(level, pos, state, x, y, z);
                continue;
            }
            boolean glass = state.getSoundType() == SoundType.GLASS;
            if (glass) {
                ship.trace(pos, flow.get3DDataValue(), 0, 0, 0);
                ship.setWound(pos, 0.2f + 0.2f * stage);
            } else {
                float area = 0.008f + 0.018f * (stage - 1);
                ship.leak(pos, area);
                if (door) ship.leak(pos.above(), area);
            }
            level.playSound(null, x, y, z, glass ? SoundEvents.GLASS_HIT : Toughness.isMetal(state) ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_CLOSE,
                    SoundSource.BLOCKS, 0.5f + 0.2f * stage, 0.55f);
            level.sendParticles(ShipWater.isUnder(level, x + flow.getStepX() * 0.5, y, z + flow.getStepZ() * 0.5) ? ParticleTypes.BUBBLE : ParticleTypes.SPLASH, x + flow.getStepX() * 0.5, y, z + flow.getStepZ() * 0.5, 6 * stage, 0.3, 0.6, 0.3, 0.1);
        }
    }

    /**
     * Al partirse el casco los mamparos quedan torcidos y sin apoyo: con el agua empujando por un lado se abren por las costuras uno
     * tras otro, y la mitad que aun flotaba termina yendose al fondo. En un casco entero aguantan mucho mas, pero tambien tienen un limite: con
     * demasiada agua a un lado y nada al otro se comban y acaban cediendo, como se cree que le paso a uno de los del Titanic.
     */
    private void bulkheads(ServerLevel level, Ship ship, boolean broken) {
        var g = ship.grid();
        if (g == null) return;
        var random = level.random;
        Pose3dc pose = ship.body.logicalPose();
        int opened = 0, layer = g.nx * g.nz;
        for (int k = 0; k < 900 && opened < (broken ? 5 : 2); k++) {
            int i = random.nextInt(g.mask.length);
            if (g.solid[i] == 0 || g.mask[i] != 0) continue;
            BlockPos pos = new BlockPos(g.ox + i % layer % g.nx, g.oy + i / layer, g.oz + i % layer / g.nx);
            for (Direction d : AXES) {
                int a = ship.roomAt(pos.relative(d)), b = ship.roomAt(pos.relative(d.getOpposite()));
                if (a == b || a == 0 || b == 0) continue;
                pose.transformPosition(tmp.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                double push = Math.abs(ship.headAt(pos.relative(d), tmp.x, tmp.y, tmp.z) - ship.headAt(pos.relative(d.getOpposite()), tmp.x, tmp.y, tmp.z));
                double hold = Toughness.pressure(level.getBlockState(pos)) * Config.RESISTENCIA.get();
                // Mucho antes de ceder ya se comba hacia el lado seco, y cruje.
                if (push > 1.5 && push > 0.45 * hold && Toughness.isPlating(level.getBlockState(pos)) && swollen.size() < 14 && random.nextInt(3) == 0) {
                    boolean near = false;
                    for (BlockPos q : swollen) near |= q.distSqr(pos) < 36;
                    if (!near) {
                        swollen.add(pos);
                        boolean ahead = ship.headAt(pos.relative(d), tmp.x, tmp.y, tmp.z) > ship.headAt(pos.relative(d.getOpposite()), tmp.x, tmp.y, tmp.z);
                        ship.plating().bulge(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, ahead ? d.getOpposite() : d, 3.2, Math.min(0.4, 0.4 * push / hold));
                        ship.creak(pos);
                    }
                }
                if (push < 2 || !broken && push < 0.8 * Toughness.pressure(level.getBlockState(pos)) * Config.RESISTENCIA.get() || random.nextDouble() > push / 12) continue;
                opened++;
                ship.setWound(pos, broken ? 0.95f : 0.7f);
                ship.leak(pos, broken ? 0.45f : 0.15f);
                if (random.nextInt(3) == 0) {
                    boolean metal = Toughness.isPlating(level.getBlockState(pos));
                    level.playSound(null, tmp.x, tmp.y, tmp.z, metal ? Sounds.GROAN : Sounds.WOOD_GROAN, SoundSource.BLOCKS, 1.3f, 0.9f);
                }
                break;
            }
        }
    }

    /** Una onda revienta los cristales de cerca y raja los de mas lejos. from va en la parcela del barco. */
    void shatter(ServerLevel level, Ship ship, Vector3d from, double reach) {
        int budget = 160, loud = 0;
        for (long key : weak.toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            double d = Math.sqrt(pos.distToCenterSqr(from.x, from.y, from.z)) / reach;
            if (d >= 1 || budget <= 0) continue;
            BlockState state = level.getBlockState(pos);
            if (com.leorivdia.hundimiento.plate.PortBlock.is(state) && !PortBlock.isOpen(state)) {
                if ((1 - d) * (0.6 + 0.8 * level.random.nextDouble()) < 0.3) {
                    if (level.random.nextInt(3) == 0) {
                        level.setBlock(pos, state.setValue(PortBlock.PANE, PortBlock.Pane.RAJADO), Block.UPDATE_CLIENTS);
                        strained.put(key, Math.max(0.5f, strained.get(key)));
                    }
                    continue;
                }
                budget--;
                weak.remove(key);
                strained.remove(key);
                Vector3d at = ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
                PortBlock.shatter(level, pos, state, at.x, at.y, at.z);
                continue;
            }
            if (state.getSoundType() != SoundType.GLASS || state.isAir()) continue;
            boolean hard = state.getBlock().getExplosionResistance() > 1;
            double force = (1 - d) * (hard ? 0.5 : 1.35) * (0.6 + 0.8 * level.random.nextDouble());
            if (force > 0.55) {
                budget--;
                weak.remove(key);
                strained.remove(key);
                if (loud++ < 10) level.destroyBlock(pos, false);
                else level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
            } else if (force > 0.12) {
                ship.setWound(pos, Math.min(0.9f, ship.woundAt(pos) + (float) (1.5 * force)));
                strained.put(key, Math.min(0.9f, strained.get(key) + (float) force));
            }
        }
    }

    /** Mamparos que ya se han combado. */
    private final java.util.ArrayList<BlockPos> swollen = new java.util.ArrayList<>();

    private static final Direction[] AXES = {Direction.NORTH, Direction.EAST, Direction.UP}, UPWARD = {Direction.UP};

    private static int stage(float strain) {
        return strain > 0.78f ? 3 : strain > 0.45f ? 2 : strain > 0.12f ? 1 : 0;
    }

    private static boolean under(ServerLevel level, double x, double y, double z, Vector3d out) {
        return ShipWater.isUnder(level, x + out.x * 0.6, y + out.y * 0.6, z + out.z * 0.6);
    }

    private void burst(ServerLevel level, Ship ship, BlockPos pos, BlockState state, Direction flow, double push, double x, double y, double z) {
        Vector3d out = ship.body.logicalPose().orientation().transform(new Vector3d(flow.getStepX(), flow.getStepY(), flow.getStepZ()));
        boolean port = com.leorivdia.hundimiento.plate.PortBlock.is(state), metal = Toughness.isMetal(state), glass = port || state.getSoundType() == SoundType.GLASS;
        double speed = Math.min(9, Math.sqrt(2 * 9.81 * push));
        if (port) {
            PortBlock.shatter(level, pos, state, x, y, z);
            // Los cristales entran por delante del agua.
            for (int k = 0; k < 16; k++) level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), x + out.x * 0.4, y, z + out.z * 0.4, 0,
                    out.x + (level.random.nextDouble() - 0.5) * 0.8, out.y + 0.25 * level.random.nextDouble(), out.z + (level.random.nextDouble() - 0.5) * 0.8, 0.1 * speed * (0.5 + level.random.nextDouble()));
        } else if (glass) {
            level.destroyBlock(pos, false);
            // El resto del ventanal queda tocado y va detras.
            for (Direction d : Direction.values()) {
                long next = pos.relative(d).asLong();
                if (weak.contains(next)) strained.put(next, Math.min(0.95f, strained.get(next) + 0.45f));
            }
        } else if (state.getBlock() instanceof DoorBlock && !metal) {
            // La hoja sale arrancada con el agua.
            Breaker.launch(ship, List.of(pos, pos.above()), new Vector3d(out).mul(speed * 0.8).add(0, 1, 0), level.random);
        } else {
            // El metal no se rompe: salta el cierre y se abre de golpe.
            level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_CLIENTS);
            if (state.getBlock() instanceof DoorBlock) {
                BlockState upper = level.getBlockState(pos.above());
                if (upper.getBlock() == state.getBlock()) level.setBlock(pos.above(), upper.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_CLIENTS);
            }
        }
        level.playSound(null, x, y, z, glass ? SoundEvents.GLASS_BREAK : metal ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.9f, 0.75f);
        boolean air = !ShipWater.isUnder(level, x - out.x * 0.6, y - out.y * 0.6, z - out.z * 0.6);
        if (air && !under(level, x, y, z, out)) {
            // No la ha roto el agua sino el aire que apretaba debajo: la tapa salta por los aires con un soplido, como las escotillas del Titanic.
            if (!glass && state.getBlock() instanceof TrapDoorBlock) Breaker.launch(ship, List.of(pos), new Vector3d(out).mul(Math.min(14, 5 + 2.2 * push)), level.random);
            level.playSound(null, x, y, z, Sounds.WHISTLE, SoundSource.BLOCKS, 2.2f, 0.6f);
            level.playSound(null, x, y, z, Sounds.BOOM, SoundSource.BLOCKS, 1.2f, 1.3f);
            for (int k = 0; k < 40; k++) level.sendParticles(ParticleTypes.CLOUD, x + out.x * 0.7, y + out.y * 0.7, z + out.z * 0.7, 0, out.x + (level.random.nextDouble() - 0.5) * 0.5, out.y + (level.random.nextDouble() - 0.5) * 0.5,
                    out.z + (level.random.nextDouble() - 0.5) * 0.5, 0.25 + 0.5 * level.random.nextDouble());
            return;
        }
        level.playSound(null, x, y, z, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, (float) Math.min(1.2, 0.4 + push * 0.15), 0.7f);
        boolean under = ShipWater.isUnder(level, x + out.x * 0.6, y, z + out.z * 0.6);
        for (int k = 0; k < (under ? 10 : 24); k++) {
            double s = speed * (0.02 + 0.03 * level.random.nextDouble());
            level.sendParticles(under ? ParticleTypes.BUBBLE : k % 4 == 0 ? ParticleTypes.CLOUD : ParticleTypes.SPLASH, x + out.x * 0.6, y + (level.random.nextDouble() - 0.5) * 1.4, z + out.z * 0.6, 0,
                    out.x + (level.random.nextDouble() - 0.5) * 0.7, out.y + 0.2, out.z + (level.random.nextDouble() - 0.5) * 0.7, s);
        }
    }
}
