package com.leorivdia.hundimiento.plate;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Piezas de cubierta y de popa con su forma de verdad, que no cabe en cubos: ver FittingModel. */
public class FittingBlock extends HorizontalDirectionalBlock {
    public enum Kind {
        /** Manguerote: la boca que recoge el aire para las salas de abajo. */
        COWL(Shapes.box(0.2, 0, 0.2, 0.8, 1, 0.8)),
        /** Grua electrica de cubierta, con la pluma estibada hacia donde mira. */
        CRANE(Shapes.box(0.05, 0, 0.05, 0.95, 1, 0.95)),
        /** Bote salvavidas de nueve metros, a tingladillo y con su funda de lona; y el pescante que lo arria, curvado hacia dentro. */
        BOAT(Shapes.box(0, 0, 0, 1, 1, 1)), DAVIT(Shapes.box(0.35, 0, 0.35, 0.65, 1, 0.65)),
        /** Bita doble, para amarrar. */
        BOLLARD(Shapes.box(0.08, 0, 0.3, 0.92, 0.75, 0.7)),
        /** Cabrestante, y el tambor grande por el que corre la cadena del ancla. */
        CAPSTAN(Shapes.box(0.1, 0, 0.1, 0.9, 1, 0.9)), WINDLASS(Shapes.box(0, 0, 0, 1, 0.9, 1)),
        /** La cadena del ancla, tendida por la cubierta. */
        CABLE(Shapes.box(0.3, 0, 0, 0.7, 0.22, 1)),
        /** La cofa del vigia, colgada de la cara del palo. */
        NEST(Shapes.or(Shapes.box(0, 0, 0, 1, 0.1, 1), Shapes.box(0, 0, 0, 1, 1, 0.12))),
        /** Helices de bronce, de tres palas y de cuatro. */
        SCREW_3(Shapes.box(0.1, 0.1, 0, 0.9, 0.9, 1)), SCREW_4(Shapes.box(0.1, 0.1, 0, 0.9, 0.9, 1));

        final VoxelShape shape;

        Kind(VoxelShape shape) {
            this.shape = shape;
        }
    }

    public final Kind kind;
    public final int paint;

    public FittingBlock(Properties p, Kind kind, int paint) {
        super(p);
        this.kind = kind;
        this.paint = paint;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<FittingBlock> codec() {
        return simpleCodec(p -> new FittingBlock(p, kind, paint));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction d = context.getClickedFace();
        return defaultBlockState().setValue(FACING, d.getAxis().isHorizontal() && kind != Kind.COWL && kind != Kind.CRANE && kind != Kind.BOAT && kind != Kind.DAVIT && kind != Kind.BOLLARD && kind != Kind.CAPSTAN && kind != Kind.WINDLASS && kind != Kind.CABLE ? d : context.getHorizontalDirection().getOpposite());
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
        if (kind == Kind.COWL || kind == Kind.CRANE || kind == Kind.BOAT || kind == Kind.DAVIT || kind == Kind.CAPSTAN || kind == Kind.WINDLASS || kind == Kind.BOLLARD && state.getValue(FACING).getAxis() == Direction.Axis.Z) return kind.shape;
        if (kind == Kind.BOLLARD) return Shapes.box(0.3, 0, 0.08, 0.7, 0.75, 0.92);
        if (kind == Kind.CABLE) return state.getValue(FACING).getAxis() == Direction.Axis.Z ? kind.shape : Shapes.box(0, 0, 0.3, 1, 0.22, 0.7);
        return kind == Kind.NEST ? Shapes.box(0, 0, 0, 1, 0.9, 1) : Shapes.box(0.1, 0.1, 0.1, 0.9, 0.9, 0.9);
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
