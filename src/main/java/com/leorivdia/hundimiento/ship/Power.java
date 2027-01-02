package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La sala de maquinas. Hornos, quemadores y motores se paran en cuanto el agua los cubre, y vuelven a arrancar si se achica. Cuando casi
 * todos estan parados, o el casco se parte, las luces parpadean unos segundos y el barco se queda a oscuras, como el Titanic.
 */
public final class Power {
    public static final byte LIT = 0, FAILING = 1, DARK = 2;
    private static final byte NONE = 0, FURNACE = 1, BURNER = 2, MOTOR = 3;
    private static final int PASS = 300;

    private static final Reference2ByteOpenHashMap<Block> KINDS = new Reference2ByteOpenHashMap<>();
    /** Maquinas paradas por el agua, en coordenadas de parcela. */
    private static final Map<Level, LongOpenHashSet> STOPPED = new HashMap<>();

    static {
        KINDS.defaultReturnValue((byte) -1);
    }

    private final Long2ByteOpenHashMap machines = new Long2ByteOpenHashMap();
    private final LongOpenHashSet stopped = new LongOpenHashSet();
    /** Calderas a punto de reventar y cuando. */
    private final Map<Object, Long> hot = new HashMap<>();
    private int cursor, dark;
    private byte state;

    private static byte kind(Block block) {
        byte kind = KINDS.getByte(block);
        if (kind >= 0) return kind;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String mod = id.getNamespace(), name = id.getPath();
        kind = block instanceof AbstractFurnaceBlock ? FURNACE : mod.equals("create") && name.equals("blaze_burner") ? BURNER
                : mod.equals("create") && name.equals("creative_motor") || mod.equals("simulated") && name.endsWith("portable_engine") ? MOTOR : NONE;
        KINDS.put(block, kind);
        return kind;
    }

    /** Si el agua ha parado una maquina. Lo preguntan las propias maquinas en cada tick, asi que tiene que ser inmediato. */
    public static boolean stopped(Level level, BlockPos pos) {
        if (level == null) return false;
        if (level.isClientSide) return ShipWater.client.soaked(level, pos);
        LongOpenHashSet set = STOPPED.isEmpty() ? null : STOPPED.get(level);
        return set != null && set.contains(pos.asLong());
    }

    static void clear() {
        STOPPED.clear();
    }

    byte state() {
        return state;
    }

    boolean motorised() {
        for (Long2ByteMap.Entry e : machines.long2ByteEntrySet()) if (e.getByteValue() == MOTOR && !stopped.contains(e.getLongKey())) return true;
        return false;
    }

    boolean isDark() {
        return state == DARK;
    }

    boolean isEmpty() {
        return machines.isEmpty();
    }

    void track(ServerLevel level, BlockPos pos, BlockState state) {
        long key = pos.asLong();
        byte kind = state.isAir() ? NONE : kind(state.getBlock());
        if (kind != NONE) machines.put(key, kind);
        else if (machines.remove(key) != 0 && stopped.remove(key)) resume(level, key);
    }

    private static void resume(ServerLevel level, long key) {
        LongOpenHashSet set = STOPPED.get(level);
        if (set != null && set.remove(key) && set.isEmpty()) STOPPED.remove(level);
    }

    /** El barco se descarga: sus maquinas dejan de contar. */
    void forget(ServerLevel level) {
        for (long key : stopped) resume(level, key);
        stopped.clear();
    }

    void tick(ServerLevel level, Ship ship) {
        if (!Config.SIN_ENERGIA.get()) {
            state = LIT;
            for (long key : stopped.toLongArray()) toggle(level, ship, BlockPos.of(key), machines.get(key), false);
            return;
        }
        if (!machines.isEmpty()) {
            int from = machines.size() <= PASS ? 0 : cursor % machines.size(), k = 0;
            cursor = from + PASS;
            LongOpenHashSet wet = new LongOpenHashSet(), dry = new LongOpenHashSet();
            for (Long2ByteMap.Entry e : machines.long2ByteEntrySet()) {
                if (k++ < from) continue;
                if (k > from + PASS) break;
                long key = e.getLongKey();
                // Un margen entre parar y arrancar, para que con el balanceo no este encendiendose y apagandose.
                boolean off = stopped.contains(key), water = ship.soaked(BlockPos.of(key), off ? 0.1 : 0.4);
                // Pocas de cada vez: cada una suelta vapor, suena y avisa a sus vecinas.
                if (water != off && wet.size() + dry.size() < 24) (water ? wet : dry).add(key);
            }
            for (long key : wet) toggle(level, ship, BlockPos.of(key), machines.get(key), true);
            for (long key : dry) toggle(level, ship, BlockPos.of(key), machines.get(key), false);
        }
        if (!hot.isEmpty()) boil(level, ship);
        roar(level, ship);
        double water = ship.sim().totalWater() / Math.max(1, ship.sim().layout.totalRoomCells());
        boolean out = ship.sunk() || ship.isPiece() || (machines.isEmpty() ? water > 0.5 : stopped.size() * 3 >= machines.size() * 2);
        dark = out ? dark + 1 : Math.max(0, Math.min(dark, 3) - 1);
        byte next = dark > 20 ? DARK : dark > 1 ? FAILING : LIT;
        if (next == FAILING && state == LIT) {
            Vector3d p = ship.somewhere(level.random);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2.5f, 0.5f);
        }
        state = next;
    }

    /** Lo que les queda por soltar a las calderas, en pasos de medio segundo. */
    private int steam;
    private boolean vented;

    /** Con el agua en la sala de maquinas se abren las valvulas: el vapor sale rugiendo por lo alto de las chimeneas, como en el Titanic aquella noche. */
    private void roar(ServerLevel level, Ship ship) {
        if (!vented && !stopped.isEmpty() && !ship.sunk() && !ship.isPiece()) {
            vented = true;
            steam = 240;
        }
        if (stopped.isEmpty() && steam == 0) vented = false;
        if (steam <= 0) return;
        steam--;
        List<Vector3d> mouths = ship.funnels();
        double left = steam / 240.0;
        for (Vector3d p : mouths) {
            if (ShipWater.isUnder(level, p.x, p.y, p.z)) continue;
            for (int k = 0; k < 2 + 5 * left; k++) level.sendParticles(ParticleTypes.CLOUD, p.x + (level.random.nextDouble() - 0.5), p.y, p.z + (level.random.nextDouble() - 0.5), 0, 0.05 * (level.random.nextDouble() - 0.5), 0.35 + 0.5 * left, 0.05 * (level.random.nextDouble() - 0.5), 1);
            if (steam % 4 == 0) level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, (float) (1.2 + 2.6 * left), 0.62f + 0.12f * level.random.nextFloat());
        }
        if (mouths.isEmpty()) steam = 0;
    }

    private void boil(ServerLevel level, Ship ship) {
        for (var it = hot.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Machines.Boiler b = (Machines.Boiler) e.getKey();
            if (!Machines.isTank(level, b.corner())) {
                it.remove();
                continue;
            }
            Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(b.corner().getX() + b.width() / 2.0, b.corner().getY() + b.height() / 2.0, b.corner().getZ() + b.width() / 2.0));
            ShipWater.puff(level, p.x, p.y, p.z, 12, b.width() * 0.6, b.height() * 0.4, b.width() * 0.6, 0.12);
            level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, 1.6f, 0.8f + 0.3f * level.random.nextFloat());
            if (level.getGameTime() < e.getValue()) continue;
            it.remove();
            burst(level, ship, b, p);
        }
    }

    /** El deposito se abre y sus planchas salen despedidas; lo de alrededor se agrieta o cae. */
    private static void burst(ServerLevel level, Ship ship, Machines.Boiler b, Vector3d p) {
        Hundimiento.LOG.info("Una caldera de {} bloques revienta a bordo de {}", b.volume(), ship.body.getUniqueId());
        ShipWater.puff(level, p.x, p.y, p.z, 160, 2, 2, 2, 0.5);
        List<BlockPos> emptied = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(b.corner(), b.corner().offset(b.width() - 1, b.height() - 1, b.width() - 1))) {
            // En una caldera enorme revienta una parte y el resto se queda en su sitio, rajado.
            if (!Machines.isTank(level, at) || b.volume() > 40 && level.random.nextInt(b.volume()) > 40) continue;
            Vector3d out = ship.body.logicalPose().transformPosition(new Vector3d(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)).sub(p);
            out.add(level.random.nextDouble() - 0.5, 0.4 + 0.5 * level.random.nextDouble(), level.random.nextDouble() - 0.5).normalize().mul(4 + 5 * level.random.nextDouble());
            emptied.addAll(Breaker.tear(ship, at.immutable(), 1, out, level.random));
        }
        Breaker.dropLoose(ship, emptied, new Vector3d(), level.random);
        Blasts.inside(level, ship, p, Math.min(5, 1.7 + 0.35 * Math.cbrt(b.volume())), false);
    }

    private void toggle(ServerLevel level, Ship ship, BlockPos pos, byte kind, boolean off) {
        long key = pos.asLong();
        if (off) {
            stopped.add(key);
            STOPPED.computeIfAbsent(level, l -> new LongOpenHashSet()).add(key);
        } else {
            stopped.remove(key);
            resume(level, key);
        }
        if (kind == BURNER) {
            // Agua fria sobre una caldera al rojo: silba, y a los pocos segundos puede reventar.
            Machines.Boiler boiler = off && Config.CALDERAS.get() ? Machines.boiler(level, pos) : null;
            if (boiler != null && level.random.nextInt(3) > 0) hot.putIfAbsent(boiler, level.getGameTime() + 60 + level.random.nextInt(120));
            Machines.burner(level, pos);
        }
        if (kind == MOTOR) Machines.motor(level, pos);
        if (!off) return;
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5));
        level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, 1, 0.9f + 0.3f * level.random.nextFloat());
        if (!ShipWater.isUnder(level, p.x, p.y, p.z)) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y, p.z, 6, 0.3, 0.3, 0.3, 0.02);
        ShipWater.puff(level, p.x, p.y, p.z, 14, 0.4, 0.4, 0.4, 0.05);
    }
}
