package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.SolidBricks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;

/**
 * Un pecio no se queda como cayo: el mar se lo va quedando. En aguas templadas crecen corales y abanicos, en las frias musgo y algas
 * que cuelgan de los costados. Crece por corros, cada uno de una sola especie, y el resto de la chapa queda desnuda; por debajo de donde llega
 * la luz casi no crece nada, como en los pecios de verdad. Solo se anaden plantas por fuera, sin tocar ningun bloque del barco, y muy poco a poco.
 */
public final class Overgrowth {
    private static final Block[] FANS = {Blocks.TUBE_CORAL_FAN, Blocks.BRAIN_CORAL_FAN, Blocks.BUBBLE_CORAL_FAN, Blocks.FIRE_CORAL_FAN, Blocks.HORN_CORAL_FAN};
    private static final Block[] PLANTS = {Blocks.TUBE_CORAL, Blocks.BRAIN_CORAL, Blocks.BUBBLE_CORAL, Blocks.FIRE_CORAL, Blocks.HORN_CORAL};
    private static final Block[] WALL_FANS = {Blocks.TUBE_CORAL_WALL_FAN, Blocks.BRAIN_CORAL_WALL_FAN, Blocks.BUBBLE_CORAL_WALL_FAN, Blocks.FIRE_CORAL_WALL_FAN, Blocks.HORN_CORAL_WALL_FAN};
    private static final Block[] DEAD_FANS = {Blocks.DEAD_TUBE_CORAL_FAN, Blocks.DEAD_BRAIN_CORAL_FAN, Blocks.DEAD_BUBBLE_CORAL_FAN, Blocks.DEAD_HORN_CORAL_FAN};

    private Overgrowth() {
    }

    /** Un coral que ha crecido sobre un pecio vive del mar que lo rodea, aunque en la parcela del barco no haya agua. */
    public static boolean alive(ServerLevel level, BlockPos pos) {
        Ship ship = ShipManager.at(level, pos);
        if (ship == null) return false;
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
        return ship.seaOver(p.x, p.z) > p.y;
    }

    /** Una tanda de crecimiento. Devuelve cuantas plantas han prendido. */
    static int grow(ServerLevel level, Ship ship, int grown) {
        SolidBricks s = ship.sim().layout.solids;
        double skin = 0;
        for (float b : s.blocks) skin += b;
        // Con una planta cada treinta bloques de casco, y en corros, ya parece un arrecife.
        if (s.count == 0 || grown > skin * 0.033) return 0;
        RandomSource random = level.random;
        var l = ship.sim().layout;
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        Direction top = Direction.getNearest(up.x, up.y, up.z);
        int batch = (int) Math.min(12, 2 + skin / 1500), done = 0;
        for (int k = 0; k < 320 && done < batch; k++) {
            int b = random.nextInt(s.count);
            BlockPos wall = BlockPos.containing(l.ox + s.x[b], l.oy + s.y[b], l.oz + s.z[b]);
            Direction face = random.nextInt(5) < 3 ? top : Direction.getRandom(random);
            // Hasta la cara exterior de ese lado.
            for (int step = 0; step < 6 && ship.isWall(wall.relative(face)); step++) wall = wall.relative(face);
            BlockPos at = wall.relative(face);
            if (!ship.isWall(wall) || !level.getBlockState(at).isAir() || !ship.hasRoomFor(at)) continue;
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5));
            double depth = ship.seaOver(p.x, p.z) - p.y;
            if (depth < 0.5 || depth > 200 || ship.roomAt(at) != 0 && random.nextInt(6) > 0) continue;
            long colony = colony(at);
            // A oscuras hay mucho menos, pero no nada: anemonas, gorgonias palidas y raices, como en el Titanic.
            if ((colony & 15) >= (depth < 40 ? 5 : 3)) continue;
            BlockState plant = pick(level, BlockPos.containing(p.x, p.y, p.z), face, depth, (int) (colony >>> 8 & 0xFFFF), random);
            if (plant == null || !plant.canSurvive(level, at)) continue;
            level.setBlock(at, plant, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            done++;
        }
        return done;
    }

    /** El corro al que pertenece un sitio: bordes irregulares, de unos siete bloques. */
    private static long colony(BlockPos at) {
        double x = at.getX() + 1.7 * Math.sin(at.getZ() * 0.9 + at.getY()), y = at.getY() + 1.3 * Math.sin(at.getX() * 0.8), z = at.getZ() + 1.7 * Math.sin(at.getX() * 0.7 + at.getY());
        long h = (long) Math.floor(x / 7) * 0x9E3779B97F4A7C15L ^ (long) Math.floor(y / 7) * 0xC2B2AE3D27D4EB4FL ^ (long) Math.floor(z / 7) * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        return h ^ h >>> 31;
    }

    private static BlockState pick(ServerLevel level, BlockPos world, Direction face, double depth, int species, RandomSource random) {
        boolean warm = level.dimension() == Level.OVERWORLD && level.getBiome(world).value().getBaseTemperature() >= 0.5f, bright = depth < 40;
        int kind = species % FANS.length;
        // La parcela del barco solo entiende de arriba y de lados: si el pecio esta tumbado, sus cubiertas son paredes.
        if (face == Direction.UP) {
            // Anemonas y erizos: en las cubiertas a media profundidad, donde ya no llega bastante luz para el coral.
            if (depth > 12 && species % (depth < 40 ? 5 : 2) == 0) return dry(Blocks.SEA_PICKLE.defaultBlockState()).setValue(BlockStateProperties.PICKLES, 1 + random.nextInt(4));
            if (warm && bright) return dry((random.nextInt(3) == 0 ? PLANTS : FANS)[kind].defaultBlockState());
            return bright || species % 3 == 0 ? Blocks.MOSS_CARPET.defaultBlockState() : dry(DEAD_FANS[species % DEAD_FANS.length].defaultBlockState());
        }
        if (face == Direction.DOWN) return Blocks.HANGING_ROOTS.defaultBlockState();
        if (warm && bright) return dry(WALL_FANS[kind].defaultBlockState()).setValue(BlockStateProperties.HORIZONTAL_FACING, face);
        return Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(face.getOpposite()), true);
    }

    private static BlockState dry(BlockState state) {
        return state.setValue(BlockStateProperties.WATERLOGGED, false);
    }

    /** Ticks entre una tanda y la siguiente, o 0 si no crece nada. */
    static int pause() {
        double speed = Config.VIDA.get();
        return speed <= 0 ? 0 : (int) Math.max(20, 900 / speed);
    }
}
