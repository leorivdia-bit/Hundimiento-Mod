package com.leorivdia.hundimiento.mixin;

import com.leorivdia.hundimiento.ship.Splitting;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

@Mixin(value = SubLevelHeatMapManager.class, remap = false)
public abstract class SubLevelHeatMapManagerMixin {
    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Shadow
    @Final
    private Long2IntOpenHashMap subLevelSplits;
    @Shadow
    @Final
    private IntArrayList splitIndexMap;
    @Shadow
    private int solidCount;

    /**
     * Sable deja en el cuerpo el trozo donde empezo a contar y se lleva los demas. Si ese trozo es una astilla, muda el barco entero
     * a otro cuerpo de golpe: el juego se para un instante y el barco deja de ser el mismo. Apuntando tambien la astilla, Sable
     * conserva el trozo mas grande y solo se lleva los pequenos.
     */
    @Unique
    private void hundimiento$keepTheLargest() {
        Int2IntOpenHashMap sizes = new Int2IntOpenHashMap();
        for (int part : subLevelSplits.values()) sizes.addTo(splitIndexMap.getInt(part), 1);
        int largest = 0;
        for (int size : sizes.values()) largest = Math.max(largest, size);
        if (largest <= solidCount - subLevelSplits.size()) return;
        // Puede haber apuntados bloques que ya no estan; con las cuentas mal, Sable se llevaria tambien el trozo grande.
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (long key : subLevelSplits.keySet().toLongArray()) if (subLevel.getLevel().getBlockState(at.set(key)).isAir()) subLevelSplits.remove(key);
        LongArrayList left = new LongArrayList();
        for (PlotChunkHolder holder : subLevel.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir()) continue;
                int x0 = chunk.getPos().getMinBlockX(), y0 = chunk.getSectionYFromSectionIndex(i) << 4, z0 = chunk.getPos().getMinBlockZ();
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (sections[i].getBlockState(x, y, z).isAir()) continue;
                    long key = BlockPos.asLong(x0 + x, y0 + y, z0 + z);
                    if (!subLevelSplits.containsKey(key)) left.add(key);
                }
            }
        }
        if (!left.isEmpty()) {
            int part = splitIndexMap.size();
            splitIndexMap.add(part);
            for (long key : left) subLevelSplits.put(key, part);
        }
        solidCount = hundimiento$all = subLevelSplits.size();
    }

    /** Media docena de vecinos, y sus diagonales: los otros nueve son los mismos vistos desde el otro lado. */
    @Unique
    private static final int[][] HUNDIMIENTO$HALF = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {1, 1, 0}, {1, -1, 0}, {1, 0, 1}, {1, 0, -1}, {0, 1, 1}, {0, 1, -1}};

    /**
     * Cuando cambian muchos bloques a la vez, como al aplastarse un casco enorme contra el fondo, Sable cuenta el barco desde varios sitios y no siempre
     * se da cuenta de que esas cuentas se han encontrado: separaba en trozos un casco que seguia entero, y los trozos, unos dentro de otros, salian
     * despedidos. Aqui se mira de verdad que se toca con que.
     */
    @Unique
    private void hundimiento$joinTouching() {
        int parts = splitIndexMap.size();
        if (parts < 2 || subLevelSplits.size() < 2) return;
        int[] parent = new int[parts];
        for (int k = 0; k < parts; k++) parent[k] = k;
        int none = subLevelSplits.defaultReturnValue();
        subLevelSplits.defaultReturnValue(-1);
        var all = subLevelSplits.long2IntEntrySet().fastIterator();
        while (all.hasNext()) {
            var e = all.next();
            long key = e.getLongKey();
            int mine = hundimiento$root(parent, splitIndexMap.getInt(e.getIntValue()));
            for (int[] d : HUNDIMIENTO$HALF) {
                int raw = subLevelSplits.get(BlockPos.offset(key, d[0], d[1], d[2]));
                if (raw < 0) continue;
                int other = hundimiento$root(parent, splitIndexMap.getInt(raw));
                if (other == mine) continue;
                parent[Math.max(mine, other)] = Math.min(mine, other);
                mine = Math.min(mine, other);
            }
        }
        subLevelSplits.defaultReturnValue(none);
        int[] now = new int[parts];
        for (int k = 0; k < parts; k++) now[k] = hundimiento$root(parent, splitIndexMap.getInt(k));
        for (int k = 0; k < parts; k++) splitIndexMap.set(k, now[k]);
    }

    @Unique
    private static int hundimiento$root(int[] parent, int k) {
        while (parent[k] != k) k = parent[k] = parent[parent[k]];
        return k;
    }

    @Shadow
    @Final
    private it.unimi.dsi.fastutil.objects.ObjectList<BlockPos> removed;
    /** Los mismos bloques quitados que lleva Sable en su lista, para poder preguntar por uno sin repasarla entera, y cuantos habia la ultima vez. */
    @Unique
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet hundimiento$gone = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    @Unique
    private int hundimiento$counted;

    /**
     * Por cada bloque que se pone, Sable repasa uno a uno todos los que se han quitado en ese tick. Cuando un barco enorme se aplasta son decenas de miles de cada: el juego se
     * quedaba parado veinte segundos.
     */
    @WrapOperation(method = "onSolidAdded", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/ObjectList;remove(Ljava/lang/Object;)Z"))
    private boolean hundimiento$askTheSet(it.unimi.dsi.fastutil.objects.ObjectList<BlockPos> list, Object pos, Operation<Boolean> original) {
        hundimiento$match(list);
        long key = ((BlockPos) pos).asLong();
        if (!hundimiento$gone.remove(key)) return false;
        // Sacarlo de la lista obliga a recorrerla y a correr todo lo que va detras: se apunta, y salen todos juntos antes de que Sable la use.
        hundimiento$back.add(key);
        return true;
    }

    /** Bloques que siguen en la lista de quitados aunque ya se han vuelto a poner. */
    @Unique
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet hundimiento$back = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    @Unique
    private void hundimiento$sweep() {
        if (hundimiento$back.isEmpty()) return;
        // De una pasada: quitarlos uno a uno corre todos los de detras cada vez, y en un barco enorme eran 200 ms.
        List<BlockPos> stay = new java.util.ArrayList<>(Math.max(16, removed.size() - hundimiento$back.size()));
        for (BlockPos p : removed) if (!hundimiento$back.contains(p.asLong())) stay.add(p);
        removed.clear();
        removed.addAll(stay);
        hundimiento$back.clear();
        hundimiento$counted = removed.size();
    }

    /** Si la lista ha cambiado por otro lado, se copia otra vez. */
    @Unique
    private void hundimiento$match(it.unimi.dsi.fastutil.objects.ObjectList<BlockPos> list) {
        if (hundimiento$counted == list.size()) return;
        hundimiento$gone.clear();
        for (BlockPos p : list) if (!hundimiento$back.contains(p.asLong())) hundimiento$gone.add(p.asLong());
        hundimiento$counted = list.size();
    }

    /** Sable vacia la lista al acabar cada tick: se vacia aqui tambien, o dos listas distintas con los mismos bloques parecerian la misma. */
    @Inject(method = {"tick", "rebuildHeatmapFrom"}, at = @At("RETURN"))
    private void hundimiento$forget(CallbackInfo ci) {
        if (!removed.isEmpty()) return;
        if (!hundimiento$gone.isEmpty()) hundimiento$gone.clear();
        if (!hundimiento$back.isEmpty()) hundimiento$back.clear();
        hundimiento$counted = 0;
    }

    @Inject(method = "onSolidRemoved", at = @At("TAIL"))
    private void hundimiento$remember(BlockPos pos, CallbackInfo ci) {
        hundimiento$back.remove(pos.asLong());
        if (hundimiento$counted == removed.size() - 1) {
            hundimiento$gone.add(pos.asLong());
            hundimiento$counted = removed.size();
        } else hundimiento$match(removed);
    }

    @Unique
    private int hundimiento$all;

    /**
     * Para empezar de nuevo por el trozo grande, Sable vuelve a poner sus bloques uno a uno mirando los dieciocho vecinos de cada cual: en un
     * barco enorme el juego se para un buen rato. Basta con el primero; al resto llega solo el relleno, poco a poco.
     */
    @WrapOperation(method = "rebuildHeatmapFrom", at = @At(value = "INVOKE", target = "Ljava/util/List;forEach(Ljava/util/function/Consumer;)V", ordinal = 1))
    private void hundimiento$startFromOne(List<BlockPos> blocks, Consumer<BlockPos> add, Operation<Void> original) {
        if (blocks.isEmpty()) return;
        add.accept(blocks.getFirst());
        // Lo que se va a separar todavia cuenta: al sacarlo, Sable lo ira restando.
        solidCount = Math.max(blocks.size(), hundimiento$all);
        hundimiento$all = 0;
    }

    /** Bloques quitados que se miran de una vez, y milisegundos que puede gastar en un tick. */
    @Unique
    private static final int HUNDIMIENTO$SLICE = 96;
    @Unique
    private static final long HUNDIMIENTO$TIME = 4_000_000;

    @Shadow
    private boolean step() {
        throw new AssertionError();
    }

    /**
     * Cuando un casco se aplasta cambian decenas de miles de bloques en un tick, y Sable los repasa todos de golpe, cada uno con sus trescientos vecinos: el juego se paraba un cuarto
     * de segundo justo al chocar. Lo mismo, a trozos: unos pocos cada vez, y en el tick siguiente mas.
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hundimiento$waitForSplit(CallbackInfo ci) {
        ci.cancel();
        // Un cuerpo ya deshecho puede tener separaciones pendientes; intentarlas cierra la partida con un error.
        if (!subLevel.isRemoved() && !Splitting.unsettled(subLevel)) {
            hundimiento$sweep();
            int steps = dev.ryanhcode.sable.SableConfig.SUB_LEVEL_SPLITTING_HEATMAP_STEPS_PER_TICK.getAsInt();
            long until = System.nanoTime() + HUNDIMIENTO$TIME;
            for (int k = 0; k < steps && !step(); k++) if ((k & 7) == 7 && System.nanoTime() > until) break;
        }
        hundimiento$forget(ci);
    }

    /** Al repasar los quitados, solo los primeros. */
    @WrapOperation(method = "step", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/ObjectList;iterator()Lit/unimi/dsi/fastutil/objects/ObjectListIterator;"))
    private it.unimi.dsi.fastutil.objects.ObjectListIterator<BlockPos> hundimiento$firstOnes(it.unimi.dsi.fastutil.objects.ObjectList<BlockPos> list, Operation<it.unimi.dsi.fastutil.objects.ObjectListIterator<BlockPos>> original) {
        return list != removed || list.size() <= HUNDIMIENTO$SLICE ? original.call(list) : list.subList(0, HUNDIMIENTO$SLICE).iterator();
    }

    /** Y solo esos se dan por vistos. */
    @WrapOperation(method = "step", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/ObjectList;clear()V", ordinal = 0))
    private void hundimiento$thoseOnly(it.unimi.dsi.fastutil.objects.ObjectList<BlockPos> list, Operation<Void> original) {
        if (list.size() <= HUNDIMIENTO$SLICE) {
            original.call(list);
            return;
        }
        for (int k = 0; k < HUNDIMIENTO$SLICE; k++) hundimiento$gone.remove(list.get(k).asLong());
        list.removeElements(0, HUNDIMIENTO$SLICE);
        hundimiento$counted = list.size();
    }

    /** Si el cuerpo desaparece a mitad de una separacion, se deja estar en lugar de cerrar la partida. */
    @WrapMethod(method = "split")
    private void hundimiento$splitSafely(Operation<Void> original) {
        hundimiento$joinTouching();
        hundimiento$keepTheLargest();
        hundimiento$joinTouching();
        try {
            original.call();
        } catch (RuntimeException e) {
            if (!subLevel.isRemoved()) throw e;
        }
    }
}
