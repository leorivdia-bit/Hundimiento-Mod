package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.core.HullLayout;
import com.leorivdia.hundimiento.core.RoomBoxes;
import com.leorivdia.hundimiento.net.FlotsamPayload;
import com.leorivdia.hundimiento.net.LayoutPayload;
import com.leorivdia.hundimiento.net.PanelPayload;
import com.leorivdia.hundimiento.net.SmokePayload;
import com.leorivdia.hundimiento.net.StatePayload;
import com.leorivdia.hundimiento.net.WaterPayload;
import com.leorivdia.hundimiento.net.WoundsPayload;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.io.ByteArrayOutputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Barcos conocidos por el cliente. Solo se usa desde el hilo principal. */
public final class ClientShips {
    private static final Map<UUID, ClientShip> SHIPS = new HashMap<>();
    private static ClientLevel level;
    private static int orphanTicks;

    private ClientShips() {
    }

    static Collection<ClientShip> all() {
        return SHIPS.values();
    }

    static @Nullable ClientSubLevel body(ClientShip ship) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null) return null;
        ClientSubLevelContainer container = SubLevelContainer.getContainer(current);
        SubLevel body = container == null ? null : container.getSubLevel(ship.id);
        return body instanceof ClientSubLevel client && !client.isRemoved() ? client : null;
    }

    public static void receive(LayoutPayload p) {
        settle();
        if (p.parts() < 1 || p.parts() > 1024 || p.part() < 0 || p.part() >= p.parts()) return;
        ClientShip ship = SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        if (ship.partVersion != p.version() || ship.parts == null || ship.parts.length != p.parts()) {
            ship.partVersion = p.version();
            ship.parts = new byte[p.parts()][];
        }
        ship.parts[p.part()] = p.data();
        for (byte[] part : ship.parts) if (part == null) return;
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        for (byte[] part : ship.parts) joined.writeBytes(part);
        ship.parts = null;
        ship.waiting = joined.toByteArray();
        ship.waitingVersion = p.version();
        build(ship);
    }

    /**
     * Prepara la ultima forma que ha llegado, de una en una. En un barco enorme que se hunde cambia varias veces por segundo: si cada una anulara a la
     * anterior antes de estar lista no se veria nunca ninguna, y el agua se quedaria congelada con la forma vieja.
     */
    private static void build(ClientShip ship) {
        if (ship.building || ship.waiting == null) return;
        byte[] data = ship.waiting;
        int version = ship.waitingVersion;
        ship.waiting = null;
        ship.building = true;
        HullLayout before = ship.layout;
        CompletableFuture.supplyAsync(() -> {
            HullLayout layout = HullLayout.decode(data);
            LongOpenHashSet full = new LongOpenHashSet();
            int size = HullLayout.BRICK;
            for (int r = 1; r <= layout.roomCount; r++) {
                for (int b = layout.brickStart[r]; b < layout.brickStart[r + 1]; b++) {
                    if (layout.bn[b] == size * size * size) {
                        full.add(ClientShip.brickKey(r, (int) layout.bx[b] / size, (int) layout.by[b] / size, (int) layout.bz[b] / size));
                    }
                }
            }
            MaskMesh mask = MaskMesh.build(layout);
            com.leorivdia.hundimiento.core.Wells wells = new com.leorivdia.hundimiento.core.Wells(layout);
            RoomBoxes boxes = RoomBoxes.of(layout, wells);
            Panel.Profile profile = layout.roomCount == 0 ? null : new Panel.Profile(layout);
            com.leorivdia.hundimiento.core.FloodSim.Transfer carry = before == null ? null : new com.leorivdia.hundimiento.core.FloodSim.Transfer(before, layout);
            return (Runnable) () -> {
                if (SHIPS.get(ship.id) == ship && version > ship.version) ship.setLayout(version, layout, full, mask, boxes, wells, profile, before == ship.layout ? carry : null);
                else mask.close();
            };
        }).whenComplete((task, error) -> Minecraft.getInstance().execute(() -> {
            ship.building = false;
            if (error != null) Hundimiento.LOG.error("Forma de barco no valida", error);
            else task.run();
            build(ship);
        }));
    }

    public static void receive(WaterPayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new).setWater(p);
    }

    public static void receive(WoundsPayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        Wounds.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.BendPayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        Bends.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.StrainPayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        Strains.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.PatinaPayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        Patina.receive(p);
    }

    public static void receive(StatePayload p) {
        settle();
        SHIPS.computeIfAbsent(p.ship(), ClientShip::new).lights.set(p.power());
    }

    static @Nullable ClientShip byId(UUID id) {
        return SHIPS.get(id);
    }

    public static void receive(PanelPayload p) {
        settle();
        Panel.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.SiltPayload p) {
        settle();
        SiltCloud.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.FlarePayload p) {
        Flare.receive(p);
    }

    public static void receive(com.leorivdia.hundimiento.net.SeaPayload p) {
        settle();
        Foam.receive(p);
    }

    public static void receive(FlotsamPayload p) {
        settle();
        Flotsam.receive(p);
    }

    public static void receive(SmokePayload p) {
        settle();
        ClientShip ship = SHIPS.computeIfAbsent(p.ship(), ClientShip::new);
        if (p.thick().length == 0 || p.version() == ship.version) ship.smoke = p.thick();
        else if (p.version() > ship.version) {
            ship.earlySmoke.put(p.version(), p.thick());
            if (ship.earlySmoke.size() > 12) ship.earlySmoke.pollFirstEntry();
        }
    }

    /** El barco cuya parcela contiene un bloque, si ya se conoce la forma de sus salas. */
    static @Nullable ClientShip owner(Level world, BlockPos cell) {
        if (SHIPS.isEmpty() || !Minecraft.getInstance().isSameThread()) return null;
        SubLevel body = Sable.HELPER.getContaining(world, cell);
        ClientShip ship = body == null ? null : SHIPS.get(body.getUniqueId());
        return ship == null || ship.layout == null || ship.sim == null ? null : ship;
    }

    /**
     * Al cambiar de mundo se olvida lo del anterior. Tambien antes de guardar nada de lo que llega: lo primero que manda el servidor suele llegar antes de que
     * el juego haya dado su primer paso, y si se olvidara entonces se perderia para siempre.
     */
    private static void settle() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == level) return;
        level = current;
        clear();
    }

    static void tick() {
        settle();
        ClientLevel current = level;
        // Un barco puede tardar un momento en aparecer en el cliente; solo se olvida si sigue faltando.
        if (current != null && ++orphanTicks % 100 == 0) {
            SHIPS.values().removeIf(ship -> {
                if (body(ship) != null || ship.layout == null) return false;
                ship.close();
                return true;
            });
        }
    }

    static void clear() {
        SHIPS.values().forEach(ClientShip::close);
        SHIPS.clear();
        Lights.clear();
        Bends.clear();
        Strains.clear();
        Patina.clear();
        Wounds.clear();
        Aboard.clear();
        Panel.clear();
        SeaMask.disable();
    }

    /** Solo para las pruebas: la sala de la ultima pregunta. */
    static int found() {
        return found;
    }

    private static @Nullable ClientShip containing(Level world, double x, double y, double z) {
        // Lo pregunta cada particula en cada paso: los barcos que hay cerca se buscan una vez por paso y no cada vez.
        long now = world.getGameTime();
        if (now != nearAt || nearIn != world) {
            nearAt = now;
            nearIn = world;
            NEAR.clear();
            for (ClientShip ship : SHIPS.values()) if (body(ship) instanceof ClientSubLevel body) NEAR.add(new Near(ship, body));
        }
        for (int k = 0; k < NEAR.size(); k++) {
            ClientShip ship = NEAR.get(k).ship;
            ClientSubLevel body = NEAR.get(k).body;
            if (ship.layout == null || ship.layout.roomCount == 0 || body.isRemoved() || body.getLevel() != world || !body.boundingBox().contains(x, y, z)) continue;
            int room = ship.roomAt(body, body.logicalPose(), x, y, z, TMP);
            if (room == 0) continue;
            found = room;
            return ship;
        }
        return null;
    }

    private record Near(ClientShip ship, ClientSubLevel body) {
    }

    private static final java.util.ArrayList<Near> NEAR = new java.util.ArrayList<>();
    private static long nearAt = Long.MIN_VALUE;
    private static Level nearIn;
    private static final Vector3d TMP = new Vector3d();
    private static int found;

    static final ShipWater.Source WATER = new ShipWater.Source() {
        @Override
        public double surfaceAt(Level world, double x, double y, double z) {
            if (SHIPS.isEmpty() || !Minecraft.getInstance().isSameThread()) return ShipWater.OUTSIDE;
            ClientShip ship = containing(world, x, y, z);
            if (ship == null) return ShipWater.OUTSIDE;
            double running = ship.running.surfaceAt(found, TMP.x - ship.layout.ox, TMP.y - ship.layout.oy, TMP.z - ship.layout.oz);
            // Donde todavia no ha llegado el agua, el suelo esta seco.
            if (!Double.isNaN(running)) return running < -1e8 ? ShipWater.DRY : running;
            return ship.sim.water[found] > 0.01 ? ship.sim.surfaceOver(found, TMP.x - ship.layout.ox, TMP.y - ship.layout.oy, TMP.z - ship.layout.oz) : ShipWater.DRY;
        }

        @Override
        public Vec3 currentAt(Level world, double x, double y, double z) {
            ClientShip ship = SHIPS.isEmpty() ? null : containing(world, x, y, z);
            ClientSubLevel body = ship == null ? null : body(ship);
            Vector3d flow = body == null ? null : ship.running.flowAt(found, TMP.x - ship.layout.ox, TMP.y - ship.layout.oy, TMP.z - ship.layout.oz);
            if (flow != null) {
                body.logicalPose().orientation().transform(flow);
                double size = flow.length();
                // Una corriente floja apenas se nota; una fuerte se lleva por delante a cualquiera.
                double force = Math.min(0.13, 0.006 * size + 0.0065 * size * size);
                // Y si ademas le da de lleno lo que entra por un hueco, se suma.
                Vec3 jet = ship.jets.length == 0 ? Vec3.ZERO : ShipWater.current(ship.layout, body.logicalPose(), ship.jets, x, y, z);
                return size < 0.15 ? jet : jet.add(flow.x / size * force, Math.min(0, flow.y / size * force), flow.z / size * force);
            }
            return body == null || ship.jets.length == 0 ? Vec3.ZERO : ShipWater.current(ship.layout, body.logicalPose(), ship.jets, x, y, z);
        }

        @Override
        public double headAt(Level world, BlockPos cell, double x, double y, double z) {
            ClientShip ship = owner(world, cell);
            if (ship == null) return Double.NaN;
            int room = ship.layout.roomAtBlock(cell.getX(), cell.getY(), cell.getZ());
            double top = room == 0 ? com.leorivdia.hundimiento.ship.Ship.walled(world, cell) ? -1e9 : ship.sea : ship.sim.water[room] < 0.5 ? -1e9 : ship.sim.level[room];
            return Math.max(0, top - y);
        }

        @Override
        public @Nullable Vector3d worldOf(Level world, BlockPos cell, double x, double y, double z) {
            ClientShip ship = owner(world, cell);
            ClientSubLevel body = ship == null ? null : body(ship);
            return body == null ? null : body.logicalPose().transformPosition(new Vector3d(x, y, z));
        }

        @Override
        public boolean soaked(Level world, BlockPos block) {
            ClientShip ship = owner(world, block);
            ClientSubLevel body = ship == null ? null : body(ship);
            return body != null && ship.soaked(body, block, 0.3);
        }
    };
}
