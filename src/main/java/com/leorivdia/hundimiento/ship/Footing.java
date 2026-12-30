package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/**
 * Tenerse en pie en una cubierta inclinada. Con unos treinta grados los zapatos dejan de agarrar en una cubierta seca, y con bastante menos si esta
 * mojada: a partir de ahi todo el mundo se va cuesta abajo, mas deprisa cuanto mas se empina, como en la popa del Titanic. Agachado, uno se sujeta mejor.
 */
public final class Footing {
    /** Lo que agarra una suela en seco y mojada, y lo que aguanta quien se agacha y se sujeta con las manos. */
    private static final double DRY = 0.6, WET = 0.4, HELD = 1.15;

    private Footing() {
    }

    /** Hasta que inclinacion aguanta alguien de pie, en tangente. */
    public static double grip(boolean wet, boolean held, float slippery) {
        // El hielo resbala casi siempre: 0.6 es un bloque normal y 0.98 el hielo.
        double ice = Math.max(0, Math.min(1, (slippery - 0.6) / 0.38));
        return (wet ? WET : DRY) * (held ? HELD / DRY : 1) * (1 - 0.92 * ice);
    }

    /** Lo que empuja la cuesta en cada tick, en bloques por tick, con esa inclinacion en radianes. Cero si agarra. */
    public static double pull(double tilt, double grip) {
        double pull = Math.sin(tilt) - 0.85 * grip * Math.cos(tilt);
        return Math.tan(Math.min(1.55, tilt)) <= grip ? 0 : 0.2 * Math.max(0, pull);
    }

    public static void onTick(EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        if (!e.onGround() || !(e instanceof LivingEntity || e instanceof ItemEntity) || e.isPassenger() || e.noPhysics || !e.isControlledByLocalInstance()) return;
        if (e instanceof Player p && (p.getAbilities().flying || p.isSpectator())) return;
        SubLevel body = Sable.HELPER.getTrackingSubLevel(e);
        if (body == null || Config.SERVER.isLoaded() && !Config.RESBALA.get()) return;
        // La cara del barco sobre la que esta: la que mira mas hacia arriba.
        Quaterniondc turn = body.logicalPose().orientation();
        Vector3d best = new Vector3d(0, 1, 0), n = new Vector3d();
        double most = 0;
        for (int axis = 0; axis < 3; axis++) {
            turn.transform(n.set(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
            if (Math.abs(n.y) <= most) continue;
            most = Math.abs(n.y);
            best.set(n).mul(Math.signum(n.y));
        }
        if (most > 0.985) return;
        double tilt = Math.acos(Math.min(1, most)), flat = Math.hypot(best.x, best.z);
        if (flat < 1e-3) return;
        BlockPos under = e.getOnPosLegacy();
        BlockState floor = e.level().getBlockState(under);
        boolean wet = e.isInWaterOrRain(), held = e.isShiftKeyDown();
        double push = pull(tilt, grip(wet, held, floor.isAir() ? 0.6f : floor.getFriction(e.level(), under, e)));
        if (push <= 0) return;
        // Con el agua por la cintura pesa la mitad.
        if (e.isInWater()) push *= Math.max(0.1, 1 - e.getFluidHeight(net.minecraft.tags.FluidTags.WATER));
        e.setDeltaMovement(e.getDeltaMovement().add(best.x / flat * push, 0, best.z / flat * push));
        if (e instanceof LivingEntity && e.tickCount % 9 == 0 && e.getDeltaMovement().horizontalDistance() > 0.13) {
            e.level().playLocalSound(e.getX(), e.getY(), e.getZ(), floor.getSoundType().getStepSound(), SoundSource.PLAYERS, 0.35f, 0.6f, false);
        }
    }
}
