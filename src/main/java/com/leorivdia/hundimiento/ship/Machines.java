package com.leorivdia.hundimiento.ship;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Lo que hay que avisar a Create cuando el agua para una maquina o la deja en seco. Solo se usa si Create esta instalado. */
final class Machines {
    private Machines() {
    }

    /** La caldera que hay encima de un quemador tiene que volver a mirar cuanto calor recibe. */
    static void burner(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos.above()) instanceof FluidTankBlockEntity tank) tank.updateBoilerTemperature();
    }

    /** Una caldera caliente: el centro de su deposito, en la parcela, y cuantos bloques ocupa. */
    record Boiler(BlockPos corner, int width, int height) {
        int volume() {
            return width * width * height;
        }
    }

    /** La caldera en marcha que calienta un quemador, o null. */
    static @Nullable Boiler boiler(ServerLevel level, BlockPos burner) {
        if (!(level.getBlockEntity(burner.above()) instanceof FluidTankBlockEntity tank)) return null;
        FluidTankBlockEntity main = tank.getControllerBE();
        return main == null || !main.boiler.isActive() || main.boiler.activeHeat <= 0 ? null : new Boiler(main.getBlockPos(), main.getWidth(), main.getHeight());
    }

    static boolean isTank(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FluidTankBlockEntity;
    }

    static void motor(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof GeneratingKineticBlockEntity motor) motor.updateGeneratedRotation();
    }
}
