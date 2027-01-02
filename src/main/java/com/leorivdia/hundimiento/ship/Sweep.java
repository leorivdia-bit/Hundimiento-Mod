package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Hundimiento;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Objetos sueltos a bordo. Cada uno choca por su cuenta contra todos los bloques del barco, y unos cientos bastan para que el juego entero vaya a tirones. Cuando hay demasiados se
 * juntan en montones los que son iguales: no se pierde ninguno.
 */
final class Sweep {
    private static final int MANY = 40;

    private Sweep() {
    }

    static void tick(ServerLevel level, Ship ship) {
        BoundingBox3dc b = ship.body.boundingBox();
        List<ItemEntity> all = level.getEntitiesOfClass(ItemEntity.class, new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).inflate(12), e -> e.isAlive() && !e.hasPickUpDelay());
        if (all.size() < MANY) return;
        List<ItemEntity> piles = new ArrayList<>();
        int gone = 0;
        for (ItemEntity e : all) {
            ItemStack mine = e.getItem();
            for (ItemEntity pile : piles) {
                ItemStack there = pile.getItem();
                int room = there.getMaxStackSize() - there.getCount();
                if (room <= 0 || !ItemStack.isSameItemSameComponents(there, mine)) continue;
                int moved = Math.min(room, mine.getCount());
                pile.setItem(there.copyWithCount(there.getCount() + moved));
                mine = mine.copyWithCount(mine.getCount() - moved);
                if (mine.isEmpty()) break;
            }
            if (mine.isEmpty()) {
                e.discard();
                gone++;
                continue;
            }
            if (mine != e.getItem()) e.setItem(mine);
            piles.add(e);
        }
        if (gone > 0) Hundimiento.LOG.info("Habia {} objetos sueltos en {}: quedan {} montones", all.size(), ship.body.getUniqueId(), piles.size());
    }
}
