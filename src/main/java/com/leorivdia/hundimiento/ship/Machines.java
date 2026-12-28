package com.leorivdia.hundimiento.ship;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Lo que hay que avisar a Create cuando el agua para una maquina o la deja en seco. Solo se usa si Create esta instalado. */
final class Machines {
    private Machines() {
    }

    /** La caldera que hay encima de un quemador tiene que volver a mirar cuanto calor recibe. */
    static void burner(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos.above()) instanceof FluidTankBlockEntity tank) tank.updateBoilerTemperature();
    }

    static void motor(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof GeneratingKineticBlockEntity motor) motor.updateGeneratedRotation();
    }
}
