package com.leorivdia.hundimiento.wreck;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.Wear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * Un trozo de barco tirado en el fondo. Lo que se arranca de un casco no vuelve a ser un cubo limpio: es una plancha rota y torcida, un monton de
 * astillas o un cascote. Guarda de que bloque salio, y al picarlo se recupera ese bloque.
 */
public final class Scrap extends Block implements SimpleWaterloggedBlock, EntityBlock {
    /** Si tiene otro encima: entonces ocupa el bloque entero, para que el monton no quede con huecos. */
    public static final BooleanProperty UNDER = BooleanProperty.create("under");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public static final DeferredBlock<Scrap> BLOCK = Sediment.BLOCKS.register("restos", () -> new Scrap(BlockBehaviour.Properties.of().strength(1, 3).noOcclusion()
            .isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false).isValidSpawn((s, l, p, t) -> false)));
    public static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Hundimiento.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Piece>> ENTITY = ENTITIES.register("restos", () -> BlockEntityType.Builder.of(Piece::new, BLOCK.get()).build(null));

    private static final VoxelShape LOW = Block.box(0, 0, 0, 16, 6, 16), FULL = Block.box(0, 0, 0, 16, 16, 16);

    private Scrap(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(UNDER, false).setValue(WATERLOGGED, false));
    }

    /** Lo que se rompe en trozos asi: bloques enteros de los que se construye. La tierra, el hielo y las maquinas se quedan como son. */
    public static boolean suits(BlockState state) {
        return !state.hasBlockEntity() && state.getFluidState().isEmpty() && !(state.getBlock() instanceof FallingBlock) && !(state.getBlock() instanceof Sediment)
                && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && !Toughness.isSoil(state) && !Toughness.isIce(state) && !state.is(BlockTags.LEAVES)
                && state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) >= 0;
    }

    /**
     * Lo fino que no admite agua en su celda: una puerta, una alfombra, una placa. Suelto en el fondo dejaria un hueco seco con las paredes del mar a la vista, asi que tambien pasa a
     * ser un resto: la puerta, tumbada.
     */
    public static boolean thin(BlockState state) {
        return !state.hasBlockEntity() && state.getFluidState().isEmpty() && !state.isAir() && !state.hasProperty(WATERLOGGED) && !(state.getBlock() instanceof FallingBlock)
                && !(state.getBlock() instanceof Sediment) && !(state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) && state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL
                && !state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** En que se queda lo que cae al fondo: una cama, en su colchon; de una puerta, las dos hojas en la de abajo. Null si no deja nada. */
    public static BlockState remains(BlockState state) {
        if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock bed)
            return state.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD ? null
                    : net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(bed.getColor().getName() + "_wool")).defaultBlockState();
        if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && state.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) return null;
        return state;
    }

    /** De que bloque salio lo que hay ahi; si no son restos, el propio bloque. */
    public static BlockState origin(BlockGetter level, BlockPos at, BlockState state) {
        return state.getBlock() instanceof Scrap && level.getBlockEntity(at) instanceof Piece piece && !piece.look.state.isAir() ? piece.look.state : state;
    }

    /** Despues de poner el bloque: apunta de que es y avisa al de debajo. */
    public static void fill(ServerLevel level, BlockPos at, BlockState origin) {
        if (level.getBlockEntity(at) instanceof Piece piece) {
            piece.look = new Look(origin, at, level.getGameTime());
            piece.setChanged();
        }
        BlockPos below = at.below();
        BlockState under = level.getBlockState(below);
        if (under.getBlock() instanceof Scrap && !under.getValue(UNDER)) level.setBlock(below, under.setValue(UNDER, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    // ---------------------------------------------------------------- lo que guarda

    /** De que es, desde cuando esta ahi y, en el cliente, su dibujo ya hecho. */
    public static final class Look {
        public final BlockState state;
        public final BlockPos at;
        public final long since;
        /** Solo en el cliente: los dibujos de suelto y de aplastado, y con cuantos anos se hicieron. */
        public volatile Object low, full;
        public volatile int step = -1;

        Look(BlockState state, BlockPos at, long since) {
            this.state = state;
            this.at = at.immutable();
            this.since = since;
        }
    }

    public static final ModelProperty<Look> LOOK = new ModelProperty<>();
    /** Solo en el cliente: cada trozo que se carga, para irlo oxidando. */
    public static Consumer<Piece> loaded = piece -> {
    };

    public static final class Piece extends BlockEntity {
        private Look look;

        public Piece(BlockPos pos, BlockState state) {
            super(ENTITY.get(), pos, state);
            look = new Look(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), pos, 0);
        }

        public Look look() {
            return look;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.put("bloque", NbtUtils.writeBlockState(look.state));
            tag.putLong("desde", look.since);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            look = new Look(NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("bloque")), getBlockPos(), tag.getLong("desde"));
            if (level != null && level.isClientSide) redraw();
        }

        public void redraw() {
            requestModelDataUpdate();
            if (level != null) level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level != null && level.isClientSide) loaded.accept(this);
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            return saveCustomOnly(registries);
        }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override
        public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
            loadWithComponents(packet.getTag(), registries);
        }

        @Override
        public ModelData getModelData() {
            return ModelData.builder().with(LOOK, look).build();
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Piece(pos, state);
    }

    // ---------------------------------------------------------------- como se comporta

    /** Lo alto que queda cada material al caer, de 0 a 1: una plancha se aplasta, un cascote no. */
    public static float height(BlockState origin) {
        if (thin(origin)) return 0.16f;
        return switch (Toughness.kind(origin)) {
            case Wear.STONE -> 0.7f;
            case Wear.GLASS -> 0.16f;
            case Wear.WOOD -> 0.36f;
            default -> 0.42f;
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(UNDER, WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(UNDER) ? FULL : LOW;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState there, LevelAccessor level, BlockPos pos, BlockPos next) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return side == Direction.UP ? state.setValue(UNDER, there.getBlock() instanceof Scrap || there.isFaceSturdy(level, next, Direction.DOWN)) : state;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        BlockState origin = origin(level, pos, state);
        return origin == state ? super.getDestroyProgress(state, player, level, pos) : 1.3f * origin.getDestroyProgress(player, level, pos);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        BlockState origin = origin(level, pos, state);
        return origin == state ? SoundType.METAL : origin.getSoundType(level, pos, entity);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Piece piece && !piece.look.state.isAir() ? piece.look.state.getDrops(params) : List.of();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        BlockState origin = origin(level, pos, state);
        return origin == state ? ItemStack.EMPTY : new ItemStack(origin.getBlock());
    }
}
