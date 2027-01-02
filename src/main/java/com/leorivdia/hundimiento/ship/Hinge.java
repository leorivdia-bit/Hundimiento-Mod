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
    /** Por donde se parte, en la parcela del barco: rebanada, altura de la quilla y de la cubierta, centro, y si la mitad nueva es la del lado positivo. widest, lo que se puede doblar antes de que se rasgue lo ultimo. */
    record Plan(boolean alongX, boolean fromTop, double along, double keel, double deck, double across, double length, boolean moveFar, double widest) {
    }

    static final double WIDEST = Math.toRadians(32);
    private static final double YIELDS = Math.toRadians(10);

    private final Ship one, two;
    private final Plan plan;
    private final double life, moment, strength;
    /** Si se ha roto contra el fondo: los trozos quedan unidos por la cubierta hasta que descansan los dos. */
    private final boolean lasting;
    private int since;
    private Vector3d at;
    private GenericConstraintHandle joint;
    /** Si lo que aguanta es la cubierta y no el fondo. */
    private boolean top;
    private double torn;
    private int nextGroan, settled, nextNote;

    private Hinge(Ship one, Ship two, Plan plan, Vector3d at, GenericConstraintHandle joint) {
        this.one = one;
        this.two = two;
        this.plan = plan;
        this.at = at;
        this.joint = joint;
        top = !plan.fromTop;
        double gravity = DimensionPhysicsData.getGravity(one.level()).length();
        // Cuenta el barco con parte del agua que lleva dentro: un casco enorme y ligero tambien tiene mucha chapa en el fondo.
        double a = heft(one, gravity), b = heft(two, gravity);
        life = Math.max(14, Math.min(45, 10 + plan.length / 10));
        // Lo que aguanta doblada la chapa que queda: el doble fondo solo resiste una parte minima de lo que resiste el casco entero.
        moment = 0.0022 * (a + b) * plan.length;
        strength = Math.min(a, b);
        lasting = one.landings() + two.landings() > 0;
        if (lasting) torn = 0.7;
    }

    /** Une las dos mitades recien separadas. Devuelve null si no se puede y hay que soltarlas del todo. */
    static @Nullable Hinge join(Ship one, Ship two, Plan plan, BlockPos anchor, BlockPos center) {
        if (!Config.SE_DOBLA.get() || !one.alive() || !two.alive() || one.isLocked() || plan.length < 20) return null;
        Vector3d a = point(plan, !plan.fromTop);
        Vector3d b = new Vector3d(a).sub(anchor.getX(), anchor.getY(), anchor.getZ()).add(center.getX(), center.getY(), center.getZ());
        GenericConstraintHandle joint = connect(one, two, plan, a, b);
        if (joint == null) return null;
        Hinge hinge = new Hinge(one, two, plan, a, joint);
        hinge.stiffen();
        return hinge;
    }

    private static Vector3d point(Plan plan, boolean top) {
        double y = top ? plan.deck : plan.keel;
        return plan.alongX ? new Vector3d(plan.along, y, plan.across) : new Vector3d(plan.across, y, plan.along);
    }

    private static @Nullable GenericConstraintHandle connect(Ship one, Ship two, Plan plan, Vector3d a, Vector3d b) {
        // El eje de la bisagra cruza el barco de banda a banda.
        Quaterniond frame = plan.alongX ? new Quaterniond().rotateY(-Math.PI / 2) : new Quaterniond();
        try {
            GenericConstraintHandle joint = SubLevelPhysicsSystem.require(one.level()).getPipeline().addConstraint(one.body, two.body,
                    new GenericConstraintConfiguration(a, b, frame, frame, EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z,
                            ConstraintJointAxis.ANGULAR_Y, ConstraintJointAxis.ANGULAR_Z)));
            if (joint == null) return null;
            joint.setContactsEnabled(false);
            double open = plan.widest + Math.toRadians(4);
            joint.setLimit(ConstraintJointAxis.ANGULAR_X, -open, open);
            return joint;
        } catch (RuntimeException e) {
            Hundimiento.LOG.warn("Las mitades de {} se sueltan sin bisagra: {}", one.body.getUniqueId(), e.toString());
            return null;
        }
    }

    /**
     * Un barco partido se cierra como una navaja en cuanto se le inunda el centro: los extremos suben, los bordes de la cubierta apoyan uno contra
     * otro y lo que se abre es el fondo. Si en cambio el centro queda arriba, se abre la cubierta y aguanta la quilla. La bisagra pasa al
     * borde que toca segun hacia donde se doble.
     */
    private void turnOver(double bend) {
        if (settled > 0) settled--;
        boolean wanted = bend < 0;
        if (settled > 0 || wanted == top || Math.abs(bend) < Math.toRadians(0.7)) return;
        settled = 60;
        Vector3d a = point(plan, wanted), b = two.body.logicalPose().transformPositionInverse(one.body.logicalPose().transformPosition(new Vector3d(a)));
        GenericConstraintHandle next = connect(one, two, plan, a, b);
        if (next == null) return;
        release();
        joint = next;
        at = a;
        top = wanted;
        stiffen();
    }

    /** Une dos cuerpos sin sujetarlos en nada: solo sirve para que no choquen entre ellos. Puede devolver null. */
    static @Nullable PhysicsConstraintHandle passage(Ship one, Ship two) {
        return one.alive() && two.alive() ? passage(one.level(), one.body, two.body) : null;
    }

    static @Nullable PhysicsConstraintHandle passage(net.minecraft.server.level.ServerLevel level, dev.ryanhcode.sable.sublevel.ServerSubLevel one, dev.ryanhcode.sable.sublevel.ServerSubLevel two) {
        BlockPos a = one.getPlot().getCenterBlock(), b = two.getPlot().getCenterBlock();
        try {
            GenericConstraintHandle free = SubLevelPhysicsSystem.require(level).getPipeline().addConstraint(one, two,
                    new GenericConstraintConfiguration(new Vector3d(a.getX(), a.getY(), a.getZ()), new Vector3d(b.getX(), b.getY(), b.getZ()), new Quaterniond(), new Quaterniond()));
            if (free != null) free.setContactsEnabled(false);
            return free;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** La chapa doblada no gira libre: cede poco a poco, y cada vez resiste menos. */
    private void stiffen() {
        joint.setMotor(ConstraintJointAxis.ANGULAR_X, 0, 0, 30, true, moment * Math.max(0.05, 1 - 1.1 * torn));
    }

    /** Lo que se ha doblado, en radianes: positivo si el centro queda arriba y se abre la cubierta; negativo si se hunde y suben los extremos. */
    private double bend() {
        Quaterniond turn = new Quaterniond(one.body.logicalPose().orientation()).conjugate().mul(two.body.logicalPose().orientation());
        double s = turn.w < 0 ? -1 : 1, angle = 2 * Math.atan2(s * (plan.alongX ? turn.z : turn.x), s * turn.w);
        return (plan.alongX ? !plan.moveFar : plan.moveFar) ? angle : -angle;
    }

    void tick() {
        if (!one.alive() || !two.alive() || !joint.isValid()) {
            release();
            one.unhinge(two, this);
            return;
        }
        double bend = bend(), angle = Math.abs(bend), gravity = DimensionPhysicsData.getGravity(one.level()).length();
        if (lasting) {
            if (--nextGroan <= 0) {
                nextGroan = 14 + one.level().random.nextInt(20);
                if (one.stillFor() < 20 || two.stillFor() < 20) rip(1.2f);
            }
            if (++since > 60 && one.stillFor() >= 40 && two.stillFor() >= 40 || since > 3000) {
                Hundimiento.LOG.info("El casco {} queda rajado y doblado {} grados, con el trozo todavia colgando", one.body.getUniqueId(), Math.round(Math.toDegrees(angle)));
                release();
                one.unhinge(two, this);
                Parting.keep(one, two);
            }
            return;
        }
        turnOver(bend);
        if (--nextNote <= 0) {
            nextNote = 20;
            Hundimiento.LOG.info("  tick {}: {} | {}", one.level().getGameTime(), state(one, gravity), state(two, gravity));
            Hundimiento.LOG.info("Las mitades de {} giran: {} grados, abiertas por {}; la chapa que queda, rasgada al {}%", one.body.getUniqueId(), Math.round(10 * Math.toDegrees(angle)) / 10.0, bend < 0 ? "la quilla" : "la cubierta", Math.round(100 * torn));
        }
        // La mitad que se hunde cuelga de la que flota.
        double pull = 0.5 * Math.abs(hanging(one, gravity) - hanging(two, gravity)) / strength;
        // Recta apenas sufre; lo que la va rompiendo es doblarse y que una mitad cuelgue de la otra.
        double worked = 0.35 + 0.65 * Math.min(1, angle / YIELDS);
        torn += 0.05 * (worked / life + 0.25 * Math.min(4, pull * pull) + 0.12 * Math.max(0, angle - YIELDS) / Math.max(0.05, plan.widest - YIELDS));
        if (torn >= 1 || angle >= plan.widest || one.landings() + two.landings() > 0 || one.isLocked()) {
            Hundimiento.LOG.info("Las mitades de {} se desgarran dobladas {} grados, con {}", one.body.getUniqueId(), Math.round(Math.toDegrees(angle)), bend < 0 ? "los extremos arriba" : "el centro arriba");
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

    /** Como va esa mitad: cabeceo, agua, empuje contra peso y lo que gira y cae. */
    private String state(Ship s, double gravity) {
        Vector3d along = s.body.logicalPose().orientation().transform(plan.alongX ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1));
        double w = s.body.getMassTracker().getMass() * gravity;
        return String.format(java.util.Locale.ROOT, "%s %.1f grados, agua %.0f%%, empuje %.2f del peso, cae %.1f m/s, a %.0f", s.body.getUniqueId().toString().substring(0, 4), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, along.y)))),
                s.sim() == null ? 0 : 100 * s.sim().totalWater() / Math.max(1, s.sim().layout.totalRoomCells()), s.sim() == null ? 0 : s.sim().lift / w, s.motion().y, s.body.logicalPose().position().y());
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

    Ship other() {
        return two;
    }

    /** El barco se descarga o desaparece: la bisagra se quita sin mas. */
    void undo() {
        release();
        one.unhinge(two, this);
    }
}
