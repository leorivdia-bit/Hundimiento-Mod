package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.helm.HelmBlock;
import com.leorivdia.hundimiento.net.HelmPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Quien lleva cada timon. */
public final class Helms {
    private static final Map<UUID, Ship> CAPTAINS = new HashMap<>();

    private Helms() {
    }

    static void clear() {
        CAPTAINS.clear();
    }

    /** Un jugador coge la rueda, o la suelta si ya la tenia. */
    public static void take(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        Ship ship = ShipManager.at(level, pos);
        BlockState state = level.getBlockState(pos);
        if (ship == null || ship.sim() == null || !(state.getBlock() instanceof HelmBlock)) {
            player.displayClientMessage(Component.translatable("hundimiento.timon.sin_barco"), true);
            return;
        }
        Ship before = CAPTAINS.get(player.getUUID());
        if (before != null) {
            before.helm.leave();
            CAPTAINS.remove(player.getUUID());
            if (before == ship) return;
        }
        if (ship.helm.captain != null && !ship.helm.captain.equals(player.getUUID()) && level.getServer().getPlayerList().getPlayer(ship.helm.captain) != null && CAPTAINS.containsKey(ship.helm.captain)) {
            player.displayClientMessage(Component.translatable("hundimiento.timon.ocupado"), true);
            return;
        }
        ship.helm.take(player, pos, state);
        CAPTAINS.put(player.getUUID(), ship);
    }

    public static void receive(ServerPlayer player, HelmPayload order) {
        Ship ship = CAPTAINS.get(player.getUUID());
        if (ship == null) return;
        if (order.leave()) {
            ship.helm.leave();
            CAPTAINS.remove(player.getUUID());
            return;
        }
        if (Float.isFinite(order.rudder())) ship.helm.order(order.order(), order.rudder());
        if (order.horn()) ship.helm.horn(player.serverLevel().getGameTime());
    }

    /** Suelta la rueda quien se aleja, muere o se queda sin barco. */
    static void tick(ServerLevel level) {
        for (Iterator<Map.Entry<UUID, Ship>> it = CAPTAINS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Ship> e = it.next();
            Ship ship = e.getValue();
            if (ship.level() != level) continue;
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getKey());
            BlockPos wheel = ship.helm.wheel();
            boolean gone = player == null || !player.isAlive() || player.serverLevel() != level || ship.body.isRemoved() || wheel == null;
            if (!gone) {
                Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(wheel.getX() + 0.5, wheel.getY() + 0.5, wheel.getZ() + 0.5));
                gone = player.distanceToSqr(p.x, p.y, p.z) > 36;
            }
            if (!gone) continue;
            ship.helm.leave();
            it.remove();
        }
    }
}
