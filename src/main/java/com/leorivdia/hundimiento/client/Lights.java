package com.leorivdia.hundimiento.client;

import com.leorivdia.hundimiento.ship.Power;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Las luces de un barco. Los bloques no cambian: es la iluminacion del juego la que deja de contar con ellos, asi que una linterna de mar o
 * una piedra luminosa se quedan apagadas de verdad. Antes de morir parpadean; los faroles de aceite solo se apagan bajo el agua.
 */
public final class Lights {
    /** Lamparas apagadas, en coordenadas de parcela. Solo se toca y se consulta desde el hilo que dibuja. */
    private static final LongOpenHashSet DARK = new LongOpenHashSet();
    /** Copia para los hilos que montan el dibujo de los bloques: no se modifica nunca, se cambia entera. */
    private static volatile LongOpenHashSet shown = new LongOpenHashSet();
    private static volatile boolean any;
    private static boolean stale;

    private static final byte NOT = 0, ELECTRIC = 1, FLAME = 2;
    private static final Reference2ByteOpenHashMap<Block> KINDS = new Reference2ByteOpenHashMap<>();
    private static final int NEAR = 14, PER_TICK = 10;

    static {
        KINDS.defaultReturnValue((byte) -1);
    }

    /** Lo pregunta el motor de luz por cada bloque que brilla. */
    public static boolean isOut(long pos) {
        return any && net.minecraft.client.Minecraft.getInstance().isSameThread() && DARK.contains(pos);
    }

    /** Si la lampara de ese sitio esta apagada, o la de al lado: la luz de una cara se pregunta en el hueco que tiene delante. */
    public static boolean isOffAround(BlockPos pos) {
        if (!any) return false;
        LongOpenHashSet off = shown;
        if (off.contains(pos.asLong())) return true;
        for (Direction d : Direction.values()) if (off.contains(BlockPos.asLong(pos.getX() + d.getStepX(), pos.getY() + d.getStepY(), pos.getZ() + d.getStepZ()))) return true;
        return false;
    }

    public static boolean isOff(long pos) {
        return any && shown.contains(pos);
    }

    static void clear() {
        DARK.clear();
        publish();
    }

    private static void publish() {
        any = !DARK.isEmpty();
        shown = new LongOpenHashSet(DARK);
        stale = false;
    }

    private static final class Lamp {
        final BlockPos pos;
        final byte kind;
        /** Tick en el que muere, contado desde el apagon. */
        final int dies;
        double distance;

        Lamp(BlockPos pos, byte kind, int dies) {
            this.pos = pos;
            this.kind = kind;
            this.dies = dies;
        }
    }

    private final ClientShip ship;
    private final LongOpenHashSet mine = new LongOpenHashSet();
    private List<Lamp> lamps = new ArrayList<>();
    private byte state;
    private int age, nextLook, cursor;

    Lights(ClientShip ship) {
        this.ship = ship;
    }

    void set(byte power) {
        if (power == state) return;
        // Si falla y luego muere del todo, el apagon sigue su curso.
        if (state == Power.LIT || power == Power.LIT) age = power == Power.DARK ? 1000 : 0;
        state = power;
        nextLook = 0;
    }

    private static byte kind(BlockState state) {
        Block b = state.getBlock();
        byte kind = KINDS.getByte(b);
        if (kind >= 0) return kind;
        String name = BuiltInRegistries.BLOCK.getKey(b).getPath();
        if (b instanceof LanternBlock || name.equals("jack_o_lantern")) kind = FLAME;
        else if (b instanceof BaseTorchBlock || b instanceof BaseFireBlock || b instanceof CampfireBlock || b instanceof CandleBlock || b instanceof AbstractFurnaceBlock || b instanceof LiquidBlock
                || name.contains("lichen") || name.contains("vines") || name.contains("magma") || name.contains("sculk") || name.contains("amethyst") || name.contains("burner")
                || name.contains("engine") || name.contains("portal") || name.contains("mushroom") || name.contains("pickle") || name.contains("candle")) kind = NOT;
        else kind = ELECTRIC;
        KINDS.put(b, kind);
        return kind;
    }

    /** Busca las lamparas del barco. La paleta de cada seccion dice enseguida si hay alguna. */
    private void look(ClientSubLevel body, RandomSource random) {
        List<Lamp> found = new ArrayList<>();
        for (PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                if (sections[i] == null || sections[i].hasOnlyAir() || !sections[i].maybeHas(s -> s.getLightEmission() > 0)) continue;
                int x0 = chunk.getPos().getMinBlockX(), y0 = chunk.getSectionYFromSectionIndex(i) << 4, z0 = chunk.getPos().getMinBlockZ();
                for (int k = 0; k < 4096; k++) {
                    BlockState s = sections[i].getBlockState(k & 15, k >> 8, k >> 4 & 15);
                    if (s.getLightEmission() <= 0) continue;
                    byte kind = kind(s);
                    if (kind == NOT) continue;
                    BlockPos pos = new BlockPos(x0 + (k & 15), y0 + (k >> 8), z0 + (k >> 4 & 15));
                    // Unas aguantan mas que otras: se van apagando por zonas.
                    found.add(new Lamp(pos, kind, 25 + (int) (55 * (0.5 + 0.5 * Math.sin(pos.getX() * 0.13 + pos.getZ() * 0.09 + pos.getY()))) + random.nextInt(45)));
                }
            }
        }
        lamps = found;
        LongOpenHashSet still = new LongOpenHashSet();
        for (Lamp lamp : found) still.add(lamp.pos.asLong());
        for (long key : mine.toLongArray()) if (!still.contains(key)) {
            mine.remove(key);
            DARK.remove(key);
            stale = true;
        }
    }

    void tick(ClientLevel level, ClientSubLevel body, Vec3 ear) {
        flicker(level, body, ear);
        if (stale) publish();
    }

    private void flicker(ClientLevel level, ClientSubLevel body, Vec3 ear) {
        boolean watery = ship.sea > body.boundingBox().minY() || !mine.isEmpty();
        if (state == Power.LIT && !watery) return;
        age++;
        RandomSource random = level.random;
        if (--nextLook <= 0) {
            nextLook = state == Power.LIT ? 200 : 100;
            look(body, random);
        }
        if (lamps.isEmpty()) return;
        if (state == Power.LIT) {
            relight(level, body);
            return;
        }
        // Las mas cercanas parpadean; las demas mueren sin mas, unas pocas en cada tick.
        if (age < 140 && age % 10 == 1) {
            Vector3d p = new Vector3d();
            for (Lamp lamp : lamps) lamp.distance = body.logicalPose().transformPosition(p.set(lamp.pos.getX() + 0.5, lamp.pos.getY() + 0.5, lamp.pos.getZ() + 0.5)).distanceSquared(ear.x, ear.y, ear.z);
            lamps.sort((a, b) -> Double.compare(a.distance, b.distance));
        }
        int changed = 0;
        for (int k = 0; k < lamps.size() && changed < PER_TICK; k++) {
            Lamp lamp = lamps.get(k);
            boolean out = mine.contains(lamp.pos.asLong()), want = lamp.kind == FLAME ? out || k % 20 == age % 20 && ship.sim != null && ship.soaked(body, lamp.pos, 0.3) : age >= lamp.dies;
            if (lamp.kind == ELECTRIC && !want && k < NEAR && age > 4 && random.nextInt(out ? 3 : 9) == 0) {
                want = !out;
                if (want && lamp.distance < 400 && random.nextInt(3) == 0) {
                    Vector3d p = body.logicalPose().transformPosition(new Vector3d(lamp.pos.getX() + 0.5, lamp.pos.getY() + 0.5, lamp.pos.getZ() + 0.5));
                    level.playLocalSound(p.x, p.y, p.z, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.BLOCKS, 0.12f, 1.6f + random.nextFloat() * 0.3f, false);
                }
            } else if (lamp.kind == ELECTRIC && !want) {
                want = out;
            }
            if (want == out) continue;
            turn(level, lamp.pos, want);
            changed++;
        }
    }

    /** Con el barco en orden, solo se apagan los faroles que quedan bajo el agua. */
    private void relight(ClientLevel level, ClientSubLevel body) {
        int changed = 0;
        for (int k = 0; k < Math.min(60, lamps.size()) && changed < PER_TICK; k++) {
            if (cursor >= lamps.size()) cursor = 0;
            Lamp lamp = lamps.get(cursor++);
            boolean out = mine.contains(lamp.pos.asLong()), wet = ship.layout != null && ship.sim != null && ship.soaked(body, lamp.pos, out ? 0.1 : 0.4), want = lamp.kind == FLAME ? wet : wet && out;
            // Una lampara electrica aguanta un rato bajo el agua, parpadeando, y luego se funde.
            if (lamp.kind == ELECTRIC && wet && !out && level.random.nextInt(9) == 0) {
                want = true;
                Vector3d p = body.logicalPose().transformPosition(new Vector3d(lamp.pos.getX() + 0.5, lamp.pos.getY() + 0.5, lamp.pos.getZ() + 0.5));
                for (int n = 0; n < 7; n++) level.addParticle(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, level.random.nextGaussian() * 0.25, level.random.nextGaussian() * 0.25, level.random.nextGaussian() * 0.25);
                level.playLocalSound(p.x, p.y, p.z, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.BLOCKS, 0.4f, 1.3f, false);
            }
            if (want == out) continue;
            turn(level, lamp.pos, want);
            changed++;
        }
    }

    private void turn(ClientLevel level, BlockPos pos, boolean out) {
        long key = pos.asLong();
        if (out) {
            mine.add(key);
            DARK.add(key);
        } else {
            mine.remove(key);
            DARK.remove(key);
        }
        any = !DARK.isEmpty();
        stale = true;
        level.getLightEngine().checkBlock(pos);
    }

    void close() {
        for (long key : mine) DARK.remove(key);
        mine.clear();
        publish();
    }
}
