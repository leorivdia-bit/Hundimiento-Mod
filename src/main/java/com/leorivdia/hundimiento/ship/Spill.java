package com.leorivdia.hundimiento.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lo que se rompe a bordo. Un transatlantico lleva cientos de macetas, velas y alfombras: si cada una dejara un objeto flotando, el juego entero iria a tirones.
 * Se hacen anicos y ya esta; solo se guarda lo que hay dentro de un cofre, y unos pocos objetos sueltos cada minuto.
 */
public final class Spill {
    private static final int MOST = 24;
    private static long minute = Long.MIN_VALUE;
    private static int given;

    private Spill() {
    }

    private static boolean room(ServerLevel level) {
        long now = level.getGameTime() / 1200;
        if (now != minute) {
            minute = now;
            given = 0;
        }
        return given < MOST;
    }

    /** Rompe un bloque. Lo que hubiera guardado dentro sale; el, casi nunca. */
    static void smash(ServerLevel level, BlockPos pos) {
        boolean full = level.getBlockEntity(pos) instanceof Container box && !box.isEmpty();
        if (full) level.destroyBlock(pos, true);
        else level.destroyBlock(pos, false);
    }

    /**
     * Cuando un casco se aplasta o la arena se aparta, las antorchas, las alfombras y las algas que se quedan sin apoyo sueltan cada una su objeto: cientos de cosas flotando
     * que nadie va a recoger y que gastaban mas que el propio barco. Lo que rompe un jugador sale como siempre.
     */
    public static void onDrops(net.neoforged.neoforge.event.level.BlockDropsEvent event) {
        if (event.getBreaker() != null || event.getBlockEntity() instanceof Container) return;
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        if (Splitting.bulking()) {
            event.setCanceled(true);
            return;
        }
        Ship own = ShipManager.at(level, pos);
        if (own != null) {
            if (own.recentlyHurt() || own.sunk()) event.setCanceled(true);
            return;
        }
        for (Ship s : ShipManager.ships(level)) {
            if (!s.recentlyHurt() || s.body.isRemoved()) continue;
            var b = s.body.boundingBox();
            if (pos.getX() > b.minX() - 12 && pos.getX() < b.maxX() + 12 && pos.getZ() > b.minZ() - 12 && pos.getZ() < b.maxZ() + 12 && pos.getY() > b.minY() - 12 && pos.getY() < b.maxY() + 12) {
                event.setCanceled(true);
                return;
            }
        }
    }

    /** Un bloque suelto para el que no hay sitio en ningun lado. */
    public static void leave(ServerLevel level, BlockPos pos, BlockState state) {
        if (!room(level)) return;
        ItemStack item = new ItemStack(state.getBlock());
        if (item.isEmpty()) return;
        given++;
        Block.popResource(level, pos, item);
    }
}
