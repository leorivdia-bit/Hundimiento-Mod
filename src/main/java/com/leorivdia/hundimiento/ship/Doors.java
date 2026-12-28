package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ShipWater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.joml.Vector3d;

/**
 * Una puerta con agua detras no se abre a mano: con un metro de agua a un lado ya hay que vencer media tonelada. Se calcula igual en el
 * jugador y en el servidor para que la puerta no llegue ni a moverse.
 */
public final class Doors {
    /** Kilos que puede empujar una persona contra una puerta, contando con la palanca de la hoja. */
    private static final double STRENGTH = 150;

    private Doors() {
    }

    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        boolean door = state.getBlock() instanceof DoorBlock;
        if (!door && !(state.getBlock() instanceof TrapDoorBlock) || state.getValue(BlockStateProperties.OPEN)) return;
        if (event.getEntity().isSecondaryUseActive() && !event.getItemStack().isEmpty()) return;
        try {
            if (!Config.PUERTAS_BLOQUEADAS.get()) return;
        } catch (IllegalStateException e) {
            return;
        }
        double weight = push(level, pos, state, door);
        if (!(weight > STRENGTH)) return;
        event.setUseBlock(TriState.FALSE);
        if (level.isClientSide) return;
        event.getEntity().displayClientMessage(Component.translatable("hundimiento.puerta_bloqueada", weight >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f t", weight / 1000) : Math.round(weight / 10) * 10 + " kg"), true);
        Vector3d p = ShipWater.source(level).worldOf(level, pos, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (p != null) level.playSound(null, p.x, p.y, p.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.BLOCKS, 0.25f, 0.6f);
    }

    /** Para las pruebas: lo que empuja el agua contra una puerta. */
    public static double weight(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return push(level, pos, state, state.getBlock() instanceof DoorBlock);
    }

    /** Lo que empuja el agua contra la hoja, en kilos. */
    private static double push(Level level, BlockPos pos, BlockState state, boolean door) {
        ShipWater.Source water = ShipWater.source(level);
        if (!door) {
            // Una trampilla tapa un metro cuadrado de suelo o de techo.
            Vector3d p = water.worldOf(level, pos, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            return p == null ? 0 : 1000 * Math.abs(water.headAt(level, pos.above(), p.x, p.y, p.z) - water.headAt(level, pos.below(), p.x, p.y, p.z));
        }
        BlockPos low = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
        Direction out = state.getValue(DoorBlock.FACING);
        double total = 0;
        for (int k = 0; k < 4; k++) {
            double y = low.getY() + 0.25 + 0.5 * k;
            BlockPos half = k < 2 ? low : low.above();
            Vector3d p = water.worldOf(level, low, low.getX() + 0.5, y, low.getZ() + 0.5);
            if (p == null) return 0;
            total += 500 * (water.headAt(level, half.relative(out), p.x, p.y, p.z) - water.headAt(level, half.relative(out.getOpposite()), p.x, p.y, p.z));
        }
        return Math.abs(total);
    }
}
