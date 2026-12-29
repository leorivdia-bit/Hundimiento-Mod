package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.core.Blast;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Explosiones bajo el agua. En Minecraft el agua anula el dano a los bloques; en la realidad es al reves: el agua transmite la
 * onda, abre un boquete y agrieta la chapa de alrededor. La burbuja de gas empuja ademas el casco hacia arriba: con una carga muy
 * grande bajo la quilla lo parte, pero un barco sano aguanta entero la gran mayoria de los torpedos y las minas.
 */
public final class Blasts {
    private Blasts() {
    }

    private static boolean inside;

    /** Algo revienta dentro del casco, como una caldera: rompe lo de alrededor. Solo si es muy fuerte, como un panol de polvora, dobla el barco entero. */
    static void inside(ServerLevel level, Ship ship, Vector3d at, double power, boolean whip) {
        inside = true;
        try {
            level.explode(null, at.x, at.y, at.z, (float) power, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
        } finally {
            inside = false;
        }
        if (ship.sim() != null && !ship.isLocked()) strike(level, ship, new Vec3(at.x, at.y, at.z), power, whip);
    }

    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (inside) return;
        if (!(event.getLevel() instanceof ServerLevel level) || !Config.CHOQUES.get()) return;
        Vec3 at = event.getExplosion().center();
        double power = event.getExplosion().radius();
        if (power < 1) return;
        BlockPos center = BlockPos.containing(at);
        boolean sea = level.getFluidState(center).is(FluidTags.WATER) || level.getFluidState(center.above()).is(FluidTags.WATER);
        if (!sea) return;
        for (Ship ship : List.copyOf(ShipManager.ships(level))) {
            if (ship.isLocked() || ship.sim() == null) continue;
            BoundingBox3dc box = ship.body.boundingBox();
            double dx = Math.max(0, Math.max(box.minX() - at.x, at.x - box.maxX())), dy = Math.max(0, Math.max(box.minY() - at.y, at.y - box.maxY())),
                    dz = Math.max(0, Math.max(box.minZ() - at.z, at.z - box.maxZ()));
            if (dx * dx + dy * dy + dz * dz < 9 * power * power) strike(level, ship, at, power, true);
        }
        // Columna de agua que levanta la burbuja al llegar a la superficie.
        BlockPos.MutableBlockPos top = center.mutable();
        for (int k = 0; k < 40 && level.getFluidState(top).is(FluidTags.WATER); k++) top.move(0, 1, 0);
        level.sendParticles(ParticleTypes.SPLASH, at.x, top.getY(), at.z, (int) (60 * power), power * 0.5, 1, power * 0.5, 0.6);
        level.sendParticles(ParticleTypes.CLOUD, at.x, top.getY() + 1, at.z, (int) (8 * power), power * 0.3, power * 0.5, power * 0.3, 0.12);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.x, at.y, at.z, (int) (30 * power), power * 0.5, power * 0.5, power * 0.5, 0.3);
    }

    private static void strike(ServerLevel level, Ship ship, Vec3 at, double power, boolean bubble) {
        RandomSource random = level.random;
        Vector3d local = ship.body.logicalPose().transformPositionInverse(new Vector3d(at.x, at.y, at.z));
        int reach = (int) Math.ceil(Blast.reach(power, 57));
        double resist = Config.RESISTENCIA.get();
        List<BlockPos> emptied = new ArrayList<>();
        BlockPos middle = BlockPos.containing(local.x, local.y, local.z);
        double[] slices = ship.newSlices();
        int hit = 0;
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach), middle.offset(reach, reach, reach))) {
            if (!ship.isWall(p)) continue;
            double dx = p.getX() + 0.5 - local.x, dy = p.getY() + 0.5 - local.y, dz = p.getZ() + 0.5 - local.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            BlockPos cell = p.immutable();
            BlockState state = level.getBlockState(cell);
            double crater = Blast.crater(power, Toughness.energy(state) * resist);
            if (d > 2 * crater) continue;
            hit++;
            int slice = ship.sliceOf(cell);
            if (slices != null && slice >= 0 && slice < slices.length) slices[slice]++;
            double dose = Blast.dose(d, crater) * (0.7 + 0.6 * random.nextDouble());
            float wound = ship.woundAt(cell);
            if (wound + dose < 1) {
                if (dose > 0.1) ship.setWound(cell, (float) (wound + dose));
                continue;
            }
            // Lo de alrededor del hueco sale disparado hacia dentro del barco.
            Vector3d out = ship.body.logicalPose().orientation().transform(new Vector3d(dx, dy, dz).div(Math.max(0.5, d))).mul(3 + 1.5 * power * random.nextDouble());
            emptied.addAll(Breaker.tear(ship, cell, 1 + random.nextInt(3), out, random));
        }
        ship.magazine().shock(level, ship, local, power);
        if (hit == 0) return;
        ship.hurt();
        mark(ship, local, emptied, power);
        Breaker.dropLoose(ship, emptied, new Vector3d(0, 3, 0), random);
        if (slices == null || !bubble) return;
        for (int i = 0; i < slices.length; i++) slices[i] /= hit;
        // La burbuja empuja el casco hacia arriba y lo deja sin apoyo al deshacerse: el latigazo que rompe la quilla si la carga es muy grande.
        double whip = Blast.whip(power) * (inside(ship, middle) ? Blast.confined(power) : Math.min(1, power / Math.max(1, Math.abs(local.y - closest(ship, middle)))));
        ship.jolt(slices, whip);
    }

    /** El boquete queda con los bordes doblados hacia donde iba la explosion, y la chapa de alrededor hundida. */
    private static void mark(Ship ship, Vector3d from, List<BlockPos> emptied, double power) {
        if (emptied.isEmpty()) return;
        Vector3d at = new Vector3d();
        for (BlockPos p : emptied) at.add(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        at.div(emptied.size());
        double spread = 0;
        for (BlockPos p : emptied) spread += at.distanceSquared(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        double radius = Math.min(8, 1 + 1.2 * Math.sqrt(spread / emptied.size()));
        Vector3d way = new Vector3d(at).sub(from);
        if (way.length() < 0.3) return;
        net.minecraft.core.Direction d = net.minecraft.core.Direction.getNearest(way.x, way.y, way.z);
        way.set(d.getStepX(), d.getStepY(), d.getStepZ());
        ship.plating().hole(at.x, at.y, at.z, way, radius, radius, 0.6 + 0.12 * power);
        ship.plating().push(at.x, at.y, at.z, way, Math.min(10, 2.2 * radius), 0.3 + 0.1 * power);
    }

    private static boolean inside(Ship ship, BlockPos at) {
        return ship.roomAt(at) != 0;
    }

    private static double closest(Ship ship, BlockPos from) {
        for (int k = 0; k < 24; k++) if (ship.isWall(from.above(k))) return from.getY() + k;
        return from.getY() + 24;
    }
}
