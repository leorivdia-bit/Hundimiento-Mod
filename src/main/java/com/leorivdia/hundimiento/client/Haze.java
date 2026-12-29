package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3d;

/** El humo de un incendio visto desde fuera, saliendo por las aberturas, y desde dentro, cuando no deja ver nada. */
final class Haze {
    private static final Vector3d TMP = new Vector3d();
    private static float inside;
    private static long last;

    private Haze() {
    }

    /** Columnas de humo negro en puertas, ventanas y chimeneas. */
    static void plumes(ClientLevel level, ClientShip ship, Pose3dc pose, Vec3 ear) {
        HullLayout l = ship.layout;
        RandomSource random = level.random;
        int seaward = 0;
        while (seaward < l.openingCount && l.oa[seaward] == 0) seaward++;
        for (int k = 0; k < Math.min(24, seaward); k++) {
            int o = random.nextInt(seaward);
            float thick = ship.shownSmoke(l.ob[o]);
            if (l.crack[o] || thick < 0.05f || random.nextFloat() > 0.25f + thick) continue;
            double x = l.px[o] + (random.nextDouble() * 2 - 1) * l.ex[o], y = l.py[o] + (random.nextDouble() * 2 - 1) * l.ey[o], z = l.pz[o] + (random.nextDouble() * 2 - 1) * l.ez[o];
            pose.transformPosition(TMP.set(l.ox + x, l.oy + y, l.oz + z));
            if (TMP.y < ship.sea || TMP.distanceSquared(ear.x, ear.y, ear.z) > 160 * 160) continue;
            level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, TMP.x, TMP.y, TMP.z, (random.nextDouble() - 0.5) * 0.04, 0.09 + 0.08 * thick, (random.nextDouble() - 0.5) * 0.04);
            if (random.nextInt(4) == 0) level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, TMP.x, TMP.y, TMP.z, (random.nextDouble() - 0.5) * 0.02, 0.06, (random.nextDouble() - 0.5) * 0.02);
        }
    }

    /** Cuanto humo hay delante de los ojos, de 0 a 1, sin cambios bruscos. */
    private static float around(Vec3 eye) {
        long now = System.nanoTime();
        float goal = 0;
        for (ClientShip ship : ClientShips.all()) {
            if (ship.smoke.length == 0 || ship.layout == null || ship.sim == null) continue;
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null || !body.boundingBox().contains(eye.x, eye.y, eye.z)) continue;
            int room = ship.roomAt(body, body.renderPose(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)), eye.x, eye.y, eye.z, TMP);
            float thick = room == 0 ? 0 : ship.shownSmoke(room);
            if (thick < 0.03f) continue;
            // Al levantar la cabeza dentro de la capa se deja de ver poco a poco.
            goal = (float) Math.min(1, thick * 1.6 + 0.15) * (float) Math.max(0, Math.min(1, (eye.y - ship.smokeBase(room) + 0.35) / 0.7));
        }
        inside += (goal - inside) * (1 - (float) Math.exp(-Math.min(0.25, (now - last) / 1e9) * 4));
        last = now;
        return inside < 0.01f ? 0 : inside;
    }

    /** Solo para las pruebas: agua limpia, para ver el fondo entero. */
    static boolean clear;

    static void onFog(ViewportEvent.RenderFog event) {
        if (clear) {
            event.setNearPlaneDistance(60);
            event.setFarPlaneDistance(220);
            event.setCanceled(true);
            return;
        }
        float thick = around(event.getCamera().getPosition());
        if (thick <= 0) return;
        float far = (float) (3 + 40 * Math.pow(1 - thick, 2.5));
        if (far >= event.getFarPlaneDistance()) return;
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(-far * 0.35f * thick);
        event.setCanceled(true);
    }

    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (inside <= 0.01f) return;
        float k = Math.min(1, inside * 1.3f);
        event.setRed(event.getRed() * (1 - k) + 0.07f * k);
        event.setGreen(event.getGreen() * (1 - k) + 0.066f * k);
        event.setBlue(event.getBlue() * (1 - k) + 0.062f * k);
    }
}
