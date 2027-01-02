package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** Un ojo de buey de verdad: un agujero redondo en la chapa con su aro de bronce y su cristal. Se ve a traves, se abre, se rompe y, abierto o roto, por el entra el agua. */
public final class PortBlock extends HullBlock {
    public enum Pane implements StringRepresentable {
        CERRADO, ABIERTO, ROTO,
        /** Con grietas: todavia aguanta y no deja pasar nada. */
        RAJADO;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Lo que deja pasar sin cristal, en metros cuadrados: medio metro de ancho. */
    public static final float AREA = 0.2f;
    /** Hacia fuera. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Pane> PANE = EnumProperty.create("cristal", Pane.class);

    private final boolean square;

    @Override
    public boolean square() {
        return square;
    }

    PortBlock(Properties properties, Hulls.Style style, @Nullable DyeColor dye, int paint, boolean square) {
        super(properties, style, dye, paint, Mark.PORT);
        this.square = square;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PANE, Pane.CERRADO));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PANE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState s, Rotation turn) {
        return s.setValue(FACING, turn.rotate(s.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState s, Mirror mirror) {
        return s.setValue(FACING, mirror.mirror(s.getValue(FACING)));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    /** Si ese bloque lleva ojo de buey, sea plano o curvo. */
    public static boolean is(BlockState s) {
        return s.hasProperty(PANE);
    }

    public static boolean isOpen(BlockState s) {
        return is(s) && (s.getValue(PANE) == Pane.ABIERTO || s.getValue(PANE) == Pane.ROTO);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return turn(s, level, pos, player);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return mend(stack, s, level, pos, player) ? ItemInteractionResult.sidedSuccess(level.isClientSide) : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    static InteractionResult turn(BlockState s, Level level, BlockPos pos, Player player) {
        Pane now = s.getValue(PANE);
        if (now == Pane.ROTO || now == Pane.RAJADO) return InteractionResult.PASS;
        if (!level.isClientSide) {
            level.setBlock(pos, s.setValue(PANE, now == Pane.CERRADO ? Pane.ABIERTO : Pane.CERRADO), Block.UPDATE_ALL);
            level.playSound(null, pos, now == Pane.CERRADO ? SoundEvents.COPPER_TRAPDOOR_OPEN : SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 1.1f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Con un panel de cristal en la mano, se le cambia el roto. */
    static boolean mend(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player) {
        if (s.getValue(PANE) != Pane.ROTO && s.getValue(PANE) != Pane.RAJADO || !stack.is(Items.GLASS_PANE)) return false;
        if (!level.isClientSide) {
            level.setBlock(pos, s.setValue(PANE, Pane.CERRADO), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 1, 1);
            stack.consume(1, player);
        }
        return true;
    }

    /** El cristal se agrieta de lado a lado. */
    public static void crack(ServerLevel level, BlockPos pos, BlockState s, double x, double y, double z) {
        if (s.getValue(PANE) == Pane.CERRADO) level.setBlock(pos, s.setValue(PANE, Pane.RAJADO), Block.UPDATE_CLIENTS);
        level.playSound(null, x, y, z, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, 1, 0.55f);
        level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.25f, 1.8f);
    }

    /** Salta el cristal. El marco se queda. */
    public static void shatter(ServerLevel level, BlockPos pos, BlockState s, double x, double y, double z) {
        level.setBlock(pos, s.setValue(PANE, Pane.ROTO), Block.UPDATE_CLIENTS);
        level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.9f, 1.1f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), x, y, z, 14, 0.25, 0.25, 0.25, 0.1);
    }
}
