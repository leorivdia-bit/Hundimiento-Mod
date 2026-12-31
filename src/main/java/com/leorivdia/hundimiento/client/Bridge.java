package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.BridgePayload;
import com.leorivdia.hundimiento.net.HelmPayload;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** El puente de mando: lo que ve y lo que toca quien lleva el timon, la estela de la helice y el ruido de las maquinas. */
public final class Bridge {
    /** Como va el gobierno de un barco, segun el ultimo aviso, y suavizado para dibujarlo. */
    static final class State {
        BridgePayload last;
        float power, rudder, oldPower, oldRudder;
        double speed;
        @Nullable Vector3d before;
        long at;
        @Nullable Engine engine;

        State(BridgePayload p) {
            last = p;
            power = oldPower = p.power();
            rudder = oldRudder = p.rudder();
        }
    }

    private static final Map<UUID, State> SHIPS = new HashMap<>();
    private static final ResourceLocation DIALS = Hundimiento.id("textures/gui/puente.png");
    private static final double KNOT = 1.94384;
    private static final String[] WINDS = {"n", "ne", "e", "se", "s", "so", "o", "no"};

    /** El barco que lleva este jugador, y lo que esta pidiendo. */
    private static @Nullable UUID mine;
    private static int order;
    private static float wanted, sentWanted;
    private static boolean up, down, horn, held, sneak;
    private static int side, sentOrder, helped, wait;
    private static double depth;

    private Bridge() {
    }

    static void clear() {
        SHIPS.clear();
        mine = null;
    }

    public static void receive(BridgePayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (p.wheel() == BlockPos.ZERO.asLong()) SHIPS.remove(p.ship());
        else SHIPS.computeIfAbsent(p.ship(), id -> new State(p)).last = p;
        if (p.captain() == mc.player.getId()) {
            if (!p.ship().equals(mine)) {
                mine = p.ship();
                order = sentOrder = p.order();
                wanted = sentWanted = p.rudder() / 35;
                helped = 0;
                // Las teclas que ya estaban pulsadas no cuentan como una orden.
                up = down = horn = sneak = true;
                side = 0;
            }
        } else if (p.ship().equals(mine)) mine = null;
    }

    static boolean steering() {
        return mine != null;
    }

    static @Nullable State at(BlockPos wheel) {
        long key = wheel.asLong();
        for (State s : SHIPS.values()) if (s.last.wheel() == key) return s;
        return null;
    }

    /** Mientras se lleva el timon, los pies se quedan quietos: las teclas de andar mandan en el barco. */
    static void onInput(MovementInputUpdateEvent event) {
        if (mine == null) return;
        var in = event.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            clear();
            return;
        }
        for (Iterator<Map.Entry<UUID, State>> it = SHIPS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, State> e = it.next();
            ClientShip ship = ClientShips.byId(e.getKey());
            ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
            State s = e.getValue();
            if (body == null) {
                if (++s.at > 200) it.remove();
                continue;
            }
            s.at = 0;
            s.oldPower = s.power;
            s.oldRudder = s.rudder;
            s.power += (s.last.power() - s.power) * 0.25f;
            s.rudder += (s.last.rudder() - s.rudder) * 0.25f;
            Pose3dc pose = body.logicalPose();
            Vector3d now = new Vector3d(pose.position()), ahead = ahead(pose, s.last.bow());
            if (s.before != null) {
                double v = new Vector3d(now).sub(s.before).dot(ahead) * 20;
                if (Math.abs(v) < 60) s.speed += (v - s.speed) * 0.12;
            }
            s.before = now;
            if (ship.layout != null) wash(level, ship.layout, s);
            if (Math.abs(s.power) > 0.04 && s.last.alive() && (s.engine == null || s.engine.isStopped()) && Config.VOLUMEN.get() > 0) {
                s.engine = new Engine(e.getKey());
                mc.getSoundManager().play(s.engine);
            }
        }
        if (mine == null) return;
        State s = SHIPS.get(mine);
        if (s == null || mc.player.isDeadOrDying()) {
            mine = null;
            return;
        }
        steer(mc, s);
        if (++wait % 10 == 0) sound(level, s);
    }

    private static Vector3d ahead(Pose3dc pose, byte bow) {
        Direction d = Direction.from3DDataValue(bow);
        return pose.orientation().transform(new Vector3d(d.getStepX(), d.getStepY(), d.getStepZ()));
    }

    private static void steer(Minecraft mc, State s) {
        Options o = mc.options;
        boolean free = mc.screen == null, w = free && o.keyUp.isDown(), x = free && o.keyDown.isDown(), a = free && o.keyLeft.isDown(), d = free && o.keyRight.isDown(), space = free && o.keyJump.isDown(), shift = free && o.keyShift.isDown();
        if (shift && !sneak) {
            mine = null;
            PacketDistributor.sendToServer(new HelmPayload(true, (byte) 0, 0, false));
            return;
        }
        sneak = shift;
        if (w && !up) order = Math.min(3, order + 1);
        if (x && !down) order = Math.max(-3, order - 1);
        up = w;
        down = x;
        int now = (d ? 1 : 0) - (a ? 1 : 0);
        if (now == 0) held = false;
        if (now != 0 && !held) {
            float next = Math.max(-1, Math.min(1, wanted + now * 0.04f));
            // Al volver, la rueda se para en el centro: para pasar al otro lado hay que soltar y volver a pulsar.
            if (wanted != 0 && Math.signum(next) != Math.signum(wanted)) {
                next = 0;
                held = true;
            }
            if (Math.abs(next - wanted) > 1e-4 && Math.floor(next * 9) != Math.floor(wanted * 9)) mc.player.playSound(net.minecraft.sounds.SoundEvents.WOODEN_BUTTON_CLICK_ON, 0.18f, 0.7f);
            wanted = next;
        }
        boolean blow = space && !horn;
        horn = space;
        if (order != sentOrder || Math.abs(wanted - sentWanted) > 1e-3 || blow) {
            sentOrder = order;
            sentWanted = wanted;
            PacketDistributor.sendToServer(new HelmPayload(false, (byte) order, wanted, blow));
        }
        helped++;
    }

    /** El agua que revuelve la helice detras de la popa. */
    private static void wash(ClientLevel level, HullLayout l, State s) {
        if (Math.abs(s.power) < 0.05 || s.last.bite() < 0.2 || !Config.PARTICULAS.get()) return;
        Direction d = Direction.from3DDataValue(s.last.bow());
        double beam = d.getAxis() == Direction.Axis.X ? l.nz : l.nx, radius = Math.max(0.8, Math.min(3.2, 0.12 * beam));
        BlockPos at = BlockPos.containing(l.ox + s.last.x() - 0.6 * d.getStepX(), l.oy + s.last.y() + 0.3, l.oz + s.last.z() - 0.6 * d.getStepZ());
        Vector3d back = new Vector3d(-d.getStepX(), 0, -d.getStepZ());
        Foam.churn(level, at, back, radius, 1.4 * s.power);
        if (level.getGameTime() % 2 == 0) com.leorivdia.hundimiento.ship.Screws.wash(level, at, back, radius, 1.2 * s.power);
    }

    /** Agua que queda bajo la quilla. */
    private static void sound(ClientLevel level, State s) {
        ClientShip ship = ClientShips.byId(mine);
        ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
        if (body == null) return;
        var box = body.boundingBox();
        double best = 99;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 9; k++) {
            int x = Mth.floor(Mth.lerp(0.15 + 0.35 * (k % 3), box.minX(), box.maxX())), z = Mth.floor(Mth.lerp(0.15 + 0.35 * (k / 3), box.minZ(), box.maxZ())), y = Mth.floor(box.minY()) - 1;
            for (int n = 0; n < 98; n++) {
                at.set(x, y - n, z);
                if (!level.isLoaded(at) || y - n < level.getMinBuildHeight()) break;
                if (level.getFluidState(at).isEmpty() && !level.getBlockState(at).isAir()) {
                    best = Math.min(best, n + box.minY() - Math.floor(box.minY()));
                    break;
                }
            }
        }
        depth = best;
    }

    // ---------------------------------------------------------------- lo que se ve

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        State s = mine == null ? null : SHIPS.get(mine);
        ClientShip ship = mine == null ? null : ClientShips.byId(mine);
        ClientSubLevel body = ship == null ? null : ClientShips.body(ship);
        if (s == null || body == null || mc.options.hideGui || mc.level == null || mc.getDebugOverlay().showDebugScreen()) return;
        float partial = delta.getGameTimeDeltaPartialTick(false), power = Mth.lerp(partial, s.oldPower, s.power), rudder = Mth.lerp(partial, s.oldRudder, s.rudder);
        Font font = mc.font;
        int size = 64, mid = 104, width = 2 * size + mid, x = (g.guiWidth() - width) / 2, y = g.guiHeight() - size - 44;
        // El tablero, entre los dos relojes.
        g.fill(x + size - 6, y + 6, x + size + mid + 6, y + size - 4, 0xD0101A24);
        g.fill(x + size - 6, y + 5, x + size + mid + 6, y + 6, 0xFFB98A3C);
        g.fill(x + size - 6, y + size - 4, x + size + mid + 6, y + size - 3, 0xFF7A5620);
        // Telegrafo de maquinas: la palanca marca la orden, y la aguja roja lo que de verdad dan las maquinas.
        g.blit(DIALS, x, y, size, size, 0, 0, 128, 128, 256, 128);
        needle(g, x + size / 2, y + size / 2, order * 38f, 22, 3, 0xFFF2D58A, 0xFF6B4A1A);
        needle(g, x + size / 2, y + size / 2, angle(power), 15, 1, s.last.alive() ? 0xFFE0432F : 0xFF6C6C6C, 0);
        // Axiometro: donde esta la pala, y donde se la quiere.
        int rx = x + size + mid;
        g.blit(DIALS, rx, y, size, size, 128, 0, 128, 128, 256, 128);
        needle(g, rx + size / 2, y + size / 2, wanted * 35 * 2.4f, 23, 1, 0x90FFFFFF, 0);
        needle(g, rx + size / 2, y + size / 2, rudder * 2.4f, 22, 2, 0xFFF2D58A, 0xFF6B4A1A);

        int cx = x + size + mid / 2, ty = y + 11;
        Pose3dc pose = body.renderPose(partial);
        Vector3d ahead = ahead(pose, s.last.bow());
        int heading = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(ahead.x, -ahead.z))), 360);
        Direction bow = Direction.from3DDataValue(s.last.bow());
        // Banda de estribor del barco, para saber hacia donde escora.
        Direction right = bow.getClockWise();
        double heel = Math.toDegrees(Math.asin(Mth.clamp(-pose.orientation().transform(new Vector3d(right.getStepX(), 0, right.getStepZ())).y, -1, 1)));
        String speed = String.format(Locale.ROOT, "%.1f", Math.abs(s.speed) * KNOT);
        g.pose().pushPose();
        g.pose().translate(cx, ty, 0);
        g.pose().scale(1.5f, 1.5f, 1);
        g.drawCenteredString(font, Component.translatable(s.speed < -0.15 ? "hundimiento.puente.nudos_atras" : "hundimiento.puente.nudos", speed), 0, 0, 0xFFF4EBD2);
        g.pose().popPose();
        line(g, font, Component.translatable("hundimiento.puente.rumbo", String.format(Locale.ROOT, "%03d", heading), Component.translatable("hundimiento.puente.viento." + WINDS[Math.floorMod(Math.round(heading / 45f), 8)])), cx, ty + 16, 0xFFC9D6DE);
        line(g, font, Component.translatable(Math.abs(heel) < 0.5 ? "hundimiento.puente.derecho" : heel > 0 ? "hundimiento.puente.escora_estribor" : "hundimiento.puente.escora_babor", String.format(Locale.ROOT, "%.0f", Math.abs(heel))), cx, ty + 26, Math.abs(heel) > 12 ? 0xFFF0633F : 0xFFC9D6DE);
        line(g, font, depth >= 99 ? Component.translatable("hundimiento.puente.hondo") : Component.translatable("hundimiento.puente.quilla", String.format(Locale.ROOT, "%.0f", depth)), cx, ty + 36, depth < 4 ? 0xFFF0633F : 0xFFC9D6DE);

        // El nombre de la orden, y lo que va mal.
        String key = order == 0 ? "paro" : (order > 0 ? "avante" : "atras") + Math.abs(order);
        g.drawCenteredString(font, Component.translatable("hundimiento.puente.orden." + key), x + size / 2, y - 9, order < 0 ? 0xFFF3A48E : order == 0 ? 0xFFF4EBD2 : 0xFFB9E3A8);
        g.drawCenteredString(font, Component.translatable(Math.abs(rudder) < 0.7 ? "hundimiento.puente.a_la_via" : rudder > 0 ? "hundimiento.puente.timon_estribor" : "hundimiento.puente.timon_babor", Math.round(Math.abs(rudder))), rx + size / 2, y - 9, 0xFFF4EBD2);
        boolean blink = System.currentTimeMillis() / 400 % 2 == 0;
        if (!s.last.alive()) {
            if (blink) g.drawCenteredString(font, Component.translatable("hundimiento.puente.sin_maquinas"), cx, y - 9, 0xFFFF5A3C);
        } else if (s.last.bite() < 0.3 && order != 0) {
            if (blink) g.drawCenteredString(font, Component.translatable("hundimiento.puente.helice_fuera"), cx, y - 9, 0xFFFFB03C);
        }
        if (helped < 240) {
            Options o = mc.options;
            int fade = (int) (255 * Math.min(1, (240 - helped) / 40f));
            if (fade > 8) g.drawCenteredString(font, Component.translatable("hundimiento.puente.ayuda", o.keyUp.getTranslatedKeyMessage(), o.keyDown.getTranslatedKeyMessage(), o.keyLeft.getTranslatedKeyMessage(), o.keyRight.getTranslatedKeyMessage(),
                    o.keyJump.getTranslatedKeyMessage(), o.keyShift.getTranslatedKeyMessage()), g.guiWidth() / 2, y - 24, fade << 24 | 0xE8E2D0);
        }
    }

    private static void line(GuiGraphics g, Font font, Component text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text) / 2, y, color, false);
    }

    /** Donde cae en el telegrafo lo que dan las maquinas: entre dos ordenes, a medio camino. */
    private static float angle(float power) {
        float p = Math.abs(power), step = p < 0.35f ? p / 0.35f : p < 0.65f ? 1 + (p - 0.35f) / 0.3f : 2 + (p - 0.65f) / 0.35f;
        return Math.signum(power) * step * 38;
    }

    private static void needle(GuiGraphics g, int x, int y, float degrees, int length, int half, int color, int edge) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        if (edge != 0) g.fill(-half - 1, -length - 1, half + 1, 5, edge);
        g.fill(-half, -length, half, 4, color);
        g.pose().popPose();
    }

    /** El latido de las maquinas, a popa: mas vivo cuanta mas marcha llevan. */
    private static final class Engine extends AbstractTickableSoundInstance {
        private final UUID ship;

        Engine(UUID ship) {
            super(Sounds.ENGINE, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.ship = ship;
            looping = true;
            volume = 0.01f;
            place();
        }

        private void place() {
            State s = SHIPS.get(ship);
            ClientShip c = ClientShips.byId(ship);
            ClientSubLevel body = c == null ? null : ClientShips.body(c);
            if (s == null || body == null || c.layout == null) {
                stop();
                return;
            }
            Vector3d p = body.logicalPose().transformPosition(new Vector3d(c.layout.ox + s.last.x(), c.layout.oy + s.last.y() + 3, c.layout.oz + s.last.z()));
            x = p.x;
            y = p.y;
            z = p.z;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            State s = SHIPS.get(ship);
            if (s == null) {
                stop();
                return;
            }
            place();
            float want = (float) (Config.VOLUMEN.get() * (s.last.alive() ? Math.min(1, 1.6 * Math.abs(s.power)) : 0));
            volume += (want * 0.9f - volume) * 0.1f;
            // Con la helice fuera del agua las maquinas se embalan.
            pitch = (float) (0.62 + 0.55 * Math.abs(s.power) + 0.5 * (1 - s.last.bite()) * Math.abs(s.power));
            if (volume < 0.01f && Math.abs(s.power) < 0.03f) stop();
        }
    }
}
