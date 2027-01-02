package com.leorivdia.hundimiento.ship;

import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Dos mitades que se separan. Los dientes de la rotura encajan unos en otros y, al ser solidos, las dejarian colgando la una de la otra; en
 * un barco de verdad esa chapa se desgarra. Mientras se sueltan no chocan entre ellas y se empujan a lo largo del casco. Despues cada
 * una planea hacia su lado mientras baja, y por eso en el fondo quedan separadas y no una encima de la otra.
 */
final class Parting {
    /** Bloques que tienen que alejarse para que los dientes no se alcancen, y ticks que se insiste. */
    private static final double CLEAR = 5, APART = 18, SPREAD = 0.13;
    private static final int GIVE_UP = 1800, DRIFT = 6000;

    private final Ship one, two;
    private final long since;
    private final double joined;
    private @Nullable PhysicsConstraintHandle passage;
    private boolean loose, over, quiet;

    private Parting(Ship one, Ship two) {
        this.one = one;
        this.two = two;
        since = one.level().getGameTime();
        joined = between().length();
        passage = Hinge.passage(one, two);
    }

    static void begin(Ship one, Ship two) {
        if (!one.alive() || !two.alive()) return;
        Parting p = new Parting(one, two);
        one.partings.add(p);
        two.partings.add(p);
    }

    /**
     * Dos trozos que han quedado doblados uno contra otro en el fondo, con la chapa de la rotura encajada: no se empujan, y tampoco chocan nunca
     * entre ellos. Si chocaran, el motor de fisicas los separaria a la fuerza y el pecio no pararia de moverse.
     */
    static void keep(Ship one, Ship two) {
        if (!one.alive() || !two.alive()) return;
        for (Parting p : one.partings) if (!p.over && p.passage != null && (p.one == two || p.two == two)) return;
        Parting p = new Parting(one, two);
        p.quiet = true;
        one.partings.add(p);
        two.partings.add(p);
    }

    private Vector3d between() {
        return new Vector3d(one.body.logicalPose().position()).sub(two.body.logicalPose().position());
    }

    /** Suma lo que le toca a una de las dos en este paso, en ejes de su barco. Devuelve true cuando ya no hay nada mas que hacer. */
    boolean push(Ship self, double mass, double dt, Vector3d impulse) {
        Ship other = self == one ? two : one;
        long age = self.level().getGameTime() - since;
        if (quiet) {
            if (!over && other.alive() && Math.abs(between().length() - joined) < 12) return false;
            end();
            return true;
        }
        if (over || !other.alive() || other.body.getMassTracker() == null || other.sim() == null || !self.afloat() || age > DRIFT || one.isResting() && two.isResting()) {
            end();
            return true;
        }
        Pose3dc pose = self.body.logicalPose();
        Vector3d gap = between();
        if (self == two) gap.negate();
        if (!loose && (gap.length() > joined + CLEAR || age > GIVE_UP)) {
            loose = true;
            drop();
        }
        Vector3d way;
        double pull, fastest;
        if (loose) {
            way = gap;
            way.y = 0;
            double far = way.length();
            if (far < 1 || self.landings() > 0) return false;
            way.div(far);
            if (far > girth(self, way) + girth(other, way) + APART + SPREAD * depth(self)) return false;
            // Planea la que baja; la que sigue a flote apenas se mueve del sitio.
            pull = (self.sunk() ? 0.6 : 0.12) * mass;
            fastest = self.sunk() ? 4 : 0.4;
        } else {
            way = pose.orientation().transform(self.sim().alongX ? new Vector3d(1, 0, 0) : new Vector3d(0, 0, 1));
            double side = way.dot(gap);
            // Si han quedado cruzadas, una encima de otra, se apartan en horizontal.
            if (age > 150 || Math.abs(side) < 0.3 * gap.length()) way.set(gap.x, 0.25 * gap.y, gap.z).normalize();
            else if (side < 0) way.negate();
            pull = Math.min(8, 1 + 0.06 * age) * Math.min(mass, other.body.getMassTracker().getMass());
            fastest = 0.9;
        }
        if (!way.isFinite() || self.motion().sub(other.motion()).dot(way) > fastest) return false;
        pose.orientation().transformInverse(way);
        impulse.fma(pull * dt, way);
        return false;
    }

    /** Lo hondo que es el mar ahi: cuanto mas tardan en caer, mas lejos acaba una mitad de la otra. Las del Titanic, a seiscientos metros con casi cuatro mil de fondo. */
    private static double depth(Ship ship) {
        Vector3dc p = ship.body.logicalPose().position();
        return Math.max(0, ship.level().getSeaLevel() - ship.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, net.minecraft.util.Mth.floor(p.x()), net.minecraft.util.Mth.floor(p.z())));
    }

    /** Lo que ocupa un barco hacia un lado, en horizontal. */
    private static double girth(Ship ship, Vector3dc way) {
        BoundingBox3dc box = ship.body.boundingBox();
        return 0.5 * (Math.abs(way.x()) * (box.maxX() - box.minX()) + Math.abs(way.z()) * (box.maxZ() - box.minZ()));
    }

    private void drop() {
        if (passage != null && passage.isValid()) passage.remove();
        passage = null;
    }

    void end() {
        over = true;
        drop();
    }
}
