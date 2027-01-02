package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import com.leorivdia.hundimiento.ship.Ship;
import com.leorivdia.hundimiento.ship.ShipManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import static com.leorivdia.hundimiento.client.PruebaCliente.aim;
import static com.leorivdia.hundimiento.client.PruebaCliente.server;
import static com.leorivdia.hundimiento.client.PruebaCliente.shot;

/** Un barco de lana, como el del jugador, llega de punta a un fondo de arena: se clava, se dobla y se entierra. */
final class PruebaPecio {
    static final int LX = 13, LY = 12, LZ = 92, TOP = 30;
    private static volatile Prueba.Hull hull;
    private static volatile int landed;
    private static volatile boolean afloat, resting, buried;
    private static volatile Vector3d eye, look;
    private static int since, stage, shots;

    private static boolean tilted, close;
    private static net.minecraft.client.player.RemotePlayer diver;

    private PruebaPecio() {
    }

    private static int half(int y, int z) {
        int bow = LZ - 1 - z;
        return Math.min(6, Math.min((bow + y / 4) / 2 + (y > 5 ? 1 : 0), z / 2 + 2));
    }

    static BlockState shape(int x, int y, int z) {
        int off = Math.abs(x - 6), w = y < 8 ? half(y, z) : half(7, z);
        if (y < 8) {
            if (off > w) return null;
            boolean rim = y == 0 || off == w || z == 0 || z == LZ - 1 || off > half(y, Math.max(0, z - 1)) || off > half(y, Math.min(LZ - 1, z + 1)) || y > 0 && off > half(y - 1, z);
            if (rim) return (y < 3 ? Blocks.RED_WOOL : y == 7 ? Blocks.YELLOW_WOOL : Blocks.BLACK_WOOL).defaultBlockState();
            if (z % 15 == 0) return Blocks.GRAY_CONCRETE.defaultBlockState();
            if (y == 7) return Blocks.OAK_PLANKS.defaultBlockState();
            return y == 3 && z % 15 != 7 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : null;
        }
        if (y == 8 && off == w) return Blocks.YELLOW_WOOL.defaultBlockState();
        if (z > 26 && z < 62 && off <= 3) {
            if (y < 11) return off == 3 || z == 27 || z == 61 ? (y == 9 && z % 3 != 0 ? Blocks.GLASS : Blocks.WHITE_WOOL).defaultBlockState() : null;
            return y == 11 ? Blocks.LIGHT_GRAY_WOOL.defaultBlockState() : null;
        }
        return null;
    }

    /** El mismo casco, con las planchas del mod. */
    static BlockState plated(int x, int y, int z) {
        BlockState s = shape(x, y, z);
        if (s == null) return null;
        BlockState to = com.leorivdia.hundimiento.ship.Refit.plate(s);
        if (to != null) return to;
        return s.is(Blocks.OAK_PLANKS) ? com.leorivdia.hundimiento.plate.Hulls.get(com.leorivdia.hundimiento.plate.Hulls.Style.TECA, null).defaultBlockState()
                : s.is(Blocks.SPRUCE_PLANKS) ? com.leorivdia.hundimiento.plate.Hulls.get(com.leorivdia.hundimiento.plate.Hulls.Style.CUBIERTA_ACERO, null).defaultBlockState() : s;
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) server(level -> {
            level.setDayTime(5500);
            level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.players().forEach(q -> q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100_000, 0, false, false)));
            Prueba.deep(level, 0, 0, 90, 190, TOP, true);
            hull = Prueba.build(level, new BlockPos(40, TOP - 2, 46), LX, LY, LZ, PruebaPecio::plated);
            eye = new Vector3d(100, TOP + 26, 130);
            look = new Vector3d(46, TOP, 92);
        });
        Haze.clear = true;
        if (hull == null || tick < 60) return false;
        if (tick % 2 == 0) server(level -> {
            Ship s = ShipManager.get(level, hull.body());
            if (s == null || s.sim() == null) return;
            afloat = s.exposed() < 0.95;
            landed = s.landings();
            resting = s.isResting();
            buried = s.isBuried();
            if (stage == 1 && since % 200 < 2) Hundimiento.LOG.info("[prueba] {} s: asoma {}, {}; {}; {}", since / 20, Math.round(100 * s.exposed()), s.wreckState(), s.motionReport(), s.roomReport());
            if (stage == 1 && s.exposed() < 0.03 && !tilted) {
                // Cae de morro desde cerca del fondo, como la proa del Titanic.
                tilted = true;
                var system = dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem.require(level);
                Vector3d at = new Vector3d(hull.body().logicalPose().position());
                system.getPipeline().teleport(hull.body(), new Vector3d(at.x, -29, at.z), new org.joml.Quaterniond().rotateX(Math.toRadians(17)));
            }
            if (stage == 1 && s.exposed() < 0.03) {
                Vector3d p = hull.world(6, 6, 50);
                eye = new Vector3d(p.x + 36, p.y + 6, p.z + 12);
                look = p;
            }
            if (stage == 2 || stage == 3 || stage == 4 && since < 40) {
                Vector3d p = hull.world(6, 4, 66);
                if (!close) eye = new Vector3d(p.x + 34, -39, p.z + 14);
                close = true;
                look = new Vector3d(p.x, p.y + 3, p.z - 6);
            }
            aim(level, eye, look);
            if (stage == 2 && tick % 20 == 0) Hundimiento.LOG.info("[prueba] tick {}: cabeceo {}, proa {}, popa {}", since, hull.trim(), hull.world(6, 0, 91).y, hull.world(6, 0, 0).y);
        });
        since++;
        if (stage == 0) {
            if (!afloat && since < 1200) {
                since = 0;
                return false;
            }
            if (since == 120) shot(mc, "p0-a-flote");
            if (since == 125) {
                server(level -> {
                    Config.VELOCIDAD.set(3.0);
                    for (int z : new int[]{8, 22, 36, 37, 50, 51, 52, 64, 65, 66, 67, 68, 78, 79, 80, 81, 82, 85, 86}) for (int y = 1; y < 3; y++) for (int x = z < 40 ? 6 : 0; x < LX; x++) {
                        BlockState there = level.getBlockState(hull.inPlot(x, y, z));
                        if (y < 3 && !there.isAir()) level.setBlock(hull.inPlot(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                });
                stage = 1;
                since = 0;
            }
            return false;
        }
        if (stage == 1) {
            if (since % 200 == 0 && since < 1700) shot(mc, "p1-hundiendose-" + since / 200);
            if (landed > 0 || since > 9000) {
                Hundimiento.LOG.info("[prueba] toca fondo con un cabeceo de {}", hull.trim());
                stage = 2;
                since = 0;
            }
            return false;
        }
        if (stage == 2) {
            if (since % 15 == 1 && shots < 18) shot(mc, String.format("p2-%02d-clavandose", shots++));
            if (since > 280 && resting || since > 3000) {
                stage = 3;
                since = 0;
                server(level -> Hundimiento.LOG.info("[prueba] pecio: {}", ShipManager.get(level, hull.body()).wreckState()));
            }
            return false;
        }
        if (stage == 3) {
            if (since == 20) shot(mc, "p3-quieto");
            if (since == 30) server(level -> level.getServer().tickRateManager().setTickRate(120));
            if (since % 1500 == 0) shot(mc, "p3-enterrandose-" + since / 1500);
            if (since > 60 && buried || since > 14000) {
                server(level -> {
                    level.getServer().tickRateManager().setTickRate(20);
                    Hundimiento.LOG.info("[prueba] pecio enterrado: {}", ShipManager.get(level, hull.body()).wreckState());
                });
                stage = 4;
                since = 0;
            }
            return false;
        }
        if (stage == 4 && since == 38) shot(mc, "p3-enterrado");
        if (stage == 4 && since == 39) {
            // Unos cuantos dias de golpe: peces, plantas, arena por el lado de la corriente y color.
            stage = 5;
            since = 0;
            server(level -> {
                Config.VIDA.set(20.0);
                level.getServer().tickRateManager().setTickRate(150);
                for (com.leorivdia.hundimiento.ship.Ship s : ShipManager.ships(level)) s.grow(0.55);
                Vector3d p = hull.world(6, 5, 56);
                eye = new Vector3d(p.x - 26, p.y + 9, p.z - 24);
                look = p;
            });
        }
        if (stage == 5) {
            if (since == 3000) shot(mc, "q1-con-vida");
            if (since == 3005) server(level -> {
                Vector3d p = hull.world(6, 6, 70);
                eye = new Vector3d(p.x - 14, p.y + 5, p.z + 16);
                look = p;
            });
            if (since == 3300) shot(mc, "q2-con-vida-cerca");
            if (since == 3305) server(level -> {
                Vector3d p = hull.world(6, 4, 40);
                eye = new Vector3d(p.x + 30, p.y + 20, p.z + 10);
                look = p;
            });
            if (since == 3600) shot(mc, "q3-por-el-otro-lado");
            // Un buzo recorre la cubierta: tiene que ir dejando detras el lodo que levanta.
            if (since == 3605) server(level -> {
                level.getServer().tickRateManager().setTickRate(20);
                Vector3d p = hull.world(6, 8, 76);
                eye = new Vector3d(p.x + 11, p.y + 6, p.z + 2);
                look = p;
            });
            if (since > 3640 && since < 3800) {
                Vector3d p = hull.world(6, 8.3, 88 - (since - 3640) * 0.15);
                if (diver == null) {
                    diver = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Buzo"));
                    diver.setPos(p.x, p.y, p.z);
                    mc.level.addEntity(diver);
                }
                diver.lerpTo(p.x, p.y, p.z, 180, 20, 1);
            }
            if (since >= 3700 && since % 15 == 0 && since < 3800) {
                var feet = net.minecraft.core.BlockPos.containing(diver.position());
                com.leorivdia.hundimiento.Hundimiento.LOG.info("[prueba] buzo en {} (antes {}), en el agua {}, mar ahi {}, ojo a {}, nubes {}", diver.position(), new net.minecraft.world.phys.Vec3(diver.xo, diver.yo, diver.zo), diver.isInWater(), mc.level.getFluidState(feet), Math.sqrt(diver.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition())), SiltCloud.count() + " (" + SiltCloud.why + ")");
                for (ClientShip c : ClientShips.all()) if (ClientShips.body(c) != null) com.leorivdia.hundimiento.Hundimiento.LOG.info("[prueba] barco del buzo: cubierto {}, mar a {}, caja {}, se mueve {}, agua en la camara {}, particulas {}", c.drowned(ClientShips.body(c).boundingBox()), c.sea, ClientShips.body(c).boundingBox(), ClientShips.body(c).logicalPose().position().distance(ClientShips.body(c).lastPose().position()), mc.level.getFluidState(net.minecraft.core.BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition())), Config.PARTICULAS.get());
            }
            if (since == 3770) shot(mc, "q4-buzo");
            if (since == 3800) mc.level.removeEntity(diver.getId(), net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            if (since < 3810) return false;
            stage = 6;
            since = 39;
            return false;
        }
        if (since == 40) server(level -> {
            Prueba.deep(level, 0, 0, 90, 190, TOP, false);
            Vector3d p = hull.world(6, 5, 46);
            eye = new Vector3d(p.x + 58, p.y + 26, p.z + 30);
            look = p;
        });
        if (since == 160) shot(mc, "p4-sin-agua");
        if (since == 165) server(level -> {
            Vector3d p = hull.world(6, 3, 76);
            eye = new Vector3d(p.x + 24, p.y + 13, p.z + 22);
            look = p;
        });
        if (since == 210) shot(mc, "p5-la-proa");
        if (since == 215) server(level -> {
            Vector3d p = hull.world(6, 5, 50);
            eye = new Vector3d(p.x + 60, p.y + 3, p.z + 4);
            look = p;
        });
        if (since == 260) shot(mc, "p6-de-perfil");
        if (since == 265) server(level -> {
            Vector3d p = hull.world(6, 5, 60);
            eye = new Vector3d(p.x - 40, p.y + 30, p.z + 46);
            look = p;
        });
        if (since == 310) shot(mc, "p7-por-el-otro-lado");
        return since > 320;
    }
}
