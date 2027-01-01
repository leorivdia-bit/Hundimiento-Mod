package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.plate.Hulls;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Cambia los bloques de colores de un casco por planchas del mismo color. */
public final class Refit {
    public static final int MOST = 250_000;
    private static final Map<Block, Optional<BlockState>> KNOWN = new HashMap<>();

    private Refit() {
    }

    /** La plancha que le toca a un bloque, o null si no es de los que hacen de chapa. La lana y la terracota pasan a remachada; el hormigon, que es liso, a soldada. */
    public static @Nullable BlockState plate(BlockState state) {
        return KNOWN.computeIfAbsent(state.getBlock(), b -> {
            String name = BuiltInRegistries.BLOCK.getKey(b).getPath();
            boolean wool = state.is(BlockTags.WOOL), clay = name.endsWith("terracotta"), concrete = name.endsWith("_concrete");
            if (!wool && !clay && !concrete) return Optional.empty();
            for (DyeColor dye : DyeColor.values()) {
                // «light_gray» antes que «gray»: se mira el nombre entero.
                if (name.startsWith(dye.getName() + "_")) return Optional.of(Hulls.get(concrete ? Hulls.Style.SOLDADA : Hulls.Style.REMACHADA, dye).defaultBlockState());
            }
            return clay ? Optional.of(Hulls.get(Hulls.Style.REMACHADA, DyeColor.ORANGE).defaultBlockState()) : Optional.empty();
        }).orElse(null);
    }

    /** Cambia ese bloque y todo lo que haya pegado que tambien sea chapa. Devuelve cuantos. */
    public static int convert(ServerLevel level, BlockPos from, int most) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        seen.add(from.asLong());
        queue.enqueue(from.asLong());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), next = new BlockPos.MutableBlockPos();
        java.util.List<BlockPos> all = new java.util.ArrayList<>();
        while (!queue.isEmpty() && all.size() < most) {
            at.set(queue.dequeueLong());
            all.add(at.immutable());
            for (int n = 0; n < 27; n++) {
                int dx = n % 3 - 1, dy = n / 9 - 1, dz = n / 3 % 3 - 1, far = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (far == 0 || far == 3) continue;
                next.setWithOffset(at, dx, dy, dz);
                if (!level.isLoaded(next) || seen.contains(next.asLong()) || plate(level.getBlockState(next)) == null) continue;
                seen.add(next.asLong());
                queue.enqueue(next.asLong());
            }
        }
        Ship ship = null;
        if (Sable.HELPER.getContaining(level, from) instanceof ServerSubLevel body) ship = ShipManager.get(level, body);
        Runnable work = () -> {
            for (BlockPos p : all) {
                BlockState to = plate(level.getBlockState(p));
                if (to != null) level.setBlock(p, to, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        };
        if (ship == null) work.run();
        else {
            Ship s = ship;
            boolean before = s.moving;
            Splitting.bulk(level, s.body, () -> {
                s.moving = true;
                try {
                    work.run();
                } finally {
                    s.moving = before;
                }
            });
        }
        return all.size();
    }
}
