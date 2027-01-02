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
 * Una plancha conformada: la pared del barco donde no es plana. Su cara de fuera sale mas o menos en cada una de sus cuatro esquinas, de medio bloque a bloque y medio, en cuartos. No
 * lleva nada detras: con ellas se hacen amuras, aletas, pantoques y bovedillas, y de sus esquinas sale la curva entera del casco.
 */
public class ShapedPlate extends HullBlock {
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

    /** Lo que sale en la esquina (p, q) de la cara, con p y q 0 o 1, en bloques. */
    public static float out(BlockState s, int p, int q) {
        return 0.5f + s.getValue(p == 0 ? q == 0 ? A : D : q == 0 ? B : C) / (float) FULL;
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
        // Con un bloque en la mano se construye sobre cubos, aunque se vea la curva: asi el siguiente cae donde uno espera.
        if (faired(s) && context instanceof net.minecraft.world.phys.shapes.EntityCollisionContext e && e.getEntity() instanceof net.minecraft.world.entity.player.Player p && p.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem) return Shapes.block();
        VoxelShape seen = Outline.of(s, level, pos);
        return seen != null ? seen : getCollisionShape(s, level, pos, context);
    }

    private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    /** Para chocar basta con cuatro escalones: uno por cuarto de cara, a su altura media. */
    @Override
    protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) {
        // La de un casco alisado a mano se pisa como el cubo que era.
        if (faired(s)) return Shapes.block();
        Direction face = s.getValue(FACING);
        int key = face.ordinal() * 625 + s.getValue(A) * 125 + s.getValue(B) * 25 + s.getValue(C) * 5 + s.getValue(D);
        return SHAPES.computeIfAbsent(key, k -> {
            VoxelShape all = Shapes.empty();
            for (int p = 0; p < 2; p++) for (int q = 0; q < 2; q++) {
                double x = 0.25 + 0.5 * p, y = 0.25 + 0.5 * q, high = out(s, 0, 0) * (1 - x) * (1 - y) + out(s, 1, 0) * x * (1 - y) + out(s, 1, 1) * x * y + out(s, 0, 1) * (1 - x) * y;
                high = Math.min(1, Math.round(8 * high) / 8.0);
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

    /** No tapa la vista entera, pero la luz no la atraviesa: por dentro del barco es de noche aunque el costado vaya en curva. */
    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return this instanceof ShapedPort ? 0 : 15;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Si su curva sale de las chapas de alrededor, como la de todo lo que se construye a mano, y no va trazada en la propia plancha, como la del Titanic. */
    public static boolean faired(BlockState s) {
        return s.getValue(A) == 0 && s.getValue(B) == 4 && s.getValue(C) == 0 && s.getValue(D) == 4;
    }

    /** La misma plancha, para que siga la curva de las de alrededor. */
    public static BlockState fair(BlockState s, Direction face) {
        return s.setValue(FACING, face).setValue(A, 0).setValue(B, 4).setValue(C, 0).setValue(D, 4);
    }

    /** Nada mas ponerla sigue la curva de las demas: hacia donde le queda la mar lo afina Refit en ese mismo instante. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        // Pegada a otra, mira a donde miraba esa.
        for (Direction d : Direction.values()) {
            BlockState near = context.getLevel().getBlockState(context.getClickedPos().relative(d));
            if (near.getBlock() instanceof ShapedPlate) return fair(defaultBlockState(), near.getValue(FACING));
        }
        if (face == Direction.UP) face = context.getHorizontalDirection().getOpposite();
        return fair(defaultBlockState(), face);
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context, java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.hundimiento.chapa.uso").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** Cada esquina sale lo que de media salen los bloques que la tocan: en una escalera de cubos, la cuesta pasa por el medio de los escalones. */
    public BlockState fit(BlockGetter level, BlockPos pos, Direction face) {
        BlockState s = defaultBlockState().setValue(FACING, face);
        Direction.Axis u = u(face), v = v(face);
        for (int p = 0; p < 2; p++) for (int q = 0; q < 2; q++) {
            double sum = 0;
            for (int k = 0; k < 4; k++) {
                int du = p - (k & 1), dv = q - (k >> 1);
                BlockPos at = pos.relative(Direction.fromAxisAndDirection(u, Direction.AxisDirection.POSITIVE), du).relative(Direction.fromAxisAndDirection(v, Direction.AxisDirection.POSITIVE), dv);
                sum += du == 0 && dv == 0 ? 1 : wall(level, at.relative(face)) ? 2 : wall(level, at) ? 1 : 0;
            }
            IntegerProperty corner = p == 0 ? q == 0 ? A : D : q == 0 ? B : C;
            s = s.setValue(corner, (int) Math.max(0, Math.min(FULL, Math.round((sum / 4 - 0.5) * FULL))));
        }
        return s;
    }

    private static boolean wall(BlockGetter level, BlockPos at) {
        BlockState b = level.getBlockState(at);
        return b.getBlock() instanceof ShapedPlate || b.isSolidRender(level, at);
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
