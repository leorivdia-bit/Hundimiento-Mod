package com.leorivdia.hundimiento.prueba;

import com.simibubi.create.content.fluids.OpenEndedPipe;
import net.createmod.catnip.math.BlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Usa una tuberia abierta de Create como lo haria una bomba. */
final class PruebaTuberia {
    private PruebaTuberia() {
    }

    private static IFluidHandler open(ServerLevel level, BlockPos pipe, Direction face) {
        OpenEndedPipe end = new OpenEndedPipe(new BlockFace(pipe, face));
        end.manageSource(level, null);
        return end.provideHandler().getCapability();
    }

    static int pull(ServerLevel level, BlockPos pipe, Direction face) {
        return open(level, pipe, face).drain(1000, IFluidHandler.FluidAction.EXECUTE).getAmount();
    }

    static int push(ServerLevel level, BlockPos pipe, Direction face) {
        // Como en el juego, el primer cubo llena la boca de la tuberia y el segundo empuja al anterior.
        IFluidHandler handler = open(level, pipe, face);
        handler.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
        return handler.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
    }
}
