package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.EnumSet;

/**
 * Un barco no se separa de golpe: cuando la grieta ha recorrido casi toda la seccion, las dos mitades siguen unidas por lo ultimo que
 * aguanta, el doble fondo si se abrio por la cubierta. Se doblan como una bisagra, la mitad inundada tira de la otra y al cabo de unos
 * segundos la chapa se desgarra. Asi levanto la proa del Titanic su popa antes de soltarse.
 */
final class Hinge {
    /** Donde queda la bisagra, en la parcela del barco: rebanada, altura y centro, y si la mitad nueva es la del lado positivo. */
    record Plan(boolean alongX, boolean fromTop, double along, double height, double across, double length, boolean moveFar) {
    }

    private static final double WIDEST = Math.toRadians(32), YIELDS = Math.toRadians(10);

    private final Ship one, two;
    private final Plan plan;
    private final Vector3d at;
    private final GenericConstraintHandle joint;
    private final double life, moment, strength;
    private double torn;
    private int nextGroan;

    private Hinge(Ship one, Ship two, Plan plan, Vector3d at, GenericConstraintHandle joint) {
        this.one = one;
        this.two = two;
        this.plan = plan;
        this.at = at;
        this.joint = joint;
        double gravity = DimensionPhysicsData.getGravity(one.level()).length();
        // Cuenta el barco con parte del agua que lleva dentro: un casco enorme y ligero tambien tiene mucha chapa en el fondo.
        double a = heft(one, gravity), b = heft(two, gravity);
        life = Math.max(9, Math.min(40, 7 + plan.length / 12));
        // Lo que aguanta doblada la chapa que queda: una quinta parte de lo que dobla a un barco entero sobre una ola.
        moment = 0.02 * (a + b) * plan.length;
        strength = 0.6 * Math.min(a, b);
    }

    /** Une las dos mitades recien separadas. Devuelve null si no se puede y hay que soltarlas del todo. */
    static @Nullable Hinge join(Ship one, Ship two, Plan plan, BlockPos anchor, BlockPos center) {
        if (!Config.SE_DOBLA.get() || !one.alive() || !two.alive() || one.isLocked() || plan.length < 20) return null;
        Vector3d a = plan.alongX ? new Vector3d(plan.along, plan.height, plan.across) : new Vector3d(plan.across, plan.height, plan.along);
        Vector3d b = new Vector3d(a).sub(anchor.getX(), anchor.getY(), anchor.getZ()).add(center.getX(), center.getY(), center.getZ());
        // El eje de la bisagra cruza el barco de banda a banda.
        Quaterniond frame = plan.alongX ? new Quaterniond().rotateY(-Math.PI / 2) : new Quaterniond();
        try {
            GenericConstraintHandle joint = SubLevelPhysicsSystem.require(one.level()).getPipeline().addConstraint(one.body, two.body,
                    new GenericConstraintConfiguration(a, b, frame, frame, EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z,
                            ConstraintJointAxis.ANGULAR_Y, ConstraintJointAxis.ANGULAR_Z)));
            if (joint == null) return null;
            joint.setContactsEnabled(false);
            // Solo se abre hacia el lado de la grieta: hacia el otro, los bordes rotos apoyan uno contra otro.
            boolean positive = plan.alongX ? !plan.moveFar : plan.moveFar;
            if (!plan.fromTop) positive = !positive;
            double shut = Math.toRadians(1.5), open = WIDEST + Math.toRadians(4);
            joint.setLimit(ConstraintJointAxis.ANGULAR_X, positive ? -shut : -open, positive ? open : shut);
            Hinge hinge = new Hinge(one, two, plan, a, joint);
            hinge.stiffen();
            return hinge;
        } catch (RuntimeException e) {
            Hundimiento.LOG.warn("Las mitades de {} se sueltan sin bisagra: {}", one.body.getUniqueId(), e.toString());
            return null;
        }
    }

    /** Une dos cuerpos sin sujetarlos en nada: solo sirve para que no choquen entre ellos. Puede devolver null. */
    static @Nullable PhysicsConstraintHandle passage(Ship one, Ship two) {
        if (!one.alive() || !two.alive()) return null;
        BlockPos a = one.body.getPlot().getCenterBlock(), b = two.body.getPlot().getCenterBlock();
        try {
            GenericConstraintHandle free = SubLevelPhysicsSystem.require(one.level()).getPipeline().addConstraint(one.body, two.body,
                    new GenericConstraintConfiguration(new Vector3d(a.getX(), a.getY(), a.getZ()), new Vector3d(b.getX(), b.getY(), b.getZ()), new Quaterniond(), new Quaterniond()));
            if (free != null) free.setContactsEnabled(false);
            return free;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** La chapa doblada no gira libre: cede poco a poco, y cada vez resiste menos. */
    private void stiffen() {
        joint.setMotor(ConstraintJointAxis.ANGULAR_X, 0, 0, 30, true, moment * Math.max(0.15, 1 - 0.7 * torn));
    }

    /** Lo que se ha doblado, en radianes. */
    double angle() {
        Quaterniond turn = new Quaterniond(one.body.logicalPose().orientation()).conjugate().mul(two.body.logicalPose().orientation());
        double s = turn.w < 0 ? -1 : 1;
        return Math.abs(2 * Math.atan2(s * (plan.alongX ? turn.z : turn.x), s * turn.w));
    }

    void tick() {
        if (!one.alive() || !two.alive() || !joint.isValid()) {
            release();
            one.unhinge(two, this);
            return;
        }
        double angle = angle(), gravity = DimensionPhysicsData.getGravity(one.level()).length();
        // La mitad que se hunde cuelga de la que flota.
        double pull = 0.5 * Math.abs(hanging(one, gravity) - hanging(two, gravity)) / strength;
        torn += 0.05 * (1 / life + 0.35 * Math.min(4, pull * pull) + 0.12 * Math.max(0, angle - YIELDS) / (WIDEST - YIELDS));
        if (torn >= 1 || angle >= WIDEST || one.landings() + two.landings() > 0 || one.isLocked()) {
            Hundimiento.LOG.info("Las mitades de {} se desgarran dobladas {} grados", one.body.getUniqueId(), Math.round(Math.toDegrees(angle)));
            rip(2.2f);
            release();
            one.unhinge(two, this);
            return;
        }
        if (--nextGroan <= 0) {
            nextGroan = 8 + one.level().random.nextInt(14);
            rip((float) (0.7 + torn));
            stiffen();
        }
    }

    private static double heft(Ship ship, double gravity) {
        return ship.body.getMassTracker().getMass() * gravity + 0.15 * Ship.WATER_WEIGHT * (ship.sim() == null ? 0 : ship.sim().layout.totalRoomCells());
    }

    private static double hanging(Ship ship, double gravity) {
        return ship.sim() == null || ship.sim().lift == 0 ? 0 : ship.body.getMassTracker().getMass() * gravity - ship.sim().lift;
    }

    private void rip(float volume) {
        ServerLevel level = one.level();
        Vector3d p = one.body.logicalPose().transformPosition(new Vector3d(at));
        boolean metal = one.sim() != null && one.sim().layout.solids.count > 0 && one.isMetal();
        level.playSound(null, p.x, p.y, p.z, metal ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, metal ? volume : volume * 0.6f, 0.5f + 0.12f * level.random.nextFloat());
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, p.x, p.y + 1, p.z, 14, 2, 1, 2, 0.2);
    }

    private void release() {
        if (joint.isValid()) joint.remove();
    }

    /** El barco se descarga o desaparece: la bisagra se quita sin mas. */
    void undo() {
        release();
        one.unhinge(two, this);
    }
}
