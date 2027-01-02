package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.core.Corners;
import com.leorivdia.hundimiento.core.Fair;
import com.leorivdia.hundimiento.core.Skin;
import com.leorivdia.hundimiento.plate.HullBlock;
import com.leorivdia.hundimiento.plate.Hulls;
import com.leorivdia.hundimiento.plate.PortBlock;
import com.leorivdia.hundimiento.plate.ShapedPlate;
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

    /** Lo que es un bloque para el trazado del casco: chapa, otra cosa maciza o nada. */
    private static int code(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return Skin.EMPTY;
        if (s.getBlock() instanceof HullBlock h && h.style.plated) return Skin.CUBE;
        return s.canOcclude() && s.isCollisionShapeFullBlock(level, p) ? Corners.SOLID : Skin.EMPTY;
    }

    private static boolean plating(BlockState s) {
        return s.getBlock() instanceof HullBlock h && h.style.plated && Hulls.shaped(h) != null;
    }

    /** Toda la chapa remachada que va unida a ese bloque. */
    private static java.util.List<BlockPos> plating(ServerLevel level, BlockPos from, int most) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        java.util.List<BlockPos> all = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), next = new BlockPos.MutableBlockPos();
        seen.add(from.asLong());
        queue.enqueue(from.asLong());
        while (!queue.isEmpty() && all.size() < most) {
            at.set(queue.dequeueLong());
            all.add(at.immutable());
            for (int n = 0; n < 27; n++) {
                next.setWithOffset(at, n % 3 - 1, n / 9 - 1, n / 3 % 3 - 1);
                if (seen.contains(next.asLong()) || !level.isLoaded(next) || !plating(level.getBlockState(next))) continue;
                seen.add(next.asLong());
                queue.enqueue(next.asLong());
            }
        }
        return all;
    }

    /** La forma que le toca a cada bloque de esa lista: en curva, o recto donde la pared es plana. */
    private static Map<BlockPos, BlockState> shapes(ServerLevel level, java.util.List<BlockPos> all, int far) {
        it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap known = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
        known.defaultReturnValue((byte) -1);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Fair fair = new Fair((x, y, z) -> {
            long key = BlockPos.asLong(x, y, z);
            byte c = known.get(key);
            if (c < 0) known.put(key, c = (byte) code(level, at.set(x, y, z)));
            return c;
        }, far);
        // Un casco trazado con sus medidas, como el del Titanic, ya tiene su curva: no se le toca, solo se alisa lo que se le anada.
        boolean drawn = false;
        for (BlockPos p : all) drawn |= drawn(level.getBlockState(p));
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos p : all) {
            BlockState was = level.getBlockState(p);
            if (drawn && was.getBlock() instanceof ShapedPlate) continue;
            HullBlock block = (HullBlock) was.getBlock();
            int plate = fair.plate(p.getX(), p.getY(), p.getZ());
            BlockState to;
            if (plate == 0) to = straight(was);
            else {
                to = Hulls.shaped(block).defaultBlockState().setValue(ShapedPlate.FACING, net.minecraft.core.Direction.from3DDataValue(plate >> 2 & 7)).setValue(ShapedPlate.A, plate >> 5 & 7).setValue(ShapedPlate.B, plate >> 8 & 7)
                        .setValue(ShapedPlate.C, plate >> 11 & 7).setValue(ShapedPlate.D, plate >> 14 & 7);
                if (was.hasProperty(PortBlock.PANE) && to.hasProperty(PortBlock.PANE)) to = to.setValue(PortBlock.PANE, was.getValue(PortBlock.PANE));
            }
            if (to != was) out.put(p, to);
        }
        return out;
    }

    private static boolean drawn(BlockState s) {
        if (!(s.getBlock() instanceof ShapedPlate)) return false;
        int a = s.getValue(ShapedPlate.A), b = s.getValue(ShapedPlate.B), c = s.getValue(ShapedPlate.C), d = s.getValue(ShapedPlate.D);
        return !(a == 2 && b == 2 && c == 2 && d == 2) && !(a == 0 && b == 4 && c == 0 && d == 4);
    }

    private static BlockState straight(BlockState was) {
        if (!(was.getBlock() instanceof ShapedPlate plate)) return was;
        BlockState to = Hulls.straight(plate).defaultBlockState();
        if (to.hasProperty(PortBlock.PANE) && was.hasProperty(PortBlock.PANE)) {
            net.minecraft.core.Direction face = was.getValue(ShapedPlate.FACING);
            to = to.setValue(PortBlock.PANE, was.getValue(PortBlock.PANE));
            if (face.getAxis().isHorizontal()) to = to.setValue(PortBlock.FACING, face);
        }
        return to;
    }

    private static void put(ServerLevel level, BlockPos from, Map<BlockPos, BlockState> what) {
        if (what.isEmpty()) return;
        Runnable work = () -> what.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        Ship ship = Sable.HELPER.getContaining(level, from) instanceof ServerSubLevel body ? ShipManager.get(level, body) : null;
        if (ship == null) {
            work.run();
            return;
        }
        boolean before = ship.moving;
        Splitting.bulk(level, ship.body, () -> {
            ship.moving = true;
            try {
                work.run();
            } finally {
                ship.moving = before;
            }
        });
    }

    /** Alisa el casco entero: los escalones pasan a chapa en curva. Devuelve las planchas que han quedado en curva. */
    public static int smooth(ServerLevel level, BlockPos from) {
        if (!plating(level.getBlockState(from))) return -1;
        java.util.List<BlockPos> all = plating(level, from, MOST);
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y0 = x0, y1 = x1, z0 = x0, z1 = x1;
        for (BlockPos p : all) {
            x0 = Math.min(x0, p.getX());
            x1 = Math.max(x1, p.getX());
            y0 = Math.min(y0, p.getY());
            y1 = Math.max(y1, p.getY());
            z0 = Math.min(z0, p.getZ());
            z1 = Math.max(z1, p.getZ());
        }
        put(level, from, shapes(level, all, Math.min(128, Math.max(y1 - y0, Math.min(x1 - x0, z1 - z0)) + 1)));
        int curved = 0;
        for (BlockPos p : all) if (level.getBlockState(p).getBlock() instanceof ShapedPlate) curved++;
        return curved;
    }

    /** El camino de vuelta: todo el casco a bloques rectos. */
    public static int square(ServerLevel level, BlockPos from) {
        if (!plating(level.getBlockState(from))) return -1;
        Map<BlockPos, BlockState> what = new HashMap<>();
        for (BlockPos p : plating(level, from, MOST)) {
            BlockState was = level.getBlockState(p), to = straight(was);
            if (to != was) what.put(p, to);
        }
        put(level, from, what);
        return what.size();
    }

    // ---------------------------------------------------------------- chapa que se curva al ponerla

    /** Cuanta chapa se recorre para saber hacia donde queda el centro del barco, y cuanta se repasa entera al dejar de construir. */
    private static final int WALK = 5000, WHOLE = 30_000;

    public static void onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlacedBlock().getBlock() instanceof ShapedPlate) || !(event.getEntity() instanceof net.minecraft.world.entity.player.Player)) return;
        BlockPos pos = event.getPos().immutable();
        live(level, pos);
    }

    public static void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getState().getBlock() instanceof ShapedPlate)) return;
        BlockPos pos = event.getPos().immutable();
        level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount(), () -> {
            for (BlockPos q : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) if (curved(level.getBlockState(q))) {
                live(level, q.immutable());
                return;
            }
        }));
    }

    /** Una chapa que sigue la curva de las demas: ni la plana, ni la que va trazada. */
    private static boolean curved(BlockState s) {
        return s.getBlock() instanceof ShapedPlate && !drawn(s);
    }

    /** Las chapas de casco unidas a esa. */
    private static java.util.List<BlockPos> curved(ServerLevel level, BlockPos from, int most) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        java.util.List<BlockPos> all = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), next = new BlockPos.MutableBlockPos();
        seen.add(from.asLong());
        queue.enqueue(from.asLong());
        while (!queue.isEmpty() && all.size() < most) {
            at.set(queue.dequeueLong());
            all.add(at.immutable());
            for (int n = 0; n < 27; n++) {
                next.setWithOffset(at, n % 3 - 1, n / 9 - 1, n / 3 % 3 - 1);
                if (!seen.add(next.asLong()) || !level.isLoaded(next) || !curved(level.getBlockState(next))) continue;
                queue.enqueue(next.asLong());
            }
        }
        return all;
    }

    private static double[] middle(java.util.List<BlockPos> all) {
        double[] out = new double[3];
        for (BlockPos p : all) {
            out[0] += (p.getX() + 0.5) / all.size();
            out[1] += (p.getY() + 0.5) / all.size();
            out[2] += (p.getZ() + 0.5) / all.size();
        }
        return out;
    }

    /** Hacia donde mira y como va cada una de esas chapas, sin convertir ninguna en otra cosa. */
    private static Map<BlockPos, BlockState> turned(ServerLevel level, java.util.List<BlockPos> some, double[] middle, int far) {
        it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap known = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
        known.defaultReturnValue((byte) -1);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Fair fair = new Fair((x, y, z) -> {
            long key = BlockPos.asLong(x, y, z);
            byte c = known.get(key);
            if (c < 0) known.put(key, c = (byte) code(level, at.set(x, y, z)));
            return c;
        }, far);
        fair.middle = middle;
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos p : some) {
            BlockState was = level.getBlockState(p);
            if (!curved(was)) continue;
            int plate = fair.plate(p.getX(), p.getY(), p.getZ());
            if (plate == 0) continue;
            BlockState to = was.setValue(ShapedPlate.FACING, net.minecraft.core.Direction.from3DDataValue(plate >> 2 & 7)).setValue(ShapedPlate.A, plate >> 5 & 7).setValue(ShapedPlate.B, plate >> 8 & 7).setValue(ShapedPlate.C, plate >> 11 & 7).setValue(ShapedPlate.D, plate >> 14 & 7);
            if (to != was) out.put(p, to);
        }
        return out;
    }

    private record Pending(ServerLevel level, BlockPos pos, long when) {
    }

    private static @Nullable Pending pending;

    /** Al poner o quitar una chapa: las de alrededor, en el acto; y el casco entero, un segundo despues de la ultima, por si con ella se ha cerrado y lo que era aire ahora es bodega. */
    public static void live(ServerLevel level, BlockPos pos) {
        java.util.List<BlockPos> all = curved(level, pos, WALK), near = new java.util.ArrayList<>();
        for (BlockPos q : all) if (Math.max(Math.abs(q.getX() - pos.getX()), Math.max(Math.abs(q.getY() - pos.getY()), Math.abs(q.getZ() - pos.getZ()))) <= 4) near.add(q);
        put(level, pos, turned(level, near, middle(all), 48));
        pending = new Pending(level, pos, level.getGameTime() + 20);
    }

    /** El repaso de despues. Hasta donde llega en unos milisegundos por tick. */
    public static void onTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        Pending p = pending;
        if (p == null || event.getLevel() != p.level || p.level.getGameTime() < p.when) return;
        pending = null;
        if (curved(p.level.getBlockState(p.pos))) settle(p.level, p.pos);
    }

    public static int settle(ServerLevel level, BlockPos pos) {
        java.util.List<BlockPos> all = curved(level, pos, WHOLE);
        double[] middle = middle(all);
        // Uno enorme va a trozos, para que no se note.
        int step = 1500;
        for (int from = 0, turn = 0; from < all.size(); from += step, turn++) {
            java.util.List<BlockPos> part = all.subList(from, Math.min(all.size(), from + step));
            if (turn == 0) put(level, pos, turned(level, part, middle, 96));
            else LATER.add(() -> put(level, pos, turned(level, part, middle, 96)));
        }
        return all.size();
    }

    private static final java.util.ArrayDeque<Runnable> LATER = new java.util.ArrayDeque<>();

    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        Runnable next = LATER.poll();
        if (next != null) next.run();
    }
}
