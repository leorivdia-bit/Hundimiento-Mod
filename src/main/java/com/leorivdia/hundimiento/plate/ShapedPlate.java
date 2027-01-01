package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Una plancha conformada: la cara de fuera no es plana, sino que sale mas o menos en cada una de sus cuatro esquinas, en cuartos de bloque. Va encima de los cubos del casco y llena
 * el escalon entre uno y otro. Como las esquinas de dos vecinas coinciden, la chapa sigue de una a otra sin saltos, y con ellas se hacen amuras, aletas, pantoques y bovedillas.
 */
public final class ShapedPlate extends HullBlock {
    public static final int FULL = 4;
    public static final DirectionProperty FACING = DirectionProperty.create("facing", Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN);
    /** Lo que sale cada esquina. A y B, las dos primeras a lo largo del primer eje; D y C, las mismas al otro lado del segundo. Ver u y v. */
    public static final IntegerProperty A = IntegerProperty.create("a", 0, FULL), B = IntegerProperty.create("b", 0, FULL), C = IntegerProperty.create("c", 0, FULL), D = IntegerProperty.create("d", 0, FULL);

    ShapedPlate(Properties properties, Hulls.Style style, @Nullable DyeColor dye, int paint, Mark mark) {
        super(properties, style, dye, paint, mark);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(A, 2).setValue(B, 2).setValue(C, 2).setValue(D, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, A, B, C, D);
    }

    /** Los dos ejes de la cara: el horizontal y el vertical. En las de abajo, x y z. */
    public static Direction.Axis u(Direction face) {
        return face.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
    }

    public static Direction.Axis v(Direction face) {
        return face.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
    }

    /** Lo que sale en la esquina (p, q) de la cara, con p y q 0 o 1, de 0 a 1. */
    public static float out(BlockState s, int p, int q) {
        return s.getValue(p == 0 ? q == 0 ? A : D : q == 0 ? B : C) / (float) FULL;
    }

    /** La caja que la envuelve: con los escalones de chocar, el contorno al mirarla no se parecia a la plancha. */
    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
        double high = Math.max(Math.max(out(s, 0, 0), out(s, 1, 0)), Math.max(Math.max(out(s, 1, 1), out(s, 0, 1)), 0.125));
        return switch (s.getValue(FACING)) {
            case EAST -> Shapes.box(0, 0, 0, high, 1, 1);
            case WEST -> Shapes.box(1 - high, 0, 0, 1, 1, 1);
            case SOUTH -> Shapes.box(0, 0, 0, 1, 1, high);
            case NORTH -> Shapes.box(0, 0, 1 - high, 1, 1, 1);
            case UP -> Shapes.box(0, 0, 0, 1, high, 1);
            case DOWN -> Shapes.box(0, 1 - high, 0, 1, 1, 1);
        };
    }

    /** El ojo de buey de verdad es el del cubo de detras: lo que se hace aqui se le hace a el. */
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s, net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        BlockPos back = pos.relative(s.getValue(FACING).getOpposite());
        BlockState b = level.getBlockState(back);
        return mark == Mark.PORT && b.getBlock() instanceof PortBlock ? PortBlock.turn(b, level, back, player) : super.useWithoutItem(s, level, pos, player, hit);
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState s, net.minecraft.world.level.Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                                 net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        BlockPos back = pos.relative(s.getValue(FACING).getOpposite());
        BlockState b = level.getBlockState(back);
        return mark == Mark.PORT && b.getBlock() instanceof PortBlock && PortBlock.mend(stack, b, level, back, player) ? net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide)
                : net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    /** Para chocar basta con cuatro escalones: uno por cuarto de cara, a su altura media. */
    @Override
    protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction face = s.getValue(FACING);
        int key = face.ordinal() * 625 + s.getValue(A) * 125 + s.getValue(B) * 25 + s.getValue(C) * 5 + s.getValue(D);
        return SHAPES.computeIfAbsent(key, k -> {
            VoxelShape all = Shapes.empty();
            for (int p = 0; p < 2; p++) for (int q = 0; q < 2; q++) {
                double x = 0.25 + 0.5 * p, y = 0.25 + 0.5 * q, high = out(s, 0, 0) * (1 - x) * (1 - y) + out(s, 1, 0) * x * (1 - y) + out(s, 1, 1) * x * y + out(s, 0, 1) * (1 - x) * y;
                high = Math.round(8 * high) / 8.0;
                if (high <= 0) continue;
                double u0 = 0.5 * p, v0 = 0.5 * q, w0 = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 1 - high, w1 = w0 + high;
                VoxelShape one = switch (face.getAxis()) {
                    case X -> Shapes.box(w0, v0, u0, w1, v0 + 0.5, u0 + 0.5);
                    case Y -> Shapes.box(u0, w0, v0, u0 + 0.5, w1, v0 + 0.5);
                    case Z -> Shapes.box(u0, v0, w0, u0 + 0.5, v0 + 0.5, w1);
                };
                all = Shapes.or(all, one);
            }
            return all.isEmpty() ? Shapes.box(0.4, 0.4, 0.4, 0.6, 0.6, 0.6) : all.optimize();
        });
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
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Al ponerla mira que hay alrededor: cada esquina sale lo que la media de los bloques que la tocan. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (face == Direction.UP) face = context.getHorizontalDirection().getOpposite();
        return fit(context.getLevel(), context.getClickedPos(), face);
    }

    public BlockState fit(BlockGetter level, BlockPos pos, Direction face) {
        BlockState s = defaultBlockState().setValue(FACING, face);
        Direction.Axis u = u(face), v = v(face);
        for (int p = 0; p < 2; p++) for (int q = 0; q < 2; q++) {
            double sum = 0;
            for (int k = 0; k < 4; k++) {
                int du = p - (k & 1), dv = q - (k >> 1);
                BlockPos at = pos.relative(Direction.fromAxisAndDirection(u, Direction.AxisDirection.POSITIVE), du).relative(Direction.fromAxisAndDirection(v, Direction.AxisDirection.POSITIVE), dv);
                boolean here = du == 0 && dv == 0;
                sum += here ? 0.5 : level.getBlockState(at).isSolidRender(level, at) ? 1 : level.getBlockState(at).getBlock() instanceof ShapedPlate && level.getBlockState(at).getValue(FACING) == face ? out(level.getBlockState(at), p == 0 ? du == 0 ? 0 : 1 : du == 0 ? 1 : 0, q == 0 ? dv == 0 ? 0 : 1 : dv == 0 ? 1 : 0) : 0;
            }
            IntegerProperty corner = p == 0 ? q == 0 ? A : D : q == 0 ? B : C;
            s = s.setValue(corner, (int) Math.max(0, Math.min(FULL, Math.round(sum))));
        }
        return s;
    }

    @Override
    protected BlockState rotate(BlockState s, Rotation turn) {
        Direction from = s.getValue(FACING);
        for (int k = turn == Rotation.NONE ? 0 : turn == Rotation.CLOCKWISE_90 ? 1 : turn == Rotation.CLOCKWISE_180 ? 2 : 3; k > 0; k--) {
            // De mirar al norte o al sur a hacerlo al este o al oeste, el eje a lo largo cambia de x a z; un cuarto de vuelta lleva +x a +z y +z a -x.
            boolean swap = from.getAxis() != Direction.Axis.X;
            int a = s.getValue(A), b = s.getValue(B), c = s.getValue(C), d = s.getValue(D);
            if (from == Direction.DOWN) s = s.setValue(A, d).setValue(B, a).setValue(C, b).setValue(D, c);
            else if (!swap) s = s.setValue(A, b).setValue(B, a).setValue(C, d).setValue(D, c);
            if (from != Direction.DOWN) from = from.getClockWise();
            s = s.setValue(FACING, from);
        }
        return s;
    }

    @Override
    protected BlockState mirror(BlockState s, Mirror mirror) {
        if (mirror == Mirror.NONE) return s;
        Direction face = s.getValue(FACING), now = mirror.mirror(face);
        Direction.Axis flipped = mirror == Mirror.LEFT_RIGHT ? Direction.Axis.Z : Direction.Axis.X;
        int a = s.getValue(A), b = s.getValue(B), c = s.getValue(C), d = s.getValue(D);
        if (flipped == u(face)) s = s.setValue(A, b).setValue(B, a).setValue(C, d).setValue(D, c);
        else if (flipped == v(face)) s = s.setValue(A, d).setValue(B, c).setValue(C, b).setValue(D, a);
        return s.setValue(FACING, now);
    }
}
