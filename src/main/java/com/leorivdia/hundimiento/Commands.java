package com.leorivdia.hundimiento;

import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.joml.Vector3d;

import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** /hundimiento: estado del barco mas cercano, achicar y velocidad de la inundacion. */
final class Commands {
    private Commands() {
    }

    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal("hundimiento").executes(Commands::status);
        root.then(literal("salas").executes(Commands::rooms));
        root.then(literal("achicar").requires(s -> s.hasPermission(2)).executes(Commands::drain));
        root.then(literal("velocidad").requires(s -> s.hasPermission(2))
                .then(argument("veces", DoubleArgumentType.doubleArg(0, 100)).executes(Commands::speed)));
        event.getDispatcher().register(root);
    }

    private static Ship nearest(CommandContext<CommandSourceStack> c) {
        Ship ship = ShipManager.nearest(c.getSource().getLevel(), c.getSource().getPosition());
        if (ship == null) c.getSource().sendFailure(Component.literal("No hay ningun barco con salas cerca. Si lo acabas de construir, espera un segundo."));
        return ship;
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        FloodSim sim = ship.sim();
        double capacity = sim.layout.totalRoomCells(), water = sim.totalWater(), in = 0;
        int wet = 0, holes = 0;
        for (int r = 1; r <= sim.layout.roomCount; r++) if (sim.water[r] > 0.01) wet++;
        for (int o = 0; o < sim.layout.openingCount && sim.layout.oa[o] == 0; o++) {
            in += sim.flow[o];
            if (Math.abs(sim.flow[o]) > 0.01) holes++;
        }
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        double list = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.y))));
        say(c, "Salas: %d (%d con agua). Agua: %.0f de %.0f m3 (%.0f%%).", sim.layout.roomCount, wet, water, capacity, 100 * water / capacity);
        say(c, "Entran %.2f m3/s por %d huecos. Inclinacion: %.1f grados.", in, holes, list);
        if (ship.isLocked()) say(c, "Las fisicas estan paradas con el baston: no entra agua.");
        return 1;
    }

    private static int rooms(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        FloodSim sim = ship.sim();
        int shown = Math.min(20, sim.layout.roomCount);
        Integer[] order = new Integer[sim.layout.roomCount];
        for (int i = 0; i < order.length; i++) order[i] = i + 1;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(sim.capacity(b), sim.capacity(a)));
        for (int i = 0; i < shown; i++) {
            int r = order[i];
            say(c, "Sala %d: %.0f m3, llena al %.0f%%%s", r, sim.capacity(r), 100 * sim.fill(r),
                    sim.gauge[r] > 0.05 ? String.format(Locale.ROOT, ", aire a %.1f m de presion", sim.gauge[r]) : "");
        }
        if (shown < sim.layout.roomCount) say(c, "... y %d salas mas pequenas", sim.layout.roomCount - shown);
        say(c, "Analizado en %d ms", ship.analysisMillis());
        return shown;
    }

    private static int drain(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        ship.drain();
        say(c, "Barco achicado. Los huecos abiertos seguiran dejando pasar agua.");
        return 1;
    }

    private static int speed(CommandContext<CommandSourceStack> c) {
        double value = DoubleArgumentType.getDouble(c, "veces");
        Config.VELOCIDAD.set(value);
        Config.SERVER.save();
        say(c, "Velocidad de inundacion: %.1f (1 = tiempo real)", value);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> c, String text, Object... args) {
        String line = String.format(Locale.ROOT, text, args);
        c.getSource().sendSuccess(() -> Component.literal(line), false);
    }
}
