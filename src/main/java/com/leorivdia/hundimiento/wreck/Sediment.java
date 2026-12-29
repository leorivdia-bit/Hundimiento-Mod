package com.leorivdia.hundimiento.wreck;

import com.leorivdia.hundimiento.Hundimiento;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/** Arena, grava o barro que no llega a llenar un bloque: con ella los montones que levanta un casco bajan en cuesta y no a escalones. */
public final class Sediment extends Block implements SimpleWaterloggedBlock {
    public enum Kind implements StringRepresentable {
        SAND("sand", Blocks.SAND), RED_SAND("red_sand", Blocks.RED_SAND), GRAVEL("gravel", Blocks.GRAVEL), CLAY("clay", Blocks.CLAY), DIRT("dirt", Blocks.DIRT), MUD("mud", Blocks.MUD);

        private final String name;
        public final Block block;

        Kind(String name, Block block) {
            this.name = name;
            this.block = block;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public static Kind of(BlockState state) {
            if (state.getBlock() instanceof Sediment) return state.getValue(KIND);
            for (Kind kind : values()) if (state.is(kind.block)) return kind;
            return state.is(net.minecraft.tags.BlockTags.SAND) ? SAND : DIRT;
        }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Hundimiento.MOD_ID);
    public static final DeferredBlock<Sediment> BLOCK = BLOCKS.register("sedimento", () -> new Sediment(BlockBehaviour.Properties.of().mapColor(state -> {
        Kind kind = state.getValue(KIND);
        return kind == Kind.SAND ? MapColor.SAND : kind == Kind.RED_SAND ? MapColor.COLOR_ORANGE : kind == Kind.GRAVEL ? MapColor.STONE : kind == Kind.CLAY ? MapColor.CLAY : MapColor.DIRT;
    }).strength(0.4f).sound(SoundType.SAND)));

    private static final VoxelShape[] SHAPES = new VoxelShape[9];

    static {
        for (int k = 1; k <= 8; k++) SHAPES[k] = Block.box(0, 0, 0, 16, 2 * k, 16);
    }

    private Sediment(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.SAND).setValue(LAYERS, 1).setValue(WATERLOGGED, false));
    }

    public static BlockState of(Kind kind, int layers, boolean wet) {
        return BLOCK.get().defaultBlockState().setValue(KIND, kind).setValue(LAYERS, layers).setValue(WATERLOGGED, wet);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(KIND, LAYERS, WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(LAYERS)];
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return type == PathComputationType.LAND && state.getValue(LAYERS) < 5;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return state.getValue(LAYERS) >= 5 ? List.of(new ItemStack(state.getValue(KIND).block)) : List.of();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(state.getValue(KIND).block);
    }
}
