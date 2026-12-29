package com.leorivdia.hundimiento;

import com.leorivdia.hundimiento.core.FloodSim;
import com.leorivdia.hundimiento.core.Forecast;
import com.leorivdia.hundimiento.net.PanelPayload;
import com.leorivdia.hundimiento.ship.Damage;
import com.leorivdia.hundimiento.ship.Power;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** /hundimiento: estado del barco mas cercano, cuadro de averias, achicar, reparar y provocar danos para probarlo. */
final class Commands {
    private static final String KEY = "hundimiento.orden.";
    private static final String[] ALL = {"panel", "pronostico", "salas", "huecos", "averia", "partir", "reparar", "achicar", "reflotar", "velocidad"};

    private Commands() {
    }

    static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal("hundimiento").executes(Commands::status), damage = literal("averia").requires(s -> s.hasPermission(2));
        root.then(literal("ayuda").executes(Commands::help));
        root.then(literal("salas").executes(Commands::rooms));
        root.then(literal("huecos").executes(Commands::holes));
        root.then(literal("panel").executes(Commands::panel));
        root.then(literal("pronostico").executes(Commands::forecast));
        for (Damage.Kind kind : Damage.Kind.values()) damage.then(literal(kind.name().toLowerCase(Locale.ROOT)).executes(c -> damage(c, kind)));
        root.then(damage);
        root.then(literal("partir").requires(s -> s.hasPermission(2)).executes(Commands::split));
        root.then(literal("reparar").requires(s -> s.hasPermission(2)).executes(Commands::repair));
        root.then(literal("achicar").requires(s -> s.hasPermission(2)).executes(Commands::drain));
        root.then(literal("reflotar").requires(s -> s.hasPermission(2)).executes(Commands::raise));
        root.then(literal("velocidad").requires(s -> s.hasPermission(2))
                .then(argument("veces", DoubleArgumentType.doubleArg(0, 100)).executes(Commands::speed)));
        event.getDispatcher().register(root);
    }

    private static Ship nearest(CommandContext<CommandSourceStack> c) {
        Ship ship = ShipManager.nearest(c.getSource().getLevel(), c.getSource().getPosition());
        if (ship == null) c.getSource().sendFailure(text("sin_barco"));
        return ship;
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private static void say(CommandContext<CommandSourceStack> c, Component line) {
        c.getSource().sendSuccess(() -> line, false);
    }

    private static MutableComponent value(Object v) {
        return Component.literal(String.valueOf(v)).withStyle(ChatFormatting.AQUA);
    }

    private static MutableComponent num(String format, Object... v) {
        return value(String.format(Locale.ROOT, format, v));
    }

    private static void title(CommandContext<CommandSourceStack> c, String key) {
        say(c, Component.literal("── ").append(text(key)).append(" ──").withStyle(ChatFormatting.GOLD));
    }

    /** Lista de ordenes; al pulsar una se escribe sola. */
    private static int help(CommandContext<CommandSourceStack> c) {
        title(c, "ayuda");
        for (String name : ALL) {
            String full = "/hundimiento " + name;
            say(c, Component.literal(full).withStyle(s -> s.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, full + " "))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text("pulsa"))))
                    .append(Component.literal("  ").append(text("ayuda." + name)).withStyle(ChatFormatting.GRAY)));
        }
        return ALL.length;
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
        title(c, "estado");
        say(c, text("estado.agua", num("%.0f%%", 100 * water / capacity), num("%.0f", water), num("%.0f", capacity)));
        say(c, text("estado.salas", value(sim.layout.roomCount), value(wet)));
        if (holes > 0) say(c, text(in >= 0 ? "estado.entra" : "estado.sale", num("%.2f", Math.abs(in)), value(holes)));
        say(c, text("estado.inclinado", num("%.1f°", list)));
        if (ship.backbone().ratio() > 0.05) say(c, text("estado.esfuerzo", num("%.0f%%", 100 * ship.backbone().ratio())));
        if (ship.isBurning()) say(c, text("estado.fuego").withStyle(ChatFormatting.RED));
        if (ship.powerState() != Power.LIT) say(c, text("estado.energia").withStyle(ChatFormatting.YELLOW));
        if (ship.isLocked()) say(c, text("estado.parado").withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    private static int rooms(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        FloodSim sim = ship.sim();
        int shown = Math.min(16, sim.layout.roomCount);
        Integer[] order = new Integer[sim.layout.roomCount];
        for (int i = 0; i < order.length; i++) order[i] = i + 1;
        // Primero las que tienen agua, y de mayor a menor.
        java.util.Arrays.sort(order, (a, b) -> {
            boolean wa = sim.water[a] > 0.01, wb = sim.water[b] > 0.01;
            return wa != wb ? wa ? -1 : 1 : Double.compare(sim.capacity(b), sim.capacity(a));
        });
        title(c, "salas");
        for (int i = 0; i < shown; i++) {
            int r = order[i], full = (int) Math.round(10 * sim.fill(r));
            MutableComponent line = Component.literal("█".repeat(full)).withStyle(ChatFormatting.BLUE).append(Component.literal("█".repeat(10 - full)).withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(" ").append(text("sala", value(r), num("%.0f", sim.capacity(r)), num("%.0f%%", 100 * sim.fill(r)))).withStyle(ChatFormatting.WHITE));
            if (!sim.vented[r] && sim.gauge[r] > 0.3) line.append(Component.literal(" ").append(text("sala.aire", num("%.1f", sim.airIn(r)), num("%.0f", sim.gauge[r]))).withStyle(ChatFormatting.GRAY));
            say(c, line);
        }
        if (shown < sim.layout.roomCount) say(c, text("salas.mas", value(sim.layout.roomCount - shown)).withStyle(ChatFormatting.GRAY));
        return shown;
    }

    /** Ensena por donde puede entrar el mar: util cuando un barco hace agua y no se ve por que. */
    private static int holes(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        FloodSim sim = ship.sim();
        var l = sim.layout;
        int total = 0;
        title(c, "huecos");
        for (int pass = 0; pass < 2; pass++) for (int o = 0; o < l.openingCount && l.oa[o] == 0; o++) {
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(l.ox + l.px[o], l.oy + l.py[o], l.oz + l.pz[o]));
            boolean under = p.y < sim.openingSea[o];
            // Primero los peligrosos.
            if (under != (pass == 0)) continue;
            if (total++ < 12) say(c, text(under ? "hueco.abajo" : "hueco.arriba", num("%.0f %.0f %.0f", p.x, p.y, p.z), num(l.crack[o] ? "%.2f" : "%.0f", l.area[o])).withStyle(under ? ChatFormatting.RED : ChatFormatting.YELLOW));
            if (c.getSource().getPlayer() != null) {
                DustParticleOptions dust = new DustParticleOptions(under ? new Vector3f(1, 0.1f, 0.1f) : new Vector3f(1, 0.9f, 0.2f), 2.5f);
                c.getSource().getLevel().sendParticles(c.getSource().getPlayer(), dust, true, p.x, p.y, p.z, 40, 0.3, 0.3, 0.3, 0);
            }
        }
        if (total == 0) say(c, text("huecos.ninguno").withStyle(ChatFormatting.GREEN));
        else if (total > 12) say(c, text("huecos.mas", value(total - 12)).withStyle(ChatFormatting.GRAY));
        return total;
    }

    // ---------------------------------------------------------------- cuadro de averias

    private static final Set<UUID> PANEL = new HashSet<>();

    private static int panel(CommandContext<CommandSourceStack> c) {
        ServerPlayer player = c.getSource().getPlayer();
        if (player == null) return 0;
        boolean on = PANEL.add(player.getUUID());
        if (!on) PANEL.remove(player.getUUID());
        say(c, text(on ? "panel.si" : "panel.no"));
        return 1;
    }

    static void tickPanel(PlayerTickEvent.Post event) {
        if (PANEL.isEmpty() || !(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 0 || !PANEL.contains(player.getUUID())) return;
        Ship ship = ShipManager.nearest(player.serverLevel(), player.position());
        if (ship == null || ship.body.logicalPose().position().distance(player.getX(), player.getY(), player.getZ()) > 1000) return;
        FloodSim sim = ship.sim();
        double in = 0;
        for (int o = 0; o < sim.layout.openingCount && sim.layout.oa[o] == 0; o++) in += sim.flow[o];
        byte outcome = 0;
        double seconds = 0, speed = Config.VELOCIDAD.get();
        if (sim.totalWater() > 0.5 && !ship.sunk() && ship.falling() < 0.3) {
            // El pronostico se repite cada pocos segundos mientras el panel esta abierto.
            Forecast.Result r = ship.forecastEvery(100);
            if (r != null) {
                outcome = (byte) (r.outcome() == Forecast.Outcome.FLOTA ? 1 : r.outcome() == Forecast.Outcome.SE_HUNDE ? 2 : 3);
                seconds = r.seconds() / Math.max(0.01, speed);
            }
        }
        int flags = (ship.isBurning() ? PanelPayload.FIRE : 0) | (ship.powerState() != Power.LIT ? PanelPayload.NO_POWER : 0) | (ship.isLocked() ? PanelPayload.LOCKED : 0) | (ship.isHinged() || ship.backbone().breaking() ? PanelPayload.BENDING : 0)
                | (ship.falling() > 0.3 || ship.sunk() ? PanelPayload.SUNK : 0) | (ship.isRaised() ? PanelPayload.RAISED : 0);
        // Mientras cuelga de lo ultimo que aguanta, el casco esta al limite aunque la viga ya no se calcule.
        double strain = (flags & PanelPayload.BENDING) != 0 ? Math.max(1, ship.backbone().ratio()) : ship.backbone().ratio();
        PacketDistributor.sendToPlayer(player, new PanelPayload(ship.body.getUniqueId(), (float) in, (float) strain, outcome, (float) seconds, (float) ship.speed(), (float) ship.falling(), (byte) flags));
    }

    // ---------------------------------------------------------------- pronostico y danos

    /** Como el ingeniero del Titanic: cuanto le queda a flote. */
    private static int forecast(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        say(c, text("pronostico.calculando").withStyle(ChatFormatting.GRAY));
        var server = c.getSource().getServer();
        ship.forecast().thenAccept(r -> server.execute(() -> describe(c, r)));
        return 1;
    }

    private static void describe(CommandContext<CommandSourceStack> c, Forecast.Result r) {
        if (r == null) {
            say(c, text("pronostico.seco"));
            return;
        }
        double speed = Config.VELOCIDAD.get();
        switch (r.outcome()) {
            case FLOTA -> say(c, text("pronostico.flota").withStyle(ChatFormatting.GREEN));
            case SE_HUNDE -> say(c, (speed <= 0 ? text("pronostico.pausado") : text("pronostico.hunde", time(r.seconds() / speed))).withStyle(ChatFormatting.RED));
            case SIN_FINAL -> say(c, text("pronostico.lejos", time(r.seconds() / Math.max(0.01, speed))).withStyle(ChatFormatting.YELLOW));
        }
        if (r.water() > 1) say(c, text("pronostico.angulos", num("%.0f°", r.list()), num("%.0f°", r.trim())).withStyle(ChatFormatting.GRAY));
    }

    private static String time(double seconds) {
        long s = Math.round(seconds);
        return s < 60 ? s + " s" : s < 3600 ? s / 60 + " min " + s % 60 + " s" : s / 3600 + " h " + s % 3600 / 60 + " min";
    }

    private static int damage(CommandContext<CommandSourceStack> c, Damage.Kind kind) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        String name = kind.name().toLowerCase(Locale.ROOT);
        if (ship.isLocked()) {
            c.getSource().sendFailure(text("bloqueado"));
            return 0;
        }
        if (!Damage.strike(ship, kind, c.getSource().getPosition())) {
            c.getSource().sendFailure(text("averia.no"));
            return 0;
        }
        say(c, text("averia." + name).withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int split(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        if (ship.backbone().breaking() || ship.isLocked()) {
            c.getSource().sendFailure(text(ship.isLocked() ? "bloqueado" : "partir.ya"));
            return 0;
        }
        ship.backbone().force();
        say(c, text("partir.hecho").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        int healed = ship.healAll();
        say(c, text("reparar.hecho", value(healed)));
        return healed;
    }

    private static int drain(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        ship.drain();
        say(c, text("achicar.hecho"));
        return 1;
    }

    private static int raise(CommandContext<CommandSourceStack> c) {
        Ship ship = nearest(c);
        if (ship == null) return 0;
        if (ship.isLocked()) {
            c.getSource().sendFailure(text("bloqueado"));
            return 0;
        }
        if (!ship.isRaised() && ship.exposed() > 0.5 && ship.sim().totalWater() < 0.1 * ship.sim().layout.totalRoomCells()) {
            c.getSource().sendFailure(text("reflotar.nada"));
            return 0;
        }
        say(c, text(ship.raise() ? "reflotar.si" : "reflotar.no"));
        return 1;
    }

    private static int speed(CommandContext<CommandSourceStack> c) {
        double value = DoubleArgumentType.getDouble(c, "veces");
        Config.VELOCIDAD.set(value);
        Config.SERVER.save();
        say(c, text("velocidad.hecho", num("%.1f", value)));
        return 1;
    }
}
