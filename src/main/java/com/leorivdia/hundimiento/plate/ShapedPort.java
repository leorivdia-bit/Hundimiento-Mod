package com.leorivdia.hundimiento.plate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** Una plancha conformada con su ojo de buey: la chapa, el cristal y el marco de dentro son un solo bloque. */
public final class ShapedPort extends ShapedPlate {
    private final boolean square;

    @Override
    public boolean square() {
        return square;
    }

    ShapedPort(Properties properties, Hulls.Style style, @Nullable DyeColor dye, int paint, boolean square) {
        super(properties, style, dye, paint, Mark.PORT);
        this.square = square;
        registerDefaultState(defaultBlockState().setValue(PortBlock.PANE, PortBlock.Pane.CERRADO));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PortBlock.PANE);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return PortBlock.turn(s, level, pos, player);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return PortBlock.mend(stack, s, level, pos, player) ? ItemInteractionResult.sidedSuccess(level.isClientSide) : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
