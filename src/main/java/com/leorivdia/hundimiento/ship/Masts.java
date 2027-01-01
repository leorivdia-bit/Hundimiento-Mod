package com.leorivdia.hundimiento.ship;

import com.leorivdia.hundimiento.Config;
import com.leorivdia.hundimiento.Hundimiento;
import com.leorivdia.hundimiento.core.HullGrid;
import com.leorivdia.hundimiento.core.Spires;
import com.leorivdia.hundimiento.wreck.Debris;
import com.leorivdia.hundimiento.wreck.Toughness;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Chimeneas y mastiles. Una chimenea es un tubo de chapa fina sujeto por unos cables: en cuanto el mar le llega a la base o el barco se tumba, se
 * viene abajo. La primera del Titanic cayo al hundirse su pie, y las del Britannic una detras de otra mientras volcaba. Un mastil aguanta mas:
 * se parte cuando el barco se acuesta del todo o por la sacudida al llegar al fondo, y por eso en algunos pecios sigue en pie.
 */
final class Masts {
    private static final class Tower {
        /** Bloques que tenia al estudiarla. */
        int size;
        final List<BlockPos> foot = new ArrayList<>(), cells = new ArrayList<>();
        final Vector3d base = new Vector3d();
        int height, girth, delay = -1;
        boolean hollow;
        /** Grados que puede inclinarse el barco antes de que ceda. */
        double lean;
        /** Lo que se sale de la media lo que aguanta este: ninguno esta igual de comido por el oxido. */
        double stout = 1;

        /** Si es un palo de acero, que se dobla por el pie en vez de troncharse. */
        boolean rod(Ship ship) {
            return !hollow && height >= 8 && size <= 5 * height && ship.isMetal();
        }

        /** Lo que mide de grueso el palo, sin contar las vergas, la cofa ni los cabos. */
        double stem() {
            return Math.max(1, Math.min(2, Math.round(Math.sqrt((double) size / height))));
        }
    }

    /** Como cae: hacia donde, en el mundo, y el punto de la cubierta sobre el que gira, en la parcela del barco. */
    record Fall(Vector3d way, Vector3d base, double turn) {
        /** La torre ya es un cuerpo suelto: empieza a volcar sobre su pie. */
        void release(Ship host, Ship tower) {
            Pose3dc pose = host.body.logicalPose();
            Vector3d pivot = pose.transformPosition(new Vector3d(base)), axis = pose.orientation().transform(new Vector3d(0, 1, 0)).cross(way);
            if (axis.lengthSquared() < 1e-6) return;
            axis.normalize(turn);
            Vector3d speed = axis.cross(new Vector3d(tower.body.logicalPose().position()).sub(pivot), new Vector3d()).fma(0.5, way);
            if (speed.isFinite()) SubLevelPhysicsSystem.require(host.level()).getPhysicsHandle(tower.body).addLinearAndAngularVelocity(speed, axis);
            tower.tip(way);
        }
    }

    private final Ship ship;
    private @Nullable CompletableFuture<List<Spires.Spire>> search;
    private @Nullable HullGrid seen;
    private @Nullable List<Tower> standing;
    private long next;
    private int felled;
    /** Palos que se estan tumbando ahora mismo sin soltarse. */
    private final List<Stoop> stoops = new ArrayList<>();

    /** Un tick de los palos que caen. Devuelve true si alguno acaba de quedarse quieto. */
    boolean stoop() {
        return !stoops.isEmpty() && stoops.removeIf(s -> {
            if (!s.tick()) return false;
            lain.add(s.lain());
            return true;
        });
    }

    /** Los que ya estan tumbados. */
    final List<Stoop.Lain> lain = new ArrayList<>();

    /** Con el barco ya parado en el fondo, los que se quedaron a medio caer terminan de caer. */
    void settle() {
        if (!stoops.isEmpty()) return;
        for (int i = lain.size() - 1; i >= 0; i--) {
            Stoop.Lain l = lain.get(i);
            if (l.rests()) continue;
            lain.remove(i);
            Stoop s = Stoop.settle(ship, l);
            if (s != null) stoops.add(s);
        }
    }

    boolean stooping() {
        return !stoops.isEmpty();
    }

    /** Si algun palo esta a punto de vencer. */
    boolean pending() {
        if (!stoops.isEmpty()) return true;
        if (standing != null) for (Tower t : standing) if (t.delay >= 0 && t.rod(ship)) return true;
        return false;
    }

    Masts(Ship ship) {
        this.ship = ship;
    }

    /** Los bloques de cada chimenea en pie: se mueven todos a una. */
    List<List<BlockPos>> stacks() {
        List<List<BlockPos>> out = new ArrayList<>();
        if (standing != null) for (Tower t : standing) if (t.hollow) out.add(t.cells);
        return out;
    }

    /** Las bocas de las chimeneas que siguen en pie, en el mundo. */
    List<Vector3d> mouths() {
        List<Vector3d> out = new ArrayList<>();
        if (standing != null) for (Tower t : standing) if (t.hollow) out.add(ship.body.logicalPose().transformPosition(new Vector3d(t.base).add(0, t.height + 0.5, 0)));
        return out;
    }

    /** Las que se han caido ya. */
    int felled() {
        return felled;
    }

    /** Se ha reflotado o reparado: la proxima vez se vuelven a buscar. */
    void forget() {
        standing = null;
        search = null;
    }

    void tick(long now) {
        // Lo que ha llegado en pie al fondo, en pie se queda: tambien al volver a entrar en el mundo.
        if (Config.DEFORMACION.get() <= 0 || ship.isBuried() && ship.upright() > LYING) return;
        if (standing == null) {
            look();
            return;
        }
        if (standing.isEmpty() || now < next) return;
        RandomSource random = ship.level().random;
        Vector3d mast = ship.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
        double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, mast.y))));
        Tower falling = null;
        for (Tower t : standing) {
            if (t.delay < 0) {
                if (gives(t, tilt)) t.delay = t.rod(ship) ? 5 + random.nextInt(12) : 5 + random.nextInt(t.hollow ? 70 : 45);
            } else if ((t.delay -= 5) <= 0 && falling == null) falling = t;
        }
        if (falling == null) return;
        // Un golpe que ya se esta calculando cuenta con ese palo en pie: lo tumbara el propio golpe.
        if (falling.rod(ship) && !ship.free()) {
            falling.delay = -1;
            return;
        }
        // Mientras el barco se esta partiendo no se puede separar nada mas: espera, no se olvida.
        if (!ship.canFell()) {
            falling.delay = 5;
            return;
        }
        standing.remove(falling);
        next = now + 12;
        fell(falling, mast);
    }

    /** Con el casco mas tumbado que esto en el fondo no queda ningun palo tieso en el aire: vence por la base y acaba apoyado en la arena. */
    private static final double LYING = Math.cos(Math.toRadians(36));

    private boolean gives(Tower t, double tilt) {
        if (tilt > t.lean || ship.landings() > 0 && ship.upright() < LYING) return true;
        // Lo que empuja el agua al bajar deprisa. A un barco que se hunde de proa le tumba los palos hacia atras, como al Titanic.
        // Fuera del agua lo sujetan los estayes.
        if (t.rod(ship) && ship.free() && ship.motion().length() > 2 && Stoop.wet(ship, new Vector3d(t.base).add(0, 0.6 * t.height, 0)) && Stoop.load(ship, t.base, t.height, t.stem()).length() * t.height * t.height / 2 > t.stout * Stoop.strength(t.stem())) return true;
        if (!t.hollow) return false;
        // El mar entra por la base y la aplasta mientras la punta sigue fuera.
        Vector3d p = ship.body.logicalPose().transformPosition(new Vector3d(t.base));
        double under = ship.seaAt(p) - p.y;
        if (under > 0.5 + 0.3 * t.height) return true;
        // Ya hundido, el agua por la que baja la empuja de lado: es chapa fina sujeta con cables, y ninguna llega en pie al fondo.
        return under > 0 && ship.motion().length() > 3;
    }

    /** El casco ha golpeado el fondo: la sacudida puede con lo que quede en pie. */
    void jolt(double speed) {
        if (standing == null) return;
        RandomSource random = ship.level().random;
        for (Tower t : standing) if (t.delay < 0 && random.nextDouble() < Math.max(0.35, Math.min(0.92, 0.2 * speed)) * (t.hollow ? 1.3 : 1)) t.delay = random.nextInt(25);
    }

    private void look() {
        HullGrid grid = ship.grid();
        if (search == null) {
            if (grid == null) return;
            HullGrid copy = seen = grid.copy();
            search = CompletableFuture.supplyAsync(() -> Spires.find(copy), ShipManager.WORKERS);
            return;
        }
        if (!search.isDone()) return;
        HullGrid g = seen;
        List<Tower> found = new ArrayList<>();
        try {
            for (Spires.Spire s : search.join()) {
                Tower t = study(g, s);
                if (t != null) found.add(t);
            }
        } catch (RuntimeException e) {
            Hundimiento.LOG.warn("No se han podido buscar las chimeneas de {}: {}", ship.body.getUniqueId(), e.toString());
        }
        // Las que estan sobre la rotura, o a las que se ha llevado media base, se quedan sin nada que las sujete.
        for (Tower t : found) if (ship.cutUnder(t.base, t.girth / 2.0 + 2)) t.delay = 10 + ship.level().random.nextInt(60);
        seen = null;
        search = null;
        standing = found;
        for (Tower t : found) Hundimiento.LOG.info("  {} de {} de alto, {} de ancho y {} bloques, pie en {}", t.hollow ? "chimenea" : t.rod(ship) ? "palo de acero" : "torre", t.height, t.girth, t.size, t.foot.getFirst().subtract(ship.body.getPlot().getCenterBlock()).toShortString());
        if (!found.isEmpty()) Hundimiento.LOG.info("El barco {} tiene {} chimeneas o mastiles, {} de ellos palos de acero", ship.body.getUniqueId(), found.size(), found.stream().filter(t -> t.rod(ship)).count());
    }

    /** Una torre con puertas o ventanas es un puente o una caseta: forma parte del barco y no se cae. */
    private @Nullable Tower study(HullGrid g, Spires.Spire s) {
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        int layer = g.nx * g.nz, glass = 0, lowest = g.oy + s.foot();
        Tower t = new Tower();
        for (int i : s.cells()) {
            BlockPos at = new BlockPos(g.ox + i % g.nx, g.oy + i / layer, g.oz + i % layer / g.nx);
            BlockState state = level.getBlockState(at);
            if (state.getBlock() instanceof DoorBlock) return null;
            if (state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES) && state.getBlock() instanceof IronBarsBlock) glass++;
            if (Toughness.energy(state) >= Toughness.UNBREAKABLE) return null;
            t.cells.add(at);
            if (at.getY() == lowest) {
                t.foot.add(at);
                t.base.add(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            }
        }
        if (t.foot.isEmpty() || glass > 2 + s.cells().length / 12) return null;
        t.base.div(t.foot.size());
        t.height = s.height();
        t.girth = s.girth();
        t.hollow = s.hollow();
        double slim = (double) t.height / Math.max(1, t.girth);
        // Un mastil es alto y fino. Lo que es ancho y bajo es una caseta, un ventilador o un techo, y forma parte del barco.
        if (slim < (t.hollow ? 1.5 : 3)) return null;
        t.size = s.cells().length;
        // Un bote colgado de sus pescantes tambien se levanta sobre un pie estrecho, pero no es un palo.
        if (!t.hollow && t.size > 5 * t.height) return null;
        t.stout = 0.8 + 0.5 * random.nextDouble();
        t.lean = t.hollow ? Math.max(24, 46 - 5 * slim) + 10 * random.nextDouble() : t.girth <= 2 ? 58 + 25 * random.nextDouble() : 52 + 18 * random.nextDouble();
        return t;
    }

    /** Lo que se sostiene ahora mismo sobre ese pie. Los golpes pueden haberle quitado trozos desde que se estudio. */
    private List<BlockPos> above(Tower t) {
        ServerLevel level = ship.level();
        List<BlockPos> cells = new ArrayList<>();
        LongOpenHashSet known = new LongOpenHashSet();
        for (BlockPos p : t.foot) if (!level.getBlockState(p).isAir() && known.add(p.asLong())) cells.add(p);
        int low = t.foot.getFirst().getY();
        // Si debajo ya no queda barco no es una torre, sino todo lo que hay: un trozo suelto que ya cae por su cuenta.
        boolean stands = false;
        for (BlockPos p : cells) for (int d = 0; d < 5 && !stands; d++) stands = !level.getBlockState(p.offset(d == 1 ? 1 : d == 2 ? -1 : 0, -1, d == 3 ? 1 : d == 4 ? -1 : 0)).isAir();
        if (!stands) return List.of();
        for (int k = 0; k < cells.size(); k++) {
            // Si arrastra mucho mas de lo que media, es que se ha juntado con el barco: ya no es una torre.
            if (cells.size() > Math.max(40, 1.6 * t.size)) return own(t);
            BlockPos at = cells.get(k);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int s = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (s == 0 || s == 3 || at.getY() + dy < low) continue;
                BlockPos next = at.offset(dx, dy, dz);
                if (!known.contains(next.asLong()) && !level.getBlockState(next).isAir() && known.add(next.asLong())) cells.add(next);
            }
        }
        cells.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
        return cells;
    }

    /** Solo los bloques que eran suyos cuando se estudio, y que siguen unidos al pie. */
    private List<BlockPos> own(Tower t) {
        LongOpenHashSet mine = new LongOpenHashSet();
        for (BlockPos p : t.cells) if (!ship.level().getBlockState(p).isAir()) mine.add(p.asLong());
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos p : t.foot) if (mine.remove(p.asLong())) cells.add(p);
        for (int k = 0; k < cells.size(); k++) for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos next = cells.get(k).offset(dx, dy, dz);
            if (dx * dy * dz == 0 && mine.remove(next.asLong())) cells.add(next);
        }
        cells.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
        return cells;
    }

    private void fell(Tower t, Vector3d mast) {
        ServerLevel level = ship.level();
        RandomSource random = level.random;
        List<BlockPos> cells = above(t);
        if (cells.size() < 3) {
            Hundimiento.LOG.info("{} de {} iba a caerse, pero de su pie ya no sale nada: quedan {} de sus {} bloques", t.hollow ? "Una chimenea" : "Un mastil", ship.body.getUniqueId(), t.cells.stream().filter(p -> !ship.level().getBlockState(p).isAir()).count(), t.size);
            return;
        }
        felled++;
        // Cae hacia donde se inclina el barco; si apenas se inclina, hacia un lado cualquiera.
        Vector3d way = new Vector3d(mast.x, 0, mast.z);
        double lean = way.length();
        way.add((random.nextDouble() - 0.5) * 0.25, 0, (random.nextDouble() - 0.5) * 0.25);
        if (way.lengthSquared() < 1e-4) way.set(1, 0, 0);
        way.normalize();
        Pose3dc pose = ship.body.logicalPose();
        // Hacia donde empuja lo que empuja de verdad: fuera del agua, su peso; dentro y bajando deprisa, sobre todo el agua, y entonces cae hacia atras.
        Vector3d push = t.rod(ship) || !t.hollow ? Stoop.load(ship, t.base, t.height, t.stem()) : Stoop.load(ship, new Vector3d(t.base).add(0, 0.6 * t.height, 0), new Vector3d(0, 1, 0), t.girth, 300 * t.girth, new Vector3d());
        if (push.length() > 1) {
            Vector3d world = pose.orientation().transform(new Vector3d(push));
            world.y = 0;
            if (world.lengthSquared() > 1e-4) way.mul(0.12).add(world.normalize()).normalize();
        }
        Vector3d p = pose.transformPosition(new Vector3d(t.base)), speed = ship.motion();
        boolean metal = Toughness.isPlating(level.getBlockState(cells.getLast()));
        float loud = Math.min(3, 1 + cells.size() / 60f);
        level.playSound(null, p.x, p.y, p.z, metal ? SoundEvents.IRON_GOLEM_DEATH : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, loud, 0.5f + 0.1f * random.nextFloat());
        level.sendParticles(ship.seaAt(p) > p.y ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y + 1, p.z, 10 + 6 * t.girth, t.girth / 2.0, 0.5, t.girth / 2.0, 0.03);
        Hundimiento.LOG.info("Se cae {} de {}: {} bloques, {} de alto, con el barco inclinado {} grados", t.hollow ? "una chimenea" : "un mastil", ship.body.getUniqueId(), cells.size(), t.height, Math.round(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, mast.y))))));
        if (t.rod(ship) && ship.free() && push.x * push.x + push.z * push.z > 1) {
            stoops.add(new Stoop(ship, cells, t.base, t.height, t.stem(), push));
            ship.hurt();
            return;
        }
        // Lo justo para pasar del punto en el que ya no puede volver a enderezarse, y un poco mas.
        double r = t.girth / 2.0, h = t.height / 2.0, rise = Math.hypot(r, h) * (1 - Math.cos(Math.max(0, Math.atan2(r, h) - Math.asin(Math.min(1, lean)))));
        double turn = Math.min(1.5, 0.3 + 0.2 * random.nextDouble() + 1.1 * Math.sqrt(22 * rise / (1.33 * h * h + 1.5 * r * r)));
        if (t.girth <= 2 && cells.size() <= 3 * Debris.MAX_PIECES) {
            // Un palo se troncha en dos o tres tramos.
            for (int from = 0; from < cells.size(); from += Debris.MAX_PIECES) {
                List<BlockPos> part = List.copyOf(cells.subList(from, Math.min(cells.size(), from + Debris.MAX_PIECES)));
                double high = part.get(part.size() / 2).getY() - t.base.y;
                Breaker.launch(ship, part, new Vector3d(speed).fma(0.6 + turn * high, way), random);
            }
            ship.hurt();
            return;
        }
        // Lo que cede es el pie, por el lado hacia el que se vence: ahi saltan unas chapas.
        List<BlockPos> crushed = new ArrayList<>();
        Vector3d side = pose.orientation().transformInverse(new Vector3d(way));
        for (BlockPos at : t.foot) {
            if (crushed.size() >= Math.min(6, 1 + t.girth / 2) || level.getBlockState(at).isAir() || level.getBlockState(at).hasBlockEntity()) continue;
            if ((at.getX() + 0.5 - t.base.x) * side.x + (at.getZ() + 0.5 - t.base.z) * side.z < 0.3 * t.girth || random.nextInt(3) == 0) continue;
            crushed.add(at);
        }
        for (BlockPos at : crushed) {
            Breaker.launch(ship, List.of(at), new Vector3d(speed).fma(1.5 + random.nextDouble(), way).add(0, random.nextDouble(), 0), random);
            cells.remove(at);
        }
        ship.fell(cells, new Fall(way, new Vector3d(t.base), turn));
    }
}
