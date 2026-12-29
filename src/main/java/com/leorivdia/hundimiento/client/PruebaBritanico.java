package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.prueba.PruebaLarga;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Capturas de un barco mas largo que el fondo, como el Britannic: chimeneas que caen, la proa contra la arena y como queda. */
final class PruebaBritanico {
    private static volatile Prueba.Hull ship;
    private static volatile int fallen, landed, stage;
    private static volatile double trim;
    private static volatile boolean afloat, resting;
    private static int since, seen, touched = -1;

    private PruebaBritanico() {
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5000);
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            ship = PruebaLarga.launch(level, 0);
            aim(level, new Vector3d(92, 14, 66), new Vector3d(30, 0, 92));
        });
        if (tick < 60) return false;
        if (tick % 5 == 0) server(level -> {
            Ship s = ship == null ? null : ShipManager.get(level, ship.body());
            if (s == null || s.sim() == null) return;
            afloat = s.exposed() < 0.95;
            fallen = s.felled();
            landed = s.landings();
            trim = ship.trim();
            resting = s.isResting();
        });
        since++;
        if (stage == 0) {
            if (!afloat && since < 1200) {
                since = 0;
                return false;
            }
            if (since == 100) shot(mc, "b1-a-flote");
            if (since == 105) {
                server(level -> {
                    Config.VELOCIDAD.set(2.0);
                    PruebaLarga.damage(level, ship);
                });
                stage = 1;
                since = 0;
            }
            return false;
        }
        if (stage == 1) {
            // Cada vez que se viene abajo una chimenea, y cuando la proa llega al fondo.
            if (fallen > seen) {
                seen = fallen;
                Hundimiento.LOG.info("[prueba] caidas {} con un cabeceo de {}", fallen, trim);
                touched = -1;
                since = 0;
            }
            if (since == 25 && seen > 0 && seen < 5) shot(mc, "b2-chimenea-" + seen);
            if (landed > 0 || tick > 6000) {
                shot(mc, "b3-la-proa-toca-fondo");
                stage = 2;
                since = 0;
                server(level -> {
                    Vector3d bow = ship.world(6, 4, 100);
                    aim(level, new Vector3d(bow.x + 24, bow.y + 9, bow.z - 6), bow);
                });
            }
            return false;
        }
        if (stage == 2) {
            if (since == 30) shot(mc, "b4-la-proa-al-tocar");
            if (since == 70) shot(mc, "b5-la-proa-se-raja");
            if (since == 130) shot(mc, "b6-la-proa-rajada");
            if (since == 135) server(level -> aim(level, new Vector3d(92, 14, 66), new Vector3d(30, 0, 92)));
            if (since == 175) shot(mc, "b7-la-popa-en-alto");
            if (since > 180 && (resting || since > 5000)) {
                stage = 3;
                since = 0;
                server(level -> {
                    Hundimiento.LOG.info("[prueba] pecio: {}", ShipManager.get(level, ship.body()) == null ? "" : ShipManager.get(level, ship.body()).wreckState());
                    // Sin agua se ve entero.
                    Prueba.deep(level, 0, 0, 60, 190, PruebaLarga.TOP, false);
                    level.setDayTime(5000);
                    Vector3d p = ship.world(6, 5, 60);
                    aim(level, new Vector3d(p.x + 62, p.y + 34, p.z - 34), new Vector3d(p.x, p.y, p.z + 4));
                });
            }
            return false;
        }
        if (since == 160) {
            shot(mc, "b8-el-pecio");
            server(level -> {
                Vector3d p = ship.world(6, 5, 92);
                aim(level, new Vector3d(p.x + 26, p.y + 15, p.z - 10), p);
            });
        }
        if (since == 210) {
            shot(mc, "b9-la-proa-del-pecio");
            server(level -> {
                Vector3d p = ship.world(6, 5, 60);
                aim(level, new Vector3d(p.x - 58, p.y + 36, p.z + 50), p);
            });
        }
        if (since == 280) shot(mc, "b10-el-pecio-por-el-otro-lado");
        return since > 295;
    }
}
