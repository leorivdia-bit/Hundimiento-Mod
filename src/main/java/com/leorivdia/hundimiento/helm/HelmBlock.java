package com.leorivdia.hundimiento.helm;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ship.Helms;
import com.mojang.serialization.MapCodec;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.joml.Vector3d;

/** El puesto de gobierno de un barco: la rueda del timon y, a su lado, el telegrafo de maquinas. Mira hacia proa. */
public final class HelmBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hundimiento.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Hundimiento.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Hundimiento.MOD_ID);
    public static final DeferredBlock<HelmBlock> BLOCK = BLOCKS.registerBlock("timon", HelmBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2, 3).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Wheel>> ENTITY = ENTITIES.register("timon", () -> BlockEntityType.Builder.of(Wheel::new, BLOCK.get()).build(null));
    public static final DeferredBlock<BoilerBlock> BOILER = BLOCKS.registerBlock("caldera", BoilerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 8).sound(SoundType.NETHERITE_BLOCK).requiresCorrectToolForDrops().lightLevel(s -> s.getValue(BoilerBlock.LIT) ? 11 : 0));
    public static final DeferredBlock<EngineBlock> ENGINE = BLOCKS.registerBlock("maquina", EngineBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 8).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredItem<BlockItem> BOILER_ITEM = ITEMS.registerSimpleBlockItem(BOILER), ENGINE_ITEM = ITEMS.registerSimpleBlockItem(ENGINE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BoilerBlock.Boiler>> BOILER_ENTITY = ENTITIES.register("caldera", () -> BlockEntityType.Builder.of(BoilerBlock.Boiler::new, BOILER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EngineBlock.Engine>> ENGINE_ENTITY = ENTITIES.register("maquina", () -> BlockEntityType.Builder.of(EngineBlock.Engine::new, ENGINE.get()).build(null));
    private static final MapCodec<HelmBlock> CODEC = simpleCodec(HelmBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(box(4, 0, 4, 12, 2, 12), box(6, 2, 6, 10, 14, 10), box(1, 5, 4, 15, 16, 12));

    /** Solo sirve para que la rueda se vea girar. */
    public static final class Wheel extends BlockEntity {
        public Wheel(BlockPos pos, BlockState state) {
            super(ENTITY.get(), pos, state);
        }
    }

    public HelmBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, BOILER_ENTITY.get(), (b, side) -> b);
            event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, BOILER_ENTITY.get(), (b, side) -> b);
        });
    }

    @Override
    protected MapCodec<HelmBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Hacia donde mira quien pone un bloque, visto desde el barco, que puede estar girado respecto al mundo. */
    static Direction looking(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player == null) return context.getHorizontalDirection();
        Vec3 look = player.getLookAngle();
        Vector3d way = new Vector3d(look.x, look.y, look.z);
        SubLevel body = Sable.HELPER.getContaining(context.getLevel(), context.getClickedPos());
        if (body != null) body.logicalPose().orientation().transformInverse(way);
        return Math.abs(way.x) > Math.abs(way.z) ? way.x > 0 ? Direction.EAST : Direction.WEST : way.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, looking(context));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer captain) Helms.take(captain, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Wheel(pos, state);
    }
}
