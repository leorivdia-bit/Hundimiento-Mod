package com.leorivdia.hundimiento.helm;

import com.mojang.serialization.MapCodec;
import com.leorivdia.hundimiento.ship.Steam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** La maquina de vapor: recibe el de todas las calderas del barco y mueve la helice. */
public final class EngineBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<EngineBlock> CODEC = simpleCodec(EngineBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 5, 16), box(3, 5, 3, 13, 16, 13));

    /** Solo sirve para que el volante se vea girar. */
    public static final class Engine extends BlockEntity {
        /** Vueltas que lleva dadas, para dibujarlo. */
        public float turned, before;
        public long seen;

        public Engine(BlockPos pos, BlockState state) {
            super(HelmBlock.ENGINE_ENTITY.get(), pos, state);
        }
    }

    public EngineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<EngineBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, HelmBlock.looking(context).getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer) Steam.explain((ServerLevel) level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Engine(pos, state);
    }
}
