package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.net.WaterPayload;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3d;

/**
 * La camara acusa la fuerza del agua: un estremecimiento suave cuando revienta algo cerca o te coge una corriente. Solo cuenta el chorro mas fuerte de los
 * que hay al lado, no la suma de todos los del barco, y al cabo de unos segundos uno se acostumbra: si no, en un barco grande no pararia nunca.
 */
final class Tremble {
    private static float force, before, used;
    private static final Vector3d AT = new Vector3d();

    private Tremble() {
    }

    static void tick() {
        before = force;
        float now = wanted();
        used += (now - used) * (now > used ? 0.02f : 0.06f);
        force += (Math.max(0, now - 0.9f * used) - force) * 0.15f;
        if (force < 0.002f) force = 0;
    }

    private static float wanted() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator() || !Config.TEMBLOR.get()) return 0;
        double x = player.getX(), y = player.getY() + 0.5, z = player.getZ(), most = 0;
        for (ClientShip ship : ClientShips.all()) {
            if (ship.layout == null || ship.jets.length == 0) continue;
            ClientSubLevel body = ClientShips.body(ship);
            if (body == null) continue;
            for (WaterPayload.Jet jet : ship.jets) {
                // Un hueco entre dos aguas casi a la misma altura deja pasar mucha, pero sin violencia.
                double push = jet.flow() * jet.speed();
                if (push < 6) continue;
                body.logicalPose().transformPosition(AT.set(ship.layout.ox + jet.x(), ship.layout.oy + jet.y(), ship.layout.oz + jet.z()));
                double d = AT.distanceSquared(x, y, z);
                if (d < 144) most = Math.max(most, push / (12 + d));
            }
        }
        Vec3 current = ShipWater.isUnder(player.level(), x, y - 0.3, z) ? ShipWater.currentAt(player.level(), x, y, z) : Vec3.ZERO;
        return (float) Math.min(0.35, 0.05 * most + 2 * Math.max(0, current.length() - 0.03));
    }

    static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        float size = Mth.lerp((float) event.getPartialTick(), before, force);
        LocalPlayer player = Minecraft.getInstance().player;
        if (size <= 0.01f || player == null) return;
        double t = player.tickCount + event.getPartialTick();
        event.setPitch(event.getPitch() + size * 0.3f * (float) (Math.sin(t * 1.31) + 0.6 * Math.sin(t * 2.27 + 1)));
        event.setYaw(event.getYaw() + size * 0.22f * (float) (Math.sin(t * 1.07 + 2) + 0.6 * Math.sin(t * 2.61)));
        event.setRoll(event.getRoll() + size * 0.3f * (float) (Math.sin(t * 0.83 + 4) + 0.5 * Math.sin(t * 1.93)));
    }
}
