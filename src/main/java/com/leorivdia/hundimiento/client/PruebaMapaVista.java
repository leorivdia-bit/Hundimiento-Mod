package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.prueba.Prueba;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.joml.Vector3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Abre el mapa ya hecho y va haciendo fotos por dentro y por fuera del barco. */
final class PruebaMapaVista {
    private record View(String name, Vector3d from, Vector3d to, int ticks, String order) {
    }

    private static boolean opened;
    private static final List<View> VIEWS = new ArrayList<>();
    static volatile Prueba.Hull hull;
    private static int next, since;
    private static volatile double until;
    private static float pace;
    private static int hurry;

    private PruebaMapaVista() {
    }

    static void open(Minecraft mc) {
        if (!opened) {
            opened = true;
            mc.createWorldOpenFlows().openWorld("Transatlantico", () -> Hundimiento.LOG.error("[prueba] no se ha podido abrir el mapa"));
            return;
        }
        if (mc.level != null || mc.screen == null) return;
        // El aviso de mundo con ajustes propios: se acepta.
        String kind = mc.screen.getClass().getSimpleName();
        if (!kind.contains("Confirm")) return;
        List<Button> buttons = new ArrayList<>();
        for (GuiEventListener child : mc.screen.children()) if (child instanceof Button b) buttons.add(b);
        Hundimiento.LOG.info("[prueba] pantalla {}: {}", kind, buttons.stream().map(b -> b.getMessage().getString()).toList());
        if (!buttons.isEmpty()) buttons.get(kind.contains("Backup") ? Math.min(1, buttons.size() - 1) : 0).onPress();
    }

    static boolean tick(Minecraft mc, int tick) {
        if (tick == 20) {
            try {
                for (String line : Files.readAllLines(Path.of(System.getenv("MAPA_CAMARAS")))) {
                    String[] p = line.trim().split("\\s+", 9);
                    if (p.length < 8 || line.startsWith("#")) continue;
                    VIEWS.add(new View(p[0], new Vector3d(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3])), new Vector3d(Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6])), Integer.parseInt(p[7]), p.length > 8 ? p[8] : null));
                }
            } catch (Exception e) {
                Hundimiento.LOG.error("[prueba] sin camaras", e);
                return true;
            }
        }
        if (hull == null && tick >= 40 && tick % 20 == 0) {
            PruebaCliente.server(level -> {
                try {
                    String[] o = Files.readString(level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("barco.txt")).trim().split(" ");
                    BlockPos origin = new BlockPos(Integer.parseInt(o[0]), Integer.parseInt(o[1]), Integer.parseInt(o[2]));
                    ServerSubLevel body = (ServerSubLevel) SubLevelContainer.getContainer(level).getAllSubLevels().stream().filter(b -> b.getUniqueId().toString().equals(o[3])).findFirst().orElse(null);
                    if (tick % 200 == 0 || body != null) Hundimiento.LOG.info("[prueba] tick {}: barco {}, jugador en {}", tick, body, level.players().isEmpty() ? null : level.players().getFirst().position());
                    if (body != null) hull = new Prueba.Hull(body, BlockPos.ZERO, body.getPlot().getCenterBlock().subtract(origin), 31, 66, 269);
                    level.setDayTime(6000);
                    level.players().forEach(q -> {
                        if (System.getenv("MAPA_VISION") != null) q.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1_000_000, 0, false, false));
                    });
                } catch (Exception e) {
                    Hundimiento.LOG.error("[prueba] sin barco", e);
                }
            });
        }
// Como lo tiene puesto el: con el mar transparente.
        if (tick == 30 && (String.valueOf(System.getenv("MAPA_CAMARAS")).contains("pecio") || String.valueOf(System.getenv("MAPA_CAMARAS")).contains("video2"))) com.leorivdia.hundimiento.Config.MAR_CLARO.set(true);
        if (tick < 60) return false;
        if (hull == null) return tick > 3000;
        if (rate > 0) PruebaCliente.server(level -> {
            var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, hull.body());
            if (ship != null) ship.pourWater(tap, rate / 20, false);
        });
        if (next >= VIEWS.size()) {
            PruebaCaja.write(mc, "caja");
            return true;
        }
        if (until > 0 && ++hurry % 2 == 0) PruebaCliente.server(level -> {
            var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, hull.body());
            if (until <= 0 || ship == null || ship.sim() == null) return;
            double now = ship.backbone().ratio();
            if (now < until && !ship.backbone().breaking() && !ship.isSplitting() && level.getServer().tickRateManager().isSprinting()) return;
            Hundimiento.LOG.info("[prueba] a punto: esfuerzo {}, cabeceo {}, agua {}", now, hull.trim(), ship.sim().totalWater());
            until = 0;
            level.getServer().tickRateManager().stopSprinting();
            level.getServer().tickRateManager().setTickRate(pace);
        });
        View v = VIEWS.get(next);
        if (since == 0 && v.order != null) PruebaCliente.server(level -> order(level, v.order));
        if (v.name.startsWith("mundo")) {
            // Desde un punto fijo del mundo, como desde otro barco.
            if (since % 4 == 0) PruebaCliente.server(level -> PruebaCliente.aim(level, new org.joml.Vector3d(v.from.x, v.from.y, v.from.z), new org.joml.Vector3d(v.to.x, v.to.y, v.to.z)));
        } else if (v.name.startsWith("sigue")) {
            // Mira a un punto del barco desde una distancia fija en el mundo, gire como gire.
            if (since % 2 == 0) PruebaCliente.server(level -> {
                Vector3d to = hull.world(v.to.x, v.to.y, v.to.z), from = new Vector3d(to).add(v.from.x, v.from.y, v.from.z);
                // Nunca por debajo de la arena.
                from.y = Math.max(from.y, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, (int) Math.floor(from.x), (int) Math.floor(from.z)) + 9);
                PruebaCliente.aim(level, from, to);
            });
        } else if (v.name.startsWith("otra")) {
            // Respecto al corte de la otra mitad: el centro de la manga, la quilla y el extremo de proa.
            if (since % 4 == 0) PruebaCliente.server(level -> {
                ServerSubLevel other = null;
                long most = 0;
                for (var b : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                    if (b == hull.body() || b.isRemoved() || !(b instanceof ServerSubLevel sub)) continue;
                    var box = sub.getPlot().getBoundingBox();
                    long size = (long) (box.maxX() - box.minX()) * (box.maxY() - box.minY()) * (box.maxZ() - box.minZ());
                    if (size > most) {
                        most = size;
                        other = sub;
                    }
                }
                if (other == null) return;
                var box = other.getPlot().getBoundingBox();
                Vector3d cut = new Vector3d((box.minX() + box.maxX() + 1) / 2.0, box.minY(), box.maxZ());
                Vector3d from = other.logicalPose().transformPosition(new Vector3d(cut).add(v.from.x, v.from.y, v.from.z)), to = other.logicalPose().transformPosition(new Vector3d(cut).add(v.to.x, v.to.y, v.to.z));
                from.y = Math.max(from.y, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, (int) Math.floor(from.x), (int) Math.floor(from.z)) + 4);
                PruebaCliente.aim(level, from, to);
            });
        } else if (v.name.startsWith("popa") && System.getenv("MAPA_CAMARAS").contains("partido")) {
            if (since % 4 == 0) PruebaCliente.server(level -> {
                ServerSubLevel other = null;
                double most = 0;
                for (var b : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                    if (b == hull.body() || b.isRemoved()) continue;
                    var box = b.boundingBox();
                    double size = (box.maxX() - box.minX()) * (box.maxY() - box.minY()) * (box.maxZ() - box.minZ());
                    if (size > most) {
                        most = size;
                        other = (ServerSubLevel) b;
                    }
                }
                if (other == null) return;
                var box = other.boundingBox();
                org.joml.Vector3d mid = new org.joml.Vector3d((box.minX() + box.maxX()) / 2, (box.minY() + box.maxY()) / 2, (box.minZ() + box.maxZ()) / 2);
                PruebaCliente.aim(level, new org.joml.Vector3d(mid).add(v.from.x, v.from.y, v.from.z), mid.add(v.to.x, v.to.y, v.to.z));
            });
        } else if (since % 4 == 0) PruebaCliente.server(level -> {
            Vector3d from = hull.world(v.from.x, v.from.y, v.from.z);
            if (System.getenv("MAPA_CAMARAS").contains("pecio")) from.y = Math.max(from.y, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, (int) Math.floor(from.x), (int) Math.floor(from.z)) + 12);
            PruebaCliente.aim(level, from, hull.world(v.to.x, v.to.y, v.to.z));
        });
        if (since > 4 && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().tickRateManager().isSprinting()) return false;
        mc.gui.getChat().clearMessages(true);
        if (++since < v.ticks) return false;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        Hundimiento.LOG.info("[prueba] {}: ojo en {}, camara seca {}, bajo agua {}, fluido {}, bloque {}", v.name, eye, com.leorivdia.hundimiento.ShipWater.isDry(mc.level, eye), mc.player.isUnderWater(), mc.gameRenderer.getMainCamera().getFluidInCamera(), mc.level.getBlockState(BlockPos.containing(eye)));
        agua(mc, eye);
        PruebaGasto.start();
        PruebaGasto.report(v.name);
        compare(v.name);
        PruebaCliente.shot(mc, String.format("%04d-%s", next, v.name));
        next++;
        since = 0;
        return false;
    }

    private static BlockPos tap;
    private static double rate;

    /** Ordenes propias, en coordenadas del barco: agua x y z m3, para llenar una sala, y quita x y z, para romper un bloque. */
    private static void order(net.minecraft.server.level.ServerLevel level, String text) {
        String[] p = text.split(" ");
        if (p[0].equals("sprint")) {
            level.getServer().tickRateManager().requestGameToSprint(Integer.parseInt(p[1]));
            return;
        }
        if (p[0].equals("hasta")) {
            // Deprisa hasta que el casco este a punto de partirse; luego, al ritmo que se diga, en ticks por segundo.
            until = Double.parseDouble(p[1]);
            pace = Float.parseFloat(p[2]);
            level.getServer().tickRateManager().requestGameToSprint(400_000);
            return;
        }
        if (p[0].equals("grifo")) {
            // grifo x y z m3s: agua sin parar en esa sala, para ver bien las cascadas; con 0 se cierra.
            tap = hull.inPlot(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
            rate = Double.parseDouble(p[4]);
            return;
        }
        if (p[0].equals("parte")) {
            var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, hull.body());
            if (ship != null) ship.backbone().force();
            return;
        }
        if (p[0].equals("tnt")) {
            // tnt x y z cuantas: encendidas y pegadas al casco.
            Vector3d at = hull.world(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            for (int k = 0; k < Integer.parseInt(p[4]); k++) {
                var tnt = new net.minecraft.world.entity.item.PrimedTnt(level, at.x + 0.05 * k, at.y, at.z + 0.6 * (k - 1), null);
                tnt.setNoGravity(true);
                tnt.setDeltaMovement(0, 0, 0);
                tnt.setFuse(20);
                level.addFreshEntity(tnt);
            }
            return;
        }
        if (p[0].equals("portillos")) {
            // portillos z0 z1 estado: los de ese trozo del costado de estribor.
            int done = 0;
            for (int x = 16; x < 31; x++) for (int y = 5; y < 30; y++) for (int z = Integer.parseInt(p[1]); z <= Integer.parseInt(p[2]); z++) {
                BlockPos q = hull.inPlot(x, y, z);
                var s = level.getBlockState(q);
                if (!(s.getBlock() instanceof com.leorivdia.hundimiento.plate.PortBlock)) continue;
                level.setBlock(q, s.setValue(com.leorivdia.hundimiento.plate.PortBlock.PANE, com.leorivdia.hundimiento.plate.PortBlock.Pane.valueOf(p[3].toUpperCase(java.util.Locale.ROOT))), 3);
                done++;
            }
            Hundimiento.LOG.info("[prueba] portillos {}: {}", p[3], done);
            return;
        }
        if (p[0].equals("capa")) {
            int gone = 0;
            for (int x = Integer.parseInt(p[1]); x <= Integer.parseInt(p[4]); x++) for (int z = Integer.parseInt(p[3]); z <= Integer.parseInt(p[5]); z++) {
                if (level.destroyBlock(hull.inPlot(x, Integer.parseInt(p[2]), z), false)) gone++;
            }
            Hundimiento.LOG.info("[prueba] quitados {} bloques de una capa", gone);
            return;
        }
        if (!p[0].equals("agua") && !p[0].equals("quita")) {
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), text);
            return;
        }
        BlockPos at = hull.inPlot(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        if (p[0].equals("quita")) level.destroyBlock(at, false);
        else {
            var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, hull.body());
            double left = Double.parseDouble(p[4]);
            boolean done = ship != null && ship.pourWater(at, left, false);
            Hundimiento.LOG.info("[prueba] echa {} m3 en la sala {}: {}", left, ship == null ? -1 : ship.roomAt(at), done);
        }
    }

    /** Lo atrasado que va el dibujo respecto al servidor. */
    /** Que agua cree el cliente que hay donde esta el ojo y dos bloques por debajo. */
    private static void agua(Minecraft mc, net.minecraft.world.phys.Vec3 eye) {
        for (ClientShip c : ClientShips.all()) {
            if (!c.id.equals(hull.body().getUniqueId()) || c.sim == null) continue;
            StringBuilder pools = new StringBuilder();
            for (RoomWater.Pool q : c.running.all()) pools.append(' ').append(q.rooms.length).append(" salas ").append(java.util.Arrays.toString(java.util.Arrays.copyOf(q.rooms, Math.min(40, q.rooms.length)))).append(", ").append(q.fluid.count).append(" columnas");
            Hundimiento.LOG.info("[prueba]   fluidos del barco {}: {} | ojo {}", c.layout == null ? 0 : c.layout.roomCount, pools, eye);
            for (RoomWater.Pool q : c.running.all()) for (int r : q.rooms) {
                if (c.sim.water[r] < 5) continue;
                int n = 0, wet = 0;
                double sum = 0, deep = 0, room = 0;
                for (int i = 0; i < q.fluid.count; i++) if (q.fluid.room[i] == q.same[r]) {
                    n++;
                    room += q.fluid.cap[i];
                    sum += q.fluid.depth[i];
                    deep = Math.max(deep, q.fluid.depth[i]);
                    if (q.fluid.depth[i] > 0.02) wet++;
                }
                Hundimiento.LOG.info("[prueba]   sala {} (igual que {}): servidor {} m3, dibujada {} m3 en {} de {} columnas, hondo {}, caben {}, eje {}", r, q.same[r], Math.round(c.sim.water[r]), Math.round(sum), wet, n, deep, Math.round(room), q.fluid.axis);
            }
            for (double down : new double[]{0, 2, 4}) {
                double y = com.leorivdia.hundimiento.ShipWater.surfaceAt(mc.level, eye.x, eye.y - down, eye.z);
                int room = ClientShips.found();
                Hundimiento.LOG.info("[prueba]   agua {} bajo el ojo ({}): superficie {}, sala {} con {} de {} m3, nivel {}, mar {}, ventilada {}", down, Math.round(100 * (eye.y - down)) / 100.0, y, room, room <= 0 || room >= c.sim.water.length ? -1 : Math.round(c.sim.water[room]), room <= 0 || room >= c.sim.water.length ? -1 : c.layout.roomCells[room], room <= 0 || room >= c.sim.water.length ? -1 : c.sim.level[room], c.sea, room > 0 && room < c.sim.water.length && c.sim.vented[room]);
            }
        }
    }

    private static void compare(String name) {
        PruebaCliente.server(level -> {
            var ship = com.leorivdia.hundimiento.ship.ShipManager.get(level, hull.body());
            if (ship == null || ship.sim() == null) return;
            var lay = ship.sim().layout;
            for (int[] f : new int[][]{{14, 184}, {14, 149}, {14, 113}}) {
                StringBuilder b = new StringBuilder();
                for (int y = 38; y < 68; y += 2) b.append(' ').append(ship.roomAt(hull.inPlot(f[0], y, f[1])));
                int live = 0, solid = 0;
                for (int x = f[0] - 5; x <= f[0] + 5; x++) for (int z = f[1] - 8; z <= f[1] + 8; z++) for (int y = 45; y < 68; y++) {
                    BlockPos q = hull.inPlot(x, y, z);
                    int i = q.getX() - lay.ox + lay.nx * (q.getZ() - lay.oz + lay.nz * (q.getY() - lay.oy));
                    if (i >= 0 && lay.liveBreaches != null && lay.liveBreaches.get(i)) live++;
                    if (!level.getBlockState(q).isAir()) solid++;
                }
                Hundimiento.LOG.info("[prueba] hueco de la chimenea en z {}: salas{}, vias {}, bloques {}", f[1], b, live, solid);
            }
            double water = ship.sim().totalWater();
            int rooms = ship.sim().layout.roomCount, openings = ship.sim().layout.openingCount;
            Minecraft.getInstance().execute(() -> {
                for (ClientShip c : ClientShips.all()) if (c.id.equals(hull.body().getUniqueId()) && c.sim != null)
                    Hundimiento.LOG.info("[prueba] {}: servidor {} salas, {} huecos, {} m3; dibujo {} salas, {} huecos, {} m3, forma {}", name, rooms, openings, Math.round(water), c.layout.roomCount, c.layout.openingCount, Math.round(c.sim.totalWater()), c.version);
            });
        });
    }
}
