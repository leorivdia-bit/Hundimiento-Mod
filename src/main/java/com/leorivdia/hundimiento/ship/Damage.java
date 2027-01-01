package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.SolidBricks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/** Averias a la carta, para la orden rajar y para las pruebas: las que hundieron a los grandes barcos de verdad. */
public final class Damage {
    public enum Kind {
        ICEBERG, TORPEDO, MINA, ROCA, FUEGO
    }

    private Damage() {
    }

    /** Devuelve false si no hay donde hacer esa averia, por ejemplo si el casco no toca el agua. from es quien la pide: se hace en su banda. */
    public static boolean strike(Ship ship, Kind kind, Vec3 from) {
        if (ship.sim() == null || ship.grid() == null || ship.sim().layout.solids.count == 0) return false;
        SolidBricks s = ship.sim().layout.solids;
        var l = ship.sim().layout;
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        boolean alongX = ship.sim().alongX;
        int first = alongX ? l.ox + s.minX : l.oz + s.minZ, last = alongX ? l.ox + s.maxX : l.oz + s.maxZ, length = last - first + 1;
        Vector3d eye = ship.body.logicalPose().transformPositionInverse(new Vector3d(from.x, from.y, from.z));
        double middle = alongX ? l.oz + (s.minZ + s.maxZ + 1) / 2.0 : l.ox + (s.minX + s.maxX + 1) / 2.0;
        int side = (alongX ? eye.z : eye.x) >= middle ? 1 : -1;
        // La proa es el extremo hacia el que navega; parado, la dice el propio barco.
        Vector3d v = ship.body.logicalPose().orientation().transformInverse(ship.motion());
        double ahead = alongX ? v.x : v.z;
        int shape = bow(ship, alongX, first, last);
        boolean bowLast = Math.abs(ahead) > 0.5 ? ahead > 0 : shape != 0 ? shape > 0 : (alongX ? eye.x : eye.z) > (first + last) / 2.0;
        return switch (kind) {
            case ICEBERG -> iceberg(ship, level, alongX, side, bowLast ? last : first, bowLast ? -1 : 1, length, random);
            case TORPEDO -> {
                int at = first + (int) (length * (0.35 + 0.3 * random.nextDouble()));
                BlockPos wall = null;
                // A tres metros bajo el agua, o a lo que cale un barco pequeno.
                for (double depth = 3; wall == null && depth > 0; depth--) wall = flank(ship, alongX, at, side, depth);
                if (wall == null) yield false;
                Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(wall.getX() + 0.5 + (alongX ? 0 : 1.2 * side), wall.getY() + 0.5, wall.getZ() + 0.5 + (alongX ? 1.2 * side : 0)));
                level.explode(null, p.x, p.y, p.z, 5, Level.ExplosionInteraction.TNT);
                yield true;
            }
            case MINA -> {
                BlockPos keel = keel(ship, alongX, first + length / 2, (int) Math.floor(middle));
                if (keel == null) yield false;
                Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(keel.getX() + 0.5, keel.getY() - 1.3, keel.getZ() + 0.5));
                level.explode(null, p.x, p.y, p.z, 6, Level.ExplosionInteraction.TNT);
                yield true;
            }
            case ROCA -> rock(ship, level, alongX, bowLast ? last : first, bowLast ? -1 : 1, length, (int) Math.floor(middle), random);
            case FUEGO -> fire(ship, level, eye, random);
        };
    }

    /**
     * Hacia donde mira un barco parado: 1 si la proa es el final, -1 si es el principio y 0 si no hay como saberlo. Mandan las helices y el timon; si no hay, la forma: bajo el agua la proa
     * llega hasta la punta y la popa se recoge, y arriba la popa es mas ancha.
     */
    static int bow(Ship ship, boolean alongX, int first, int last) {
        net.minecraft.core.Direction helm = ship.bow();
        if (helm != null && (helm.getAxis() == net.minecraft.core.Direction.Axis.X) == alongX) return helm.getAxisDirection().getStep();
        HullGrid g = ship.grid();
        ServerLevel level = ship.level();
        int length = last - first + 1, tip = Math.max(2, length / 8), screws = 0;
        double[] deep = new double[2], wide = new double[2];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int c0 = alongX ? g.oz : g.ox, c1 = c0 + (alongX ? g.nz : g.nx);
        for (int end = 0; end < 2; end++) for (int k = 0; k < tip; k++) {
            int slice = end == 0 ? first + k : last - k, low = Integer.MAX_VALUE, across = 0;
            for (int y = g.oy; y < g.oy + g.ny; y++) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int c = c0; c < c1; c++) {
                    p.set(alongX ? slice : c, y, alongX ? c : slice);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                    if (name.contains("helice") || name.contains("propeller")) screws += end == 0 ? 1 : -1;
                    if (!ship.isWall(p)) continue;
                    lo = Math.min(lo, c);
                    hi = Math.max(hi, c);
                    low = Math.min(low, y);
                }
                across = Math.max(across, hi >= lo ? hi - lo + 1 : 0);
            }
            if (low != Integer.MAX_VALUE) deep[end] += g.oy + g.ny - low;
            wide[end] += across;
        }
        if (screws != 0) return screws > 0 ? 1 : -1;
        double keel = (deep[1] - deep[0]) / Math.max(1, Math.max(deep[0], deep[1])), beam = (wide[0] - wide[1]) / Math.max(1, Math.max(wide[0], wide[1])), say = keel + beam;
        return Math.abs(say) < 0.06 ? 0 : say > 0 ? 1 : -1;
    }

    /** El hielo no abrio un gran boquete en el Titanic: fue saltando remaches y abriendo costuras a lo largo de seis compartimentos. */
    private static boolean iceberg(Ship ship, ServerLevel level, boolean alongX, int side, int bow, int step, int length, RandomSource random) {
        int from = (int) (length * 0.06), to = (int) (length * 0.36), done = 0, run = 3 + random.nextInt(3);
        double depth = 2.2;
        for (int k = from; k <= to; k++) {
            if (run <= 0) {
                run = random.nextInt(3) == 0 ? -(2 + random.nextInt(5)) : 2 + random.nextInt(4);
                depth = Math.max(1.2, Math.min(4, depth + random.nextDouble() - 0.5));
            }
            boolean open = run > 0;
            run += run > 0 ? -1 : 1;
            BlockPos wall = flank(ship, alongX, bow + step * k, side, depth);
            if (wall == null) continue;
            // El hielo arana todo el costado, se abra o no la costura.
            int inward = (alongX ? side > 0 ? Direction.NORTH : Direction.SOUTH : side > 0 ? Direction.WEST : Direction.EAST).get3DDataValue();
            ship.trace(wall, inward, alongX ? 1 : 3, open ? 5 + random.nextInt(3) : 2 + random.nextInt(3), 0);
            for (int up = -1; up <= 1; up += 2) if (random.nextInt(4) > 0 && ship.isWall(wall.above(up))) ship.trace(wall.above(up), inward, alongX ? 1 : 3, 1 + random.nextInt(4), 0);
            if (!open) continue;
            done++;
            ship.setWound(wall, 0.98f);
            if (random.nextInt(3) == 0) {
                ship.setWound(wall.above(), 0.7f);
                Breaker.dent(ship, wall, alongX ? side > 0 ? Direction.NORTH : Direction.SOUTH : side > 0 ? Direction.WEST : Direction.EAST);
            }
            if (k % 4 == 0) {
                Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(wall.getX() + 0.5, wall.getY() + 0.5, wall.getZ() + 0.5));
                level.playSound(null, p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.BLOCKS, 1.6f, 0.5f);
                level.playSound(null, p.x, p.y, p.z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.8f, 0.5f);
            }
        }
        if (done > 0) ship.hurt();
        return done > 0;
    }

    /** Un bajo de roca raja el fondo cerca de la proa. */
    private static boolean rock(Ship ship, ServerLevel level, boolean alongX, int bow, int step, int length, int middle, RandomSource random) {
        List<BlockPos> emptied = new ArrayList<>();
        int from = (int) (length * 0.12), size = Math.max(3, Math.min(14, length / 7)), across = middle + random.nextInt(3) - 1;
        for (int k = 0; k < size; k++) {
            BlockPos keel = keel(ship, alongX, bow + step * (from + k), across);
            if (random.nextInt(4) == 0) across += random.nextInt(3) - 1;
            if (keel == null) continue;
            if (random.nextInt(3) > 0) emptied.addAll(Breaker.tear(ship, keel, 1, new Vector3d(random.nextDouble() - 0.5, -1, random.nextDouble() - 0.5), random));
            else ship.setWound(keel, 0.95f);
        }
        if (emptied.isEmpty()) return false;
        Breaker.dropLoose(ship, emptied, new Vector3d(), random);
        BlockPos at = emptied.getFirst();
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
        level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2f, 0.5f);
        ship.hurt();
        return true;
    }

    /** Prende fuego a unos metros de quien lo pide, dentro del barco si puede ser. */
    private static boolean fire(Ship ship, ServerLevel level, Vector3d eye, RandomSource random) {
        int lit = 0;
        for (int k = 0; k < 4000 && lit < 6; k++) {
            int reach = 3 + k / 400;
            BlockPos at = BlockPos.containing(eye.x + random.nextInt(2 * reach + 1) - reach, eye.y + random.nextInt(5) - 3, eye.z + random.nextInt(2 * reach + 1) - reach);
            if (!ship.covers(at) || !level.getBlockState(at).isAir() || !ship.isWall(at.below()) || k < 2000 && ship.roomAt(at) == 0 || ship.soaked(at, 0.1)) continue;
            BlockState flame = BaseFireBlock.getState(level, at);
            if (!flame.canSurvive(level, at)) continue;
            level.setBlock(at, flame, Block.UPDATE_ALL);
            lit++;
        }
        return lit > 0;
    }

    /** Primer bloque del costado en una rebanada, a cierta profundidad bajo el agua. */
    private static @Nullable BlockPos flank(Ship ship, boolean alongX, int slice, int side, double depth) {
        HullGrid g = ship.grid();
        int c0 = alongX ? g.oz : g.ox, c1 = c0 + (alongX ? g.nz : g.nx) - 1;
        BlockPos best = null;
        double nearest = 1.6;
        for (int y = g.oy; y < g.oy + g.ny; y++) for (int k = 0; k <= c1 - c0; k++) {
            int c = side > 0 ? c1 - k : c0 + k;
            BlockPos at = new BlockPos(alongX ? slice : c, y, alongX ? c : slice);
            if (!ship.isWall(at)) continue;
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, y + 0.5, at.getZ() + 0.5));
            double off = Math.abs(ship.seaOver(p.x, p.z) - p.y - depth);
            if (off < nearest) {
                nearest = off;
                best = at;
            }
            break;
        }
        return best;
    }

    /** Bloque mas bajo del fondo en una rebanada. */
    private static @Nullable BlockPos keel(Ship ship, boolean alongX, int slice, int across) {
        HullGrid g = ship.grid();
        for (int off = 0; off < 6; off++) for (int s = -1; s <= 1; s += 2) for (int y = g.oy; y < g.oy + g.ny; y++) {
            BlockPos at = new BlockPos(alongX ? slice : across + off * s, y, alongX ? across + off * s : slice);
            if (ship.isWall(at)) return at;
        }
        return null;
    }
}
