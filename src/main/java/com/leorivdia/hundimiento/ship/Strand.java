package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.Sounds;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3dc;
import org.joml.Vector3d;

/**
 * Varar. Un barco a flote que se mete en una playa o en un banco de arena no choca con una pared: la proa sube por la arena, se hunde un poco en ella y el
 * roce lo va parando, hasta que se queda sentado con la proa en alto. El casco se rasca, pero casi nunca se abre; por eso muchos capitanes embarrancaban
 * a proposito un barco que hacia agua. Mientras dura, el motor de fisicas no choca con la arena y es esto lo que lo sujeta. La roca sigue siendo roca.
 */
final class Strand {
    /** Roce de un casco contra arena mojada, y lo que se clava, en bloques, con todo su peso encima. */
    private static final double FRICTION = 0.48, SINK = 0.45;
    private static final int POINTS = 420;

    private final Ship ship;
    private boolean active;
    /** Los puntos de la panza en coordenadas de la parcela, y la altura de la arena debajo de cada uno. */
    private double[] px = {}, py = {}, pz = {}, bed = {};
    private double area = 1;
    private Object shape;
    private double pressed;
    private long since, groaned;

    Strand(Ship ship, boolean active) {
        this.ship = ship;
        this.active = active;
    }

    boolean active() {
        return active;
    }

    /** Parte de su peso que descansa ahora en la arena. */
    double pressed() {
        return pressed;
    }

    private void survey(HullGrid g) {
        shape = g;
        int step = 1;
        while ((g.nx / step) * (g.nz / step) > 3 * POINTS) step++;
        double[] x = new double[(g.nx / step + 1) * (g.nz / step + 1)], y = new double[x.length], z = new double[x.length];
        int n = 0, layer = g.nx * g.nz;
        for (int j = step / 2; j < g.nz; j += step) for (int i = step / 2; i < g.nx; i += step) for (int k = 0; k < g.ny; k++) {
            if (g.solid[i + g.nx * j + layer * k] == 0) continue;
            x[n] = g.ox + i + 0.5;
            y[n] = g.oy + k;
            z[n++] = g.oz + j + 0.5;
            break;
        }
        px = java.util.Arrays.copyOf(x, n);
        py = java.util.Arrays.copyOf(y, n);
        pz = java.util.Arrays.copyOf(z, n);
        bed = new double[n];
        java.util.Arrays.fill(bed, Double.NEGATIVE_INFINITY);
        area = step * step;
    }

    /** Cada pocos ticks mira donde esta la arena debajo del casco y decide si esta varado. */
    void tick(ServerLevel level, long now, double under, Vector3d speed, boolean afloat, boolean sinking) {
        HullGrid g = ship.grid();
        if (g == null || !Config.CHOQUES.get()) {
            leave(level);
            return;
        }
        // Lleno de agua, o ya sin mar alrededor, deja de ser un barco varado y manda lo de siempre.
        if (active && (sinking || !afloat)) {
            leave(level);
            return;
        }
        if (!active && (!afloat || sinking || under > 2.6 || speed.x * speed.x + speed.z * speed.z < 0.16 || speed.y < -2.5)) return;
        if (active && now % 3 != 0) return;
        if (shape != g || now % 200 == 0) survey(g);
        Pose3dc pose = ship.body.logicalPose();
        Vector3d p = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean near = false;
        for (int i = 0; i < px.length; i++) {
            pose.transformPosition(p.set(px[i], py[i], pz[i]));
            // Antes de tocar se mira un poco mas alla, por donde va a estar enseguida.
            if (!active) p.fma(0.15, speed);
            bed[i] = Double.NEGATIVE_INFINITY;
            int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z), y = (int) Math.floor(p.y) + 3;
            // Desde lo alto hacia abajo: la primera arena que tenga aire o agua encima.
            at.set(x, y, z);
            if (!level.isLoaded(at)) continue;
            for (int k = 0; k < 6; k++, at.move(0, -1, 0)) {
                BlockState state = level.getBlockState(at);
                if (!Toughness.isSoil(state)) {
                    if (state.getCollisionShape(level, at).isEmpty()) continue;
                    break;
                }
                bed[i] = at.getY() + state.getCollisionShape(level, at).max(net.minecraft.core.Direction.Axis.Y);
                near |= bed[i] > p.y - (active ? 0.4 : 0.2);
                break;
            }
        }
        if (!active && near) {
            active = true;
            since = now;
            Hundimiento.LOG.info("El barco {} vara en la arena a {} m/s", ship.body.getUniqueId(), Math.round(10 * speed.length()) / 10.0);
        } else if (active && !near && now - since > 40) {
            // Ha vuelto a flotar.
            active = false;
            pressed = 0;
        }
        if (active && pressed > 0.05 && speed.length() > 0.5) scuff(level, now, pose, speed);
    }

    /** El fondo se rasca y suena, y la arena removida enturbia el agua. */
    private void scuff(ServerLevel level, long now, Pose3dc pose, Vector3d speed) {
        var random = level.random;
        Vector3d p = new Vector3d();
        for (int k = 0; k < 6; k++) {
            int i = random.nextInt(Math.max(1, px.length));
            pose.transformPosition(p.set(px[i], py[i], pz[i]));
            if (bed[i] < p.y - 0.1) continue;
            BlockPos cell = BlockPos.containing(px[i], py[i] + 0.5, pz[i]);
            Vector3d local = pose.orientation().transformInverse(new Vector3d(speed));
            ship.trace(cell, 1, Math.abs(local.x) > Math.abs(local.z) ? 1 : 3, Math.min(3, 1 + (int) (speed.length() / 2)), 0);
            // A mucha velocidad alguna costura si se abre.
            if (speed.length() > 5 && random.nextInt(5) == 0) ship.setWound(cell, Math.min(0.6f, ship.woundAt(cell) + 0.15f));
            Seabed.plume(level, p.x, bed[i] + 0.3, p.z, 0.1 * speed.x, 0.1 * speed.z, level.getBlockState(BlockPos.containing(p.x, bed[i] - 0.5, p.z)), Math.min(1.5, 0.3 * speed.length()), 2.2, 2);
        }
        if (now < groaned) return;
        groaned = now + 14 + random.nextInt(16);
        BlockPos c = ship.body.getPlot().getCenterBlock();
        pose.transformPosition(p.set(c.getX(), c.getY(), c.getZ()));
        level.playSound(null, p.x, p.y, p.z, Sounds.SCRAPE, SoundSource.BLOCKS, (float) Math.min(2.5, 0.8 + 0.3 * speed.length()), 0.6f);
        level.playSound(null, p.x, p.y, p.z, net.minecraft.sounds.SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 2, 0.5f);
    }

    /** Al volver a chocar con la arena como con todo lo demas no puede quedar nada metido dentro del casco: lo que ocupa se aparta. */
    private void leave(ServerLevel level) {
        if (!active) return;
        active = false;
        pressed = 0;
        HullGrid g = ship.grid();
        if (g == null) return;
        Pose3dc pose = ship.body.logicalPose();
        Vector3d p = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int layer = g.nx * g.nz;
        BoundingBox3dc box = ship.body.boundingBox();
        for (int i = 0; i < g.solid.length; i++) {
            if (g.solid[i] == 0 || i >= layer && g.solid[i - layer] != 0) continue;
            pose.transformPosition(p.set(g.ox + i % layer % g.nx + 0.5, g.oy + i / layer + 0.15, g.oz + i % layer / g.nx + 0.5));
            for (int up = 0; up < 3; up++) {
                at.set((int) Math.floor(p.x), (int) Math.floor(p.y) + up, (int) Math.floor(p.z));
                if (!Toughness.isSoil(level.getBlockState(at))) continue;
                boolean wet = level.getFluidState(at.above()).is(FluidTags.WATER) || ship.seaOver(p.x, p.z) > at.getY() + 0.5;
                level.setBlock(at, (wet ? Blocks.WATER : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /**
     * Lo que empuja y frena la arena en un paso de fisica, en ejes del barco. Cada punto de la panza que esta por debajo de la arena recibe un empuje hacia
     * arriba que crece con lo que se clava, y un roce contrario a su movimiento.
     */
    void push(Pose3dc pose, double mass, double weight, Matrix3dc inertia, double cx, double cy, double cz, int ox, int oy, int oz, Vector3d linear, Vector3d angular, Vector3d up, double dt, Vector3d impulse, Vector3d torque) {
        if (!active || px.length == 0) return;
        Vector3d p = new Vector3d(), r = new Vector3d(), v = new Vector3d(), f = new Vector3d(), t = new Vector3d(), sum = new Vector3d(), turn = new Vector3d();
        // Con un tercio de la panza apoyada y clavada SINK bloques aguanta todo su peso.
        double stiff = weight / (0.33 * px.length * SINK), damp = 1.1 * Math.sqrt(weight / SINK * mass) / (0.33 * px.length), total = 0;
        for (int i = 0; i < px.length; i++) {
            if (bed[i] == Double.NEGATIVE_INFINITY) continue;
            double y = pose.transformPosition(p.set(px[i], py[i], pz[i])).y, in = bed[i] - y;
            if (in <= 0) continue;
            in = Math.min(in, 1.6);
            r.set(px[i] - ox - cx, py[i] - oy - cy, pz[i] - oz - cz);
            angular.cross(r, v).add(linear);
            double rise = v.dot(up), push = Math.max(0, stiff * in * (1 + in) - damp * rise * Math.min(1, in * 4));
            v.fma(-rise, up);
            double slip = v.length();
            f.set(up).mul(push);
            // Roce, y encima la arena que la proa lleva por delante cuando va clavada.
            if (slip > 1e-4) f.fma(-push * (FRICTION + 0.35 * Math.max(0, in - 0.3)) / (slip + 0.12), v);
            sum.add(f);
            turn.add(r.cross(f, t));
            total += push;
        }
        pressed = total / weight;
        if (total <= 0) return;
        // En un paso nunca puede hacer mas que pararlo.
        double most = 3 * weight, much = sum.length();
        if (much > most) {
            sum.mul(most / much);
            turn.mul(most / much);
        }
        impulse.fma(dt, sum);
        torque.fma(dt, turn);
        // La arena tambien sujeta el balanceo.
        inertia.transform(angular, t);
        torque.fma(-Math.min(0.2, 1.2 * Math.min(1, pressed) * dt), t);
    }
}
