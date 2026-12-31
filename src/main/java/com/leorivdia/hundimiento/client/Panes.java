package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.core.HullLayout;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lo que se ve a traves de una trampilla de rejas, un cristal o una valla: por el otro lado el agua llega hasta el, y tiene que verse. Una sala llena hasta el techo no tiene
 * superficie, asi que sin esto parecia seca. Se busca por grupos de 8 bloques, solo cerca de quien mira, y se guarda mientras el barco no cambie.
 */
final class Panes {
    private static final int[] NONE = new int[0];
    private static final int[][] SIDE = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
    /** Por cada grupo, tres numeros por cara: la celda, el lado (con 8 si por detras esta el mar) y su sala. */
    private final Long2ObjectOpenHashMap<int[]> known = new Long2ObjectOpenHashMap<>();
    private HullLayout layout;
    private int budget;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    /** Una vez por dibujo: cuantos grupos nuevos se pueden mirar. */
    void begin(HullLayout l) {
        if (layout != l) {
            layout = l;
            known.clear();
        }
        budget = 60;
    }

    /** Las caras de ese grupo. Null si todavia no se ha mirado y ya no toca. */
    int[] of(ClientLevel level, int bx, int by, int bz) {
        long key = (long) bx << 42 | (long) by << 21 | bz;
        int[] list = known.get(key);
        if (list != null) return list;
        if (budget-- <= 0) return null;
        HullLayout l = layout;
        int size = HullLayout.BRICK, x1 = Math.min(l.nx, (bx + 1) * size), y1 = Math.min(l.ny, (by + 1) * size), z1 = Math.min(l.nz, (bz + 1) * size), layer = l.nx * l.nz;
        IntArrayList out = new IntArrayList();
        for (int y = by * size; y < y1; y++) for (int z = bz * size; z < z1; z++) for (int x = bx * size, i = x + l.nx * (z + l.nz * y); x < x1; x++, i++) {
            int r = l.labels[i] & 0xFFFF;
            if (r == 0) continue;
            for (int k = 0; k < 6; k++) {
                int a = x + SIDE[k][0], b = y + SIDE[k][1], c = z + SIDE[k][2];
                if (a < 0 || b < 0 || c < 0 || a >= l.nx || b >= l.ny || c >= l.nz || l.labels[a + l.nx * (c + l.nz * b)] != 0) continue;
                BlockState state = level.getBlockState(at.set(l.ox + a, l.oy + b, l.oz + c));
                if (state.isAir() || !state.getFluidState().isEmpty() || state.isSolidRender(level, at)) continue;
                int a2 = a + SIDE[k][0], b2 = b + SIDE[k][1], c2 = c + SIDE[k][2];
                boolean out2 = a2 < 0 || b2 < 0 || c2 < 0 || a2 >= l.nx || b2 >= l.ny || c2 >= l.nz;
                boolean sea = (out2 || l.labels[a2 + l.nx * (c2 + l.nz * b2)] == 0) && !level.getBlockState(at.set(l.ox + a2, l.oy + b2, l.oz + c2)).isSolidRender(level, at);
                out.add(i);
                out.add(sea ? k | 8 : k);
                out.add(r);
            }
        }
        list = out.isEmpty() ? NONE : out.toIntArray();
        known.put(key, list);
        return list;
    }

    /** Ha cambiado un bloque. */
    void forget() {
        known.clear();
    }
}
