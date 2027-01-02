package com.leorivdia.hundimiento.helm;

import com.mojang.serialization.MapCodec;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.ship.Steam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Una caldera de barco. Se le echa carbon y agua; el fuego hace vapor, y el vapor mueve las maquinas. Lo que pasa dentro lo lleva Steam, para todas las del
 * barco a la vez. Si se queda sin agua con el fuego encendido, la chapa se pone al rojo y acaba reventando.
 */
public final class BoilerBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final MapCodec<BoilerBlock> CODEC = simpleCodec(BoilerBlock::new);

    public BoilerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected MapCodec<BoilerBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, HelmBlock.looking(context).getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Boiler(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof Boiler boiler)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean water = stack.is(Items.WATER_BUCKET);
        int burn = water || stack.is(Items.LAVA_BUCKET) ? 0 : stack.getBurnTime(RecipeType.SMELTING);
        if (!water && burn <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (water) {
            if (boiler.water > Boiler.TANK - 100) {
                boiler.report(player);
                return ItemInteractionResult.CONSUME;
            }
            if (!player.hasInfiniteMaterials()) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1, 1);
            boiler.pour(500);
        } else {
            int n = 0, most = player.isShiftKeyDown() ? stack.getCount() : Math.min(8, stack.getCount());
            while (n < most && boiler.fuel + burn <= Boiler.BUNKER) {
                boiler.fuel += burn;
                n++;
            }
            if (n > 0) {
                stack.consume(n, player);
                level.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.8f, 0.7f);
            }
            boiler.setChanged();
        }
        if (level.getBlockEntity(pos) instanceof Boiler b) b.report(player);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer && level.getBlockEntity(pos) instanceof Boiler boiler) {
            if (Steam.free((ServerLevel) level, pos)) {
                level.playSound(null, pos, Sounds.CLANG, SoundSource.BLOCKS, 0.7f, 1.5f);
                player.displayClientMessage(Component.translatable("hundimiento.caldera.valvula"), true);
            } else boiler.report(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        Direction d = state.getValue(FACING);
        double x = pos.getX() + 0.5 + 0.52 * d.getStepX(), z = pos.getZ() + 0.5 + 0.52 * d.getStepZ();
        if (random.nextInt(8) == 0) level.playLocalSound(x, pos.getY() + 0.4, z, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1, 0.75f, false);
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.SMALL_FLAME, x + (random.nextDouble() - 0.5) * 0.4 * Math.abs(d.getStepZ()), pos.getY() + 0.22 + 0.1 * random.nextDouble(), z + (random.nextDouble() - 0.5) * 0.4 * Math.abs(d.getStepX()), 0, 0, 0);
    }

    /** Lo que lleva dentro una caldera. */
    public static final class Boiler extends BlockEntity implements IItemHandler, IFluidHandler {
        /** Litros de agua y ticks de fuego que caben: sesenta y cuatro carbones. */
        public static final double TANK = 1000, BUNKER = 64 * 1600;

        public double water, fuel;
        /** Lo vivo que esta el fuego, de 0 a 1, y lo roja que esta la chapa que se ha quedado sin agua. */
        public double heat, glow;
        /** La valvula de seguridad se ha quedado pegada. */
        public boolean jammed;

        public Boiler(BlockPos pos, BlockState state) {
            super(HelmBlock.BOILER_ENTITY.get(), pos, state);
        }

        /** Agua que entra. Sobre la chapa al rojo se hace vapor de golpe. */
        public void pour(double litres) {
            water = Math.min(TANK, water + litres);
            setChanged();
            if (glow > 0.5 && level instanceof ServerLevel server) Steam.shock(server, getBlockPos());
        }

        void report(Player player) {
            double bar = level instanceof ServerLevel server ? Steam.pressure(server, getBlockPos()) : 0;
            Component text = Component.translatable("hundimiento.caldera.estado", String.format(java.util.Locale.ROOT, "%.1f", bar), (int) Math.floor(fuel / 1600), (int) Math.round(fuel / 2400), (int) Math.round(100 * water / TANK));
            if (glow > 0.3) text = Component.translatable("hundimiento.caldera.seca").withStyle(net.minecraft.ChatFormatting.RED);
            else if (jammed) text = Component.translatable("hundimiento.caldera.atascada").withStyle(net.minecraft.ChatFormatting.RED);
            else if (water < 100) text = Component.translatable("hundimiento.caldera.sin_agua").withStyle(net.minecraft.ChatFormatting.GOLD);
            else if (fuel <= 0) text = Component.translatable("hundimiento.caldera.sin_carbon").withStyle(net.minecraft.ChatFormatting.GOLD);
            player.displayClientMessage(text, true);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("agua", water);
            tag.putDouble("fuego", fuel);
            tag.putDouble("calor", heat);
            tag.putDouble("rojo", glow);
            tag.putBoolean("atascada", jammed);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            water = tag.getDouble("agua");
            fuel = tag.getDouble("fuego");
            heat = tag.getDouble("calor");
            glow = tag.getDouble("rojo");
            jammed = tag.getBoolean("atascada");
        }

        // Las tolvas y las tuberias pueden cargarla, pero no vaciarla.
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            int burn = isItemValid(slot, stack) ? stack.getBurnTime(RecipeType.SMELTING) : 0;
            if (burn <= 0) return stack;
            int n = (int) Math.min(stack.getCount(), Math.floor((BUNKER - fuel) / burn));
            if (n <= 0) return stack;
            if (!simulate) {
                fuel += n * (double) burn;
                setChanged();
            }
            return stack.copyWithCount(stack.getCount() - n);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !stack.isEmpty() && !stack.hasCraftingRemainingItem() && stack.getBurnTime(RecipeType.SMELTING) > 0;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return water < 1 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, (int) water);
        }

        @Override
        public int getTankCapacity(int tank) {
            return (int) TANK;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return stack.is(Fluids.WATER);
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            if (!stack.is(Fluids.WATER)) return 0;
            int n = (int) Math.min(stack.getAmount(), TANK - water);
            if (n > 0 && action.execute()) pour(n);
            return Math.max(0, n);
        }

        @Override
        public FluidStack drain(FluidStack stack, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int amount, FluidAction action) {
            return FluidStack.EMPTY;
        }
    }
}
