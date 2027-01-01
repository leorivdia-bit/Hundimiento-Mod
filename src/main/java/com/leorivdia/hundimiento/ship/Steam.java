package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.ShipWater;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.helm.BoilerBlock;
import com.leorivdia.hundimiento.helm.EngineBlock;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * El vapor de un barco. Todas las calderas dan al mismo colector. La presion sube con lo que hierven y baja con lo que gastan las maquinas: si se para el barco
 * con los fuegos vivos, a los quince kilos salta la valvula de seguridad y el vapor sale rugiendo por las chimeneas.
 *
 * Cuantas calderas hacen falta sale del Titanic, que llevaba veintinueve para doscientos sesenta y nueve metros: la potencia crece con el cubo de la velocidad y
 * con el tamano del casco. Con menos, el barco anda mas despacio, pero anda.
 */
public final class Steam {
    /** Presion de trabajo, la que abre la valvula y la que revienta una caldera, en kilos. */
    private static final double LIFTS = 15, SHUTS = 14, BURSTS = 24;
    /** Segundos de vapor que guarda cada caldera, y calderas que admite cada maquina. */
    private static final double STORE = 45, EACH = 10;

    private final Ship ship;
    final LongOpenHashSet boilers = new LongOpenHashSet(), engines = new LongOpenHashSet(), coal = new LongOpenHashSet();
    /** Las que van a estallar detras de otra. */
    private final Long2LongOpenHashMap fuses = new Long2LongOpenHashMap();
    private double pressure, limit, water = 1, fuel, made;
    private boolean blowing;
    private int dryBoilers, dryEngines, warned;
    private boolean low, red;

    Steam(Ship ship, CompoundTag data) {
        this.ship = ship;
        pressure = data.getDouble("vapor");
    }

    void save(CompoundTag data) {
        if (pressure > 0.05) data.putDouble("vapor", pressure);
    }

    void track(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        if (state.getBlock() instanceof BoilerBlock) boilers.add(key);
        else boilers.remove(key);
        if (state.getBlock() instanceof EngineBlock) engines.add(key);
        else engines.remove(key);
        if (state.is(Blocks.COAL_BLOCK)) coal.add(key);
        else coal.remove(key);
    }

    /** Calderas que pide un casco de esa eslora para ir a toda maquina. */
    static double needs(double length) {
        return Math.max(1, Math.pow(length / 28.5, 1.5));
    }

    /** Hasta que parte de la velocidad maxima da el vapor que hay ahora, de 0 a 1. */
    double limit() {
        return limit;
    }

    double pressure() {
        return pressure;
    }

    /** La que tiene menos agua, de 0 a 1. */
    double water() {
        return water;
    }

    /** Minutos de carbon que quedan a este paso. */
    double minutes() {
        return fuel;
    }

    /** 1 sin calderas, 2 sin maquina, 4 sin agua, 8 presion peligrosa, 16 valvula abierta, 32 sin carbon. */
    int trouble() {
        return (boilers.isEmpty() ? 1 : 0) | (engines.isEmpty() ? 2 : 0) | (low ? 4 : 0) | (pressure > 17 ? 8 : 0) | (blowing ? 16 : 0) | (!boilers.isEmpty() && fuel <= 0 ? 32 : 0);
    }

    /** Un tick. using es la parte de la velocidad maxima a la que van ahora las maquinas; free, si hay un motor que no necesita vapor. */
    void tick(ServerLevel level, long now, double using, boolean free) {
        if (!fuses.isEmpty()) follow(level, now);
        if (now % 1200 == 77) smoulder(level);
        double need = needs(ship.hull());
        if (boilers.isEmpty()) {
            pressure = Math.max(0, pressure - 0.05);
            limit = free ? 1 : 0;
            blowing = false;
            return;
        }
        List<BoilerBlock.Boiler> all = new ArrayList<>();
        for (long key : boilers.toLongArray()) if (level.getBlockEntity(BlockPos.of(key)) instanceof BoilerBlock.Boiler b) all.add(b);
        if (all.isEmpty()) return;
        double dt = 0.05, draught = ship.funnels().isEmpty() ? 0.55 : 1, load = need * using * using * using;
        made = 0;
        dryBoilers = 0;
        double least = 1, left = 0, burn = 0;
        low = red = false;
        // Con la presion alta y poca marcha, los fogoneros cubren los fuegos; pero un fuego no se apaga en el acto.
        boolean bank = pressure > SHUTS && load < 0.7 * all.size();
        for (BoilerBlock.Boiler b : all) {
            BlockPos pos = b.getBlockPos();
            if ((now + pos.asLong()) % 5 == 0 && ship.soaked(pos, 0.35)) {
                if (douse(level, b)) return;
                continue;
            }
            dryBoilers++;
            boolean fed = b.fuel > 0 && (b.heat > 0.05 || b.water > 100);
            double goal = !fed ? 0 : bank ? 0.3 : 1;
            b.heat += (goal - b.heat) * dt / (goal > b.heat ? 30 : 45);
            if (b.heat < 0.01) b.heat = 0;
            b.fuel = Math.max(0, b.fuel - 2 * b.heat);
            double steam = b.water > 1 ? b.heat * draught : 0;
            made += steam;
            b.water = Math.max(0, b.water - steam * (blowing ? 0.16 : 0.018));
            // Sin agua que la enfrie, la chapa de encima del fuego se pone al rojo.
            b.glow = Math.max(0, Math.min(1.01, b.glow + (b.water < 60 && b.heat > 0.3 ? dt / 75 * b.heat : -dt / 30)));
            if (b.glow > 0.25) {
                red = true;
                if (now % 40 == Math.floorMod(pos.asLong(), 40)) glowing(level, b);
            }
            if (b.glow > 1) {
                burst(level, pos, "sin agua");
                return;
            }
            least = Math.min(least, b.water / BoilerBlock.Boiler.TANK);
            left += b.fuel;
            burn += 2 * Math.max(0.3, b.heat);
            boolean lit = b.heat > 0.15;
            if (now % 20 == 0) {
                b.setChanged();
                BlockState state = level.getBlockState(pos);
                if (state.getBlock() instanceof BoilerBlock && state.getValue(BoilerBlock.LIT) != lit) level.setBlock(pos, state.setValue(BoilerBlock.LIT, lit), Block.UPDATE_CLIENTS);
            }
        }
        water = least;
        fuel = left / Math.max(1, burn) / 1200;
        low = least < 0.15;

        double store = STORE * all.size() / LIFTS, relief = blowing ? 1.5 * made + 0.25 * all.size() : 0;
        pressure = Math.max(0, pressure + (made - load - relief - 0.004 * pressure * all.size() / LIFTS) * dt / store);
        boolean stuck = false;
        for (BoilerBlock.Boiler b : all) stuck |= b.jammed;
        if (!blowing && pressure > LIFTS && !stuck) {
            // Muy de tarde en tarde la valvula, con la cal y el oxido, se queda pegada justo cuando tenia que abrirse.
            if (level.random.nextDouble() < 0.004 * Config.AVERIAS.get()) {
                all.get(level.random.nextInt(all.size())).jammed = true;
                Hundimiento.LOG.info("A {} se le ha atascado la valvula de seguridad", ship.body.getUniqueId());
            } else blowing = true;
        }
        if (blowing && pressure < SHUTS) blowing = false;
        if (blowing) blow(level, now);
        if (pressure > 16.5) strain(level, now, all);

        dryEngines = 0;
        for (long key : engines) if (!ship.soaked(BlockPos.of(key), 0.5)) dryEngines++;
        double flow = Math.min(EACH * dryEngines, 1.7 * dryBoilers) * Math.max(0, Math.min(1, (pressure - 1) / 11));
        limit = free ? 1 : Math.min(1, Math.cbrt(flow / need));
    }

    private Vector3d world(BlockPos pos) {
        return ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    /** El vapor que suelta la valvula, por lo alto de las chimeneas. */
    private void blow(ServerLevel level, long now) {
        List<Vector3d> mouths = ship.funnels();
        if (mouths.isEmpty()) for (long key : boilers) if (mouths.size() < 2) mouths.add(world(BlockPos.of(key)).add(0, 0.7, 0));
        for (Vector3d p : mouths) {
            if (ShipWater.isUnder(level, p.x, p.y, p.z)) continue;
            if (now % 2 == 0) for (int k = 0; k < 3; k++) level.sendParticles(ParticleTypes.CLOUD, p.x + (level.random.nextDouble() - 0.5), p.y, p.z + (level.random.nextDouble() - 0.5), 0, 0.05 * (level.random.nextDouble() - 0.5), 0.6, 0.05 * (level.random.nextDouble() - 0.5), 1);
            if (now % 24 == 0) level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, 2.6f, 0.62f + 0.12f * level.random.nextFloat());
        }
    }

    /** La valvula no abre y la presion sigue subiendo: silba por las juntas, gime la chapa y al final revienta. */
    private void strain(ServerLevel level, long now, List<BoilerBlock.Boiler> all) {
        BoilerBlock.Boiler worst = all.getFirst();
        for (BoilerBlock.Boiler b : all) if (b.jammed) worst = b;
        Vector3d p = world(worst.getBlockPos());
        double danger = Math.min(1, (pressure - 16) / (BURSTS - 16));
        if (now % (long) (50 - 34 * danger) == 0) {
            level.playSound(null, p.x, p.y, p.z, Sounds.WHISTLE, SoundSource.BLOCKS, (float) (0.8 + 1.6 * danger), (float) (0.9 + 0.7 * danger));
            for (int k = 0; k < 4 + 8 * danger; k++) level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + 0.4, p.z, 0, level.random.nextDouble() - 0.5, 0.4, level.random.nextDouble() - 0.5, 0.25);
        }
        if (now % 47 == 0 && danger > 0.35) level.playSound(null, p.x, p.y, p.z, Sounds.GROAN, SoundSource.BLOCKS, 1.6f, 1.2f);
        if (now - warned > 200 && danger > 0.2) {
            warned = (int) now;
            ship.shout("hundimiento.caldera.peligro_presion");
        }
        if (pressure > BURSTS + 2 * (Math.floorMod(worst.getBlockPos().asLong(), 7) / 6.0 - 0.5)) burst(level, worst.getBlockPos(), "demasiada presion");
    }

    private void glowing(ServerLevel level, BoilerBlock.Boiler b) {
        Vector3d p = world(b.getBlockPos());
        level.playSound(null, p.x, p.y, p.z, b.glow > 0.6 ? Sounds.GROAN : Sounds.STEAM, SoundSource.BLOCKS, (float) (0.6 + b.glow), (float) (1.3 - 0.4 * b.glow));
        level.sendParticles(ParticleTypes.LAVA, p.x, p.y + 0.5, p.z, (int) (1 + 4 * b.glow), 0.4, 0.1, 0.4, 0);
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y + 0.6, p.z, (int) (4 + 12 * b.glow), 0.4, 0.2, 0.4, 0.01);
        if (level.getGameTime() - warned > 200) {
            warned = (int) level.getGameTime();
            ship.shout("hundimiento.caldera.peligro_agua");
        }
    }

    /** El mar llega a una caldera. Tibia, se apaga con una nube de vapor; al rojo o a toda presion, una de cada tres no aguanta el frio de golpe. */
    private boolean douse(ServerLevel level, BoilerBlock.Boiler b) {
        if (b.heat <= 0) return false;
        BlockPos pos = b.getBlockPos();
        Vector3d p = world(pos);
        if (Config.CALDERAS.get() && b.heat > 0.5 && pressure > 6 && level.random.nextInt(3) == 0) {
            burst(level, pos, "agua fria");
            return true;
        }
        ShipWater.puff(level, p.x, p.y + 0.5, p.z, 40, 0.8, 0.6, 0.8, 0.15);
        level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, 1.8f, 0.7f + 0.2f * level.random.nextFloat());
        b.heat = b.glow = 0;
        b.jammed = false;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof BoilerBlock) level.setBlock(pos, state.setValue(BoilerBlock.LIT, false), Block.UPDATE_CLIENTS);
        return false;
    }

    /**
     * Revienta. El agua que habia a doscientos grados se hace vapor en un instante: la fuerza sale de cuanta agua y cuanta presion llevaba. Las planchas salen
     * despedidas, el carbon encendido se reparte y las calderas de al lado pueden ir detras.
     */
    private void burst(ServerLevel level, BlockPos pos, String why) {
        if (!(level.getBlockEntity(pos) instanceof BoilerBlock.Boiler b)) return;
        double energy = Math.max(0.25, pressure / LIFTS) * (0.35 + b.water / BoilerBlock.Boiler.TANK), power = Math.min(6.5, 2.3 + 1.5 * Math.cbrt(energy));
        boolean fire = b.fuel > 1600 && !ship.soaked(pos, 0.3);
        Vector3d p = world(pos);
        Hundimiento.LOG.info("Una caldera de {} revienta por {}: {} kilos, {} litros, fuerza {}", ship.body.getUniqueId(), why, Math.round(10 * pressure) / 10.0, Math.round(b.water), Math.round(10 * power) / 10.0);
        boilers.remove(pos.asLong());
        pressure *= Math.max(0, 1 - 1.5 / (boilers.size() + 1.0));
        blowing = false;
        Vector3d out = new Vector3d(level.random.nextDouble() - 0.5, 0.8, level.random.nextDouble() - 0.5).normalize().mul(9);
        Breaker.dropLoose(ship, new ArrayList<>(Breaker.tear(ship, pos, 3, out, level.random)), new Vector3d(), level.random);
        ShipWater.puff(level, p.x, p.y, p.z, 220, 2.5, 2, 2.5, 0.6);
        level.playSound(null, p.x, p.y, p.z, Sounds.BOOM, SoundSource.BLOCKS, 6, 1.1f);
        level.playSound(null, p.x, p.y, p.z, Sounds.STEAM, SoundSource.BLOCKS, 3, 0.55f);
        for (long key : boilers) {
            BlockPos next = BlockPos.of(key);
            if (next.distSqr(pos) < 12 && level.random.nextDouble() < 0.3) fuses.put(key, level.getGameTime() + 3 + level.random.nextInt(10));
        }
        if (fire) embers(level, pos, 5);
        Blasts.inside(level, ship, p, power, false);
    }

    /** Ascuas repartidas alrededor, donde haya suelo. */
    private void embers(ServerLevel level, BlockPos pos, int many) {
        for (int k = 0; k < 12 * many && many > 0; k++) {
            BlockPos at = pos.offset(level.random.nextInt(7) - 3, level.random.nextInt(4) - 1, level.random.nextInt(7) - 3);
            if (!level.getBlockState(at).isAir() || level.getBlockState(at.below()).isAir() || ship.soaked(at, 0.1)) continue;
            level.setBlock(at, BaseFireBlock.getState(level, at), Block.UPDATE_ALL);
            many--;
        }
    }

    private void follow(ServerLevel level, long now) {
        for (var e : fuses.long2LongEntrySet()) {
            if (now < e.getLongValue()) continue;
            BlockPos pos = BlockPos.of(e.getLongKey());
            fuses.remove(e.getLongKey());
            if (level.getBlockState(pos).is(Blocks.COAL_BLOCK)) dust(level, pos);
            else burst(level, pos, "la de al lado");
            return;
        }
    }

    // ---------------------------------------------------------------- las carboneras

    /** Algo ha golpeado o estallado cerca: el polvo de una carbonera seca se levanta, y a veces una chispa lo prende. Es una de las explicaciones de la segunda explosion del Lusitania. */
    void shaken(ServerLevel level, Vector3d at, double power) {
        if (Config.AVERIAS.get() <= 0) return;
        for (long key : boilers) if (!fuses.containsKey(key) && at.distance(BlockPos.getX(key) + 0.5, BlockPos.getY(key) + 0.5, BlockPos.getZ(key) + 0.5) < 0.6 * power && pressure > 5) fuses.put(key, level.getGameTime() + 2 + level.random.nextInt(8));
        if (coal.size() < 6) return;
        for (long key : coal) {
            BlockPos pos = BlockPos.of(key);
            if (at.distance(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > power + 1) continue;
            if (!ship.soaked(pos, 0.5) && level.random.nextDouble() < Math.min(0.9, 0.15 * Config.AVERIAS.get())) fuses.put(key, level.getGameTime() + 12 + level.random.nextInt(30));
            return;
        }
    }

    private void dust(ServerLevel level, BlockPos pos) {
        Vector3d p = world(pos);
        Hundimiento.LOG.info("El polvo de una carbonera de {} se prende", ship.body.getUniqueId());
        level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 160, 2, 1.5, 2, 0.15);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 120, 2.5, 2, 2.5, 0.05);
        embers(level, pos, 6);
        Blasts.inside(level, ship, p, Math.min(5.5, 2.2 + 0.8 * Math.cbrt(coal.size())), false);
    }

    /** El carbon amontonado se calienta solo por dentro. Al Titanic le paso; tardaron diez dias en apagarlo. */
    private void smoulder(ServerLevel level) {
        if (coal.size() < 12 || level.random.nextDouble() > 0.0006 * Config.AVERIAS.get() * Math.min(6, coal.size() / 12.0)) return;
        long[] all = coal.toLongArray();
        BlockPos pos = BlockPos.of(all[level.random.nextInt(all.length)]);
        if (ship.soaked(pos, 0.1)) return;
        for (Direction d : Direction.values()) {
            BlockPos at = pos.relative(d);
            if (!level.getBlockState(at).isAir() || !BaseFireBlock.canBePlacedAt(level, at, d)) continue;
            level.setBlock(at, BaseFireBlock.getState(level, at), Block.UPDATE_ALL);
            ship.shout("hundimiento.carbonera.arde");
            Hundimiento.LOG.info("La carbonera de {} se ha prendido sola", ship.body.getUniqueId());
            return;
        }
    }

    // ---------------------------------------------------------------- lo que se toca a mano

    private static Ship at(ServerLevel level, BlockPos pos) {
        return ShipManager.at(level, pos);
    }

    public static double pressure(ServerLevel level, BlockPos pos) {
        Ship ship = at(level, pos);
        return ship == null ? 0 : ship.helm.steam.pressure;
    }

    /** Un golpe a la valvula atascada: a veces se suelta. */
    public static boolean free(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof BoilerBlock.Boiler b) || !b.jammed || level.random.nextInt(3) > 0) return false;
        b.jammed = false;
        b.setChanged();
        return true;
    }

    /** Agua fria sobre la chapa al rojo. */
    public static void shock(ServerLevel level, BlockPos pos) {
        Ship ship = at(level, pos);
        if (ship != null) {
            ship.helm.steam.pressure = Math.max(ship.helm.steam.pressure, 12);
            ship.helm.steam.burst(level, pos, "agua sobre la chapa al rojo");
        }
    }

    /** Cuanto da de si la maquina, a quien pregunte. */
    public static void explain(ServerLevel level, BlockPos pos, Player player) {
        Ship ship = at(level, pos);
        if (ship == null || ship.sim() == null) {
            player.displayClientMessage(Component.translatable("hundimiento.maquina.sin_barco"), true);
            return;
        }
        Steam s = ship.helm.steam;
        int need = (int) Math.ceil(needs(ship.hull()) - 0.3), machines = (int) Math.ceil(need / EACH);
        player.displayClientMessage(Component.translatable("hundimiento.maquina.estado", s.boilers.size(), need, s.engines.size(), machines, String.format(java.util.Locale.ROOT, "%.1f", s.pressure)), true);
    }
}
