package com.leorivdia.hundimiento;

import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.Forecast;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** /hundimiento: estado del barco mas cercano, achicar y velocidad de la inundacion. */
final class Commands {
    private Commands() {
    }

    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal("hundimiento").executes(Commands::status);
        root.then(literal("salas").executes(Commands::rooms));
        root.then(literal("huecos").executes(Commands::holes));
        root.then(literal("panel").executes(Commands::panel));
        root.then(literal("pronostico").executes(Commands::forecast));
        root.then(literal("partir").requires(s -> s.hasPermission(2)).executes(Commands::split));
        root.then(literal("reparar").requires(s -> s.hasPermission(2)).executes(Commands::repair));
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

    /** Ensena por donde puede entrar el mar: util cuando un barco hace agua y no se ve por que. */
    private static int holes(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        FloodSim sim = ship.sim();
        var l = sim.layout;
        int total = 0;
        for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) {
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            boolean under = p.y < sim.openingSea[o];
            if (total++ < 12) say(c, "%s en %.0f %.0f %.0f, %.0f m2, da a la sala %d", under ? "HUECO BAJO EL AGUA" : "Abertura sobre el agua", p.x, p.y, p.z, l.area[o], l.ob[o]);
            if (c.getSource().getPlayer() != null) {
                DustParticleOptions dust = new DustParticleOptions(under ? new Vector3f(1, 0.1f, 0.1f) : new Vector3f(1, 0.9f, 0.2f), 2.5f);
                c.getSource().getLevel().sendParticles(c.getSource().getPlayer(), dust, true, p.x, p.y, p.z, 40, 0.3, 0.3, 0.3, 0);
            }
        }
        if (total == 0) say(c, "El casco esta cerrado: no hay ningun hueco al exterior.");
        else if (total > 12) say(c, "... y %d mas", total - 12);
        return total;
    }

    private static final Set<UUID> PANEL = new HashSet<>();

    private static int panel(CommandContext<CommandSourceStack> c) {
        ServerPlayer player = c.getSource().getPlayer();
        if (player == null) return 0;
        boolean on = PANEL.add(player.getUUID());
        if (!on) PANEL.remove(player.getUUID());
        say(c, on ? "Panel del barco activado" : "Panel del barco desactivado");
        return 1;
    }

    static void tickPanel(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 0 || !PANEL.contains(player.getUUID())) return;
        Ship ship = ShipManager.nearest(player.serverLevel(), player.position());
        if (ship == null || ship.body.logicalPose().position().distance(player.getX(), player.getY(), player.getZ()) > 1000) return;
        FloodSim sim = ship.sim();
        double in = 0, water = sim.totalWater(), capacity = sim.layout.totalRoomCells();
        for (int o = 0; o < sim.layout.openingCount && sim.layout.oa[o] == 0; o++) in += sim.flow[o];
        Vector3d up = ship.body.logicalPose().orientation().transformInverse(new Vector3d(0, 1, 0));
        // El eje largo del barco es el de popa a proa.
        boolean alongX = sim.layout.nx > sim.layout.nz;
        double trim = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, alongX ? up.x : up.z)))), list = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, alongX ? up.z : up.x))));
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "Agua %.0f%%  |  %s %.1f m3/s  |  Escora %.1f  |  Cabeceo %.1f",
                100 * water / capacity, in >= 0 ? "Entran" : "Salen", Math.abs(in), Math.abs(list), Math.abs(trim)));
        if (ship.backbone().ratio() > 0.3) text.append(String.format(Locale.ROOT, "  |  Esfuerzo %.0f%%", 100 * ship.backbone().ratio()));
        if (ship.falling() > 0.3) {
            text.append(String.format(Locale.ROOT, "  |  Cae a %.1f m/s", ship.speed()));
        } else if (water > 0.5) {
            // El pronostico se repite cada pocos segundos mientras el panel esta abierto.
            var forecast = ship.forecastEvery(100);
            if (forecast != null) text.append(switch (forecast.outcome()) {
                case SE_HUNDE -> "  |  Se hunde en " + time(forecast.seconds() / Math.max(0.01, Config.VELOCIDAD.get()));
                case FLOTA -> "  |  Aguanta";
                case SIN_FINAL -> "";
            });
        }
        player.displayClientMessage(Component.literal(text.toString()), true);
    }

    /** Como el ingeniero del Titanic: cuanto le queda a flote. */
    private static int forecast(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        say(c, "Calculando el pronostico...");
        var server = c.getSource().getServer();
        ship.forecast().thenAccept(r -> server.execute(() -> say(c, "%s", describe(r))));
        return 1;
    }

    private static String describe(Forecast.Result r) {
        if (r == null) return "El barco no esta en el agua.";
        double speed = Config.VELOCIDAD.get();
        String list = String.format(Locale.ROOT, " Escora maxima %.0f grados, cabeceo %.0f.", r.list(), r.trim());
        return switch (r.outcome()) {
            case FLOTA -> "Con los danos actuales se mantiene a flote." + (r.water() > 1 ? list : "");
            case SE_HUNDE -> speed <= 0 ? "Se hundira en cuanto se reanude la inundacion." : "Se hundira en " + time(r.seconds() / speed) + "." + list;
            case SIN_FINAL -> "Aguanta al menos " + time(r.seconds() / Math.max(0.01, speed)) + "; mas alla no puedo asegurarlo.";
        };
    }

    private static String time(double seconds) {
        long s = Math.round(seconds);
        return s < 60 ? s + " segundos" : s < 3600 ? s / 60 + " min " + s % 60 + " s" : s / 3600 + " h " + s % 3600 / 60 + " min";
    }

    private static int split(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        if (ship.backbone().breaking() || ship.isLocked()) {
            say(c, ship.isLocked() ? "Primero activa las fisicas con el baston." : "Ya se esta partiendo.");
            return 0;
        }
        ship.backbone().force();
        say(c, "El casco cede por el centro.");
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        int healed = ship.healAll();
        say(c, "%d bloques agrietados reparados. Los que faltan hay que volver a ponerlos.", healed);
        return healed;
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
