package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.net.FlotsamPayload;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Lo que pasa alrededor de un barco que se va a pique y del pecio que queda: arrastra hacia abajo lo que flota encima, durante meses va soltando gotas de
 * aceite, la corriente le amontona arena por un lado y los peces lo hacen su casa.
 */
final class Aftermath {
    /** Hacia donde va la corriente del fondo. Igual en todo el mundo, como en un mar de verdad mas o menos lo es en cada zona. */
    private static final double FLOW = 0.7;
    private static final int PEARLS = 72_000 * 4;

    private final Ship ship;
    /** Ticks que lleva posado, y arena que la corriente ha dejado en cada columna. */
    private long lying;
    private final Long2FloatOpenHashMap drifted = new Long2FloatOpenHashMap();
    private int nextPearl = 600;

    private final Decay decay;
    private final Collapse collapse;

    Aftermath(Ship ship) {
        this.ship = ship;
        decay = new Decay(ship);
        collapse = new Collapse(ship);
    }

    void save(CompoundTag data) {
        if (lying > 0) data.putLong("posado", lying);
        if (collapse.done() > 0) data.putInt("derrumbes", collapse.done());
        if (drifted.isEmpty()) return;
        long[] at = drifted.keySet().toLongArray();
        int[] how = new int[at.length];
        for (int i = 0; i < at.length; i++) how[i] = Math.round(drifted.get(at[i]) * 100);
        data.putLongArray("arrastre", at);
        data.putIntArray("arrastre_alto", how);
    }

    void load(CompoundTag data) {
        lying = data.getLong("posado");
        collapse.resume(data.getInt("derrumbes"));
        long[] at = data.getLongArray("arrastre");
        int[] how = data.getIntArray("arrastre_alto");
        for (int i = 0; i < Math.min(at.length, how.length); i++) drifted.put(at[i], how[i] / 100f);
    }

    void tick(ServerLevel level, long now, double fall) {
        if (!ship.isResting()) {
            if (now % 2 == 0 && fall > 0.6) drag(level);
            if (now % 10 == 0 && fall > 0.3) seethe(level, 1);
            if (now % 2 == 0 && (fall > 0 || ship.flooding())) floatOff(level);
            return;
        }
        if (!ship.sunk()) return;
        lying++;
        decay.tick(level, now);
        collapse.tick(level, now);
        // Todavia un rato le va saliendo el aire que le quedaba en los rincones.
        if (lying < 3600 && lying % (30 + lying / 40) == 0) seethe(level, 1 - lying / 3600.0);
        if (lying % 20 != 0) return;
        BoundingBox3dc box = ship.body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, y = (box.minY() + box.maxY()) / 2, z = (box.minZ() + box.maxZ()) / 2, near = Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 2 + 60;
        boolean seen = false;
        for (ServerPlayer p : level.players()) seen |= p.distanceToSqr(x, y, z) < near * near;
        if (!seen) return;
        if (lying % 200 == 0) fish(level, box);
        if (Config.VIDA.get() > 0 && ship.isMired() && lying > 1200) {
            for (int k = 0; k < 10; k++) sand(level, box);
        }
        pearls(level, box);
    }

    // ---------------------------------------------------------------- mientras se hunde

    /**
     * Donde ha desaparecido el barco el mar sigue hirviendo: todo el aire que lleva dentro sale a borbotones, se abre al subir y rompe la superficie en una
     * mancha blanca, mas ancha y mas floja cuanto mas hondo esta el casco.
     */
    private void seethe(ServerLevel level, double left) {
        if (!Config.RESTOS.get() || ship.sim() == null) return;
        BoundingBox3dc box = ship.body.boundingBox();
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, top = ship.seaOver(x, z), over = top - box.maxY();
        if (top <= SeaMap.DRY / 2 || over < -3 || over > 260) return;
        RandomSource random = level.random;
        double wx = box.maxX() - box.minX(), wz = box.maxZ() - box.minZ(), size = Math.sqrt(wx * wz), air = Math.min(1, 0.62 + 2.5 * ship.trapped()) * left * Math.exp(-Math.max(0, over) / 110);
        if (size < 5 || air < 0.05) return;
        int patches = over < 25 ? 2 : 1;
        for (int k = 0; k < patches; k++) {
            float radius = (float) Math.min(26, (0.16 + 0.12 * random.nextDouble()) * size + 0.12 * Math.max(0, over));
            PacketDistributor.sendToPlayersNear(level, null, x, top, z, 256, new com.leorivdia.hundimiento.net.SeaPayload(false, x + (random.nextDouble() - 0.5) * 0.75 * wx, box.maxY(), z + (random.nextDouble() - 0.5) * 0.75 * wz, top, radius, (float) air, 70 + random.nextInt(50)));
        }
    }

    /**
     * Los botes que nadie ha arriado no se van con el barco: cuando la cubierta queda bajo el agua, flotan solos y salen a la superficie, como los plegables del
     * Titanic. Solo se quedan los que tienen un techo encima.
     */
    private void floatOff(ServerLevel level) {
        BoundingBox3dc box = ship.body.boundingBox();
        for (net.minecraft.world.entity.vehicle.Boat boat : level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.Boat.class, new AABB(box.minX() - 2, box.minY() - 1, box.minZ() - 2, box.maxX() + 2, box.maxY() + 40, box.maxZ() + 2))) {
            double over = ship.seaOver(boat.getX(), boat.getZ()) - boat.getY();
            if (over < 0.5 || over > 200 || !boat.isInWater()) continue;
            boolean roof = false;
            for (double y = boat.getY() + 1; y < box.maxY() + 1 && !roof; y += 0.9) roof = ship.occupies(boat.getX(), y, boat.getZ());
            if (roof) continue;
            Vec3 v = boat.getDeltaMovement();
            boat.setDeltaMovement(v.x, Math.max(v.y, Math.min(0.5, 0.1 + 0.12 * over)), v.z);
            boat.hasImpulse = true;
        }
    }

    /** Al irse a pique arrastra consigo el agua que tiene encima, y con ella a quien este nadando o en un bote. */
    private void drag(ServerLevel level) {
        BoundingBox3dc box = ship.body.boundingBox();
        double down = -ship.motion().y();
        if (down < 0.8) return;
        double x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2, top = ship.seaOver(x, z), over = top - box.maxY();
        // Solo mientras lo que se hunde anda cerca de la superficie.
        if (over < -2 || over > 14) return;
        double pull = Math.min(0.075, 0.018 * down) * (1 - Math.max(0, over) / 14), wx = (box.maxX() - box.minX()) / 2 + 3, wz = (box.maxZ() - box.minZ()) / 2 + 3;
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(x - wx, box.maxY() - 3, z - wz, x + wx, top + 0.6, z + wz))) {
            if (e.isSpectator() || e instanceof net.minecraft.world.entity.vehicle.Boat || !e.isInWater() || e instanceof ServerPlayer p && p.getAbilities().flying || ship.occupies(e.getX(), e.getY(), e.getZ())) continue;
            double dx = x - e.getX(), dz = z - e.getZ(), part = 1 - Math.max(Math.abs(dx) / wx, Math.abs(dz) / wz);
            if (part <= 0) continue;
            double in = 0.25 * pull / Math.max(1, Math.hypot(dx, dz));
            e.push(dx * in, -pull * Math.min(1, 2 * part), dz * in);
            if (e instanceof ServerPlayer && level.getGameTime() % 4 == 0) e.hurtMarked = true;
        }
    }

    // ---------------------------------------------------------------- el pecio

    /** Gotas de aceite que suben y se abren en la superficie, como las que todavia suelta el Arizona. */
    private void pearls(ServerLevel level, BoundingBox3dc box) {
        if (!Config.RESTOS.get() || !ship.oily() || lying > PEARLS || (nextPearl -= 20) > 0) return;
        RandomSource random = level.random;
        nextPearl = 900 + random.nextInt(1500);
        double x = box.minX() + (box.maxX() - box.minX()) * random.nextDouble(), z = box.minZ() + (box.maxZ() - box.minZ()) * random.nextDouble(), top = ship.seaOver(x, z);
        if (top <= SeaMap.DRY / 2) return;
        float left = 1 - lying / (float) PEARLS;
        PacketDistributor.sendToPlayersNear(level, null, x, top, z, 160, new FlotsamPayload(x, top, z, 0.8f + 2 * left * random.nextFloat(), true, 0, new int[0], 0, random.nextLong()));
    }

    /** Un pecio es un arrecife: donde no hay nada mas en kilometros, ahi estan los peces. */
    private void fish(ServerLevel level, BoundingBox3dc box) {
        double size = Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ());
        if (Config.VIDA.get() <= 0 || size < 12 || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING)) return;
        AABB around = new AABB(box.minX() - 10, box.minY() - 4, box.minZ() - 10, box.maxX() + 10, box.maxY() + 10, box.maxZ() + 10);
        int want = (int) Math.min(14, 3 + size / 10), here = level.getEntitiesOfClass(AbstractFish.class, around).size();
        if (here >= want) return;
        RandomSource random = level.random;
        for (int k = 0; k < 30; k++) {
            BlockPos at = BlockPos.containing(around.minX + (around.maxX - around.minX) * random.nextDouble(), around.minY + (around.maxY - around.minY) * random.nextDouble(), around.minZ + (around.maxZ - around.minZ) * random.nextDouble());
            if (!level.isLoaded(at) || !level.getFluidState(at).is(FluidTags.WATER) || !level.getFluidState(at.above()).is(FluidTags.WATER) || ship.occupies(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)) continue;
            // Que no aparezcan delante de las narices de nadie.
            if (level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 10, false) != null) continue;
            double depth = ship.seaOver(at.getX(), at.getZ()) - at.getY();
            boolean warm = level.getBiome(at).value().getBaseTemperature() >= 0.5f && depth < 45;
            EntityType<? extends AbstractFish> kind = warm ? random.nextInt(8) == 0 ? EntityType.PUFFERFISH : EntityType.TROPICAL_FISH : random.nextInt(3) == 0 ? EntityType.SALMON : EntityType.COD;
            int shoal = Math.min(want - here, 2 + random.nextInt(4));
            for (int i = 0; i < shoal; i++) kind.spawn(level, at.offset(random.nextInt(3) - 1, random.nextInt(2), random.nextInt(3) - 1), MobSpawnType.NATURAL);
            return;
        }
    }

    /** La corriente choca con el casco y suelta alli la arena que lleva: se amontona por un lado, mas cuanto mas cerca, y nunca llega muy arriba. */
    private void sand(ServerLevel level, BoundingBox3dc box) {
        RandomSource random = level.random;
        double fx = Math.cos(FLOW), fz = Math.sin(FLOW);
        int x = (int) Math.floor(box.minX() - 7 + (box.maxX() - box.minX() + 14) * random.nextDouble()), z = (int) Math.floor(box.minZ() - 7 + (box.maxZ() - box.minZ() + 14) * random.nextDouble());
        if (!level.isLoaded(new BlockPos(x, 0, z))) return;
        SeaFloor floor = SeaFloor.of(level);
        floor.from(ship, box.maxY() + 2);
        double y = floor.silt.top(x, z);
        if (Double.isNaN(y) || y < box.minY() - 6 || y > box.maxY() || ship.occupies(x + 0.5, y + 0.6, z + 0.5)) return;
        int reach = 0;
        for (int k = 1; k <= 6 && reach == 0; k++) if (ship.occupies(x + 0.5 + fx * k, y + 0.8, z + 0.5 + fz * k)) reach = k;
        if (reach == 0) return;
        // En dos dias de juego llega a lo que tiene que llegar.
        double done = Math.min(1, lying * Config.VIDA.get() / 48_000.0), want = done * Math.min(2.4, 0.16 * (box.maxY() - box.minY())) * (1 - (reach - 1) / 6.5);
        long key = BlockPos.asLong(x, 0, z);
        float has = drifted.get(key);
        if (has + 0.12 > want || !floor.silt.add(x, z, 0.125)) return;
        drifted.put(key, has + 0.125f);
    }
}
