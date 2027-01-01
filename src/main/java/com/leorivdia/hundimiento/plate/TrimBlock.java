package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lo fino de un barco, que no cabe en cubos: la regala que remata el costado, las barandillas y los palos. Se colocan como cualquier bloque, uno detras de otro, y se dibujan como una sola
 * pieza que sigue la curva de la cubierta: ver TrimModel.
 */
public class TrimBlock extends Block {
    public enum Kind {
        /** El remate del costado: tapa los escalones de la cubierta con una linea seguida. */
        RAIL_CAP(Shapes.box(0, 0, 0, 1, 0.625, 1)),
        /** Amurada: la chapa que sigue por encima de la cubierta, de un metro, con su regala y sus puntales por dentro. */
        BULWARK(Shapes.box(0.3, 0, 0.3, 0.7, 1.05, 0.7)),
        /** Barandilla de tres barras. */
        RAILING(Shapes.box(0.4, 0, 0.4, 0.6, 1.05, 0.6)),
        /** Palo redondo, y su punta, mas fina. */
        MAST(Shapes.box(0.12, 0, 0.12, 0.88, 1, 0.88)), TOPMAST(Shapes.box(0.3, 0, 0.3, 0.7, 1, 0.7)),
        /** Puntal o pescante: un tubo fino. */
        STANCHION(Shapes.box(0.4, 0, 0.4, 0.6, 1, 0.6)),
        /** Pluma de grua: un tubo que va de un bloque al siguiente, tambien en cuesta. */
        BOOM(Shapes.box(0.3, 0.3, 0.3, 0.7, 0.7, 0.7));

        final VoxelShape shape;

        Kind(VoxelShape shape) {
            this.shape = shape;
        }
    }

    public final Kind kind;
    public final int paint;

    public TrimBlock(Properties p, Kind kind, int paint) {
        super(p);
        this.kind = kind;
        this.paint = paint;
    }

    /** Si una va a continuacion de la otra. La barandilla empalma con la amurada. */
    public boolean follows(BlockState other) {
        return other.getBlock() instanceof TrimBlock t && (t.kind == kind || edge() && t.edge());
    }

    /** Si se dibuja sobre la curva que la une a las de al lado, y no de pie en su casilla. */
    public boolean curved() {
        return kind != Kind.MAST && kind != Kind.TOPMAST && kind != Kind.STANCHION;
    }

    private boolean edge() {
        return kind == Kind.RAILING || kind == Kind.BULWARK;
    }

    private static final VoxelShape[] ARMS = new VoxelShape[16];

    static {
        for (int k = 0; k < 16; k++) {
            VoxelShape s = Kind.RAILING.shape;
            if ((k & 1) != 0) s = Shapes.or(s, Shapes.box(0.4, 0, 0, 0.6, 1.05, 0.5));
            if ((k & 2) != 0) s = Shapes.or(s, Shapes.box(0.4, 0, 0.5, 0.6, 1.05, 1));
            if ((k & 4) != 0) s = Shapes.or(s, Shapes.box(0, 0, 0.4, 0.5, 1.05, 0.6));
            if ((k & 8) != 0) s = Shapes.or(s, Shapes.box(0.5, 0, 0.4, 1, 1.05, 0.6));
            ARMS[k] = s;
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape seen = Outline.of(state, level, pos);
        if (seen != null) return seen;
        return solid(state, level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid(state, level, pos);
    }

    private VoxelShape solid(BlockState state, BlockGetter level, BlockPos pos) {
        if (kind != Kind.RAILING && kind != Kind.BULWARK) return kind.shape;
        int arms = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++)
            if (follows(level.getBlockState(pos.relative(d).above(dy)))) arms |= d == Direction.NORTH ? 1 : d == Direction.SOUTH ? 2 : d == Direction.WEST ? 4 : 8;
        return ARMS[arms];
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1;
    }
}
