package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.Skin;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lo que una plancha necesita saber de las de alrededor para dibujarse: por donde pasa la chapa de verdad y por donde va la linea de la cubierta. Mira mucho mas lejos que un bloque,
 * y Sodium solo ensena dos a cada lado del trozo que esta montando: se pregunta al mundo directamente.
 */
final class SkinLook {
    private static final Map<BlockState, Integer> CODES = new ConcurrentHashMap<>();

    private SkinLook() {
    }

    /** El bloque que hay ahi, desde cualquier hilo. */
    static BlockState at(BlockAndTintGetter near, BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return near.getBlockState(pos);
        try {
            return level.getBlockState(pos);
        } catch (RuntimeException e) {
            // Se estaba cambiando en ese mismo instante: al acabar se volvera a montar este trozo.
            return Blocks.AIR.defaultBlockState();
        }
    }

    static int code(BlockState s) {
        if (s.isAir()) return Skin.EMPTY;
        return CODES.computeIfAbsent(s, k -> {
            if (k.getBlock() instanceof ShapedPlate)
                return Skin.plate(k.getValue(ShapedPlate.FACING).ordinal(), k.getValue(ShapedPlate.A), k.getValue(ShapedPlate.B), k.getValue(ShapedPlate.C), k.getValue(ShapedPlate.D));
if (k.getBlock() instanceof HullBlock h && h.style.plated) return Skin.CUBE;
            // Una ventana es pared: la chapa de al lado sigue por detras de su marco, no se cierra como si ahi acabase el barco.
            if (k.is(com.leorivdia.hundimiento.plate.Hulls.WINDOW.get())) return com.leorivdia.hundimiento.core.Corners.SOLID;
            return k.canOcclude() && net.minecraft.world.level.block.Block.isShapeFullBlock(k.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) ? com.leorivdia.hundimiento.core.Corners.SOLID : Skin.EMPTY;
        });
    }
}
