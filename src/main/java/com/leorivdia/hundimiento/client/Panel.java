package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.net.PanelPayload;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.Locale;

/**
 * El cuadro de averias, como el del puente de un barco de verdad: el casco visto de lado con el agua que lleva cada sala, inclinado como esta en
 * realidad, y debajo lo que entra, lo que sufre el casco y cuanto le queda.
 */
public final class Panel {
    private static final int WIDTH = 168, PLAN_W = 152, PLAN_H = 46;
    private static final ResourceLocation TEXTURE = Hundimiento.id("panel");

    private static @Nullable PanelPayload last;
    private static long received;
    private static @Nullable DynamicTexture texture;
    private static @Nullable Profile drawn;
    private static float shownWater, shownStrain, flow;

    /** El barco de perfil: que sala se ve en cada punto. Se calcula una vez por cada forma del casco. */
    static final class Profile {
        final HullLayout layout;
        final boolean alongX;
        final int scale, w, h, from, low;
        final short[] room;

        Profile(HullLayout l) {
            layout = l;
            int x0 = l.nx, x1 = 0, y0 = l.ny, y1 = 0, z0 = l.nz, z1 = 0;
            for (int y = 0, i = 0; y < l.ny; y++) for (int z = 0; z < l.nz; z++) for (int x = 0; x < l.nx; x++, i++) {
                if (l.labels[i] == 0) continue;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                z0 = Math.min(z0, z);
                z1 = Math.max(z1, z);
            }
            alongX = x1 - x0 >= z1 - z0;
            int length = Math.max(1, (alongX ? x1 - x0 : z1 - z0) + 1), height = Math.max(1, y1 - y0 + 1);
            scale = Math.max(1, Math.max((length + PLAN_W - 13) / (PLAN_W - 12), (height + PLAN_H - 9) / (PLAN_H - 8)));
            from = alongX ? x0 : z0;
            low = y0;
            w = (length + scale - 1) / scale;
            h = (height + scale - 1) / scale;
            room = new short[w * h];
            int[] count = new int[l.roomCount + 1], touched = new int[l.roomCount + 1];
            for (int v = 0; v < h; v++) for (int u = 0; u < w; u++) {
                int n = 0, best = 0;
                for (int b = 0; b < scale; b++) for (int a = 0; a < scale; a++) {
                    int along = from + u * scale + a, y = low + v * scale + b;
                    if (y >= l.ny || along >= (alongX ? l.nx : l.nz)) continue;
                    for (int across = 0; across < (alongX ? l.nz : l.nx); across++) {
                        int r = l.labels[alongX ? along + l.nx * (across + l.nz * y) : across + l.nx * (along + l.nz * y)] & 0xFFFF;
                        if (r == 0) continue;
                        if (count[r]++ == 0) touched[n++] = r;
                        if (best == 0 || count[r] > count[best]) best = r;
                    }
                }
                for (int k = 0; k < n; k++) count[touched[k]] = 0;
                room[u + w * v] = (short) best;
            }
        }
    }

    private Panel() {
    }

    static void receive(PanelPayload p) {
        // En un casco abierto el agua entra y sale con cada balanceo: se ensena la media de los ultimos segundos.
        flow = last == null || !last.ship().equals(p.ship()) ? p.inflow() : flow + (p.inflow() - flow) * 0.25f;
        last = p;
        received = System.currentTimeMillis();
    }

    static void clear() {
        last = null;
        drawn = null;
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (last == null || System.currentTimeMillis() - received > 2500 || mc.options.hideGui || mc.level == null || mc.getDebugOverlay().showDebugScreen()) return;
        ClientShip ship = ClientShips.byId(last.ship());
        ClientSubLevel body = ship == null || ship.layout == null || ship.sim == null || ship.profile == null ? null : ClientShips.body(ship);
        if (body == null) {
            lost(g, mc, delta);
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        ship.updatePose(body.renderPose(partial));

        double cells = Math.max(1, ship.layout.totalRoomCells()), water = 0;
        for (int r = 1; r < ship.target.length; r++) water += Math.min(ship.sim.water[r], ship.sim.capacity(r));
        float k = Math.min(1, delta.getRealtimeDeltaTicks() * 0.15f);
        shownWater += ((float) (water / cells) - shownWater) * k;
        shownStrain += (Math.min(1.2f, last.strain()) - shownStrain) * k;

        Font font = mc.font;
        boolean wreck = (last.flags() & PanelPayload.SUNK) != 0;
        int x = 6, y = 6, height = PLAN_H + 74;
        g.fill(x, y, x + WIDTH, y + height, 0xC00B1622);
        frame(g, x, y, WIDTH, height, 0xFF3C5A73);
        g.fill(x + 1, y + 1, x + WIDTH - 1, y + 13, 0xE0152A3D);
        g.drawString(font, Component.translatable("hundimiento.panel.titulo"), x + 6, y + 3, 0xFFD9E8F2, false);
        state(g, font, x + WIDTH - 6, y + 3);

        plan(g, ship, body, x + 8, y + 16);

        int line = y + PLAN_H + 21;
        bar(g, font, x + 8, line, Component.translatable("hundimiento.panel.agua"), shownWater, 0xFF2F7FC8, percent(shownWater));
        bar(g, font, x + 8, line + 11, Component.translatable("hundimiento.panel.casco"), Math.min(1, shownStrain), shownStrain > 0.85f ? 0xFFD6493C : shownStrain > 0.5f ? 0xFFE0A33A : 0xFF4FA968, percent(shownStrain));
        double along = ship.profile.alongX ? ship.up.x : ship.up.z, across = ship.profile.alongX ? ship.up.z : ship.up.x;
        double trim = Math.abs(Math.toDegrees(Math.asin(Mth.clamp(along, -1, 1)))), list = Math.abs(Math.toDegrees(Math.atan2(across, ship.up.y)));
        g.drawString(font, Component.translatable("hundimiento.panel.angulos", one(list), one(trim)), x + 8, line + 23, 0xFFB9CBD8, false);
        Component leak = wreck ? Component.translatable("hundimiento.panel.cae", one(last.speed())) : Math.abs(flow) < 0.01f ? Component.translatable("hundimiento.panel.estanco")
                : Component.translatable(flow > 0 ? "hundimiento.panel.entra" : "hundimiento.panel.sale", String.format(Locale.ROOT, "%.2f", Math.abs(flow)));
        g.drawString(font, leak, x + 8, line + 33, flow > 0.01f && !wreck ? 0xFF8CC4F0 : 0xFFB9CBD8, false);
        double away = away(mc);
        if (wreck && away > 40) {
            g.drawString(font, Component.translatable("hundimiento.panel.pecio", Math.round(away)), x + 8, line + 43, 0xFFE07A6E, false);
            arrow(g, mc, delta, x + WIDTH - 15, line + 46);
        } else verdict(g, font, x + 8, line + 43, wreck, water / cells);
    }

    private static double away(Minecraft mc) {
        return mc.gameRenderer.getMainCamera().getPosition().distanceTo(new net.minecraft.world.phys.Vec3(last.x(), last.y(), last.z()));
    }

    /** El barco esta tan lejos que ni se dibuja: solo hacia donde queda. */
    private static void lost(GuiGraphics g, Minecraft mc, DeltaTracker delta) {
        double away = away(mc);
        if (away < 40) return;
        g.fill(6, 6, 6 + WIDTH, 26, 0xC00B1622);
        frame(g, 6, 6, WIDTH, 20, 0xFF3C5A73);
        boolean wreck = (last.flags() & PanelPayload.SUNK) != 0;
        g.drawString(mc.font, Component.translatable(wreck ? "hundimiento.panel.pecio" : "hundimiento.panel.barco", Math.round(away)), 14, 12, wreck ? 0xFFE07A6E : 0xFFD9E8F2, false);
        arrow(g, mc, delta, 6 + WIDTH - 15, 15);
    }

    /** Una flecha hacia el barco: arriba es hacia donde miras. Si queda justo debajo o encima, un punto. */
    private static void arrow(GuiGraphics g, Minecraft mc, DeltaTracker delta, int x, int y) {
        var eye = mc.gameRenderer.getMainCamera();
        double dx = last.x() - eye.getPosition().x, dz = last.z() - eye.getPosition().z;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        if (dx * dx + dz * dz < 400) g.fill(-2, -2, 2, 2, 0xFFFFD27A);
        else {
            g.pose().mulPose(Axis.ZP.rotationDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - eye.getYRot()));
            g.fill(-1, -3, 1, 6, 0xFFFFD27A);
            for (int k = 0; k < 4; k++) g.fill(-1 - k, -6 + k, 1 + k, -5 + k, 0xFFFFD27A);
        }
        g.pose().popPose();
    }

    private static void verdict(GuiGraphics g, Font font, int x, int y, boolean wreck, double fill) {
        int color = 0xFF7FD39A;
        Component text;
        if (wreck) {
            text = Component.translatable("hundimiento.panel.perdido");
            color = 0xFFE07A6E;
        } else if (last.outcome() == 2) {
            text = Component.translatable("hundimiento.panel.hunde", time(last.seconds()));
            // Con poco tiempo por delante, parpadea.
            color = last.seconds() < 60 && System.currentTimeMillis() / 400 % 2 == 0 ? 0xFFFFD0C8 : 0xFFE8604F;
        } else if ((last.flags() & PanelPayload.BENDING) == 0 && (last.outcome() == 1 || fill < 0.002)) {
            boolean fire = (last.flags() & PanelPayload.FIRE) != 0;
            text = Component.translatable(fire ? "hundimiento.orden.estado.fuego" : fill < 0.002 ? "hundimiento.panel.bien" : "hundimiento.panel.aguanta");
            if (fire) color = 0xFFFFB35C;
        } else {
            text = Component.translatable("hundimiento.panel.calculando");
            color = 0xFFB9CBD8;
        }
        g.drawString(font, text, x, y, color, false);
    }

    /** Avisos a la derecha del titulo: fuego, sin energia, fisicas paradas, a punto de partirse. */
    private static void state(GuiGraphics g, Font font, int right, int y) {
        int f = last.flags();
        String key = (f & PanelPayload.LOCKED) != 0 ? "parado" : (f & PanelPayload.BENDING) != 0 ? "doblado" : (f & PanelPayload.FIRE) != 0 ? "fuego" : (f & PanelPayload.NO_POWER) != 0 ? "energia" : null;
        if (key == null) return;
        Component text = Component.translatable("hundimiento.panel.aviso." + key);
        g.drawString(font, text, right - font.width(text), y, key.equals("parado") ? 0xFF9FB4C4 : System.currentTimeMillis() / 500 % 2 == 0 ? 0xFFFFB35C : 0xFFE8604F, false);
    }

    private static void plan(GuiGraphics g, ClientShip ship, ClientSubLevel body, int x, int y) {
        Profile p = ship.profile;
        paint(ship, p);
        g.fill(x, y, x + PLAN_W, y + PLAN_H, 0xFF07101A);
        g.enableScissor(x + 1, y + 1, x + PLAN_W - 1, y + PLAN_H - 1);
        var box = body.boundingBox();
        double middle = (box.minY() + box.maxY()) / 2;
        // Los barcos pequenos se amplian para que ocupen el cuadro.
        float zoom = Mth.clamp(Math.min((PLAN_W - 14f) / (p.w + 2), (PLAN_H - 10f) / (p.h + 2)), 1, 4);
        // El mar, a su altura respecto al centro del barco.
        if (ship.sea > -1e8) {
            int sea = (int) Math.round(y + PLAN_H / 2.0 - (ship.sea - middle) * zoom / p.scale);
            int top = Mth.clamp(sea, y, y + PLAN_H);
            g.fillGradient(x, top, x + PLAN_W, y + PLAN_H, 0xFF16354F, 0xFF0C1F31);
            if (sea > y && sea < y + PLAN_H) g.fill(x, sea, x + PLAN_W, sea + 1, 0xFF5D8FB4);
        }
        double along = p.alongX ? ship.up.x : ship.up.z;
        g.pose().pushPose();
        g.pose().translate(x + PLAN_W / 2f, y + PLAN_H / 2f, 0);
        // up apunta a la vertical vista desde el barco: si su parte a lo largo es positiva, ese extremo esta mas alto.
        g.pose().mulPose(Axis.ZP.rotation((float) -Math.asin(Mth.clamp(along, -1, 1))));
        g.pose().scale(zoom, zoom, 1);
        g.pose().translate(-(p.w + 2) / 2f, -(p.h + 2) / 2f, 0);
        g.blit(TEXTURE, 0, 0, 0, 0, p.w + 2, p.h + 2, texture.getPixels().getWidth(), texture.getPixels().getHeight());
        g.pose().popPose();
        g.disableScissor();
        frame(g, x, y, PLAN_W, PLAN_H, 0xFF2B4458);
    }

    private static final Vector3d TMP = new Vector3d();

    /** Pinta el perfil en su textura: casco claro, salas oscuras y el agua en su sitio. */
    private static void paint(ClientShip ship, Profile p) {
        if (texture == null) {
            texture = new DynamicTexture(new NativeImage(PLAN_W + 8, PLAN_H + 8, true));
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
        }
        NativeImage image = texture.getPixels();
        HullLayout l = p.layout;
        double ux = ship.up.x, uy = ship.up.y, uz = ship.up.z, middle = (p.alongX ? l.nz : l.nx) / 2.0;
        for (int v = -1; v <= p.h; v++) for (int u = -1; u <= p.w; u++) {
            int r = at(p, u, v), color = 0;
            if (r != 0) {
                double along = p.from + (u + 0.5) * p.scale, y = p.low + (v + 0.5) * p.scale;
                double height = ship.sim.heightOf(p.alongX ? along : middle, y, p.alongX ? middle : along);
                boolean wet = ship.sim.water[r] > 0.02 && (ship.sim.water[r] >= l.roomCells[r] * 0.995 || height < ship.sim.level[r]);
                float smoke = ship.shownSmoke(r);
                color = wet ? abgr(0xFF, 0x3D, 0x92, 0xDE) : smoke > 0.05f && height > ship.smokeBase(r) ? abgr(0xFF, 0x6B, 0x55, 0x4A) : abgr(0xFF, 0x2B, 0x3C, 0x4A);
                // Los mamparos entre salas se marcan un poco.
                int side = at(p, u + 1, v), above = at(p, u, v + 1);
                if (side != 0 && side != r || above != 0 && above != r) color = wet ? abgr(0xFF, 0x2A, 0x6C, 0xAB) : abgr(0xFF, 0x4C, 0x62, 0x75);
            } else if (at(p, u - 1, v) != 0 || at(p, u + 1, v) != 0 || at(p, u, v - 1) != 0 || at(p, u, v + 1) != 0) {
                color = abgr(0xFF, 0xC9, 0xD6, 0xDF);
            }
            if (u + 1 < image.getWidth() && p.h - v < image.getHeight() && p.h - v >= 0) image.setPixelRGBA(u + 1, p.h - v, color);
        }
        drawn = p;
        texture.upload();
    }

    private static int at(Profile p, int u, int v) {
        return u < 0 || v < 0 || u >= p.w || v >= p.h ? 0 : p.room[u + p.w * v] & 0xFFFF;
    }

    private static int abgr(int a, int r, int g, int b) {
        return a << 24 | b << 16 | g << 8 | r;
    }

    private static void bar(GuiGraphics g, Font font, int x, int y, Component name, float value, int color, String text) {
        g.drawString(font, name, x, y, 0xFFB9CBD8, false);
        // La barra empieza donde acaba el nombre mas largo de los dos.
        int left = x + 5 + Math.max(39, Math.max(font.width(Component.translatable("hundimiento.panel.agua")), font.width(Component.translatable("hundimiento.panel.casco")))), right = x + PLAN_W - 28;
        g.fill(left, y + 1, right, y + 7, 0xFF07101A);
        g.fill(left + 1, y + 2, left + 1 + Math.round((right - left - 2) * Mth.clamp(value, 0, 1)), y + 6, color);
        g.drawString(font, text, x + PLAN_W - font.width(text), y, 0xFFD9E8F2, false);
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    private static String percent(float v) {
        return Math.round(100 * v) + "%";
    }

    private static String one(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String time(float seconds) {
        long s = Math.round(seconds);
        return s < 60 ? s + " s" : s < 3600 ? s / 60 + " min " + s % 60 + " s" : s / 3600 + " h " + s % 3600 / 60 + " min";
    }
}
