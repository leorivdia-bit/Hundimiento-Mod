package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.IItemHandler;
import org.joml.Vector3d;

/**
 * La polvora a bordo. Un barril o un cofre con polvora, TNT o cohetes que pasa unos segundos entre las llamas, o al que le estalla algo al lado,
 * revienta con todo lo que lleva dentro y puede partir el barco: asi volaron el Hood y el Arizona. Mojada ya no prende: por eso los
 * barcos de guerra podian inundar sus panoles.
 */
final class Magazine {
    /** Con menos que esto solo hace un fogonazo que ni se nota. */
    private static final int LEAST = 16;
    /** Segundos que aguanta entre las llamas. */
    private static final int COOK = 11;

    /** Barriles con explosivos y cuanto llevan, en unidades de polvora. Se vuelven a mirar cada pocos segundos, y solo si hay fuego. */
    private final Long2IntOpenHashMap kegs = new Long2IntOpenHashMap(), heat = new Long2IntOpenHashMap();
    /** Los que van a estallar por una explosion cercana, y en que tick. */
    private final Long2LongOpenHashMap fuses = new Long2LongOpenHashMap();
    private long nextLook;
    private int blown;

    int blown() {
        return blown;
    }

    boolean lit() {
        return !fuses.isEmpty();
    }

    /** Una vez por segundo. */
    void tick(ServerLevel level, Ship ship, Smoke smoke) {
        if (!Config.POLVORA.get() || !smoke.burning()) {
            if (!heat.isEmpty()) heat.clear();
            return;
        }
        long now = level.getGameTime();
        if (now >= nextLook) {
            nextLook = now + 100;
            look(level, ship);
        }
        for (long key : kegs.keySet().toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            if (!smoke.near(pos) || ship.soaked(pos, 0.5)) {
                if (heat.get(key) > 1) heat.addTo(key, -1);
                else heat.remove(key);
                continue;
            }
            int seconds = heat.addTo(key, 1) + 1;
            Vector3d p = world(ship, pos);
            if (seconds == 2) warn(level, ship);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.5, p.z, 3 + seconds, 0.3, 0.3, 0.3, 0.03);
            level.sendParticles(ParticleTypes.FLAME, p.x, p.y + 0.5, p.z, seconds, 0.35, 0.3, 0.35, 0.02);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f + 0.06f * seconds, 0.7f + 0.05f * seconds);
            if (seconds < COOK + (key ^ key >>> 20) % 5) continue;
            explode(level, ship, pos);
            return;
        }
    }

    /** En cada tick mientras haya alguno a punto de seguir a otra explosion. */
    void follow(ServerLevel level, Ship ship) {
        long now = level.getGameTime();
        for (var e : fuses.long2LongEntrySet()) {
            if (now < e.getLongValue()) continue;
            BlockPos pos = BlockPos.of(e.getLongKey());
            fuses.remove(e.getLongKey());
            explode(level, ship, pos);
            return;
        }
    }

    /** Algo ha estallado cerca: la polvora que alcance va detras. at esta en la parcela del barco. */
    void shock(ServerLevel level, Ship ship, Vector3d at, double power) {
        if (!Config.POLVORA.get()) return;
        look(level, ship);
        for (long key : kegs.keySet().toLongArray()) {
            BlockPos pos = BlockPos.of(key);
            if (fuses.containsKey(key) || at.distance(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 0.9 * power || ship.soaked(pos, 0.5)) continue;
            fuses.put(key, level.getGameTime() + 3 + level.random.nextInt(9));
        }
    }

    private void look(ServerLevel level, Ship ship) {
        kegs.clear();
        for (PlotChunkHolder holder : ship.body.getPlot().getLoadedChunks()) for (BlockEntity be : holder.getChunk().getBlockEntities().values()) {
            int powder = powder(level, be.getBlockPos(), false);
            if (powder >= LEAST) kegs.put(be.getBlockPos().asLong(), powder);
        }
    }

    /** Cuenta los explosivos que guarda un bloque y, si se pide, los gasta. */
    private static int powder(ServerLevel level, BlockPos pos, boolean spend) {
        IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        if (items == null) return 0;
        int total = 0;
        for (int k = 0; k < Math.min(400, items.getSlots()); k++) {
            ItemStack stack = items.getStackInSlot(k);
            int each = stack.isEmpty() ? 0 : strength(stack);
            if (each == 0) continue;
            total += each * stack.getCount();
            if (spend) items.extractItem(k, stack.getCount(), false);
        }
        return total;
    }

    private static int strength(ItemStack stack) {
        if (stack.is(Tags.Items.GUNPOWDERS) || stack.is(Items.FIREWORK_ROCKET) || stack.is(Items.FIREWORK_STAR) || stack.is(Items.FIRE_CHARGE)) return 1;
        if (stack.is(Items.TNT) || stack.is(Items.TNT_MINECART)) return 5;
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return name.contains("powder_charge") || name.contains("propellant") || name.contains("dynamite") || name.contains("explosive") ? 4 : 0;
    }

    private static Vector3d world(Ship ship, BlockPos pos) {
        return ship.body.logicalPose().transformPosition(new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    private static void warn(ServerLevel level, Ship ship) {
        BoundingBox3dc box = ship.body.boundingBox();
        for (ServerPlayer player : level.players()) {
            if (player.getX() < box.minX() - 12 || player.getX() > box.maxX() + 12 || player.getY() < box.minY() - 12 || player.getY() > box.maxY() + 12
                    || player.getZ() < box.minZ() - 12 || player.getZ() > box.maxZ() + 12) continue;
            player.displayClientMessage(Component.translatable("hundimiento.polvora"), true);
        }
    }

    private void explode(ServerLevel level, Ship ship, BlockPos pos) {
        int units = 0;
        // Lo que este amontonado al lado va con ello.
        for (long key : kegs.keySet().toLongArray()) {
            BlockPos near = BlockPos.of(key);
            if (near.distSqr(pos) > 16) continue;
            if (!ship.soaked(near, 0.5)) units += powder(level, near, true);
            kegs.remove(key);
            heat.remove(key);
            fuses.remove(key);
        }
        if (units < LEAST) return;
        blown++;
        double power = Math.min(8, 2.2 + 1.05 * Math.cbrt(units));
        Vector3d p = world(ship, pos);
        Hundimiento.LOG.info("Estalla la polvora a bordo de {}: {} unidades, potencia {}", ship.body.getUniqueId(), units, Math.round(power * 10) / 10.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y + 2, p.z, 160, 2, 4, 2, 0.08);
        level.sendParticles(ParticleTypes.FLAME, p.x, p.y + 1, p.z, 120, 1.5, 2.5, 1.5, 0.2);
        level.sendParticles(ParticleTypes.LAVA, p.x, p.y + 1, p.z, 50, 1.5, 1, 1.5, 0);
        Blasts.inside(level, ship, p, power, true);
    }
}
