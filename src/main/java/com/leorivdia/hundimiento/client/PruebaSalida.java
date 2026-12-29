package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import net.minecraft.client.Minecraft;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;

/** Sale del mundo justo cuando mas terreno hay a medias, que es lo que dejaba el juego colgado en "Guardando el mundo". */
final class PruebaSalida {
    private static final int TURN = Integer.getInteger("hundimiento.vez", 1);
    private static volatile boolean drained, done;
    private static int jumps;

    private PruebaSalida() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            aim(level, new Vector3d(40, 60, 75), new Vector3d(41, -20, 76));
            Prueba.deep(level, 0, 0, 80, 150, -10, true);
        });
        // Vaciar una piscina enorme deja a la luz del juego con trabajo para rato.
        if (tick == 80) server(level -> {
            Prueba.deep(level, 0, 0, 80, 150, -10, false);
            drained = true;
        });
        if (!drained) return false;
        // De un lado a otro antes de que termine de cargarse lo anterior.
        if (jumps < 10 + 2 * TURN && tick % (3 + 4 * TURN) == 0) {
            int k = jumps++;
            server(level -> {
                double x = 40 + (k % 2 == 0 ? 0 : 110 + 16 * (k / 2)), z = 75 + (k % 4 < 2 ? 0 : 90);
                aim(level, new Vector3d(x, 60, z), new Vector3d(x + 1, -20, z + 1));
                if (k == 9 + 2 * TURN) done = true;
            });
        }
        if (done) Hundimiento.LOG.info("[prueba] salida numero {} tras {} saltos, {}", TURN, jumps, System.getProperty("hundimiento.sinArreglo") == null ? "con arreglo" : "sin arreglo");
        return done;
    }
}
