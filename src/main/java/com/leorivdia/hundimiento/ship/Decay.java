package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Strain;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.Hulls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo de dentro de un pecio. El acero aguanta siglos, pero lo demas no: primero se pudren las telas y el papel, luego los muebles, las puertas y los tabiques de madera, que se los comen
 * los gusanos del fondo, y de las cubiertas de tablas queda la chapa que llevaban debajo. El casco no se toca, y lo que alguien tenga guardado en un cofre, tampoco.
 */
final class Decay {
    /** Celdas que mira en cada tick, cada cuanto quita lo podrido y cuanto de una vez. */
    private static final int LOOK = 300, EVERY = 60, MOST = 40;
    private static final double NEVER = 9;

    private final Ship ship;
    private final List<BlockPos> rotten = new ArrayList<>();
    private int cursor;

    Decay(Ship ship) {
        this.ship = ship;
    }

    void tick(ServerLevel level, long now) {
        double age = ship.plating().aged();
        HullGrid g = ship.grid();
        if (age <= 0.02 || g == null || Config.VEJEZ.get() <= 0 || ship.isMoulding() || ship.isSplitting()) return;
        int cells = g.nx * g.ny * g.nz, layer = g.nx * g.nz;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < LOOK && rotten.size() < MOST; k++) {
            // A saltos por todo el barco, para que no se pudra de una punta a otra.
            cursor = (int) ((cursor + 7919L) % cells);
            at.set(g.ox + cursor % layer % g.nx, g.oy + cursor / layer, g.oz + cursor % layer / g.nx);
            BlockState s = level.getBlockState(at);
            if (!s.isAir() && life(level, s, at) < age) rotten.add(at.immutable());
        }
        if (now % EVERY != 0 || rotten.isEmpty()) return;
        for (BlockPos p : rotten) rot(level, p);
        rotten.clear();
    }

    private static void rot(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return;
        // De una cubierta de teca queda la chapa de debajo.
        if (s.getBlock() instanceof HullBlock) {
            level.setBlock(p, Hulls.get(Hulls.Style.CUBIERTA_ACERO, null).defaultBlockState(), Breaker.QUIET);
            return;
        }
        BlockPos other = null;
        if (s.getBlock() instanceof BedBlock) other = p.relative(BedBlock.getConnectedDirection(s));
        else if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) other = s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? p.above() : p.below();
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
        if (other != null && level.getBlockState(other).is(s.getBlock())) level.setBlock(other, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
        // Una alfombra o una vela no se quedan en el aire.
        BlockPos up = p.above();
        BlockState above = level.getBlockState(up);
        if (!above.isAir() && !above.canSurvive(level, up)) level.setBlock(up, Blocks.AIR.defaultBlockState(), Breaker.QUIET);
    }

    /** Lo que dura, en la misma cuenta que el oxido: 1 es un siglo en el fondo. */
    private double life(ServerLevel level, BlockState s, BlockPos p) {
        double first = born(s);
        if (first >= NEVER) return NEVER;
        // Lo que esta junto se pudre mas o menos a la vez: los gusanos entran por un sitio y se extienden.
        double luck = 0.45 * Strain.hash(p.getX(), p.getY(), p.getZ()) + 0.55 * soft(p.getX() / 5.0, p.getY() / 3.0, p.getZ() / 5.0);
        double life = first + spread(s) * luck;
        // El costado de un casco no se toca, sea de lo que sea; y lo que tiene cosas guardadas, tampoco.
        if (life < 1 && !(s.getBlock() instanceof HullBlock) && shell(p)) return NEVER;
        if (life < 1 && s.hasBlockEntity() && level.getBlockEntity(p) instanceof Container c && !c.isEmpty()) return NEVER;
        return life;
    }

    /** Si desde ahi se sale a la mar por un costado, por una punta o por el fondo sin encontrar nada: es el forro, o la pared de fuera de una caseta. En un casco de madera, todo lo macizo. */
    private boolean shell(BlockPos p) {
        HullGrid g = ship.grid();
        if (!ship.isMetal() && ship.isWall(p)) return true;
        int x0 = p.getX() - g.ox, y0 = p.getY() - g.oy, z0 = p.getZ() - g.oz;
        for (int d = 0; d < 5; d++) {
            int vx = d == 0 ? 1 : d == 1 ? -1 : 0, vz = d == 2 ? 1 : d == 3 ? -1 : 0, vy = d == 4 ? -1 : 0, x = x0 + vx, y = y0 + vy, z = z0 + vz;
            while (x >= 0 && y >= 0 && z >= 0 && x < g.nx && y < g.ny && z < g.nz && g.solid[g.index(x, y, z)] == 0) {
                x += vx;
                y += vy;
                z += vz;
            }
            if (x < 0 || y < 0 || z < 0 || x >= g.nx || y >= g.ny || z >= g.nz) return true;
        }
        return false;
    }

    private static double spread(BlockState s) {
        return s.is(BlockTags.PLANKS) || s.is(BlockTags.LOGS) || s.getBlock() instanceof HullBlock ? 1.1 : s.is(BlockTags.WOOL_CARPETS) || s.is(BlockTags.BEDS) || s.is(BlockTags.WOOL) || s.is(BlockTags.BANNERS) ? 0.25 : 0.85;
    }

    private static double born(BlockState s) {
        if (s.getBlock() instanceof HullBlock h) return h == Hulls.get(Hulls.Style.TECA, null) || h == Hulls.get(Hulls.Style.TECA_VIEJA, null) ? 0.35 : NEVER;
        String space = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace();
        // Las piezas de otros mods, maquinas y mandos, se quedan: solo cambian de color.
        if (!space.equals("minecraft")) return NEVER;
        if (s.is(BlockTags.CANDLES) || s.is(BlockTags.FLOWER_POTS) || s.is(BlockTags.FLOWERS) || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.CAKE)) return 0.03;
        if (s.is(BlockTags.WOOL_CARPETS) || s.is(BlockTags.BEDS) || s.is(BlockTags.BANNERS) || s.is(BlockTags.WOOL)) return 0.08;
        if (s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF) || s.is(Blocks.LECTERN)) return 0.12;
        if (s.is(BlockTags.PLANKS) || s.is(BlockTags.LOGS)) return 0.45;
        SoundType sound = s.getSoundType();
        if (sound == SoundType.WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.NETHER_WOOD || sound == SoundType.LADDER) return 0.22;
        return NEVER;
    }

    private static double soft(double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = x - ix, fy = y - iy, fz = z - iz, out = 0;
        for (int c = 0; c < 8; c++) out += Strain.hash(ix + (c & 1) + 51L, iy + (c >> 1 & 1), iz + (c >> 2)) * ((c & 1) == 0 ? 1 - fx : fx) * ((c >> 1 & 1) == 0 ? 1 - fy : fy) * (c >> 2 == 0 ? 1 - fz : fz);
        return out;
    }
}
