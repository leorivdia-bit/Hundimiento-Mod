package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.wreck.Debris;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Restos posados. Un trozo de barco que ya no se va a mover deja de ser un cuerpo con fisicas y pasa a formar parte del fondo, como
 * un monton de escombros: el juego no vuelve a gastar nada en el.
 */
public final class Rubble {
    private record Bit(double x, double y, double z, BlockState state, CompoundTag data) {
    }

    private Rubble() {
    }

    /** Convierte un cuerpo entero en bloques del mundo, alli donde esta o debajo. */
    static void bake(ServerLevel level, ServerSubLevel body) {
        List<Bit> bits = new ArrayList<>();
        BoundingBox3ic box = body.getPlot().getBoundingBox();
        Pose3dc pose = body.logicalPose();
        Vector3d p = new Vector3d();
        for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = level.getBlockState(at);
            if (state.isAir()) continue;
            pose.transformPosition(p.set(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
            BlockPos cell = at.immutable();
            bits.add(new Bit(p.x, p.y, p.z, state, Breaker.lift(level, cell)));
        }
        if (!body.isRemoved()) body.markRemoved();
        bits.sort(Comparator.comparingDouble(Bit::y));
        for (Bit b : bits) {
            if (put(level, BlockPos.containing(b.x, b.y, b.z), new Debris.Piece(BlockPos.ZERO, b.state, b.data), level.random)) continue;
            Spill.leave(level, BlockPos.containing(b.x, b.y, b.z), b.state);
        }
    }

    /** Deja caer un bloque hasta el fondo; si queda en lo alto de una torre, rueda hacia el lado mas bajo. */
    public static boolean put(ServerLevel level, BlockPos from, Debris.Piece piece, RandomSource random) {
        if (piece.data() == null || piece.state().getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
            BlockState rest = com.leorivdia.hundimiento.wreck.Scrap.remains(piece.state());
            if (rest == null) return true;
            if (rest != piece.state()) piece = new Debris.Piece(piece.offset(), rest, null);
        }
        BlockPos.MutableBlockPos at = from.mutable();
        // Si cae sobre un pecio, resbala por el costado: ni dentro ni debajo, que lo dejaria levantado del fondo.
        for (Ship ship : ShipManager.ships(level)) if (settled(ship)) ship.shrug(at);
        if (!level.isLoaded(at)) return false;
        for (int k = 0; k < 24 && !free(level, at); k++) at.move(0, 1, 0);
        // Si justo ahi no cabe, en algun sitio cerca cabra: un objeto suelto desaparece a los cinco minutos.
        for (int k = 0; k < 60 && !free(level, at); k++) {
            int far = 2 + k / 6;
            at.set(from.getX() + random.nextInt(2 * far + 1) - far, from.getY() + random.nextInt(24), from.getZ() + random.nextInt(2 * far + 1) - far);
            if (!level.isLoaded(at)) at.set(from);
        }
        if (!free(level, at)) return false;
        fall(level, at);
        for (int roll = 0; roll < 6; roll++) {
            int turn = random.nextInt(4);
            boolean moved = false;
            for (int k = 0; k < 4 && !moved; k++) {
                int d = turn + k & 3, dx = d == 0 ? 1 : d == 1 ? -1 : 0, dz = d == 2 ? 1 : d == 3 ? -1 : 0;
                BlockPos side = at.offset(dx, 0, dz);
                if (!level.isLoaded(side) || !free(level, side) || !free(level, side.below())) continue;
                at.set(side.getX(), side.getY() - 1, side.getZ());
                fall(level, at);
                moved = true;
            }
            if (!moved) break;
        }
        BlockPos place = at.immutable();
        boolean torn = piece.data() == null && (com.leorivdia.hundimiento.wreck.Scrap.suits(piece.state()) || com.leorivdia.hundimiento.wreck.Scrap.thin(piece.state()));
        if (!Debris.place(level, place, torn ? new Debris.Piece(BlockPos.ZERO, com.leorivdia.hundimiento.wreck.Scrap.BLOCK.get().defaultBlockState(), null) : piece)) return false;
        if (torn) com.leorivdia.hundimiento.wreck.Scrap.fill(level, place, piece.state());
        scatter(level, place);
        return true;
    }

    /**
     * La chapa que un casco ha aplastado contra el fondo acaba metida en la arena, debajo y alrededor de el, y no amontonada encima. Se cambia
     * por un bloque de fondo de esa columna que no se vea. Devuelve false si ahi no hay fondo blando donde meterla.
     */
    static boolean bury(ServerLevel level, int x, int z, BlockState state, RandomSource random) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, 0, z);
        if (!level.isLoaded(at)) return false;
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, least = level.getMinBuildHeight();
        for (int k = 0; k < 12 && y > least && !SeaFloor.soft(level.getBlockState(at.set(x, y, z))); k++) y--;
        int depth = 1 + random.nextInt(5);
        for (int k = 0; k <= depth; k++) if (y - k <= least || !SeaFloor.soft(level.getBlockState(at.set(x, y - k, z)))) return false;
        BlockPos place = at.immutable();
        // Que no asome por el costado de un monton.
        for (Direction d : Direction.values()) if (!level.isLoaded(place.relative(d)) || !level.getBlockState(place.relative(d)).isSolidRender(level, place.relative(d))) return false;
        level.setBlock(place, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        scatter(level, place);
        return true;
    }

    /** Escombros sueltos por el fondo: un casco que se asienta encima los aparta, en lugar de quedarse subido a ellos. */
    private static final Map<ServerLevel, LongOpenHashSet> LOOSE = new WeakHashMap<>();

    static void scatter(ServerLevel level, BlockPos at) {
        LongOpenHashSet set = LOOSE.computeIfAbsent(level, l -> new LongOpenHashSet());
        if (set.size() > 60_000) set.clear();
        set.add(at.asLong());
    }

    /** Un escombro que se quita de su sitio. */
    static void pick(ServerLevel level, BlockPos at) {
        LongOpenHashSet set = LOOSE.get(level);
        if (set != null) set.remove(at.asLong());
    }

    static boolean isLoose(ServerLevel level, BlockPos at) {
        LongOpenHashSet set = LOOSE.get(level);
        // Los restos lo son siempre, tambien despues de cerrar y abrir el mundo.
        return set != null && set.contains(at.asLong()) || level.getBlockState(at).getBlock() instanceof com.leorivdia.hundimiento.wreck.Scrap;
    }

    /** Un barco que todavia se mueve no cuenta: lo que cayera encima se quedaria colgado en medio del agua al pasar el casco de largo. */
    private static boolean settled(Ship ship) {
        return ship.isBuried() || ship.landings() > 0 && ship.stillFor() >= 20;
    }

    private static void fall(ServerLevel level, BlockPos.MutableBlockPos at) {
        while (at.getY() > level.getMinBuildHeight() && free(level, at.below())) at.move(0, -1, 0);
    }

    private static boolean free(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        if (!state.canBeReplaced() && (!state.getCollisionShape(level, at).isEmpty() || state.hasBlockEntity())) return false;
        // Tampoco dentro de la chapa de un pecio ya posado: lo levantaria del fondo.
        for (Ship ship : ShipManager.ships(level)) if (settled(ship) && ship.overlaps(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0.47)) return false;
        return true;
    }
}
